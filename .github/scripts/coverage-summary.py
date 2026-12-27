#!/usr/bin/env python3
"""Coverage summary for the CI page (D-159).

Reads the Kover XML reports (JaCoCo format) of the "coverage" variant: the merged one of the root project and
one per module, and prints Markdown: lines and branches per module, the same split into Compose screens and
the rest, and the classes with the most uncovered lines. Usage: coverage-summary.py <android dir>
"""
import os
import sys
import xml.etree.ElementTree as ET

MODULES = [":app", ":xray", ":core:playback", ":core:lyrics", ":core:ai", ":core:weather", ":core:skins", ":core:update", ":core:io"]
REPORT = os.path.join("build", "reports", "kover", "reportCoverage.xml")


def counters(node):
    """{type: (missed, covered)} of the counters directly under node."""
    return {c.get("type"): (int(c.get("missed")), int(c.get("covered"))) for c in node.findall("counter")}


def pct(missed, covered):
    total = missed + covered
    return "—" if total == 0 else f"{covered * 100.0 / total:.1f}%"


def cell(cnt, kind):
    m, c = cnt.get(kind, (0, 0))
    return f"{pct(m, c)} ({c}/{m + c})"


def source_roots(android):
    roots = []
    for mod in MODULES:
        base = os.path.join(android, *mod.strip(":").split(":"), "src", "main")
        roots += [os.path.join(base, d) for d in ("java", "kotlin")]
    return [r for r in roots if os.path.isdir(r)]


def is_compose(roots, package, name, cache={}):
    key = (package, name)
    if key not in cache:
        cache[key] = False
        for r in roots:
            p = os.path.join(r, package, name)
            if os.path.isfile(p):
                with open(p, encoding="utf-8") as f:
                    cache[key] = "@Composable" in f.read()
                break
    return cache[key]


def add(acc, cnt):
    for k, (m, c) in cnt.items():
        om, oc = acc.get(k, (0, 0))
        acc[k] = (om + m, oc + c)


def main(android):
    out = ["### Покрытие тестами (Kover, юнит-тесты)", ""]
    merged = os.path.join(android, REPORT)
    if not os.path.isfile(merged):
        print("\n".join(out + ["Отчёт не найден: " + merged]))
        return
    root = ET.parse(merged).getroot()
    total = counters(root)

    out += ["| Модуль | Строки | Ветвления |", "|---|---|---|"]
    for mod in MODULES:
        f = os.path.join(android, *mod.strip(":").split(":"), REPORT)
        if os.path.isfile(f):
            c = counters(ET.parse(f).getroot())
            out.append(f"| `{mod}` | {cell(c, 'LINE')} | {cell(c, 'BRANCH')} |")
    out.append(f"| **всего** | **{cell(total, 'LINE')}** | **{cell(total, 'BRANCH')}** |")

    roots = source_roots(android)
    ui, rest, classes = {}, {}, []
    for package in root.findall("package"):
        pname = package.get("name")
        files = package.findall("sourcefile")
        for sf in files:
            add(ui if is_compose(roots, pname, sf.get("name")) else rest, counters(sf))
        for cls in package.findall("class"):
            cnt = counters(cls)
            if not files and cls.get("sourcefilename"):
                # no per-file counters in this report: sum the classes of each file instead
                add(ui if is_compose(roots, pname, cls.get("sourcefilename")) else rest, cnt)
            m, c = cnt.get("LINE", (0, 0))
            if m:
                classes.append((m, m + c, cls.get("name").replace("/", ".")))
    out += ["", "| Часть кода | Строки | Ветвления |", "|---|---|---|",
            f"| экраны Compose (файлы с `@Composable`) | {cell(ui, 'LINE')} | {cell(ui, 'BRANCH')} |",
            f"| всё остальное (логика, ViewModel, сервисы) | {cell(rest, 'LINE')} | {cell(rest, 'BRANCH')} |"]

    classes.sort(reverse=True)
    out += ["", "<details><summary>Больше всего непокрытых строк</summary>", "",
            "| Класс | Не покрыто строк | Всего |", "|---|---|---|"]
    out += [f"| `{name}` | {m} | {t} |" for m, t, name in classes[:25]]
    out += ["", "</details>"]
    print("\n".join(out))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ".")
