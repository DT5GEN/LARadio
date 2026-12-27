#!/usr/bin/env python3
"""The description of a release (docs/RELEASE.md): docs/releases/common.md with the parts of docs/releases/<tag>.md in it.

    release-notes.py v0.7.0 android/out body.md

The folder holds the files that are going to be attached: the links lead to them, so a link to nothing cannot come out.
"""
import re
import sys
from pathlib import Path

RELEASES = Path(__file__).resolve().parents[2] / "docs" / "releases"
DOWNLOAD = "https://github.com/DT5GEN/LARadio/releases/download"
PARTS = ("NEWS", "UNCHECKED", "NEWS_EN", "UNCHECKED_EN")
ABILITIES_MOST = 12


def parts(text: str) -> dict:
    found = re.split(r"^<!-- ([A-Z_]+) -->\n", text, flags=re.M)
    return {name: body.strip() for name, body in zip(found[1::2], found[2::2])}


def one(files: list, version: str, suffix: str) -> Path:
    fit = [f for f in files if re.fullmatch(rf"SantaMonicaRadio-{re.escape(version)}-\d+{suffix}\.apk", f.name)]
    if len(fit) != 1:
        raise ValueError(f"one SantaMonicaRadio-{version}-<build>{suffix}.apk is expected, there are {len(fit)}")
    return fit[0]


def build(tag: str, common: str, own: str, files: list) -> str:
    """The whole text; ValueError says what is wrong with it."""
    marks = parts(own)
    for name in PARTS:
        if not marks.get(name):
            raise ValueError(f"no part {name} in {tag}.md")
    for mark, suffix in (("APK", ""), ("APK_OLD", "-old-phones")):
        file = one(files, tag[1:], suffix)
        marks[mark] = f"{DOWNLOAD}/{tag}/{file.name}"
        marks[f"{mark}_MB"] = str(round(file.stat().st_size / 1_000_000))
    text = re.sub(r"\{\{([A-Z_]+)}}", lambda m: marks.get(m[1], m[0]), common)
    left = re.findall(r"\{\{.*?}}", text)
    if left:
        raise ValueError(f"marks left in the text: {', '.join(left)}")
    names = {f.name for f in files}
    links = re.findall(rf"{re.escape(DOWNLOAD)}/([^/)]+)/([^)\s]+)", text)
    if not links:
        raise ValueError("no link to a file")
    for of, name in links:
        if of != tag or name not in names:
            raise ValueError(f"a link leads to {of}/{name}, which is not attached")
    able = re.search(r"^## Что умеет\n(.*?)^## ", text, flags=re.M | re.S)
    if not able or len(re.findall(r"^- ", able[1], flags=re.M)) > ABILITIES_MOST:
        raise ValueError(f"'Что умеет' is missing or longer than {ABILITIES_MOST} lines")
    return text


if __name__ == "__main__":
    tag, folder, out = sys.argv[1:]
    try:
        body = build(tag, (RELEASES / "common.md").read_text("utf-8"), (RELEASES / f"{tag}.md").read_text("utf-8"), sorted(Path(folder).iterdir()))
    except (ValueError, OSError) as e:
        sys.exit(f"::error::{e}")
    Path(out).write_text(body, "utf-8")
