#!/usr/bin/env python3
"""Prints a readable summary of JUnit XML results and Android lint XML (used by CI).

Usage: ci-summary.py            (run from the irremote/ directory)
Never fails the build: it only reports.
"""
import glob
import sys
import xml.etree.ElementTree as ET
from collections import Counter


def tests_summary():
    print("=== TEST SUMMARY (JUnit XML) ===")
    grand = [0, 0, 0, 0]
    for module in ("ircore", "app"):
        files = sorted(glob.glob(f"{module}/build/test-results/**/*.xml", recursive=True))
        t = f = e = s = 0
        failed = []
        for path in files:
            try:
                root = ET.parse(path).getroot()
            except ET.ParseError as ex:
                print(f"  cannot parse {path}: {ex}")
                continue
            for tc in root.iter("testcase"):
                t += 1
                name = f"{tc.get('classname')}.{tc.get('name')}"
                if tc.find("failure") is not None:
                    f += 1
                    failed.append(name)
                elif tc.find("error") is not None:
                    e += 1
                    failed.append(name)
                elif tc.find("skipped") is not None:
                    s += 1
        print(f"  :{module}: files={len(files)} tests={t} failures={f} errors={e} skipped={s}")
        for n in failed:
            print(f"    FAILED: {n}")
        for i, v in enumerate((t, f, e, s)):
            grand[i] += v
    print(f"  TOTAL: tests={grand[0]} failures={grand[1]} errors={grand[2]} skipped={grand[3]}")


def lint_summary():
    print("=== LINT SUMMARY (lint-results-debug.xml) ===")
    paths = glob.glob("app/build/reports/lint-results-debug.xml")
    if not paths:
        print("  no lint XML found")
        return
    root = ET.parse(paths[0]).getroot()
    issues = list(root.iter("issue"))
    by_sev = Counter(i.get("severity") for i in issues)
    print(f"  total issues: {len(issues)}  by severity: {dict(by_sev)}")
    by_id = Counter((i.get("severity"), i.get("id")) for i in issues)
    for (sev, iid), n in sorted(by_id.items(), key=lambda kv: (str(kv[0][0]), -kv[1])):
        print(f"  [{sev}] {iid} x{n}")
    print("  --- details ---")
    for i in issues:
        loc = i.find("location")
        where = ""
        if loc is not None:
            where = f"{loc.get('file')}:{loc.get('line')}"
        print(f"  [{i.get('severity')}] {i.get('id')} {where}\n      {i.get('message')}")


if __name__ == "__main__":
    try:
        tests_summary()
        lint_summary()
    except Exception as ex:  # reporting must never break the build
        print(f"summary failed: {ex}")
    sys.exit(0)
