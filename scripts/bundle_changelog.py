#!/usr/bin/env python3
"""Refresh the release notes the app carries (app/src/main/assets/changelog.json).

The Changelog page shows these at once and when there is no connection, so they must be
updated for every release, or the page opens on an old version. Takes the newest stable
GitHub releases, and optionally the notes of the release being made, which is not on
GitHub yet:

    scripts/bundle_changelog.py                     # newest 6 published releases
    scripts/bundle_changelog.py --next 0.19.1 notes.md
    scripts/bundle_changelog.py --next 0.19.1-beta notes.md --prerelease
"""
import json
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

REPO = "riy4nk/alya"
ASSET = Path(__file__).resolve().parent.parent / "app/src/main/assets/changelog.json"
KEEP = 6


def readable(body):
    """The notes without the download box at the top: inside the app there is nothing to download."""
    body = (body or "").strip()
    if body.startswith("<div") and "</div>" in body:
        body = body[body.index("</div>") + len("</div>"):].strip()
    # Feature-card pictures (<p align="center"><img …></p>) are for the release page; the app
    # cannot draw HTML, so it would show the tags as text.
    while body.startswith("<p") and "</p>" in body:
        body = body[body.index("</p>") + len("</p>"):].strip()
    while body.startswith("---"):
        body = body[3:].strip()
    # The checksum box is HTML too, and a checksum means nothing inside the app it describes.
    while "<details>" in body and "</details>" in body:
        a = body.index("<details>")
        body = (body[:a].rstrip() + "\n\n" + body[body.index("</details>", a) + len("</details>"):].lstrip()).strip()
    return body


def published():
    out = subprocess.run(
        ["gh", "api", f"repos/{REPO}/releases?per_page=30"], capture_output=True, text=True, check=True
    ).stdout
    entries = []
    for r in json.loads(out):
        if r.get("draft") or r.get("prerelease"):
            continue
        tag = r["tag_name"]
        entries.append(
            {
                "tagName": tag,
                "versionName": tag,
                "releaseDate": (r.get("published_at") or r.get("created_at"))[:10] + "T00:00:00Z",
                "description": readable(r.get("body")) or "Release notes are not available for this version.",
                "isPrerelease": False,
            }
        )
    return entries


def main():
    entries = published()
    if "--next" in sys.argv:
        i = sys.argv.index("--next")
        version, notes = sys.argv[i + 1], readable(Path(sys.argv[i + 2]).read_text())
        version = version.removeprefix("v").removeprefix("V")
        tag = f"v{version}"
        prerelease = "--prerelease" in sys.argv
        entries = [e for e in entries if e["tagName"] != tag]
        today = datetime.now(timezone.utc).strftime("%Y-%m-%dT00:00:00Z")
        entries.insert(0, {
            "tagName": tag,
            "versionName": tag,
            "releaseDate": today,
            "description": notes or "Release notes are not available for this version.",
            "isPrerelease": prerelease,
        })
    # Keep tags unique and validate the exact JSON that will be embedded in the APK.
    unique = []
    seen = set()
    for entry in entries:
        if entry["tagName"] not in seen:
            unique.append(entry)
            seen.add(entry["tagName"])
    entries = unique[:KEEP]
    required = ("tagName", "versionName", "releaseDate", "description")
    for entry in entries:
        if any(not isinstance(entry.get(key), str) or not entry[key].strip() for key in required):
            raise ValueError(f"Invalid release note entry: {entry!r}")
        if "isPrerelease" in entry and not isinstance(entry["isPrerelease"], bool):
            raise ValueError(f"Invalid prerelease flag for {entry['tagName']}")
    serialized = json.dumps(entries, ensure_ascii=False, indent=2) + "\n"
    json.loads(serialized)
    ASSET.write_text(serialized, encoding="utf-8")
    print("bundled:", ", ".join(e["tagName"] for e in entries))


if __name__ == "__main__":
    main()
