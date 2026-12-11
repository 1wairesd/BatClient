"""C4 evidence: normalized (comment-free) line counts for the QuickChat pair, HEAD vs worktree.

HEAD = до рефакторинга (модель бинда, кодирование кодов, политика повторов, решение «что
отправлять» и арифметика фильтра/окна были скопированы в оба дерева).
WORK = после C4 (общее уехало в core/quickchat; в деревьях остались таблицы имён платформ,
GLFW/SDL-опрос ввода и виджеты экранов — там, где API MC действительно различается).

"Дублировано" считается честно как cross-tree overlap: сколько строк меньшего файла реально
совпадают со строками большего (difflib.SequenceMatcher по нормализованным строкам), а не как
«минимальный из двух».
"""
import difflib
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PKG = "com/wairesd/batmine/batclient"
A = f"minecraft-1.21/common/src/client/java/{PKG}"
B = f"minecraft-26/src/client/java/{PKG}"
CORE = f"core/src/main/java/{PKG}/core/quickchat"

# путь внутри дерева для обеих сторон: quickchat — это и клиентские классы, и миксины ввода
FILES = (
    "client/QuickChatHandler.java",
    "client/BindCodec.java",
    "client/gui/QuickChatScreen.java",
    "mixin/client/MouseScrollBindMixin.java",
    # существуют только в 26.x (в 1.21 колесо обрабатывается экраном/обработчиком)
    "client/MouseButtonTracker.java",
    "mixin/client/MouseButtonTrackerMixin.java",
)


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


def count(label, rel, fn):
    v = fn(rel)
    print(f"  {label:<6} {len(v) if v is not None else '-':>5}  {rel}")
    return len(v) if v else 0


def overlap(x, y):
    """Сколько строк совпадает в паре файлов (меньшая сторона считает один раз)."""
    if not x or not y:
        return 0
    m = difflib.SequenceMatcher(None, x, y)
    return sum(b.size for b in m.get_matching_blocks())


a_files = {f: (head(f"{A}/{f}"), work(f"{A}/{f}")) for f in FILES}
b_files = {f: (head(f"{B}/{f}"), work(f"{B}/{f}")) for f in FILES}
a_head = a_work = b_head = b_work = 0

print("== quickchat, minecraft-26 ==")
for f in FILES:
    b_head += count("HEAD", f"{B}/{f}", head)
    b_work += count("WORK", f"{B}/{f}", work)
print("== quickchat, minecraft-1.21 ==")
for f in FILES:
    a_head += count("HEAD", f"{A}/{f}", head)
    a_work += count("WORK", f"{A}/{f}", work)

print("== похожесть пары (порог dup_report: partial-dup >= 0.55) ==")
dup_head = dup_work = 0
for f in FILES:
    ah, aw = a_files[f]
    bh, bw = b_files[f]
    rh = difflib.SequenceMatcher(None, ah or [], bh or []).ratio()
    rw = difflib.SequenceMatcher(None, aw or [], bw or []).ratio()
    oh, ow = overlap(ah, bh), overlap(aw, bw)
    dup_head += oh
    dup_work += ow
    print(f"  {f:<34} HEAD ratio={rh:.3f} overlap={oh:>4}  ->  WORK ratio={rw:.3f} overlap={ow:>4}")

print("== core/quickchat (только одна копия) ==")
core = 0
for p in sorted((ROOT / CORE).glob("*.java")):
    n = len(norm(p.read_text(encoding="utf-8")))
    core += n
    print(f"  CORE   {n:>5}  {p.relative_to(ROOT).as_posix()}")

print("\nTALLY")
print(f"  version-side quickchat lines: HEAD {a_head + b_head} -> WORK {a_work + b_work}")
print(f"  duplicated (both trees) quickchat lines: HEAD {dup_head} -> WORK {dup_work}")
print(f"  core/quickchat single-copy lines: {core}")
