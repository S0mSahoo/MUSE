#!/usr/bin/env python3
"""Reject common UTF-8 mojibake and unsafe invisible controls in tracked text files."""

from __future__ import annotations

import subprocess
import sys
import unicodedata
from pathlib import Path
import re

# Keep these signatures expressed as code points so this checker does not
# trigger its own scan.
SUSPICIOUS = (
    "\u00c3[\u0080-\u00ff]",       # UTF-8 bytes decoded as Latin-1
    "\u00c2[\u0080-\u00ff]",       # stray UTF-8 continuation prefix
    "\u00f0\u0178",                 # common UTF-8 emoji mojibake prefix
    "\u00e2\u20ac[\u0080-\u00bf]",  # punctuation decoded as Windows-1252
    "\u00ef\u00bf\u00bd",         # replacement character encoded as mojibake
    "\ufffd",                           # Unicode replacement character
)

SIGNATURE_RE = re.compile("|".join(SUSPICIOUS))
TEXT_SUFFIXES = {
    ".kt", ".kts", ".java", ".xml", ".json", ".json5", ".jsonl",
    ".properties", ".gradle", ".md", ".txt", ".yml", ".yaml", ".toml",
    ".html", ".css", ".js", ".mjs", ".cjs", ".ts", ".tsx", ".jsx",
    ".sh", ".bat", ".ps1", ".py", ".swift", ".strings", ".plist",
    ".conf", ".cfg", ".ini", ".sql", ".graphql", ".proto",
}
TEXT_NAMES = {".gitignore", ".gitattributes", ".editorconfig", "Dockerfile", "LICENSE"}

def tracked_files() -> list[Path]:
    result = subprocess.run(
        ["git", "ls-files", "-z"],
        check=True,
        stdout=subprocess.PIPE,
    )
    return [
        Path(name.decode("utf-8"))
        for name in result.stdout.split(b"\0")
        if name and (
            Path(name.decode("utf-8")).suffix.lower() in TEXT_SUFFIXES
            or Path(name.decode("utf-8")).name in TEXT_NAMES
        )
    ]

def main() -> int:
    failures: list[str] = []
    for path in tracked_files():
        try:
            content = path.read_text(encoding="utf-8")
        except UnicodeDecodeError as exc:
            failures.append(f"{path}: invalid UTF-8 ({exc})")
            continue
        for line_number, line in enumerate(content.splitlines(), 1):
            if SIGNATURE_RE.search(line):
                failures.append(f"{path}:{line_number}: suspicious mojibake/replacement character")
            for char in line:
                code = ord(char)
                # Flag invisible zero-width formatting and bidi overrides/isolates.
                if code in (0x200B, 0x200C, 0x200D, 0x2060, 0xFEFF) or 0x202A <= code <= 0x202E or 0x2066 <= code <= 0x2069:
                    failures.append(f"{path}:{line_number}: suspicious invisible/bidi control U+{code:04X}")
                    break
                if unicodedata.category(char) == "Cc" and char not in "\t\n\r":
                    failures.append(f"{path}:{line_number}: unexpected control character U+{code:04X}")
                    break

    if failures:
        print("\n".join(failures), file=sys.stderr)
        print(f"Encoding integrity check failed: {len(failures)} issue(s).", file=sys.stderr)
        return 1

    print("Encoding integrity check passed.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
