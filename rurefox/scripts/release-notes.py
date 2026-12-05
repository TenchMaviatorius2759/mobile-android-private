#!/usr/bin/env python3
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.

"""Список изменений для релиза из коммитов между прошлым релизом и текущим.

Читает со stdin ответ GitHub API compare (JSON) и печатает пункты списка.
Берётся заголовок коммита. Строка «Заметка: текст» в сообщении заменяет его,
«Заметка: -» убирает коммит из списка. Служебные коммиты (релизы, слияния,
сборка) пропускаются сами.
"""

import json
import re
import sys

SKIP_SUBJECT = re.compile(r"^(Релиз\b|Merge\b|Сборка:|Revert \"Релиз)")
NOTE = re.compile(r"^Заметка:\s*(.*)$", re.MULTILINE)


def main() -> int:
    try:
        commits = json.load(sys.stdin).get("commits", [])
    except (json.JSONDecodeError, AttributeError):
        commits = []

    lines: list[str] = []
    for commit in commits:
        message = commit.get("commit", {}).get("message", "")
        subject = message.splitlines()[0].strip() if message else ""
        note = NOTE.search(message)
        if note:
            text = note.group(1).strip()
            if text in ("", "-"):
                continue
        elif not subject or SKIP_SUBJECT.match(subject):
            continue
        else:
            text = subject
        if text not in lines:
            lines.append(text)

    if not lines:
        print("- мелкие исправления.")
    for text in lines:
        print(f"- {text}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
