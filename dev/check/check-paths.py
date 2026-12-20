#!/usr/bin/env python3
"""Check that every repo file or folder cited in the docs, scripts, Makefile and CI exists.

Checked: paths starting with a repo folder (app/, dev/, docs/, install/, toolkit/, dist/, photos/, .github/)
and relative Markdown links. Ignored: patterns (*, <, $, {), folders created at runtime
(app/out, .local, backups) and lines marked "future-path".
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PREFIXES = ("app", "dev", "docs", "install", "toolkit", "dist", "photos", ".github")
# Created at runtime or by a maintainer command (dist/release: make release-package;
# install/remote/release-key.pem: make release-keygen, the public key cannot exist before).
RUNTIME = ("app/out", "app/web/node_modules", ".local", "backups", "dist/release", "install/remote/release-key.pem")
TOKEN = re.compile(r"(?<![\w/.\-])((?:%s)/[A-Za-z0-9_.\-/]*[A-Za-z0-9_])" % "|".join(re.escape(p) for p in PREFIXES))
LINK = re.compile(r"\]\(([^)#\s]+)(?:#[^)]*)?\)")
SCANNED = ("README.md", "CREDITS.md", "Makefile", ".github/workflows/ci.yml")
SCANNED_DIRS = ("docs", "dev", "install", "toolkit", "photos")
SCANNED_EXT = (".md", ".sh", ".py", ".txt", ".yml", ".yaml", ".bat", ".command", ".ps1")


def files():
    out = subprocess.run(["git", "ls-files", "-co", "--exclude-standard"], cwd=ROOT, capture_output=True, text=True)
    for f in out.stdout.splitlines():
        if f in SCANNED or (f.split("/")[0] in SCANNED_DIRS and f.endswith(SCANNED_EXT)):
            if os.path.isfile(os.path.join(ROOT, f)):
                yield f


def skip(path):
    if any(c in path for c in "*<>$%{}"):
        return True
    return any(path == r or path.startswith(r + "/") for r in RUNTIME)


def main():
    bad = []
    for f in files():
        text = open(os.path.join(ROOT, f), encoding="utf-8", errors="replace").read()
        for n, line in enumerate(text.splitlines(), 1):
            if "future-path" in line:
                continue
            found = set(TOKEN.findall(line))
            if f.endswith(".md"):
                base = os.path.dirname(f)
                for link in LINK.findall(line):
                    if "://" in link or link.startswith(("mailto:", "#")):
                        continue
                    found.add(os.path.normpath(os.path.join(base, link)))
            for p in sorted(found):
                p = p.rstrip("/")
                if not skip(p) and not os.path.exists(os.path.join(ROOT, p)):
                    bad.append("%s:%d : %s" % (f, n, p))
    if bad:
        print("MISSING PATHS (cited in a doc, script or CI file):")
        print("\n".join("  - " + b for b in bad))
        return 1
    print("Cited paths: all present.")
    return 0


sys.exit(main())
