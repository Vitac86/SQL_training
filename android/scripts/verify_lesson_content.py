#!/usr/bin/env python3
"""Check lesson depth, desktop-source fidelity and explicit SQL-dialect notes."""
from __future__ import annotations

import json
import re
from verify_mobile_course import PATH
from verify_practice import fixture
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "android" / "app" / "src" / "main" / "assets"


# These numbers appear in quiz explanations and chart annotations.
ANALYSIS_RESULTS = {
    40: [("A", 61, 5, 12.2), ("B", 52, 5, 10.4)],
    41: [("1. Журнал", 230, 230), ("2. Только ID", 8970, 230), ("3. ID и дата", 230, 230)],
    42: [("BUY", 158.92, 22.425), ("SELL", 215.24, 11.04)],
    43: [("A", 29, 47.54), ("B", 26, 50.0)],
    44: [(1, 12, 8, -4), (2, 13, 16, 3), (3, 7, 9, 2), (4, 13, 12, -1), (5, 16, 7, -9), (6, 0, 0, 0)],
    45: [("GAZP", 4, 2, 50.0), ("LKOH", 5, 3, 60.0), ("SBER", 4, 3, 75.0)],
}


def check_chart(guide, columns, rows):
    metrics = guide["metrics"]
    assert len(metrics) >= 2 and len({m["label"] for m in metrics}) == len(metrics)
    assert [m["column"] for m in metrics] == columns[1:]
    assert len({row[0] for row in rows}) == len(rows) and all(row[0] is not None for row in rows)
    for index, metric in enumerate(metrics, 1):
        assert metric["note"].strip() and metric["label"].strip()
        assert all(isinstance(row[index], (float, int)) for row in rows)
        if metric["percent"]:
            assert all(0 <= row[index] <= 100 for row in rows)


def main() -> None:
    content = json.loads((ASSETS / "lesson_readings.json").read_text(encoding="utf-8"))
    dialects = json.loads((ASSETS / "lesson_dialects.json").read_text(encoding="utf-8"))
    assert content["version"] == dialects["version"] == 1
    chapters = content["lessons"]
    differences = dialects["lessons"]
    assert len(chapters) == len(differences) == 46, "Every course lesson requires both resources"
    assert [row["id"] for row in chapters] == list(range(46))
    assert [row["id"] for row in differences] == list(range(46))
    assert "SQLite" in dialects["globalNotice"] and "SQL Server" in dialects["globalNotice"]
    origin_cache: dict[str, str] = {}
    total_sections = source_sections = total_code = 0
    guides = json.loads((ASSETS / "lesson_guides.json").read_text(encoding="utf-8"))["guides"]
    conn = fixture()
    for chapter, dialect in zip(chapters, differences):
        id_ = chapter["id"]
        if id_ in PATH:
            guide = guides[id_]
            assert guide["id"] == id_
            assert all(guide[k].strip() for k in ("what", "why", "pitfall", "question", "answer"))
            assert len(guide["choices"]) == len(set(guide["choices"])) == 3 and all(guide["choices"])
            assert dialect["serverSql"].strip()
            cursor = conn.execute(dialect["androidSql"])
            result = cursor.fetchmany(501)
            if id_ in ANALYSIS_RESULTS:
                assert result == ANALYSIS_RESULTS[id_], (id_, result)
                check_chart(guide, [c[0] for c in cursor.description], result)
            assert 0 < len(result) <= 500, (id_, len(result))
        parts = chapter["sections"]
        assert len(parts) >= 2, f"Lesson {id_} lacks detailed sections"
        characters = sum(len(p["markdown"]) for p in parts)
        assert characters >= 1200, f"Lesson {id_} too shallow: {characters}"
        assert len(chapter["origin"]) >= 1
        assert dialect["kind"] in ("same", "adapter", "different", "sqlite")
        assert len(dialect["summary"]) >= 70 and len(dialect["warning"]) >= 50
        if dialect["serverSql"]:
            assert dialect["androidSql"], f"Lesson {id_}: a T-SQL example needs an Android equivalent"
        for part in parts:
            assert part["title"].strip() and len(part["markdown"]) >= 60, f"Empty section in {id_}"
            total_sections += 1
            total_code += part["markdown"].count("```") // 2
            if part["source"].startswith("Урок "):
                filename = part["source"].split(" · ", 1)[-1]
                relative = "lessons/" + filename
                assert relative in chapter["origin"], (id_, relative)
                if relative not in origin_cache:
                    origin_cache[relative] = (ROOT / relative).read_text(encoding="utf-8")
                assert part["markdown"] in origin_cache[relative], (
                    f"Lesson {id_}: excerpt differs from exact desktop source {relative}"
                )
                source_sections += 1
            else:
                assert part["source"] == "Дополнение мобильного курса"
                if id_ in PATH:
                    for sql in re.findall(r"```sql\n(.*?)```", part["markdown"], flags=re.S):
                        conn.executescript(sql)
    assert total_sections >= 150 and source_sections >= 100
    print(
        f"PASS: {len(chapters)} detailed lessons, {total_sections} sections, "
        f"{source_sections} verbatim desktop excerpts and {total_code} code examples."
    )
    print(f"PASS: {len(PATH)} quizzes and runnable SQLite examples, all desktop sources checked")


if __name__ == "__main__":
    main()
