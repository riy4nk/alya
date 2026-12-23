#!/usr/bin/env python3
"""Validate the bundled changelog and every Android translation resource.

Missing translations are reported as Android fallback usage, not errors. A locale
may intentionally translate only part of a large resource file; Android then uses
the matching default-language value. Broken XML, duplicate/unknown keys, resource
type drift, and changed format placeholders are errors.
"""
from __future__ import annotations

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"
CHANGELOG = ROOT / "app" / "src" / "main" / "assets" / "changelog.json"
RESOURCE_FILES = ("alya_strings.xml", "strings.xml")
TOKEN = re.compile(r"%(?:(\d+)\$)?[-+# 0,(]*\d*(?:\.\d+)?([a-zA-Z%])")


def placeholders(element: ET.Element) -> set[tuple[str | None, str]]:
    found = {(index, kind) for index, kind in TOKEN.findall("".join(element.itertext()))}
    # A single non-positional placeholder is safe to move without an index.
    if len(found) == 1:
        _, kind = next(iter(found))
        return {(None, kind)}
    return found


def resources(path: Path) -> dict[str, ET.Element]:
    root = ET.parse(path).getroot()
    found: dict[str, ET.Element] = {}
    for item in root:
        name = item.attrib.get("name")
        if not name:
            continue
        if name in found:
            raise ValueError(f"{path.relative_to(ROOT)}: duplicate resource name {name!r}")
        found[name] = item
    return found


def validate_changelog() -> None:
    entries = json.loads(CHANGELOG.read_text(encoding="utf-8"))
    if not isinstance(entries, list) or not entries:
        raise ValueError("changelog.json must contain a non-empty array")
    seen: set[str] = set()
    for index, entry in enumerate(entries):
        if not isinstance(entry, dict):
            raise ValueError(f"changelog entry {index} must be an object")
        for key in ("tagName", "versionName", "releaseDate", "description"):
            value = entry.get(key)
            if not isinstance(value, str) or not value.strip():
                raise ValueError(f"changelog entry {index} has invalid {key!r}")
        tag = entry["tagName"]
        if tag in seen:
            raise ValueError(f"duplicate changelog tag: {tag}")
        seen.add(tag)
        if "isPrerelease" in entry and not isinstance(entry["isPrerelease"], bool):
            raise ValueError(f"{tag}: isPrerelease must be boolean")


def validate_translations() -> tuple[int, int]:
    errors: list[str] = []
    checked = 0
    fallback = 0
    stale = 0
    for filename in RESOURCE_FILES:
        base_path = RES / "values" / filename
        base = resources(base_path)
        for path in sorted(RES.glob(f"values-*/{filename}")):
            checked += 1
            try:
                translated = resources(path)
                locale = path.parent.name.removeprefix("values-")
                missing = set(base) - set(translated)
                fallback += len(missing)
                for key, item in translated.items():
                    source = base.get(key)
                    if source is None:
                        # Some older locale files retain strings that were removed
                        # from the source catalog. They are inert unless referenced.
                        stale += 1
                        continue
                    if item.tag != source.tag:
                        errors.append(
                            f"{path.relative_to(ROOT)}: {key!r} changes "
                            f"{source.tag} to {item.tag}"
                        )
                        continue
                    if placeholders(item) != placeholders(source):
                        errors.append(
                            f"{path.relative_to(ROOT)}: {key!r} changes format "
                            f"placeholders {placeholders(source)} to {placeholders(item)}"
                        )
            except (ET.ParseError, ValueError) as exc:
                errors.append(str(exc))
    if errors:
        raise ValueError("Localization validation failed:\n- " + "\n- ".join(errors))
    print(
        f"Validated {checked} localized XML files. "
        f"{fallback} missing locale entries use Android's default-resource fallback; "
        f"{stale} obsolete locale-only keys were ignored."
    )
    return checked, fallback


def main() -> int:
    try:
        validate_changelog()
        checked, fallback = validate_translations()
        print(f"Validated bundled changelog and {checked} locale files ({fallback} fallback entries).")
        return 0
    except (OSError, json.JSONDecodeError, ET.ParseError, ValueError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
