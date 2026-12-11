"""Phase 0 audit helper: unified diff of every duplicated java pair between the two MC trees."""
import difflib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
A = ROOT / "minecraft-1.21" / "common" / "src"
B = ROOT / "minecraft-26" / "src"
OUT = ROOT / "build" / "audit" / "pair-diffs.txt"


def main():
    OUT.parent.mkdir(parents=True, exist_ok=True)
    chunks = []
    for pb in sorted(B.rglob("*.java")):
        rel = pb.relative_to(B)
        pa = A / "client" / rel if str(rel).startswith("client") else A / rel
        if not pa.exists():
            pa = A / rel
        if not pa.exists():
            continue
        a = pa.read_text(encoding="utf-8").replace("\r\n", "\n").splitlines(keepends=True)
        b = pb.read_text(encoding="utf-8").replace("\r\n", "\n").splitlines(keepends=True)
        d = list(difflib.unified_diff(a, b, fromfile=f"1.21/{rel}", tofile=f"26/{rel}", n=1))
        if d:
            chunks.append("".join(d))
    OUT.write_text("\n".join(chunks), encoding="utf-8")
    print("pairs with diffs:", len(chunks))
    print("diff lines:", sum(c.count(chr(10)) for c in chunks))
    print("written to", OUT)


if __name__ == "__main__":
    main()
