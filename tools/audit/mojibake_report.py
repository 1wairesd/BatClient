"""Диагностика: построчно показывает, где round-trip cp1251->utf-8 succeeds.

Цель — вручную убедиться, что нет ложных срабатываний на нормальном русском,
прежде чем применять починку.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fix_mojibake import repair_line   # noqa: E402


def roundtrip(line: str):
    return repair_line(line)


def main(path: str) -> int:
    text = Path(path).read_bytes().decode("utf-8")
    lines = text.split("\n")
    ok = 0
    for i, ln in enumerate(lines, 1):
        r = roundtrip(ln)
        if r is None or r == ln:
            continue
        ok += 1
        print(f"{i:>4} OK  before: {ln[:58]!r}")
        print(f"      after : {r[:58]!r}")
    print(f"\nлиний, где round-trip успешен и меняет текст: {ok} из {len(lines)}")
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1]))
