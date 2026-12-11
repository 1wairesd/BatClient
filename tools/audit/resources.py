"""C7 evidence: инвентарь изменяемого состояния и его жизненного цикла (§13).

Инструмент отвечает на три вопроса по обеим сборкам и ядру — текстом и числами,
без догадок:

1. **Где живёт изменяемое состояние мира/кадра** — классы с полями-коллекциями.
2. **Сбрасывается ли оно при выходе из мира** — объявлен ли `clear()`/`reset()` и
   доходит ли до него хоть один вызов снаружи (0 = состояние переживает мир).
3. **Сколько работы делает кадр** — покадровые конструирования `DateTimeFormatter`,
   число вызовов переноса текста в рендере, покадровая запись в общий state,
   остановка фонового потока Discord на `CLIENT_STOPPING`.

Печатаются и `HEAD` (состояние до рефакторинга), и рабочее дерево: вывод целиком
переносился в журнал чанка C7 (сводка — `docs/architecture/HISTORY.md`, полный текст —
в истории git). Код возврата —
число находок, поэтому до правок C7 инструмент завершается с ошибкой, а после — нет.

Запуск: `python tools/audit/resources.py` из корня `BatClient`.
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]
PKG = "com/wairesd/batmine/batclient"
TREE26 = f"minecraft-26/src/client/java/{PKG}"
TREE121 = f"minecraft-1.21/common/src/client/java/{PKG}"
CORE = f"core/src/main/java/{PKG}"

# Классы, которые держат состояние мира или кадра: переживают выход из мира, если их не сбрасывать.
STATE_OWNERS = (
    f"{TREE26}/client/optimization/TextRenderCache.java",
    f"{TREE26}/client/optimization/EntityMetadataDeduplicator.java",
    f"{TREE26}/client/optimization/HologramOcclusionCaches.java",
    f"{TREE26}/client/chat/BatChatRenderer.java",
    f"{TREE121}/client/optimization/TextRenderCache.java",
    f"{TREE121}/client/optimization/EntityMetadataDeduplicator.java",
    f"{TREE121}/client/optimization/HologramOcclusionCaches.java",
    f"{TREE121}/client/chat/BatChatRenderer.java",
    f"{CORE}/core/physgun/BeamTable.java",
    f"{CORE}/core/physgun/ScrollLock.java",
    f"{CORE}/core/chat/ChatTab.java",
    f"{CORE}/core/discord/DiscordRpcClient.java",
)

# Как ищется вызов сброса: получатель, за которым следует .clear() или .reset().
# Для ядровых классов-полей (BeamTable, ScrollLock) получатель — имя поля у держателя.
RESET_RECEIVERS = {
    "TextRenderCache.java": ["TextRenderCache"],
    "EntityMetadataDeduplicator.java": ["EntityMetadataDeduplicator"],
    "HologramOcclusionCaches.java": ["HologramOcclusionCaches"],
    "BatChatRenderer.java": ["BatChatRenderer"],
    "BeamTable.java": ["TABLE", "beamTable"],
    "ScrollLock.java": ["LOCK", "scrollLock"],
    "ChatTab.java": ["tab", "t"],
    # У DiscordRpcClient сброс — не clear/reset, а stop(); планировщик проверяется
    # отдельно по AWAIT_TERMINATION/CLIENT_STOPPING, поэтому здесь только имя класса.
    "DiscordRpcClient.java": ["DiscordRpcClient"],
}

COLLECTION_FIELD = re.compile(
    r"^\s*(?:private|protected|public)\s+(?:static\s+)?(?:final\s+)?"
    r"(?:[\w.]+\.)*((?:Int2|Long2|Object2|Byte2|2Object|2Int|2Long|2Byte|HashMap|IdentityHashMap"
    r"|LinkedHashMap|ArraySet|OpenHashMap|Map|Set|List|ArrayList|ConcurrentHashMap)"
    r"[\w<>\[\],.?\s]*?)\s+(\w+)\s*=\s*(?:new|Collections|Map\.|List\.|Set\.)", re.M)
RESET_DECL = re.compile(r"\b(?:clear|reset)\s*\(\s*\)\s*(?:\{|;)")
OF_PATTERN = re.compile(r"DateTimeFormatter\.ofPattern")
LINE_SPLIT = re.compile(r"\.(split|wrapLines)\(")
PER_FRAME_STATE_WRITE = re.compile(r"\b\w+\.(currentTick|tick)\s*=")
HUD_LAMBDA = re.compile(r"HudElementRegistry\.replaceElement")
CLIENT_STOPPING = re.compile(r"CLIENT_STOPPING\.register")
DISCORD_STOP = re.compile(r"DiscordRPCManager\.get\(\)\.stop\(\)")
SCHEDULER_CREATED = re.compile(r"newSingleThreadScheduledExecutor|newScheduledThreadPool")
AWAIT_TERMINATION = re.compile(r"awaitTermination")
# Объявление метода верхнего уровня класса: 4 отступа и модификатор.
METHOD_DECL = re.compile(
    r"^    (?P<mods>(?:public|private|protected|static|final|synchronized)\s)+"
    r"[\w<>\[\],.?\s]+?\s(?P<name>\w+)\s*\(", re.M)
BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
LINE_COMMENT = re.compile(r"//[^\n]*")


def strip_comments(text: str) -> str:
    """Выжечь комментарии пробелами, сохранив переводы строк (номера линий не съезжают)."""
    def blank(match):
        return re.sub(r"[^\n]", " ", match.group(0))
    # В core/src/main нет `://` внутри строковых литералов, поэтому `//` глушится безопасно.
    return LINE_COMMENT.sub(blank, BLOCK_COMMENT.sub(blank, text))


def enclosing_modifier(src: str, offset: int) -> str:
    """Первое слово модификаторов ближайшего сверху объявления метода."""
    mods = ""
    for m in METHOD_DECL.finditer(src[:offset]):
        mods = m.group("mods").split()[0]
    return mods


def read(path: str) -> str:
    f = ROOT / path
    return f.read_text(encoding="utf-8", errors="replace") if f.exists() else ""


def head_text(rel_path: str) -> str:
    r = subprocess.run(["git", "show", f"HEAD:{rel_path}"], cwd=ROOT, capture_output=True)
    return r.stdout.decode("utf-8", "replace") if r.returncode == 0 else ""


def repo_sources() -> list[tuple[str, str]]:
    out = []
    for base in ("core/src", "minecraft-26/src", "minecraft-1.21/common/src"):
        for f in (ROOT / base).rglob("*.java"):
            rel = str(f.relative_to(ROOT)).replace("\\", "/")
            out.append((rel, f.read_text(encoding="utf-8", errors="replace")))
    return out


def external_reset_calls(rel: str, texts: list[tuple[str, str]]) -> list[str]:
    """Файлы, где `Cls….clear()/reset()` действительно вызывается (кроме самого файла)."""
    stem = Path(rel).name
    receivers = RESET_RECEIVERS.get(stem, [Path(rel).stem])
    found = []
    for path, t in texts:
        if path == rel:
            continue
        for line in t.splitlines():
            if not re.search(r"\.(?:clear|reset)\(\)", line):
                continue
            if any(re.search(r"\b%s\b" % re.escape(r), line) for r in receivers):
                found.append(f"{path}:{line.strip()}")
    return found


def public_methods_without_caller(rel: str, texts: list[tuple[str, str]]) -> list[str]:
    """public-методы класса, до которых не доходит ни один вызов во всём репозитории (§8)."""
    src = read(rel)
    names = re.findall(r"^\s*public\s+(?:static\s+)?[\w<>\[\],.?\s]+?\s(\w+)\s*\(", src, re.M)
    dead = []
    for n in sorted(set(names)):
        if n == Path(rel).stem:
            continue                      # конструктор
        calls = sum(len(re.findall(r"\.%s\s*(\(|::)" % re.escape(n), t)) for _, t in texts)
        self_use = len(re.findall(r"\b%s\s*(\(|::)" % re.escape(n), src))
        if calls == 0 and self_use <= 1:
            dead.append(n)
    return dead


def state_report(texts: list[tuple[str, str]]) -> list[str]:
    problems = []
    for rel in STATE_OWNERS:
        src = read(rel)
        if not src:
            problems.append(f"нет файла {rel}")
            continue
        fields = [n for _, n in COLLECTION_FIELD.findall(src)]
        old_fields = [n for _, n in COLLECTION_FIELD.findall(head_text(rel))]
        declared = bool(RESET_DECL.search(src))
        calls = external_reset_calls(rel, texts)
        dead = public_methods_without_caller(rel, texts)
        mark = ("сбрасывается" if declared and calls else "НЕ СБРАСЫВАЕТСЯ") if fields \
            else "полей-коллекций нет — сброс не требуется"
        print(f"    {rel}")
        print(f"        полей-коллекций: HEAD {len(old_fields)} -> WORK {len(fields)} {fields}; "
              f"clear/reset объявлен: {declared}; вызовов снаружи: {len(calls)} -> {mark}")
        for c in calls[:3]:
            print(f"            {c}")
        print(f"        public-методов без единого вызова: {len(dead)} {dead}")
        if fields and not (declared and calls):
            problems.append(f"{rel}: состояние не сбрасывается")
        if dead:
            problems.append(f"{rel}: мёртвые public-методы {dead}")
    return problems


def hot_path_report() -> list[str]:
    problems = []
    core_client = read(f"{CORE}/core/discord/DiscordRpcClient.java")
    scheduler = bool(SCHEDULER_CREATED.search(core_client))
    awaited = bool(AWAIT_TERMINATION.search(core_client))
    for label, base in (("26", TREE26), ("1.21", TREE121)):
        renderer = read(f"{base}/client/chat/BatChatRenderer.java")
        entry = read(f"{base}/client/BatclientClient.java")
        splits = len(LINE_SPLIT.findall(renderer))
        cached = "ChatLineCache" in renderer
        writes = len(PER_FRAME_STATE_WRITE.findall(entry))
        stops = len(DISCORD_STOP.findall(entry)) if CLIENT_STOPPING.search(entry) else 0
        print(f"[{label}] горячий кадр:")
        print(f"        вызовов переноса текста в рендере: {splits}; кеш строк подключён: {cached}")
        print(f"        покадровых записей в общий state в {base}/client/BatclientClient.java: {writes}")
        print(f"        остановка Discord-потока на CLIENT_STOPPING: {stops}")
        if not cached:
            problems.append(f"{label}: рендер переносит текст каждый кадр без кеша")
        if writes:
            problems.append(f"{label}: покадровая запись в общий state")
        if scheduler and not stops:
            problems.append(f"{label}: фоновый поток планировщика не останавливается при выключении клиента")
    print(f"[core] планировщик создаётся: {scheduler}; ожидания завершения потока в stop(): {awaited}")
    if scheduler and not awaited:
        problems.append("core: stop() не ждёт завершения рабочего потока (§13)")
    of, in_public = [], []
    for f in (ROOT / "core/src/main").rglob("*.java"):
        text = strip_comments(f.read_text(encoding="utf-8", errors="replace"))
        hits = list(OF_PATTERN.finditer(text))
        if not hits:
            continue
        of.append(f"{f.name}:{len(hits)}")
        for m in hits:
            if enclosing_modifier(text, m.start()) == "public":
                in_public.append(f"{f.name}:{text[:m.start()].count(chr(10)) + 1}")
    print("[core] конструирований DateTimeFormatter.ofPattern:", of,
          "; в public-методе (это каждый кадр):", in_public or "нет")
    if in_public:
        problems.append("core: форматтер конструируется в public-методе горячего пути (§13)")
    return problems


def main() -> int:
    texts = repo_sources()
    print("Изменяемое состояние и выход из мира:")
    problems = state_report(texts) + hot_path_report()
    print("ИТОГ находок:", len(problems))
    for p in problems:
        print("    -", p)
    return len(problems)


if __name__ == "__main__":
    sys.exit(1 if main() else 0)
