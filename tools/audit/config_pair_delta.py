"""C2 evidence: normalized (comment-free) line counts for the config pair, HEAD vs worktree.

HEAD = до рефакторинга (BatClientConfig дублировался в обоих деревьях целиком).
WORK = после C2 (модель, валидация и сериализация переехали в core/config,
в версиях остались только адаптеры: путь, логгер, флаг миграции 26.x).
"""
import difflib
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PKG = "com/wairesd/batmine/batclient"
A = f"minecraft-1.21/common/src/client/java/{PKG}/client/BatClientConfig.java"
B = f"minecraft-26/src/client/java/{PKG}/client/BatClientConfig.java"
CORE = f"core/src/main/java/{PKG}/core/config"


def norm(text: str):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return [ln for ln in (re.sub(r"\s+", " ", x).strip() for x in text.splitlines()) if ln]


def head(rel: str):
    r = subprocess.run(["git", "show", f"HEAD:{rel}"], cwd=ROOT, capture_output=True)
    return norm(r.stdout.decode("utf-8", "replace")) if r.returncode == 0 else []


def work(rel: str):
    p = ROOT / rel
    return norm(p.read_text(encoding="utf-8")) if p.exists() else []


def exists_at_head(rel: str) -> bool:
    return subprocess.run(["git", "cat-file", "-e", f"HEAD:{rel}"],
                          cwd=ROOT, capture_output=True).returncode == 0


def overlap(x, y):
    """Честный cross-tree overlap: совпадающие строки пары, а не минимум длин."""
    if not x or not y:
        return 0
    return sum(b.size for b in difflib.SequenceMatcher(None, x, y).get_matching_blocks())


print("== BatClientConfig.java ==")
a_head, b_head = len(head(A)), len(head(B))
a_work, b_work = len(work(A)), len(work(B))
print(f"  1.21  HEAD {a_head:>5} -> WORK {a_work:>5}")
print(f"  26.x  HEAD {b_head:>5} -> WORK {b_work:>5}")

print("== core/config (одна копия) ==")
core = 0
for p in sorted((ROOT / CORE).glob("*.java")):
    rel = p.relative_to(ROOT).as_posix()
    n = len(norm(p.read_text(encoding="utf-8")))
    core += n
    print(f"  {'NEW' if not exists_at_head(rel) else 'OLD'}  {n:>5}  {rel}")

print("\nTALLY")
print(f"  version-side config lines: HEAD {a_head + b_head} -> WORK {a_work + b_work}")
print(f"  duplicated (both trees) config lines: HEAD {overlap(head(A), head(B))}"
      f" -> WORK {overlap(work(A), work(B))}")
print(f"  core/config single-copy lines: {core}")
