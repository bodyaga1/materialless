"""Deterministic art index from a verified GitHub release-history snapshot."""
from datetime import datetime, timezone
import json
from pathlib import Path

if __package__:
    from .seasonal_calendar import parse_published_at, resolve_theme
else:
    from seasonal_calendar import parse_published_at, resolve_theme

# Stable v1.9.4 is the explicit rotation anchor. The first eligible Stable
# published after it receives artwork index 0, regardless of its weekday.
ANCHOR_RELEASE_ID = 504401088
ANCHOR_PUBLISHED_AT = "2026-12-30T19:13:36Z"
ART_COUNT = 21
MAX_HISTORY_BYTES = 16 * 1024**2
HISTORY_FIELDS = {"id", "published_at", "draft", "prerelease"}


def _stable_history(releases: list) -> dict[int, datetime]:
    if type(releases) is not list:
        raise ValueError("Invalid release history snapshot.")
    seen: set[int] = set()
    stable: dict[int, datetime] = {}
    for record in releases:
        if type(record) is not dict or set(record) != HISTORY_FIELDS:
            raise ValueError("Invalid release history record.")
        identity = record["id"]
        if (type(identity) is not int or identity <= 0 or identity in seen
                or type(record["draft"]) is not bool or type(record["prerelease"]) is not bool):
            raise ValueError("Invalid or duplicated release identity.")
        seen.add(identity)
        value = record["published_at"]
        if value is None and record["draft"]:
            continue
        if type(value) is not str:
            raise ValueError("Missing publication timestamp in release history.")
        published_at = parse_published_at(value)
        if not record["draft"] and not record["prerelease"]:
            stable[identity] = published_at
    return stable


def rotation_index(releases: list, release_id: int, published_at: datetime) -> int:
    """Count eligible earlier Stable publications since the pinned anchor.

    The current release and anchor must both occur in the same complete
    history snapshot with their exact UTC timestamps. Only ordinary Stable
    publications consume positions; holidays, drafts and prereleases do not.
    Sort by publication instant then numeric release ID, not API/page order.
    """
    if type(release_id) is not int or release_id <= 0:
        raise ValueError("A pinned release identity is required for rotation.")
    if (not isinstance(published_at, datetime) or published_at.tzinfo is None
            or published_at.utcoffset() is None):
        raise ValueError("A verified publication timestamp is required for rotation.")
    current_time = published_at.astimezone(timezone.utc)
    stable = _stable_history(releases)
    anchor_time = parse_published_at(ANCHOR_PUBLISHED_AT)
    if stable.get(ANCHOR_RELEASE_ID) != anchor_time or stable.get(release_id) != current_time:
        raise ValueError("Release history does not contain the pinned anchor and current release.")
    anchor = anchor_time, ANCHOR_RELEASE_ID
    current = current_time, release_id
    if current <= anchor or resolve_theme("auto", now=current_time) != "standard":
        raise ValueError("Current release does not consume a weekly artwork position.")
    ordinal = sum(
        1 for identity, instant in stable.items()
        if anchor < (instant, identity) < current and resolve_theme("auto", now=instant) == "standard"
    )
    return ordinal % ART_COUNT


def _unique_object(pairs: list) -> dict:
    value = dict(pairs)
    if len(value) != len(pairs):
        raise ValueError("Duplicate JSON object key in release history.")
    return value


def read_rotation_index(path: Path | str, release_id: int, published_at: datetime) -> int:
    """Read bounded metadata only; no external API calls or credentials."""
    try:
        path = Path(path)
        if not path.is_file():
            raise ValueError("Expected a regular release history file.")
        with path.open("rb") as file:
            raw = file.read(MAX_HISTORY_BYTES + 1)
        if len(raw) > MAX_HISTORY_BYTES:
            raise ValueError("Release history snapshot is too large.")
        releases = json.loads(raw.decode("utf-8"), object_pairs_hook=_unique_object)
    except (OSError, UnicodeError, ValueError, TypeError):
        raise ValueError("Release history snapshot is unavailable or malformed.") from None
    return rotation_index(releases, release_id, published_at)
