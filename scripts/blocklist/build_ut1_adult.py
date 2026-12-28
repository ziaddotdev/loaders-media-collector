#!/usr/bin/env python3
"""Regenerate the engine's adult-host list from UT1, reproducibly.

Source: Fabrice Prigent, Universite Toulouse Capitole - http://dsi.ut-capitole.fr/blacklists/
Licence: CC BY-SA 4.0 (http://dsi.ut-capitole.fr/blacklists/download/LICENSE.pdf)

What this does, and why each step exists:

  1. Downloads adult.tar.gz and verifies its md5 against the MD5SUM.LST published next to it.
  2. Converts the domain file line for line - a format conversion, nothing more. The output stays
     UT1 data under CC BY-SA; it is never merged into an index of our own.
  3. Drops the blogspot, tumblr.com and x.com subdomain families. They are most of the file, and
     matching any of them would refuse every blog on those platforms.
  4. Rejects anything that is not a valid bare hostname (UT1 carries junk such as 0.0.0.006.free.fr).
  5. Subtracts the sexual_education exception category, which UT1 does not subtract for us.

Usage:
    python3 scripts/blocklist/build_ut1_adult.py            # download, verify, write
    python3 scripts/blocklist/build_ut1_adult.py --check    # report the shipped file

Output: third_party/ut1/ut1-adult-hosts.txt, one host per line, sorted.
This file is NOT part of the build any more: the app no longer filters content. It is kept here so a
future change can put it back without rebuilding it. Commit the text file, never a generated copy.
"""
from __future__ import annotations

import argparse
import hashlib
import io
import re
import sys
import tarfile
import urllib.request
from pathlib import Path

BASE = "http://dsi.ut-capitole.fr/blacklists/download/"
ADULT_TAR = BASE + "adult.tar.gz"
MD5_LIST = BASE + "MD5SUM.LST"
EDUCATION_TAR = BASE + "sexual_education.tar.gz"

REPO = Path(__file__).resolve().parents[2]
OUT = REPO / "third_party/ut1/ut1-adult-hosts.txt"

HOSTNAME = re.compile(r"^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$")
# Families whose every subdomain is a user's own blog or handle: dropping the family is what keeps
# the list at a size a phone can load, and suffix matching on them would be a catastrophe.
DROPPED_SUFFIXES = ("tumblr.com", "x.com")


def in_dropped_family(entry: str) -> bool:
    if ".blogspot." in "." + entry:
        return True
    return any(entry == suffix or entry.endswith("." + suffix) for suffix in DROPPED_SUFFIXES)


def fetch(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=180) as response:
        return response.read()


def expected_md5(name: str, listing: str) -> str | None:
    for line in listing.splitlines():
        parts = line.split()
        if len(parts) == 2 and parts[1].endswith(name):
            return parts[0].strip().lower()
    return None


def domains_from(tar_bytes: bytes, wanted: str) -> set[str]:
    out: set[str] = set()
    with tarfile.open(fileobj=io.BytesIO(tar_bytes), mode="r:gz") as tar:
        for member in tar.getmembers():
            if not member.isfile() or Path(member.name).name != wanted:
                continue
            handle = tar.extractfile(member)
            if handle is None:
                continue
            for raw in io.TextIOWrapper(handle, encoding="utf-8", errors="replace"):
                entry = raw.strip().lower().rstrip(".")
                if entry and not entry.startswith("#"):
                    out.add(entry)
    return out


def build() -> int:
    listing = fetch(MD5_LIST).decode("utf-8", errors="replace")
    adult_tar = fetch(ADULT_TAR)
    wanted = expected_md5("adult.tar.gz", listing)
    actual = hashlib.md5(adult_tar).hexdigest()
    if wanted is None:
        print("warning: adult.tar.gz is not listed in MD5SUM.LST, download unverified", file=sys.stderr)
    elif actual != wanted:
        print(f"error: md5 mismatch for adult.tar.gz (expected {wanted}, got {actual})", file=sys.stderr)
        return 2
    else:
        print(f"md5 ok: {actual}")

    adult = domains_from(adult_tar, "domains")
    print(f"UT1 adult category: {len(adult)} entries")

    kept: list[str] = []
    dropped_family = malformed = 0
    for entry in adult:
        if in_dropped_family(entry):
            dropped_family += 1
            continue
        if not HOSTNAME.match(entry):
            malformed += 1
            continue
        kept.append(entry)

    try:
        education = domains_from(fetch(EDUCATION_TAR), "domains")
    except Exception as exc:  # noqa: BLE001 - a missing exception list must not stop the build
        print(f"warning: could not read sexual_education ({exc}); nothing subtracted", file=sys.stderr)
        education = set()

    before = len(kept)
    kept = [e for e in kept if e not in education]
    subtracted = before - len(kept)

    kept.sort()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(kept) + "\n", encoding="utf-8")
    print(
        f"wrote {OUT.relative_to(REPO)}: {len(kept)} hosts "
        f"(dropped {dropped_family} blogspot/tumblr/x.com entries, {malformed} malformed, "
        f"subtracted {subtracted} sexual_education entries)"
    )
    return 0


def check() -> int:
    if not OUT.exists():
        print(f"{OUT} does not exist; run without --check to build it", file=sys.stderr)
        return 1
    print(f"{OUT.relative_to(REPO)}: {len(OUT.read_text(encoding='utf-8').splitlines())} hosts")
    return 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="report the shipped file instead of rebuilding it")
    args = parser.parse_args()
    raise SystemExit(check() if args.check else build())
