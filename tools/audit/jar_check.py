"""Проверка релизных JAR: ядро — единый источник общей логики, без дублей (§18).

Инструмент отвечает на три вопроса по фактическим артефактам, а не по исходникам:

1. **Внутри одного jar** каждый класс ядра встречается ровно один раз, вложенных
   jar нет (иначе «общий слой» поехал бы в `META-INF/jars` и сломал бы релизный
   контракт одного плоского jar);
2. **Ни один класс ядра не воскресает под другим FQCN** в той же сборке: если рядом
   с `core/chat/ChatLineCache` появляется, скажем, `client/ChatLineCache`, это
   дубликат общей логики, а не адаптер;
3. **Множества классов ядра в сборках 1.21.11 и 26.3 совпадают** — общая логика
   исходит из одного исходника, а не из двух копий, разошедшихся по версиям.

Код возврата — число находок. Тесты `core` и `scripts/release.py::inspect_jar`
проверяют другое (поведение и целостность jar); этот инструмент проверяет именно
архитектурное свойство «одна копия общей логики в артефакте».
"""
import argparse
import collections
import re
import sys
import zipfile
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    # консоль Windows может быть в cp866/cp1251 — кириллица в выводе не должна падать
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]
PKG = "com/wairesd/batmine/batclient/"
CORE = PKG + "core/"
# Релизное имя артефакта: batclient-{version}+mc{minecraft}.jar (см. scripts/release.py)
RELEASE_JAR = re.compile(r"^batclient-[0-9A-Za-z.-]+\+mc[0-9.]+\.jar$")
# Где искать артефакты, если каталог не передан явно
DEFAULT_PROJECTS = (
    ROOT / "minecraft-26" / "build" / "libs",
    ROOT / "minecraft-1.21" / "mc12111" / "build" / "libs",
)


# Объявления верхнего уровня: строка без отступа, вложенные классы так не выглядят
TOP_LEVEL = re.compile(r"^(?:public\s+|final\s+|abstract\s+|sealed\s+|non-sealed\s+)*"
                       r"(?:class|interface|enum|record|@interface)\s+(\w+)", re.M)
CORE_SRC = ROOT / "core" / "src" / "main" / "java" / "com" / "wairesd" / "batmine" / "batclient" / "core"


def core_source_classes() -> set[str]:
    """Что обязано лежать в jar: все типы верхнего уровня исходников ядра."""
    names: set[str] = set()
    for f in sorted(CORE_SRC.rglob("*.java")):
        found = TOP_LEVEL.findall(f.read_text("utf-8"))
        names.update(found or [f.stem])
    return names


def collect(paths: list[Path]) -> tuple[list[Path], list[str]]:
    """Разворачивает аргументы в список jar; находки-ошибки возвращает вторым списком."""
    jars: list[Path] = []
    problems: list[str] = []
    for p in paths:
        if p.is_dir():
            # обход подкаталогов: в CI артефакты лежат как incoming/target-<mc>/jars/*.jar
            found = sorted(f for f in p.rglob("*.jar") if RELEASE_JAR.match(f.name))
            if not found:
                problems.append(f"{p.name}: в каталоге нет релизного jar "
                                f"(шаблон batclient-<версия>+mc<mc>.jar)")
            jars.extend(found)
        elif p.is_file():
            jars.append(p)
        else:
            problems.append(f"нет файла: {p}")
    return jars, problems


def class_names(jar: Path) -> tuple[list[str], list[str]]:
    with zipfile.ZipFile(jar) as z:
        names = [n for n in z.namelist() if n.endswith(".class")]
        all_entries = list(z.namelist())
    return names, all_entries


def simple_name(entry: str) -> str:
    """Имя верхнего класса: `…/Foo$Bar.class` -> `Foo`."""
    return entry.rsplit("/", 1)[-1].removesuffix(".class").split("$", 1)[0]


def check_jar(jar: Path, expected: set[str]) -> tuple[list[str], dict]:
    problems: list[str] = []
    classes, entries = class_names(jar)
    nested = [n for n in entries if n.endswith(".jar")]
    dup = [name for name, count in collections.Counter(entries).items() if count > 1]
    core = [n for n in classes if n.startswith(CORE)]
    top_core = sorted({simple_name(n) for n in core})
    # класс ядра под чужим FQCN: то же имя верхнего класса вне префикса core
    impostors = sorted({n for n in classes
                        if not n.startswith(CORE) and n.startswith(PKG)
                        and simple_name(n) in set(top_core)})
    counts = dict(entries=len(entries), classes=len(classes),
                  top=len({simple_name(n) for n in classes}), core=len(top_core))
    if not classes:
        problems.append(f"{jar.name}: в jar нет байткода")
    if dup:
        problems.append(f"{jar.name}: дублирующиеся записи {sorted(dup)[:5]}")
    if nested:
        problems.append(f"{jar.name}: вложенные jar {nested[:5]} — ядро должно "
                        f"компилироваться в состав jar, а не монтироваться зависимостью")
    if impostors:
        problems.append(f"{jar.name}: класс ядра продублирован под другим FQCN "
                        f"{impostors[:5]}")
    if counts["core"] == 0:
        problems.append(f"{jar.name}: классов ядра не найдено — потеряна проводка core")
    missing = sorted(expected - set(top_core))
    if missing:
        problems.append(f"{jar.name}: классов ядра без артефакта {missing[:8]}"
                        f"{' …' if len(missing) > 8 else ''} (всего {len(missing)})")
    extra = sorted(set(top_core) - expected)
    if extra:
        problems.append(f"{jar.name}: класс под core-пакетом без исходника в core/ "
                        f"{extra[:8]} — заводская копия общей логики")
    return problems, counts


def report(jar: Path, counts: dict) -> None:
    print(f"{jar.name}: записей {counts['entries']}, классов {counts['classes']}, "
          f"верхних классов {counts['top']}, классов ядра {counts['core']}")


def compare_cores(items: dict[Path, set[str]]) -> list[str]:
    """Общая логика обязана выходить из одного исходника: множества равны."""
    if len(items) < 2:
        return []
    union = set().union(*items.values())
    problems = []
    for jar, names in items.items():
        missing = sorted(union - names)
        if missing:
            problems.append(f"{jar.name}: нет классов ядра {missing[:8]}"
                            f"{' …' if len(missing) > 8 else ''} (всего {len(missing)})")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("paths", nargs="*", type=Path,
                        help="jar-файлы или каталоги с ними; по умолчанию оба релизных jar")
    parser.add_argument("--dir", type=Path, action="append", default=[],
                        help="дополнительный каталог с артефактами (можно несколько раз)")
    args = parser.parse_args()

    paths = list(args.paths) + list(args.dir)
    if not paths:
        paths = list(DEFAULT_PROJECTS)
    jars, problems = collect(paths)
    expected = core_source_classes()
    print(f"исходников ядра: {len(expected)} типов верхнего уровня")

    items: dict[Path, set[str]] = {}
    for jar in jars:
        found, counts = check_jar(jar, expected)
        report(jar, counts)
        problems.extend(found)
        if not found:
            classes, _ = class_names(jar)
            items[jar] = {simple_name(n) for n in classes if n.startswith(CORE)}
    if len(items) >= 2:
        sizes = ", ".join(f"{jar.name}={len(names)}" for jar, names in items.items())
        print(f"сравнение множеств классов ядра ({sizes})")
        problems.extend(compare_cores(items))
    elif len(jars) == 1:
        print("вторая сборка не найдена — сравнение множеств пропущено")

    for line in problems:
        print("  НАХОДКА:", line)
    print(f"ИТОГ находок: {len(problems)}")
    return len(problems)


if __name__ == "__main__":
    sys.exit(1 if main() else 0)
