"""C6+ evidence: мёртвый код в экранах обеих версий (§8).

Отчёт построен на тех же измерениях, которые были сняты для чанка C6 (сводка чисел —
`docs/architecture/HISTORY.md`):

1. инлайновые `0xRRGGBB` в `client/gui` (рабочее дерево и `HEAD`);
2. псевдонимы палитры без единого обращения внутри своего файла;
3. константы `UiTheme`, до которых не дошло ни одно обращение (в том числе внутри
   собственных хелперов темы);
4. `private`/`protected` методы `client/gui`, у которых нет ни одного вызова
   (`init()` и `applyValue()` — переопределения, которые зовёт игра/базовый класс, они
   отфильтрованы и перечислены в `CALLED_BY_BASE`);
5. прямой `.save()` в экранах (§10 — единственная точка записи — `update`/`edit`).

Код возврата — число мёртвых находок (пункты 2–4); счётчики `0xRRGGBB`, `.save()` и
обращений к синглетам печатаются как информация и на код возврата не влияют.

Запуск: `python tools/audit/dead_code.py` из корня `BatClient`.
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    # консоль Windows может быть в cp866/cp1251 — кириллица в выводе не должна падать
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]
PKG = "com/wairesd/batmine/batclient/client/gui"
TREES = (
    ("26", "minecraft-26/src/client/java"),
    ("1.21", "minecraft-1.21/common/src/client/java"),
)
THEME = ROOT / "core/src/main/java/com/wairesd/batmine/batclient/core/ui/UiTheme.java"

HEX = re.compile(r"0x[0-9A-Fa-f]{6,8}")
CONST_DECL = re.compile(r"^\s*private static final int ([A-Z][A-Z0-9_]*)\s*=", re.M)
THEME_DECL = re.compile(r"public static final int ([A-Z][A-Z0-9_]*)\s*=")
METHOD_DECL = re.compile(
    r"^\s*(?:private|protected)\s+(?:static\s+)?(?:final\s+)?[\w<>\[\],.?\s]+?\s(\w+)\s*\(", re.M
)
SINGLETON_GET = re.compile(
    r"(BatClientConfig|ChatManager|BatChatRenderer|DiscordRPCManager)\.get\(\)")

# Переопределения без вызова из самого файла: их дёргает игра (Screen.init) или
# базовый класс ползунка (applyValue). Мёртвым кодом не считаются.
CALLED_BY_BASE = {"init", "applyValue"}


def head_text(rel_path: str) -> str:
    """Содержимое файла на HEAD (baseline до рефакторинга); пустая строка, если файла не было."""
    r = subprocess.run(["git", "show", f"HEAD:{rel_path}"], cwd=ROOT, capture_output=True)
    return r.stdout.decode("utf-8", "replace") if r.returncode == 0 else ""


def gui_files(base: str) -> list[Path]:
    return sorted((ROOT / base / PKG).glob("*.java"))


def dead_consts(src: str) -> list[str]:
    body = CONST_DECL.sub("", src)
    return [n for n in CONST_DECL.findall(src) if not re.search(r"\b%s\b" % re.escape(n), body)]


def report() -> int:
    problems = 0

    theme_src = THEME.read_text(encoding="utf-8")
    theme_body = THEME_DECL.sub("", theme_src)
    texts: list[str] = []
    for base in ("core/src/main", "core/src/test", "minecraft-26/src", "minecraft-1.21/common/src"):
        for f in (ROOT / base).rglob("*.java"):
            if f != THEME:
                texts.append(f.read_text(encoding="utf-8", errors="replace"))
    dead_theme = []
    for name in THEME_DECL.findall(theme_src):
        if sum(t.count("UiTheme." + name) for t in texts) == 0:
            if not re.search(r"\b%s\b" % re.escape(name), theme_body):
                dead_theme.append(name)
    print("UiTheme: констант %d, без обращений %d %s"
          % (len(THEME_DECL.findall(theme_src)), len(dead_theme), dead_theme))
    problems += len(dead_theme)

    for tree, base in TREES:
        files = gui_files(base)
        hex_work = hex_head = 0
        saves = gets = 0
        dead_alias: list[str] = []
        dead_method: list[str] = []
        for f in files:
            src = f.read_text(encoding="utf-8", errors="replace")
            rel = f"{base}/{PKG}/{f.name}"
            old = head_text(rel)
            hex_work += len(HEX.findall(src))
            hex_head += len(HEX.findall(old))
            saves += len(re.findall(r"\.save\(\)", src))
            gets += len(SINGLETON_GET.findall(src))
            dead_alias += [f"{f.name}:{n}" for n in dead_consts(src)]
            for n in sorted(set(METHOD_DECL.findall(src))):
                if n in CALLED_BY_BASE:
                    continue
                if src.count(n + "(") <= 1:
                    dead_method.append(f"{f.name}:{n}")
        print(f"[{tree}] gui-файлов: {len(files)}")
        print(f"    0xRRGGBB: HEAD {hex_head} -> WORK {hex_work}")
        print(f"    мёртвых псевдонимов палитры: {len(dead_alias)} {dead_alias}")
        print(f"    private-методов без вызова (кроме точек входа): {len(dead_method)} {dead_method}")
        print(f"    прямого .save(): {saves}, обращений к синглетам .get(): {gets}")
        problems += len(dead_alias) + len(dead_method)
    return problems


if __name__ == "__main__":
    bad = report()
    print("ИТОГ мёртвых находок:", bad)
    sys.exit(min(bad, 125))
