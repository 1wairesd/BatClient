"""Phase 0 audit helper: quantify duplication between minecraft-1.21/common and minecraft-26."""
import difflib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
A = ROOT / "minecraft-1.21" / "common" / "src"
B = ROOT / "minecraft-26" / "src"


def collect(base: Path):
    out = {}
    for p in base.rglob("*.java"):
        rel = p.relative_to(base).as_posix()
        out[rel] = p.read_text(encoding="utf-8")
    return out


def norm(text: str):
    # drop comments + blank lines, normalize whitespace: mapping-only diffs survive,
    # cosmetic diffs do not.
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    lines = [re.sub(r"\s+", " ", ln).strip() for ln in text.splitlines()]
    return [ln for ln in lines if ln]


def main():
    a = collect(A)
    b = collect(B)
    rows = []
    for rel in sorted(set(a) | set(b)):
        ta, tb = a.get(rel), b.get(rel)
        if ta is None or tb is None:
            rows.append({"file": rel, "state": "only-121" if tb is None else "only-26",
                         "lines_a": len(norm(ta)) if ta else 0, "lines_b": len(norm(tb)) if tb else 0})
            continue
        na, nb = norm(ta), norm(tb)
        exact = ta.replace("\r\n", "\n") == tb.replace("\r\n", "\n")
        ratio = difflib.SequenceMatcher(None, na, nb).ratio() if na or nb else 1.0
        rows.append({
            "file": rel,
            "state": "identical" if exact else ("near-dup" if ratio >= 0.90 else ("partial-dup" if ratio >= 0.55 else "diverged")),
            "ratio": round(ratio, 3),
            "lines_a": len(na),
            "lines_b": len(nb),
        })
    for r in sorted(rows, key=lambda x: (x["state"], -x.get("lines_b", 0))):
        print(f'{r["state"]:<12} {r.get("ratio", "-"):>5}  a={r["lines_a"]:>4} b={r["lines_b"]:>4}  {r["file"]}')
    tally = {}
    for r in rows:
        tally[r["state"]] = tally.get(r["state"], 0) + 1
    dup_lines = sum(r["lines_b"] for r in rows if r["state"] in ("identical", "near-dup", "partial-dup"))
    core_lines = sum(len(norm(p.read_text(encoding="utf-8")))
                     for p in (ROOT / "core" / "src" / "main").rglob("*.java"))
    print("\nTALLY:", json.dumps(tally))
    print("duplicated java lines on the minecraft-26 side:", dup_lines)
    print("total java lines on the minecraft-26 side:", sum(r["lines_b"] for r in rows))
    print("shared core (main) java lines, one copy:", core_lines)
    return 0


if __name__ == "__main__":
    sys.exit(main())
