#!/usr/bin/env python3
"""Reject common UTF-8 mojibake and unsafe invisible controls in tracked text files."""

from __future__ import annotations

import re
import subprocess
import sys
import unicodedata
from pathlib import Path

# Express signatures as code points so this checker does not trigger its own scan.
# The Windows-1252 range catches common smart-quote and punctuation corruption.
SUSPICIOUS = (
    "\u00c3[\u0080-\u00ff]",  # UTF-8 bytes decoded as Latin-1
    "\u00c2[\u0080-\u00ff]",  # stray UTF-8 continuation prefix
    "\u00f0\u0178",              # common UTF-8 emoji mojibake prefix
    "\u00e2\u20ac[\u0080-\u00bf\u0152\u0153\u2018-\u201e\u2020-\u2022\u2120-\u2122]",
    "\u00e2[\u0080-\u009f][\u0080-\u00bf]",  # UTF-8 punctuation decoded as Latin-1
    "\u00ef\u00bf\u00bd",    # replacement character encoded as mojibake
    "\u00c4[\u0080-\u00ff\u2018-\u201f]",  # common Vietnamese/Windows-1252 corruption (e.g. đ)
    "\u00e1[\u00ba\u00bb]",  # common mojibake prefixes in Vietnamese UTF-8 text
    "\u00c6[\u0080-\u00ff]",  # common Vietnamese ươ/ư corruption
    "\ufffd",                      # Unicode replacement character
)
SIGNATURE_RE = re.compile("|".join(SUSPICIOUS))

TEXT_SUFFIXES = {
    ".kt", ".kts", ".java", ".xml", ".json", ".json5", ".jsonl",
    ".properties", ".gradle", ".md", ".txt", ".yml", ".yaml", ".toml",
    ".html", ".css", ".js", ".mjs", ".cjs", ".ts", ".tsx", ".jsx",
    ".sh", ".bat", ".ps1", ".py", ".swift", ".strings", ".plist",
    ".conf", ".cfg", ".ini", ".sql", ".graphql", ".proto",
}
TEXT_NAMES = {
    ".gitignore", ".gitattributes", ".gitmodules", ".editorconfig",
    ".dockerignore", "Dockerfile", "LICENSE", "Makefile", "gradlew",
    "gradlew.bat",
}


def tracked_files() -> list[Path]:
    result = subprocess.run(
        ["git", "ls-files", "-z"],
        check=True,
        stdout=subprocess.PIPE,
    )
    return [Path(name.decode("utf-8")) for name in result.stdout.split(b"\0") if name]


def is_known_text(path: Path) -> bool:
    return path.suffix.lower() in TEXT_SUFFIXES or path.name in TEXT_NAMES


def main() -> int:
    failures: list[str] = []
    scanned = 0

    for path in tracked_files():
        try:
            raw = path.read_bytes()
        except OSError as exc:
            failures.append(f"{path}: could not read file ({exc})")
            continue

        # Binary assets are not text. For files without NUL bytes, attempt UTF-8
        # decoding so extensionless and uncommon text files are covered too.
        if b"\0" in raw:
            continue
        try:
            content = raw.decode("utf-8")
        except UnicodeDecodeError as exc:
            if is_known_text(path):
                failures.append(f"{path}: invalid UTF-8 ({exc})")
            continue

        scanned += 1
        for line_number, line in enumerate(content.splitlines(), 1):
            if SIGNATURE_RE.search(line):
                failures.append(
                    f"{path}:{line_number}: suspicious mojibake/replacement character"
                )
            for char in line:
                code = ord(char)
                # Flag invisible zero-width formatting and bidi overrides/isolates.
                if (
                    code in (0x200B, 0x200C, 0x200D, 0x2060, 0xFEFF)
                    or 0x202A <= code <= 0x202E
                    or 0x2066 <= code <= 0x2069
                ):
                    failures.append(
                        f"{path}:{line_number}: suspicious invisible/bidi control U+{code:04X}"
                    )
                    break
                if unicodedata.category(char) == "Cc" and char not in "\t\n\r":
                    failures.append(
                        f"{path}:{line_number}: unexpected control character U+{code:04X}"
                    )
                    break

    if failures:
        print("\n".join(failures), file=sys.stderr)
        print(
            f"Encoding integrity check failed: {len(failures)} issue(s) "
            f"across {scanned} UTF-8 text files.",
            file=sys.stderr,
        )
        return 1

    print(f"Encoding integrity check passed ({scanned} UTF-8 text files scanned).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
