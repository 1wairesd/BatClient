"""C3 evidence: normalized (comment-free) line counts for the chat pair, HEAD vs worktree.

HEAD = до рефакторинга (модели ChatMessage/ChatTab/ChatWindow дублировались в обоих деревьях).
WORK = после C3 (модели переехали в core/, версии содержат только адаптеры).
"""
import difflib
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PKG = "com/wairesd/batmine/batclient"
A = f"minecraft-1.21/common/src/client/java/{PKG}/client/chat"
B = f"minecraft-26/src/client/java/{PKG}/client/chat"
CORE = f"core/src/main/java/{PKG}/core/chat"


def norm(text: str):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return [ln for ln in (re.sub(r"\s+", " ", x).strip() for x in text.splitlines()) if ln]


def head(rel: str):
    r = subprocess.run(["git", "show", f"HEAD:{rel}"], cwd=ROOT, capture_output=True)
    return norm(r.stdout.decode("utf-8", "replace")) if r.returncode == 0 else None


def work(rel: str):
    p = ROOT / rel
    return norm(p.read_text(encoding="utf-8")) if p.exists() else None


def show(label, rel, fn):
    v = fn(rel)
    print(f"  {label:<6} {len(v) if v is not None else '-':>5}  {rel}")
    return len(v) if v else 0


def overlap(x, y):
    """Сколько строк пары реально совпадает (честный cross-tree overlap, не min())."""
    if not x or not y:
        return 0
    return sum(b.size for b in difflib.SequenceMatcher(None, x, y).get_matching_blocks())


CHAT_FILES = ("ChatManager.java", "ChatMessage.java", "ChatTab.java", "ChatWindow.java")
pair_head = pair_work = 0

print("== chat, minecraft-26 ==")
b_head = b_work = 0
for f in CHAT_FILES:
    b_head += show("HEAD", f"{B}/{f}", head)
    b_work += show("WORK", f"{B}/{f}", work)

print("== chat, minecraft-1.21 ==")
a_head = a_work = 0
for f in CHAT_FILES:
    a_head += show("HEAD", f"{A}/{f}", head)
    a_work += show("WORK", f"{A}/{f}", work)
    pair_head += overlap(head(f"{A}/{f}"), head(f"{B}/{f}"))
    pair_work += overlap(work(f"{A}/{f}"), work(f"{B}/{f}"))

print("== core/chat (только одна копия) ==")
core = 0
for p in sorted((ROOT / CORE).glob("*.java")):
    n = len(norm(p.read_text(encoding="utf-8")))
    core += n
    print(f"  CORE   {n:>5}  {p.relative_to(ROOT).as_posix()}")

print("\nTALLY")
print(f"  version-side chat lines: HEAD {a_head + b_head} -> WORK {a_work + b_work}")
print(f"  duplicated (both trees) chat lines: HEAD {pair_head} -> WORK {pair_work}")
print(f"  core/chat single-copy lines: {core}")
