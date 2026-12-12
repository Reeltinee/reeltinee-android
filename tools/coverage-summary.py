#!/usr/bin/env python3
"""Line coverage of the unit tests, from JaCoCo's XML report: the whole app, then each top-level
package under io.github.reeltinee.app (the app's own classes at its root are "(app)").

    tools/coverage-summary.py [report.xml]

Prints a table, and `Unit tests: <n>% of lines` as its last line, for the commit status.
A report, not a gate: no minimum.
"""
import sys
import xml.etree.ElementTree as ET

ROOT = "io/github/reeltinee/app"
path = sys.argv[1] if len(sys.argv) > 1 else "app/build/reports/coverage/test/debug/report.xml"
report = ET.parse(path).getroot()


def lines(el):
    for c in el.findall("counter"):
        if c.get("type") == "LINE":
            return int(c.get("covered")), int(c.get("missed"))
    return 0, 0


groups = {}
for pkg in report.findall("package"):
    name = pkg.get("name")
    if name == ROOT:
        key = "(app)"
    elif name.startswith(ROOT + "/"):
        key = name[len(ROOT) + 1:].split("/")[0]
    else:
        key = name.replace("/", ".")
    covered, missed = lines(pkg)
    c, m = groups.get(key, (0, 0))
    groups[key] = (c + covered, m + missed)


def pct(c, m):
    return 100.0 * c / (c + m) if c + m else 0.0


covered, missed = lines(report)
print(f"{'Package':<12} {'Lines':>13} {'Covered':>8}")
for key in sorted(groups):
    c, m = groups[key]
    print(f"{key:<12} {f'{c}/{c + m}':>13} {pct(c, m):>7.1f}%")
print(f"{'All':<12} {f'{covered}/{covered + missed}':>13} {pct(covered, missed):>7.1f}%")
print(f"Unit tests: {pct(covered, missed):.1f}% of lines")
