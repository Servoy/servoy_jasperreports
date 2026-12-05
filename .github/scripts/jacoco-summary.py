#!/usr/bin/env python3
"""Renders the JaCoCo jacoco.xml as a Markdown table.

Used by CI to write into the GitHub Job Summary, and locally for a quick view.
Usage: python3 .github/scripts/jacoco-summary.py [path-to-jacoco.xml]
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

DEFAULT = Path("target/site/jacoco/jacoco.xml")


def counter(node, kind):
    for c in node.findall("counter"):
        if c.get("type") == kind:
            missed, covered = int(c.get("missed")), int(c.get("covered"))
            return covered, missed + covered
    return 0, 0


def pct(covered, total):
    return f"{100.0 * covered / total:.1f}%" if total else "-"


def cell(node, kind):
    covered, total = counter(node, kind)
    return pct(covered, total)


path = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT
if not path.exists():
    print(f"Coverage report not found: {path}. Run './mvnw test' first.", file=sys.stderr)
    sys.exit(1)

# expat does not fetch the external DTD referenced by the DOCTYPE, so this stays offline
report = ET.parse(path).getroot()

covered, total = counter(report, "LINE")
rows = []
for package in report.findall("package"):
    for source in package.findall("sourcefile"):
        c, t = counter(source, "LINE")
        label = f"{package.get('name')}/{source.get('name')}".replace("com/servoy/plugins/jasperreports/", "")
        rows.append((100.0 * c / t if t else 100.0, label, source))

rows.sort(key=lambda r: r[0])

out = ["## Test coverage", "", "| | Lines | Instructions | Methods | Branches |", "|---|---|---|---|---|"]
out.append(
    f"| **Total** | {pct(covered, total)} ({covered}/{total}) | {cell(report, 'INSTRUCTION')} "
    f"| {cell(report, 'METHOD')} | {cell(report, 'BRANCH')} |"
)
out += ["", "<details><summary>Per-class (worst first)</summary>", "", "| Class | Lines | Methods | Branches |", "|---|---|---|---|"]
for _, label, source in rows:
    out.append(f"| {label} | {cell(source, 'LINE')} | {cell(source, 'METHOD')} | {cell(source, 'BRANCH')} |")
out += ["", "</details>"]

print("\n".join(out))
