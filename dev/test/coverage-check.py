#!/usr/bin/env python3
"""Check JaCoCo coverage (lines AND branches): 100 % required on the scope in app/test/coverage-scope.txt.

Scope = class-name patterns (glob style, `/` as separator), one per line; `*` = everything.
"""
import fnmatch
import sys
import xml.etree.ElementTree as ET

report, scope_file = sys.argv[1], sys.argv[2]
patterns = [l.strip() for l in open(scope_file, encoding="utf-8") if l.strip() and not l.startswith("#")]
tree = ET.parse(report)
bad, seen = [], 0
for pkg in tree.getroot().iter("package"):
    for cls in pkg.iter("class"):
        name = cls.get("name")
        if not any(fnmatch.fnmatch(name, p) for p in patterns):
            continue
        seen += 1
        for c in cls.findall("counter"):
            kind, missed = c.get("type"), int(c.get("missed"))
            if kind in ("LINE", "BRANCH") and missed > 0:
                bad.append("%s: %d uncovered %s" % (name, missed, "line(s)" if kind == "LINE" else "branch(es)"))
if not seen:
    print("ERROR: no class matches the scope %s" % patterns)
    sys.exit(1)
if bad:
    print("INSUFFICIENT COVERAGE (100 %% required) on %d class(es) of the scope:" % seen)
    print("\n".join("  - " + b for b in sorted(bad)))
    sys.exit(1)
print("100 %% coverage (lines and branches) on %d class(es) of the scope." % seen)
