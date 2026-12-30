#!/usr/bin/env python3
"""Prints every instrumentation test and how it ended, from the XML results Gradle writes.

The Gradle console only names tests that fail. A list of what ran, and passed, is what lets
a feature be called verified, so it is printed in the CI log.
"""
import glob
import re
import sys
import xml.etree.ElementTree as ET

# A failure's message can hold characters XML does not allow (Drifter's own saved settings use
# U+001F as a separator). Gradle writes them out as they are, and a parser then refuses the
# whole file: one failing test would hide every result. They are taken out before reading.
NOT_XML = re.compile("[\x00-\x08\x0b\x0c\x0e-\x1f]")

files = sorted(glob.glob("**/build/outputs/androidTest-results/connected/**/*.xml", recursive=True))
if not files:
    print("No instrumentation test results were written.")
    sys.exit(1)

counts = {"PASSED": 0, "FAILED": 0, "SKIPPED": 0}
for path in files:
    with open(path, encoding="utf-8", errors="replace") as handle:
        text = NOT_XML.sub(" ", handle.read())
    try:
        root = ET.fromstring(text)
    except ET.ParseError as error:
        print(f"ANDROID-TEST FAILED (results unreadable) {path}: {error}")
        counts["FAILED"] += 1
        continue
    suites = [root] if root.tag == "testsuite" else root.findall("testsuite")
    for suite in suites:
        for case in suite.findall("testcase"):
            failure = case.find("failure")
            if failure is None:
                failure = case.find("error")
            skipped = case.find("skipped")
            result = "FAILED" if failure is not None else "SKIPPED" if skipped is not None else "PASSED"
            counts[result] += 1
            name = f"{case.get('classname', '').split('.')[-1]}.{case.get('name')}"
            print(f"ANDROID-TEST {result} {name} ({case.get('time', '?')}s)")
            if failure is not None:
                text = (failure.get("message") or failure.text or "").strip().splitlines()
                for line in text[:25]:
                    print(f"    {line}")
            elif skipped is not None:
                text = (skipped.get("message") or skipped.text or "").strip().splitlines()
                for line in text[:3]:
                    print(f"    {line}")
print(f"Instrumentation tests: {counts['PASSED']} passed, {counts['FAILED']} failed, {counts['SKIPPED']} skipped")
sys.exit(1 if counts["FAILED"] else 0)
