"""Phase 9 (§18): граф зависимостей между пакетами — без циклов.

Инструмент отвечает на два вопроса по рабочему дереву:

1. Есть ли **циклы** между пакетами ядра (`core/.../core/<пакет>`) — ядро обязано быть
   ацикличным, иначе «общий слой» нельзя ни пересобирать, ни тестировать по частям.
2. Есть ли циклы между пакетами версионной сборки (`client`, `mixin`, `mc263`): миксины
   вправе знать про клиентские классы, но не наоборот — клиентский слой не должен
   зависеть от mixin-классов. Исключений нет: единственное обратное ребро
   (сброс кешированного состояния из `RenderCaches`) убрано в C8 переносом
   состояния в `client/optimization/HologramOcclusionCaches`.

Интерфейсы-аксессоры (`*Accessor`) считаются отдельным узлом `accessor`, а не частью
`mixin`: они ничего не внедряют, а описывают контракт доступа к приватным членам
целевого класса, и ссылок аксессора на клиентский слой в проекте нет. Без такого
разделения цикл был бы ложным: в один пакет сложены и инъекции (зависят от `client`),
и контракты (от `client` не зависят). Аксессор, который импортирует `client`, попадёт
в тот же узел `mixin` и цикл покажет по-настоящему.

Печатаются рёбра, сильные компоненты и текст находок; код возврата — число находок.

Запуск: `python tools/audit/core_deps.py` из корня `BatClient`.
"""
from __future__ import annotations

import re
import sys
from collections import defaultdict
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / "core" / "src" / "main" / "java" / "com" / "wairesd" / "batmine" / "batclient"
PKG = "com.wairesd.batmine.batclient"
IMPORT = re.compile(r"^\s*import\s+(?:static\s+)?" + re.escape(PKG) + r"\.([\w.]+);", re.M)
# Ссылка полным именем без импорта (`com.wairesd…core.chat.ChatMessage` прямо в коде).
FQ_REF = re.compile(re.escape(PKG) + r"\.([\w.]+)")
BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
LINE_COMMENT = re.compile(r"//[^\n]*")
# Собственный package-текст файла — не зависимость, иначе `package …mixin.client;`
# дало бы ребро `mixin` из узла, который ни от чего не зависит.
PACKAGE_DECL = re.compile(r"^\s*package\s+[\w.]+\s*;", re.M)
ACCESSOR = "accessor"


def accessor_names(base: Path) -> set[str]:
    """Классы-контракты (`*Accessor`) — отдельный узел графа, не `mixin`."""
    return {f.stem for f in base.rglob("*.java") if f.stem.endswith("Accessor")}


def strip_comments(text: str) -> str:
    """Выжечь пробелами комментарии и строку `package` (номер линий не съезжает).

    Упоминание класса в javadoc — не зависимость, как и собственный пакет файла.
    """
    def blank(match):
        return re.sub(r"[^\n]", " ", match.group(0))
    for pattern in (BLOCK_COMMENT, LINE_COMMENT, PACKAGE_DECL):
        text = pattern.sub(blank, text)
    return text


def package_edges(base: Path, prefix: str) -> dict[tuple[str, str], set[str]]:
    """Рёбра `узел-импортёр -> узел цели` и файлы, в которых они возникли."""
    accessors = accessor_names(base)
    edges: dict[tuple[str, str], set[str]] = defaultdict(set)
    for f in base.rglob("*.java"):
        rel = str(f.relative_to(base)).replace("\\", "/")
        src = ".".join(f.relative_to(base).parts[:-1])
        here = src[len(prefix):].lstrip(".") if src.startswith(prefix) else src
        key = here.split(".")[0] if here else "<root>"
        if f.stem in accessors:
            key = ACCESSOR
        text = strip_comments(f.read_text(encoding="utf-8", errors="replace"))
        for target in IMPORT.findall(text) + FQ_REF.findall(text):
            if target.startswith(PKG + "."):
                target = target[len(PKG) + 1:]
            tail = target[len(prefix):].lstrip(".") if prefix and target.startswith(prefix) else target
            segs = tail.split(".")
            other = segs[0]
            if any(s in accessors for s in segs[1:]):
                other = ACCESSOR
            if other and other != key:
                edges[(key, other)].add(rel)
    return edges


def sccs(nodes: set[str], edges: dict[tuple[str, str], set[str]]) -> list[list[str]]:
    """Тарьян: сильные компоненты; размер > 1 = цикл между пакетами."""
    adj = defaultdict(list)
    for a, b in edges:
        adj[a].append(b)
    index, low, on_stack = {}, {}, set()
    stack, out, counter = [], [], [0]

    def strong(v: str):
        index[v] = low[v] = counter[0]
        counter[0] += 1
        stack.append(v)
        on_stack.add(v)
        for w in adj[v]:
            if w not in index:
                strong(w)
                low[v] = min(low[v], low[w])
            elif w in on_stack:
                low[v] = min(low[v], index[w])
        if low[v] == index[v]:
            comp = []
            while True:
                w = stack.pop()
                on_stack.discard(w)
                comp.append(w)
                if w == v:
                    break
            out.append(sorted(comp))

    sys.setrecursionlimit(10000)
    for v in sorted(nodes):
        if v not in index:
            strong(v)
    return [c for c in out if len(c) > 1]


def report(title: str, base: Path, prefix: str) -> int:
    edges = package_edges(base, prefix)
    nodes = {n for pair in edges for n in pair}
    accessors = sorted(accessor_names(base))
    print(f"[{title}] узлов: {len(nodes)}; рёбер: {len(edges)}; "
          f"аксессоров: {len(accessors)} {accessors or 'нет'}")
    for (a, b) in sorted(edges):
        print(f"    {a} -> {b}  ({len(edges[(a, b)])} файлов)")
    cycles = sccs(nodes, edges)
    problems = 0
    for c in cycles:
        print(f"    ЦИКЛ: {' <-> '.join(c)}")
        for (a, b) in sorted(edges):
            if a in c and b in c:
                for rel in sorted(edges[(a, b)])[:3]:
                    print(f"        {a} -> {b}: {rel}")
        problems += 1
    if not cycles:
        print("    циклов между узлами нет")
    return problems


def main() -> int:
    problems = 0
    print("Ядро (общий слой):")
    problems += report("core", CORE / "core", "core")
    for label, base in (("26", ROOT / "minecraft-26" / "src" / "client" / "java"),
                        ("1.21", ROOT / "minecraft-1.21" / "common" / "src" / "client" / "java"),
                        ("1.21 :mc12111",
                         ROOT / "minecraft-1.21" / "mc12111" / "src" / "client" / "java")):
        print(f"\nВерсионная сборка {label}:")
        target = base / "com" / "wairesd" / "batmine" / "batclient"
        if not target.exists():
            print(f"    нет каталога {target}")
            problems += 1
            continue
        problems += report(label, target, "")
    print("\nИТОГ циклов:", problems)
    return problems


if __name__ == "__main__":
    sys.exit(1 if main() else 0)
