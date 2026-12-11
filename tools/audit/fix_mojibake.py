"""Детект и обратное преобразование mojibake (UTF-8, разобранный как CP1251).

Причина появления: файл дополнялся через PowerShell-перенаправление, которое
декодировало UTF-8 байты как CP1251 и записало результат обратно в UTF-8.
Потерянных данных нет: `text.encode('cp1251').decode('utf-8')` восстанавливает
оригинал побайтово.

Использование:
    python tools/audit/fix_mojibake.py         [ПУТЬ ...]   # только поиск
    python tools/audit/fix_mojibake.py --write [ПУТЬ ...]   # поиск + починка
Без путей — рекурсивно по docs/, core/, minecraft-26/, minecraft-1.21/, tools/.
"""
import argparse
import sys
from pathlib import Path

DEFAULT_ROOTS = ("docs", "core", "minecraft-26", "minecraft-1.21", "tools")
BOM = "\ufeff"


def to_cp1251_bytes(text: str):
    """Кодирование в «CP1251 с Latin-1 фолбэком», как это сделал испортивший слой.

    Python-овский ``cp1251`` не определяет байты 0x98/0x99 и на них падает,
    тогда как PowerShell-подобные декодеры ставят вместо них U+0098/U+0099
    (латиница-1). Поэтому восстанавливаем байты по той же таблице.
    """
    out = bytearray()
    for ch in text:
        try:
            out += ch.encode("cp1251")
        except UnicodeEncodeError:
            o = ord(ch)
            if o <= 0xFF:          # C1-диапазон: декодер вернул символ как есть
                out.append(o)
            else:
                return None
    return bytes(out)


def repair_line(line: str):
    """Исправленная строка либо ``None`` (строка не похожа на mojibake)."""
    raw = to_cp1251_bytes(line)
    if raw is None:
        return None
    try:
        repaired = raw.decode("utf-8")
    except UnicodeDecodeError:
        return None
    return repaired if repaired != line else None


def mojibake_fix(text: str):
    """Возвращает исправленный текст, если в нём есть восстановимый mojibake.

    Критерий построчный: round-trip ``cp1251 -> utf-8`` успешен И меняет текст.
    Нормальная кириллица в UTF-8 на таком round-trip ломается при декодировании
    (байты CP1251 не являются валидным UTF-8), чистый ASCII остаётся без
    изменений, поэтому ложных срабатываний не возникает.
    """
    out, changed = [], False
    for line in text.split("\n"):
        repaired = repair_line(line.lstrip(BOM))
        if repaired is not None:
            out.append(repaired)
            changed = True
        else:
            out.append(line)
    return ("\n".join(out) if changed else None), changed


def scan(path: Path, write: bool) -> bool:
    raw = path.read_bytes()
    try:
        text = raw.decode("utf-8")
    except UnicodeDecodeError:
        print(f"SKIP (не UTF-8)  {path}")
        return False
    fixed, changed = mojibake_fix(text)
    had_bom = text.startswith(BOM)
    if not changed and not had_bom:
        return False
    print(f"{'FIXED' if write else 'BAD  '}  {path}"
          f"{'' if not had_bom else '  (+BOM)'}")
    if write:
        body = (fixed if fixed is not None else text).lstrip(BOM)
        path.write_bytes(body.encode("utf-8"))
    return True


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--write", action="store_true")
    ap.add_argument("paths", nargs="*")
    ns = ap.parse_args()

    root = Path(__file__).resolve().parents[2]
    if ns.paths:
        files = []
        for p in ns.paths:
            q = Path(p)
            files.extend(sorted(q.rglob("*")) if q.is_dir() else [q])
    else:
        files = []
        for r in DEFAULT_ROOTS:
            d = root / r
            if d.is_dir():
                files.extend(sorted(d.rglob("*.md")) + sorted(d.rglob("*.java")))

    hits = 0
    for f in files:
        if f.is_file() and f.suffix in (".md", ".java", ".py", ".json", ".yml"):
            hits += scan(f, ns.write)
    print(f"\nпроверено {len(files)} файлов, проблемных: {hits}")
    return 0 if hits == 0 or ns.write else 1


if __name__ == "__main__":
    sys.exit(main())
