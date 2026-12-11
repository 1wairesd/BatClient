"""Сводка C3-гейта: точные счётчики JUnit-XML по обоим деревьям + содержимое релизных JAR."""
import sys
import zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
REPORT = ROOT / "build" / "audit" / "c3-gate-summary.txt"

TREES = {
    "minecraft-26": ROOT / "minecraft-26" / "build" / "test-results" / "test",
    "minecraft-1.21 (:common)": ROOT / "minecraft-1.21" / "common" / "build" / "test-results" / "test",
}
JARS = {
    "26.3": ROOT / "minecraft-26" / "build" / "libs" / "batclient-1.0.0+mc26.3.jar",
    "1.21.11": ROOT / "minecraft-1.21" / "mc12111" / "build" / "libs" / "batclient-1.0.0+mc1.21.11.jar",
}

lines = []
for label, d in TREES.items():
    files = sorted(d.glob("TEST-*.xml"))
    total = fails = errs = skip = 0
    lines.append(f"== {label}: {len(files)} классов ==")
    for f in files:
        r = ET.parse(f).getroot()
        t = int(r.get("tests", 0)); fa = int(r.get("failures", 0))
        e = int(r.get("errors", 0)); s = int(r.get("skipped", 0))
        total += t; fails += fa; errs += e; skip += s
        name = r.get("name").rsplit(".", 1)[-1]
        lines.append(f"  {name:<26} tests={t:<3} failures={fa} errors={e} skipped={s}")
    lines.append(f"  ИТОГО: tests={total} failures={fails} errors={errs} skipped={skip}")
    lines.append("")

lines.append("== релизные артефакты ==")
for label, jar in JARS.items():
    if not jar.exists():
        lines.append(f"  {label}: НЕТ ФАЙЛА {jar.name}")
        continue
    with zipfile.ZipFile(jar) as z:
        names = z.namelist()
    core = sorted(n.rsplit("/", 1)[-1] for n in names if "/core/chat/" in n)
    adapters = sorted(n.rsplit("/", 1)[-1] for n in names
                      if "/client/chat/" in n and "$" not in n)
    lines.append(f"  {jar.name}: всего записей {len(names)}")
    lines.append(f"    core/chat ({len(core)}): {', '.join(c[:-6] for c in core)}")
    lines.append(f"    client/chat: {', '.join(a[:-6] for a in adapters)}")

REPORT.parent.mkdir(parents=True, exist_ok=True)
REPORT.write_text("\n".join(lines), encoding="utf-8")
sys.stdout.reconfigure(encoding="utf-8")
print("\n".join(lines))
