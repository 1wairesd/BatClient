"""Проверка кодировки/двойного декодирования в документации BatClient.

Код возврата — 0, если все файлы UTF-8 без BOM и без признаков mojibake.
"""
import sys
from pathlib import Path

# консоль Windows может быть в cp1251 — печать кириллицы и стрелок не должна падать
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

BOM = bytes([0xEF, 0xBB, 0xBF])
CANDIDATES = sorted(Path("docs/architecture").glob("*.md")) + [
    Path("AGENTS.md"), Path("README.md")
]

bad = 0

for p in CANDIDATES:
    if not p.exists():
        # отсутствующий документ — тоже находка: гейт CI обязан падать на удалении
        print(f"MISSING   {p}")
        bad += 1
        continue
    b = p.read_bytes()
    try:
        t = b.decode("utf-8")
        enc = "utf-8"
    except UnicodeDecodeError:
        t = b.decode("cp1251", "replace")
        enc = "cp1251"
    # признак двойного декодирования: UTF-8-байты кириллицы, разобранные как cp1251
    moj = ("Р" in t and "Сѓ" in t) or "Ð" in t
    if enc != "utf-8" or moj or b.startswith(BOM):
        bad += 1
    print(f"{p.name:<26} {enc:<7} bom={b.startswith(BOM)} mojibake={moj} bytes={len(b)}")
    print(f"    head: {t[:60]!r}")

print("problems:", bad)
sys.exit(1 if bad else 0)
