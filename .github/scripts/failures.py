#!/usr/bin/env python3
"""Why a build failed, to be read without the raw log: annotations of the run and a part of its page.

    failures.py build.log .      (from android/; the second word is where the test results are looked for)
"""
import os
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

# GitHub shows ten annotations of a step
SHOWN = 10


def tests(root: Path) -> list:
    """(class, test, message) of every failed one."""
    found = []
    for path in sorted(root.glob("**/build/test-results/**/TEST-*.xml")):
        try:
            suite = ET.parse(path).getroot()
        except ET.ParseError:
            continue  # the build was stopped while it was written
        for case in suite.iter("testcase"):
            wrong = case.find("failure")
            if wrong is None:
                wrong = case.find("error")
            if wrong is not None:
                found.append((case.get("classname", ""), case.get("name", ""), (wrong.get("message") or wrong.text or "").strip()[:500]))
    return found


def compiler(log: str) -> list:
    return re.findall(r"^e: file://.*?/(android/[^:\n]+):(\d+):(\d+) (.*)$", log, flags=re.M)


def went_wrong(log: str) -> list:
    return [part.strip()[:1000] for part in re.findall(r"^\* What went wrong:\n(.*?)(?=^\* |\Z)", log, flags=re.M | re.S)]


def line(text: str) -> str:
    return text.replace("%", "%25").replace("\r", "").replace("\n", "%0A")


def annotations(log: str, failed: list) -> list:
    notes = [f"::error file={file},line={at},col={col}::{line(text)}" for file, at, col, text in compiler(log)]
    notes += [f"::error title={of.rsplit('.', 1)[-1]}::{line(name + chr(10) + said)}" for of, name, said in failed]
    return (notes or [f"::error title=Build::{line(text)}" for text in went_wrong(log)])[:SHOWN]


def summary(log: str, failed: list) -> str:
    text = ["### Build failed"]
    if failed:
        text += [f"{len(failed)} tests failed:", "```"] + [f"{of.rsplit('.', 1)[-1]} > {name}\n    {said}" for of, name, said in failed[:50]] + ["```"]
    rest = [f"{file}:{at} {said}" for file, at, _, said in compiler(log)][:60] + went_wrong(log)
    if rest:
        text += ["```"] + rest + ["```"]
    return "\n".join(text) + "\n"


if __name__ == "__main__":
    log = Path(sys.argv[1])
    said = log.read_text("utf-8", errors="replace") if log.exists() else ""
    failed = tests(Path(sys.argv[2]))
    print("\n".join(annotations(said, failed)))
    page = os.environ.get("GITHUB_STEP_SUMMARY")
    if page:
        with open(page, "a", encoding="utf-8") as out:
            out.write(summary(said, failed))
