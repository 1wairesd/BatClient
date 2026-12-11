"""Поиск строк с признаками двойного декодирования в markdown-доках."""
import sys
from pathlib import Path

# Признаки: UTF-8-байты кириллицы, разобранные как CP866 (╨ ╤) или CP1251 (Р-Я + Сѓ..).
CP866 = set("╨╤АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмно")
CP1251 = set("АБВГДЕЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдежзийклмнопсу")


def suspicious(line: str) -> bool:
    if "╨" in line or "╤" in line or "Ð" in line:
        return True
    # CP1251-паттерн: "Р" сразу за которым идёт строчная кириллица/спец (Р—, Сѓ, Рµ)
    for i, ch in enumerate(line):
        if ch == "Р" and i + 1 < len(line) and line[i + 1] in CP1251:
            return True
    return False


def main():
    paths = sorted(Path("docs/architecture").glob("*.md"))
    paths.append(Path("AGENTS.md"))
    for p in paths:
        if not p.exists():
            print(f"MISSING {p}")
            continue
        raw = p.read_bytes()
        text = raw.decode("utf-8", "replace")
        lines = text.splitlines()
        bad = [i for i, ln in enumerate(lines, 1) if suspicious(ln)]
        print(f"\n=== {p.name}: {len(lines)} строк, {len(bad)} с mojibake, "
              f"bom={raw[:3] == bytes([0xEF, 0xBB, 0xBF])}")
        for i in bad[:6]:
            print(f"  {i:>4}: {lines[i - 1][:70]!r}")
        ok = [i for i, ln in enumerate(lines, 1)
              if any("а" <= c <= "я" or c in "Ёё" for c in ln) and i not in bad]
        print(f"  чистых кириллических строк: {len(ok)}")
        for i in ok[:4]:
            print(f"  {i:>4}: {lines[i - 1][:70]!r}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
