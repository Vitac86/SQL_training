#!/usr/bin/env python3
"""Guard content IDs, path order, core/extras and the launcher icon."""
import json
import re
from pathlib import Path
from collections import Counter

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main"
ASSETS = MAIN / "assets"
CODE = MAIN / "java/ru/sqltraining/app"
RES = MAIN / "res"
COURSE = (CODE / "Course.kt").read_text(encoding="utf-8")
PATH = [int(n) for n in re.findall(r'Lesson\((\d+),', COURSE)]


def main():
    tasks = json.loads((ASSETS / "practice_tasks.json").read_text(encoding="utf-8"))["tasks"]
    assert len(PATH) == 43 and set(PATH) == set(range(46)) - {21, 22, 23}
    assert PATH[:4] == [0, 1, 32, 2] and PATH[-4:] == [36, 37, 38, 39]
    assert PATH[26:32] == list(range(40, 46)), "Analysis follows window functions"
    for lesson in PATH[26:32]:
        section = [t for t in tasks if t["lessonId"] == lesson]
        assert len(section) == 4 and sum("core" in t for t in section) == 3, lesson
    assert [t["id"] for t in tasks] == list(range(1, len(tasks) + 1))
    assert len(tasks) >= 267 and set(t["lessonId"] for t in tasks) == set(PATH)
    counts = Counter()
    for lesson in PATH:
        core = [t for t in tasks if t["lessonId"] == lesson and "core" in t]
        assert 3 <= len(core) <= 5, f"Unbalanced core in lesson {lesson}"
        assert sorted(t["core"] for t in core) == list(range(1, len(core) + 1)), lesson
        counts[lesson] = len(core)
    first = sorted([t for t in tasks if t["lessonId"] == 0 and "core" in t], key=lambda t: t["core"])
    assert [t["id"] for t in first] == [199, 200, 10, 201]
    icon = (RES / "drawable-nodpi/sql_slime.webp").read_bytes()
    assert len(icon) > 1000 and icon[:4] == b"RIFF" and icon[8:12] == b"WEBP"
    assert (RES / "mipmap-anydpi-v26/ic_launcher.xml").exists()
    assert 'android:icon="@mipmap/ic_launcher"' in (MAIN / "AndroidManifest.xml").read_text()
    print(f"PASS: {len(PATH)} lessons, {sum(counts.values())} core + {len(tasks)-sum(counts.values())} optional tasks")


if __name__ == "__main__":
    main()
