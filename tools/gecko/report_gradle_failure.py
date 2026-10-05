#!/usr/bin/env python3
"""Expose the useful part of a CI step log in GitHub check annotations."""

from __future__ import annotations

import os
import re
import sys
from pathlib import Path


def main() -> int:
    if len(sys.argv) not in (2, 3):
        print("usage: report_gradle_failure.py <log> [title]", file=sys.stderr)
        return 2

    title = sys.argv[2] if len(sys.argv) == 3 else "Gradle build failure details"
    log_path = Path(sys.argv[1])
    if not log_path.is_file():
        excerpt = f"The step failed, but its log was not found at {log_path}."
    else:
        lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()
        marker = re.compile(
            r"(?i)(FAILURE: Build failed|What went wrong:|Execution failed for task|"
            r"Could not (?:resolve|find|download|determine)|No matching variant|"
            r"Unresolved reference|cannot find symbol|Compilation error|"
            r"^\s*e: |\berror:|Caused by:|Required by:|BUILD FAILED)"
        )
        hits = [index for index, line in enumerate(lines) if marker.search(line)]
        selected: set[int] = set()
        for index in hits:
            selected.update(range(max(0, index - 2), min(len(lines), index + 4)))
        indexes = sorted(selected) if selected else list(range(max(0, len(lines) - 80), len(lines)))
        if len(indexes) > 80:
            indexes = indexes[-80:]
        excerpt = "\n".join(f"{index + 1}: {lines[index]}" for index in indexes)
        if len(excerpt) > 12000:
            excerpt = excerpt[-12000:]
        if not excerpt:
            excerpt = "The step exited unsuccessfully without writing diagnostic output."

    summary = f"## {title}\n\n```text\n{excerpt}\n```\n"
    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with Path(summary_path).open("a", encoding="utf-8") as output:
            output.write(summary)

    annotation = excerpt[:12000]
    annotation = annotation.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    print(f"::error title={title}::{annotation}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
