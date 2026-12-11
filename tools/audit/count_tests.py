"""Сводка JUnit-XML по обеим сборкам: число тестов и падений по суитам."""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    # консоль Windows может быть в cp866/cp1251 — кириллица в выводе не должна падать
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]
DIRS = {
    "minecraft-26": ROOT / "minecraft-26" / "build" / "test-results" / "test",
    "1.21 :common": ROOT / "minecraft-1.21" / "common" / "build" / "test-results" / "test",
    "1.21 :mc12111": ROOT / "minecraft-1.21" / "mc12111" / "build" / "test-results" / "test",
}
SUITE = re.compile(r"^TEST-(.+)\.xml$")

overall = 0
for label, d in DIRS.items():
    if not d.is_dir():
        print(f"{label}: каталог отсутствует ({d})")
        continue
    total = fails = errs = suites = 0
    rows = []
    for f in sorted(d.glob("TEST-*.xml")):
        m = SUITE.match(f.name)
        name = m.group(1).rsplit(".", 1)[-1] if m else f.stem
        a = ET.parse(f).getroot().attrib
        t, fl, er = int(a["tests"]), int(a["failures"]), int(a["errors"])
        sk = int(a.get("skipped", 0))
        suites += 1
        total += t
        fails += fl
        errs += er
        rows.append(f"    {name:34s} tests={t:3d} failures={fl} errors={er} skipped={sk}")
    print(f"{label}: suites={suites} tests={total} failures={fails} errors={errs}")
    for line in rows:
        print(line)
    overall += total
print(f"всего тестов: {overall}")
sys.exit(0)
