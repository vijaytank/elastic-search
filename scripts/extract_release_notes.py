#!/usr/bin/env python3
"""Extract the release notes for one version from CHANGELOG.md.

Usage: extract_release_notes.py <version>
Prints the body of the `## [<version>]` section, or a fallback line if absent.
Used by the release workflow to generate GitHub release notes.
"""

import re
import sys


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: extract_release_notes.py <version>", file=sys.stderr)
        return 2
    version = sys.argv[1]
    with open("CHANGELOG.md", encoding="utf-8") as f:
        text = f.read()
    pattern = rf"^## \[{re.escape(version)}\][^\n]*\n(.*?)(?=^## \[|\Z)"
    match = re.search(pattern, text, re.S | re.M)
    if match:
        print(match.group(1).strip())
    else:
        print(f"Release {version}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
