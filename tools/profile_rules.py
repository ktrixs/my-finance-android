#!/usr/bin/env python3
"""Turns recordings of what the app ran into its baseline profile (see "Baseline profile" in the README).

    python3 tools/profile_rules.py tour.txt [another.txt ...]

Android's dump lists every method that ran, tens of thousands of lines that change with every build. The profile
written here holds one rule for each class instead, along with everything nested in it, and a single one for all of
the app's own code.
"""
import re
import sys
from pathlib import Path

PROFILE = Path(__file__).resolve().parent.parent / "app/src/main/baselineProfiles/baseline-prof.txt"
OWN = "app/myfinance/"


def main(dumps):
    ran, loaded = set(), set()
    for dump in dumps:
        for line in Path(dump).read_text().splitlines():
            rule = re.match(r"^[HSP]*L([^;$]+)[^;]*;(->)?", line)  # "[L…" is an array: nothing to compile
            if rule and not rule[1].startswith(OWN):
                (ran if rule[2] else loaded).add(rule[1])
    loaded |= ran  # Android lists only some of the classes; one whose code ran was loaded for it.
    rules = [f"HSPL{OWN}**->**(**)**", f"L{OWN}**;"]
    rules += [f"HSPL{name}**->**(**)**" for name in sorted(ran)]
    rules += [f"L{name}**;" for name in sorted(loaded)]
    PROFILE.parent.mkdir(parents=True, exist_ok=True)
    PROFILE.write_text("\n".join(rules) + "\n")
    print(f"{len(rules)} rules")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
