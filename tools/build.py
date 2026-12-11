"""Централизованный запуск независимых сборок BatClient.

BatClient — это два несмежных Gradle-проекта (`minecraft-1.21/`, `minecraft-26/`) с
разными Gradle, Fabric Loom, Java и mappings. Обоснование того, что здесь НЕ появляется
третий (корневой) Gradle-проект, — в `docs/architecture/TARGET_ARCHITECTURE.md` §8.

Этот модуль — тонкий рецепт: он вызывает штатный wrapper каждой версии и инструменты
`tools/audit/`, не вмешиваясь в их конфигурацию. Состав архитектурного гейта задан один
раз и здесь, и в GitHub Actions (`python tools/build.py architectureCheck`), поэтому
локальная проверка и CI не могут разойтись.

Команды:
  architectureCheck  — аудит без артефактов (исходники, ресурсы, документация)
  buildAll           — сборка релизных jar обеих версий (`--clean` — с чистотой)
  testAll            — только тесты обеих версий
  cleanAll           — `clean` в обеих версиях
  jarsCheck          — ядро не продублировано в фактических jar
  reports            — информационные сводки (коды возврата не гейтятся)
  gate               — architectureCheck + buildAll + jarsCheck

Примеры:
  python tools/build.py architectureCheck
  python tools/build.py buildAll --target 26.3
  python tools/build.py gate --clean
  python tools/build.py buildAll --gradle-arg=--offline

Каждой команде Gradle добавляется `--console=plain` (как в CI); прочие аргументы
пробрасываются через `--gradle-arg`. Перед каждым шагом Gradle проверяется JVM, которую
возьмёт этот проект (в порядке: `org.gradle.java.home` из его `gradle.properties` →
`JAVA_HOME` → `java` из PATH): у `minecraft-26` она должна быть ≥ 25, иначе fabric-loom
1.19.7 не резолвится вообще, и Gradle падает с невнятным «Could not resolve». Сам модуль
ничего не конфигурирует и зависимостей не имеет.

Код возврата — число неудавшихся шагов (0 — всё прошло).
"""
import argparse
import os
import re
import subprocess
import sys
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    # консоль Windows может быть в cp866/cp1251 — кириллица в выводе не должна падать
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[1]
AUDIT = ROOT / "tools" / "audit"
GRADLEW = "gradlew.bat" if os.name == "nt" else "gradlew"

# Gate-инструменты: их код возврата сам является числом находок (см. докстринги файлов).
ARCHITECTURE_TOOLS = (
    ("check_doc_encoding.py", "документация: UTF-8 без BOM и без двойного декодирования"),
    ("core_deps.py", "графы зависимостей: циклы и запрещённые импорты ядра"),
    ("resources.py", "ресурсы: дубли и висящие ссылки mixin-конфигов"),
    ("dead_code.py", "мёртвые объявления в общем слое"),
)
# Информационные: всегда exit 0, чисел для гейта не дают — только сводки для ревью.
REPORT_TOOLS = (
    ("count_tests.py", "сводка JUnit-XML по обеим сборкам"),
    ("dup_report.py", "остаточное сходство minecraft-1.21/common и minecraft-26"),
    ("jar_check.py", "классы ядра в артефактах"),
)


class Target:
    """Одна версионная сборка: свой каталог, свой wrapper, свои Gradle/Java/Loom."""

    def __init__(self, mc: str, project: str, prefix: str, java: str, gradle: str):
        self.mc = mc
        self.project = project
        self.prefix = prefix          # префикс подпроекта: для 1.21 это «:mc12111:»
        self.java = java
        self.gradle = gradle
        self.extra: list[str] = []    # аргументы командной строки Gradle (--offline, -x …)

    @property
    def dir(self) -> Path:
        return ROOT / self.project

    @property
    def gradlew(self) -> Path:
        return self.dir / GRADLEW

    @property
    def libs(self) -> Path:
        """Каталог релизного jar: `build/libs` того подпроекта, что объявляет archivesName."""
        return self.dir / (self.prefix.strip(":").split(":")[0] if self.prefix else "") / "build" / "libs"

    def tasks(self, *names: str) -> list[str]:
        return [f"{self.prefix}{name}" for name in names]


# pin'ы взяты из gradle/wrapper/gradle-wrapper.properties и build.gradle соответствующих
# проектов; приведены здесь только для того, чтобы `list` показывал реальную разницу.
TARGETS: dict[str, Target] = {
    t.mc: t for t in (
        Target("1.21.11", "minecraft-1.21", ":mc12111:", "21", "9.4.0"),
        Target("26.3", "minecraft-26", "", "25", "9.8.0"),
    )
}
ORDER = ("1.21.11", "26.3")


def step(name: str, cmd: list[str], cwd: Path, dry_run: bool, gate: bool = True) -> int:
    """Печатает команду, выполняет её и возвращает 1, если гейт-шаг провалился."""
    label = cwd.relative_to(ROOT).as_posix() or "."
    print(f"\n$ ({label}) {' '.join(cmd)}", flush=True)
    if dry_run:
        return 0
    code = subprocess.run(cmd, cwd=str(cwd)).returncode
    if code:
        kind = "ШАГ НЕ ПРОЙДЕН" if gate else "информационный шаг вернулся кодом"
        print(f"  {kind}: {name} (код возврата {code})")
    return (1 if code else 0) if gate else 0


def gradle_cmd(t: Target, tasks: list[str]) -> list[str]:
    """Команда штатного wrapper таргета: `--console=plain` как в CI, плюс проброс аргументов."""
    return [str(t.gradlew), *tasks, "--console=plain", *t.extra]


def _java_home_prop(path: Path) -> str:
    """Значение `org.gradle.java.home` из файла gradle.properties (пусто, если его нет)."""
    if not path.exists():
        return ""
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        # `.properties` комментирует и `#`, и `!`; внутри значения `#` — часть пути.
        if line.strip().startswith(("#", "!")):
            continue
        key, sep, value = line.partition("=")
        if sep and key.strip() == "org.gradle.java.home" and value.strip():
            return value.strip()
    return ""


def jvm_home(t: Target) -> tuple[str, str]:
    """Каталог JDK, который возьмёт Gradle, и метка того, откуда он взялся.

    Порядок совпадает с приоритетом Gradle: `org.gradle.java.home` из gradle.properties
    проекта → тот же ключ из пользовательского файла (`GRADLE_USER_HOME` или ~/.gradle) →
    `JAVA_HOME` → `java` из PATH.
    """
    home = _java_home_prop(t.dir / "gradle.properties")
    if home:
        return home, f"{(t.dir / 'gradle.properties').name} проекта"
    user_dir = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle")))
    home = _java_home_prop(user_dir / "gradle.properties")
    if home:
        return home, "пользовательский gradle.properties"
    home = os.environ.get("JAVA_HOME", "")
    return (home, "JAVA_HOME") if home else ("", "java из PATH")


def jvm_major(home: str) -> int | None:
    """Мажор версии JDK; `None`, если определить не удалось (тогда не мешаем запуску)."""
    if home:
        exe = Path(home) / ("bin/java.exe" if os.name == "nt" else "bin/java")
        if not exe.exists():
            return None
    else:
        exe = Path("java")
    try:
        out = subprocess.run([str(exe), "-version"], capture_output=True,
                             text=True, encoding="utf-8", errors="replace").stderr
    except OSError:
        return None
    # `java -version` печатает: openjdk version "25.0.5" 2026-10-20 LTS
    found = re.search(r'version "(\d+)(?:\.(\d+))?', out)
    if not found:
        return None
    major = int(found.group(1))
    return 8 if major == 1 and found.group(2) else major


def check_jvm(t: Target) -> int:
    """Проверяет JVM до вызова Gradle: у 26.x требование жёсткое (loom 1.19.7 = JVM 25).

    Без этого шага несоответствие выглядит как «Could not resolve net.fabricmc:fabric-loom»,
    потому что classpath плагинов резолвится на JVM демона, а toolchain относится только
    к задачам компиляции. Проверка видит только то, что наследует wrapper (свойство
    `org.gradle.java.home`, `JAVA_HOME`, PATH); если сборку запускает IDE со своим Gradle
    JVM, фактический путь JVM печатает guard в `settings.gradle` — он смотрит на демона.
    """
    need = int(t.java)
    home, source = jvm_home(t)
    major = jvm_major(home)
    print(f"JVM Gradle для {t.mc}: {major if major else 'не определена'} "
          f"(нужно ≥{need}) — {home or 'PATH'} [{source}]")
    if major is not None and major < need:
        print(f"  ШАГ НЕ ПРОЙДЕН: {t.project} требует Java ≥{need}, а wrapper унаследовал "
              f"Java {major} ({source}); Gradle не вызывался.")
        print(f"  Исправление: $env:JAVA_HOME='<путь к JDK {need}>'; либо "
              f"org.gradle.java.home в пользовательском ~/.gradle/gradle.properties — только "
              f"НЕ в {t.project}/gradle.properties: он отслеживается git-ом, а путь локален для "
              f"машины. Если сборку запускает IDE — Settings | Build Tools | Gradle | "
              f"Gradle JVM для этого linked-проекта.")
        return 1
    return 0


def gradle_step(t: Target, tasks: list[str], name: str, dry_run: bool) -> int:
    """Один шаг Gradle: сначала дешёвая проверка JVM (она ничего не запускает), потом сам вызов."""
    if check_jvm(t):
        return 1
    return step(name, gradle_cmd(t, tasks), t.dir, dry_run)


def cmd_build(targets: list[Target], clean: bool, dry_run: bool) -> int:
    """Собирает ровно те же артефакты, что и CI: jar + release-метаданные."""
    bad = 0
    for t in targets:
        tasks = (["clean"] if clean else []) + t.tasks("build", "writeReleaseMetadata")
        bad += gradle_step(t, tasks, f"{t.mc}: build", dry_run)
    return bad


def cmd_test(targets: list[Target], dry_run: bool) -> int:
    """Тесты без сборки артефактов. Для 1.21 тестируются оба подпроекта: :common держит
    тесты общего ядра, :mc12111 — версионные."""
    bad = 0
    for t in targets:
        if t.project == "minecraft-1.21":
            tasks = [":common:test", *t.tasks("test")]
        else:
            tasks = t.tasks("test")
        bad += gradle_step(t, tasks, f"{t.mc}: test", dry_run)
    return bad


def cmd_clean(targets: list[Target], dry_run: bool) -> int:
    bad = 0
    for t in targets:
        # `clean` тоже настраивает проект: classpath плагина резолвится и на нём.
        bad += gradle_step(t, ["clean"], f"{t.mc}: clean", dry_run)
    return bad


def cmd_architecture(dry_run: bool) -> int:
    bad = 0
    for name, purpose in ARCHITECTURE_TOOLS:
        print(f"\n── {name}: {purpose}")
        bad += step(name, [sys.executable, str(AUDIT / name)], ROOT, dry_run)
    return bad


def cmd_jars(paths: list[str], dry_run: bool) -> int:
    print("\n── jar_check.py: ядро — одна копия общей логики в артефакте")
    return step("jar_check.py", [sys.executable, str(AUDIT / "jar_check.py"), *paths],
                ROOT, dry_run)


def cmd_reports(dry_run: bool) -> int:
    for name, purpose in REPORT_TOOLS:
        print(f"\n── {name}: {purpose}")
        step(name, [sys.executable, str(AUDIT / name)], ROOT, dry_run, gate=False)
    return 0


def cmd_gate(targets: list[Target], clean: bool, dry_run: bool) -> int:
    """Полная проверка ветки: архитектура → чистые сборки → артефакты.

    Тесты отдельно запускать не нужно: `build` зависит от `check`, а `:mc12111:check`
    уже тянет `:common:check` (см. minecraft-1.21/mc12111/build.gradle).
    """
    bad = cmd_architecture(dry_run)
    bad += cmd_build(targets, clean, dry_run)
    bad += cmd_jars([], dry_run)
    return bad


def cmd_list() -> int:
    print("таргеты (каждый — независимый Gradle-проект со своим wrapper):")
    for mc in ORDER:
        t = TARGETS[mc]
        print(f"  {mc:<8} {t.project:<14} Gradle {t.gradle}, Java {t.java}, "
              f"сборка `{(t.tasks('build')[0] or 'build')}`, jar в {t.libs.relative_to(ROOT).as_posix()}")
    print("\nгейт архитектуры:", ", ".join(name for name, _ in ARCHITECTURE_TOOLS))
    home = os.environ.get("JAVA_HOME", "")
    print(f"JVM, которую сейчас возьмёт wrapper: {jvm_major(home) or 'не определена'} "
          f"({home or 'java из PATH'}); minecraft-26 требует ≥25 (fabric-loom 1.19.7), "
          f"minecraft-1.21 — ≥21")
    return 0


def select(values: list[str]) -> list[Target]:
    if not values or values == ["all"]:
        return [TARGETS[mc] for mc in ORDER]
    picked = []
    for value in values:
        if value not in TARGETS:
            known = ", ".join(ORDER)
            raise SystemExit(f"неизвестный таргет {value!r}; доступны: {known}")
        picked.append(TARGETS[value])
    return picked


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0],
                                     formatter_class=argparse.RawDescriptionHelpFormatter,
                                     epilog="\n".join(__doc__.splitlines()[2:]))
    parser.add_argument("command",
                        choices=["buildAll", "testAll", "cleanAll", "architectureCheck",
                                 "jarsCheck", "reports", "gate", "list"])
    parser.add_argument("--target", "-t", action="append", default=[],
                        metavar="MC", help="1.21.11 и/или 26.3; по умолчанию обе")
    parser.add_argument("--clean", action="store_true",
                        help="перед сборкой выполнить clean (как в CI)")
    parser.add_argument("--dry-run", action="store_true", help="только показать команды")
    parser.add_argument("--gradle-arg", action="append", default=[], metavar="ARG",
                        help="аргумент к каждой команде Gradle (--offline, -x test …)")
    parser.add_argument("paths", nargs="*", help="для jarsCheck: jar-файлы или каталоги")
    args = parser.parse_args()

    targets = select(args.target)
    for t in targets:
        t.extra = list(args.gradle_arg)
    dry = args.dry_run
    if args.command == "buildAll":
        bad = cmd_build(targets, args.clean, dry)
    elif args.command == "testAll":
        bad = cmd_test(targets, dry)
    elif args.command == "cleanAll":
        bad = cmd_clean(targets, dry)
    elif args.command == "architectureCheck":
        bad = cmd_architecture(dry)
    elif args.command == "jarsCheck":
        bad = cmd_jars(args.paths, dry)
    elif args.command == "reports":
        bad = cmd_reports(dry)
    elif args.command == "gate":
        bad = cmd_gate(targets, args.clean, dry)
    else:
        bad = cmd_list()
    print(f"\nИТОГ неудавшихся шагов: {bad}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
