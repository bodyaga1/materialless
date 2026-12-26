"""Record verified release files and compare the complete GitHub draft asset set.

The API response is supplied on stdin as JSON pages collected by jq -s. No network
requests or remote mutations are made by this validator.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import sys


class AssetError(ValueError):
    pass


NOTES = {"revisions-en.md", "revisions-ru.md"}
APK_NAME = re.compile(r"materialless-v\d+\.\d+\.\d+(?:-beta\.\d+)?-[0-9a-f]{7}-\d+\.apk")
DIGEST = re.compile(r"sha256:[0-9a-f]{64}")
MANUAL = "Review the draft's Assets manually; remove stale or incomplete assets only after confirming them, then rerun the build."


def describe(path):
    if path.is_symlink() or not path.is_file():
        raise AssetError(f"Expected a regular release file: {path.name}")
    sha = hashlib.sha256()
    size = 0
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            sha.update(chunk)
            size += len(chunk)
    return {"size": size, "digest": "sha256:" + sha.hexdigest()}


def expected_assets(apk_dir, notes_dir, name, code):
    apk_name = f"materialless-v{name}-{code}.apk"
    if not APK_NAME.fullmatch(apk_name):
        raise AssetError("Invalid expected universal APK filename")
    apks = sorted(apk_dir.glob("materialless-*.apk"))
    notes = sorted(notes_dir.glob("revisions-*.md"))
    if [p.name for p in apks] != [apk_name] or {p.name for p in notes} != NOTES:
        raise AssetError("Expected exactly the verified universal APK and the English and Russian revision notes")
    files = apks + notes
    return {path.name: describe(path) for path in files}


def validate_manifest(expected):
    if not isinstance(expected, dict) or len(expected) != 3 or not NOTES.issubset(expected):
        raise AssetError("Invalid verified release asset manifest")
    apk, = set(expected) - NOTES
    if not APK_NAME.fullmatch(apk):
        raise AssetError("Invalid verified release APK name")
    for value in expected.values():
        if (not isinstance(value, dict) or set(value) != {"size", "digest"}
                or type(value["size"]) is not int or value["size"] < 0
                or not isinstance(value["digest"], str) or not DIGEST.fullmatch(value["digest"])):
            raise AssetError("Invalid verified release asset manifest entry")


def check_assets(expected, pages, allow_missing=False):
    """Return missing names only if every present remote asset exactly matches."""
    validate_manifest(expected)
    if not isinstance(pages, list) or not pages or any(not isinstance(page, list) for page in pages):
        raise AssetError("Invalid paginated GitHub asset response")
    seen = {}
    ids = set()
    for page in pages:
        for item in page:
            if not isinstance(item, dict) or type(item.get("id")) is not int or item["id"] <= 0 or type(item.get("name")) is not str:
                raise AssetError("Invalid GitHub asset record")
            name = item["name"]
            if name in seen or item["id"] in ids:
                raise AssetError(f"Duplicate or ambiguous remote asset: {name!r}. {MANUAL}")
            if name not in expected:
                raise AssetError(f"Unexpected remote asset: {name!r}. {MANUAL}")
            want = expected[name]
            if (item.get("state") != "uploaded" or type(item.get("size")) is not int
                    or item["size"] != want["size"] or item.get("digest") != want["digest"]):
                raise AssetError(f"Remote asset is incomplete or does not match the verified bytes: {name!r}. {MANUAL}")
            seen[name] = item["id"]
            ids.add(item["id"])
    missing = sorted(set(expected) - set(seen))
    if missing and not allow_missing:
        raise AssetError(f"Missing verified release assets: {', '.join(missing)}. {MANUAL}")
    return missing


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    for action in ("record", "local"):
        local = sub.add_parser(action)
        local.add_argument("--apk-dir", type=Path, required=True)
        local.add_argument("--notes-dir", type=Path, required=True)
        local.add_argument("--name", required=True)
        local.add_argument("--code", type=int, required=True)
        if action == "local":
            local.add_argument("--manifest", type=Path, required=True)
    check = sub.add_parser("check")
    check.add_argument("--manifest", type=Path, required=True)
    check.add_argument("--allow-missing", action="store_true")
    args = parser.parse_args()
    try:
        if args.action == "record":
            print(json.dumps(expected_assets(args.apk_dir, args.notes_dir, args.name, args.code), sort_keys=True))
        else:
            expected = json.loads(args.manifest.read_text(encoding="utf-8"))
            validate_manifest(expected)
            if args.action == "local":
                if expected != expected_assets(args.apk_dir, args.notes_dir, args.name, args.code):
                    raise AssetError("Release files changed after verification; rebuild before publication")
            else:
                for name in check_assets(expected, json.load(sys.stdin), args.allow_missing):
                    print(name)
    except (AssetError, OSError, ValueError) as error:
        raise SystemExit(f"Release asset verification failed: {error}") from error


if __name__ == "__main__":
    main()
