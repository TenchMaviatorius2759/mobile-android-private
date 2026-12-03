#!/usr/bin/env python3
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
"""
Что нового Mozilla добавила между двумя снимками Firefox, с точки зрения слежки.

Использование: rurefox/scripts/scan-upstream.py СТАРЫЙ_СНИМОК НОВЫЙ_СНИМОК [--report файл.md]

Смотрит только добавленные строки в коде Android (mobile/android) и в настройках
движка и ищет:
  - новые библиотеки и библиотеки сбора данных (Firebase, Play Services, Sentry...);
  - новые метрики и пинги Glean (metrics.yaml, pings.yaml);
  - адреса серверов телеметрии, рекламы и аналитики;
  - новые разрешения в AndroidManifest.xml;
  - новые настройки движка про телеметрию, отчёты и эксперименты;
  - новые фичи Nimbus (удалённые эксперименты).

Тревога (код выхода 2) — только библиотеки сбора данных и новые разрешения:
их нужно разобрать руками до релиза. Остальное — справка для просмотра.
"""

import argparse
import re
import subprocess
import sys
from collections import defaultdict

ANDROID = "mobile/android"
PREF_FILES = (
    "mobile/android/app/geckoview-prefs.js",
    "modules/libpref/init/all.js",
    "modules/libpref/init/StaticPrefList.yaml",
)

TRACKING_LIBRARIES = re.compile(
    r"firebase|play-services|com\.google\.android\.gms|installreferrer|com\.android\.installreferrer|"
    r"crashlytics|io\.sentry|sentry-android|com\.adjust|adjust-android|leanplum|appsflyer|io\.branch|"
    r"amplitude|mixpanel|segment\.analytics|datadog|bugsnag|newrelic|play-review|play\.integrity|"
    r"com\.google\.android\.play",
    re.IGNORECASE,
)
LIBRARY_LINE = re.compile(r"""(?:module\s*=\s*"|implementation\s*\(?\s*["']|api\s*\(?\s*["'])([\w.\-]+:[\w.\-]+)""")
TRACKING_HOSTS = re.compile(
    r"https?://[^\s\"'<>]*(?:telemetry|incoming\.|sentry\.io|crash-reports|crash-stats|firebase|"
    r"app-measurement|google-analytics|googletagmanager|doubleclick|adjust\.com|adjust\.io|"
    r"appsflyer|branch\.io|amplitude|mixpanel|contile|spocs|merino|ads\.mozilla|mozilla\.ads|"
    r"normandy|experimenter|classify-client)[^\s\"'<>]*",
    re.IGNORECASE,
)
TRACKING_PREFS = re.compile(
    r"""(?:pref\(|^-?\s*name:\s*)["']?([\w.\-]*(?:telemetry|datareporting|crashreporter|crash_reports|"""
    r"""ping|normandy|shield|experiments|nimbus|activity-stream|newtabpage|discoverystream|"""
    r"""topsites\.contile|sponsored|ads)[\w.\-]*)""",
    re.IGNORECASE,
)
PERMISSION = re.compile(r"""<uses-permission[^>]*android:name="([^"]+)\"""")
YAML_TOP_KEY = re.compile(r"^([a-z0-9_]+):\s*$")
YAML_SECOND_KEY = re.compile(r"^  ([a-z0-9_\-]+):\s*$")


def git(*args: str) -> str:
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def added_lines(old: str, new: str, *paths: str):
    """Yield (path, line number in the new tree, text) for every added line."""
    diff = git("diff", "--unified=0", "--no-color", "--no-renames", old, new, "--", *paths)
    path = None
    line_no = 0
    for raw in diff.splitlines():
        if raw.startswith("+++ "):
            path = raw[6:] if raw.startswith("+++ b/") else None
        elif raw.startswith("@@"):
            match = re.search(r"\+(\d+)", raw)
            line_no = int(match.group(1)) if match else 0
        elif raw.startswith("+") and path:
            yield path, line_no, raw[1:]
            line_no += 1


def new_files(old: str, new: str, *paths: str):
    out = git("diff", "--name-status", "--no-renames", old, new, "--", *paths)
    for line in out.splitlines():
        status, _, name = line.partition("\t")
        if status == "A":
            yield name


def scan(old: str, new: str):
    findings = defaultdict(list)

    for path, line, text in added_lines(old, new, ANDROID, "gradle/libs.versions.toml", "build.gradle", "settings.gradle"):
        name = path.rsplit("/", 1)[-1]
        if name.endswith((".gradle", ".gradle.kts", ".toml")):
            for coordinate in LIBRARY_LINE.findall(text):
                bucket = "tracking_libraries" if TRACKING_LIBRARIES.search(coordinate) else "libraries"
                findings[bucket].append(f"`{coordinate}` — {path}:{line}")
            if TRACKING_LIBRARIES.search(text) and not LIBRARY_LINE.search(text):
                findings["tracking_libraries"].append(f"`{text.strip()[:120]}` — {path}:{line}")
        if name in ("metrics.yaml", "pings.yaml"):
            key = YAML_SECOND_KEY.match(text) if name == "metrics.yaml" else YAML_TOP_KEY.match(text)
            if key and not key.group(1).startswith("$"):
                findings["glean"].append(f"`{key.group(1)}` — {path}:{line}")
        if name == "AndroidManifest.xml":
            for permission in PERMISSION.findall(text):
                findings["permissions"].append(f"`{permission}` — {path}:{line}")
        if name.endswith("nimbus.fml.yaml"):
            key = YAML_SECOND_KEY.match(text)
            if key:
                findings["nimbus"].append(f"`{key.group(1)}` — {path}:{line}")
        if not name.endswith((".md", ".txt", ".ftl")) and "/test/" not in path and "/androidTest/" not in path:
            for url in TRACKING_HOSTS.findall(text):
                findings["hosts"].append(f"`{url[:120]}` — {path}:{line}")

    for path, line, text in added_lines(old, new, *PREF_FILES):
        for pref in TRACKING_PREFS.findall(text):
            findings["prefs"].append(f"`{pref}` — {path}:{line}")

    for path in new_files(old, new, ANDROID):
        if path.endswith(("metrics.yaml", "pings.yaml")):
            findings["glean"].append(f"новый файл {path}")

    return findings


SECTIONS = (
    ("tracking_libraries", "Библиотеки сбора данных (тревога)"),
    ("permissions", "Новые разрешения Android (тревога)"),
    ("hosts", "Адреса телеметрии, рекламы и аналитики"),
    ("prefs", "Настройки движка про телеметрию и эксперименты"),
    ("glean", "Новые метрики и пинги Glean"),
    ("nimbus", "Новые фичи Nimbus"),
    ("libraries", "Другие новые библиотеки"),
)
ALARMS = ("tracking_libraries", "permissions")
LIMIT = 60


def report(findings, old: str, new: str) -> str:
    lines = [f"## Что Mozilla добавила: {old[:12]} → {new[:12]}", ""]
    if not any(findings.values()):
        lines.append("Ничего похожего на слежку в добавленных строках нет.")
        return "\n".join(lines) + "\n"
    for key, title in SECTIONS:
        items = sorted(set(findings.get(key, [])))
        if not items:
            continue
        lines.append(f"### {title}: {len(items)}")
        lines.extend(f"- {item}" for item in items[:LIMIT])
        if len(items) > LIMIT:
            lines.append(f"- …и ещё {len(items) - LIMIT}")
        lines.append("")
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("old")
    parser.add_argument("new")
    parser.add_argument("--report", help="записать отчёт в этот файл")
    args = parser.parse_args()

    findings = scan(args.old, args.new)
    text = report(findings, args.old, args.new)
    print(text)
    if args.report:
        with open(args.report, "w", encoding="utf-8") as out:
            out.write(text)
    return 2 if any(findings.get(key) for key in ALARMS) else 0


if __name__ == "__main__":
    sys.exit(main())
