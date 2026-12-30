"""Deterministic, offline seasonal release artwork in UTC."""
from datetime import date, datetime, timedelta, timezone
import re


THEME_TEMPLATES = {
    "standard": "banner_base.png",
    "new-year": "banner_new_year.png",
    "christmas": "banner_christmas.png",
    "lunar-new-year": "banner_lunar_new_year.png",
    "valentine": "banner_valentine.png",
    "spring": "banner_spring.png",
    "april-fools": "banner_april_fools.png",
    "easter": "banner_easter.png",
    "halloween": "banner_halloween.png",
}

# Hong Kong Observatory, Gregorian-Lunar Calendar Conversion Table:
# https://www.hko.gov.hk/en/gts/time/conversion1_text.htm
# First day of the 1st lunar month, extracted from the official TYYYYe.txt
# files. No calendar lookup, network dependency or guessed date at runtime.
LUNAR_NEW_YEAR = {
    2026: (2, 17), 2027: (2, 6), 2028: (1, 26), 2029: (2, 13), 2030: (2, 3),
    2031: (1, 23), 2032: (2, 11), 2033: (1, 31), 2034: (2, 19), 2035: (2, 8),
    2036: (1, 28), 2037: (2, 15), 2038: (2, 4), 2039: (1, 24), 2040: (2, 12),
    2041: (2, 1), 2042: (1, 22), 2043: (2, 10), 2044: (1, 30), 2045: (2, 17),
    2046: (2, 6), 2047: (1, 26), 2048: (2, 14), 2049: (2, 2), 2050: (1, 23),
    2051: (2, 11), 2052: (2, 1), 2053: (2, 19), 2054: (2, 8), 2055: (1, 28),
    2056: (2, 15), 2057: (2, 4), 2058: (1, 24), 2059: (2, 12), 2060: (2, 2),
    2061: (1, 21), 2062: (2, 9), 2063: (1, 29), 2064: (2, 17), 2065: (2, 5),
    2066: (1, 26), 2067: (2, 14), 2068: (2, 3), 2069: (1, 23), 2070: (2, 11),
    2071: (1, 31), 2072: (2, 19), 2073: (2, 7), 2074: (1, 27), 2075: (2, 15),
    2076: (2, 5), 2077: (1, 24), 2078: (2, 12), 2079: (2, 2), 2080: (1, 22),
    2081: (2, 9), 2082: (1, 29), 2083: (2, 17), 2084: (2, 6), 2085: (1, 26),
    2086: (2, 14), 2087: (2, 3), 2088: (1, 24), 2089: (2, 10), 2090: (1, 30),
    2091: (2, 18), 2092: (2, 7), 2093: (1, 27), 2094: (2, 15), 2095: (2, 5),
    2096: (1, 25), 2097: (2, 12), 2098: (2, 1), 2099: (1, 21), 2100: (2, 9),
}

PUBLISHED_AT = re.compile(
    r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}"
    r"(?:\.[0-9]{1,6})?(?:Z|[+-](?:[01][0-9]|2[0-3]):[0-5][0-9])"
)


def parse_published_at(value: str) -> datetime:
    """Parse an explicit timezone-aware ISO timestamp and normalize it to UTC."""
    if not PUBLISHED_AT.fullmatch(value) or value.endswith("-00:00"):
        raise ValueError("Expected an ISO timestamp with an explicit timezone.")
    try:
        return datetime.fromisoformat(value).astimezone(timezone.utc)
    except (ValueError, OverflowError):
        raise ValueError("Invalid publication timestamp.") from None


def western_easter(year: int) -> date:
    """Gregorian ecclesiastical computus (US Naval Observatory, algorithm 10)."""
    a = year // 100
    b = a - a // 4
    c = year % 19
    e = (15 + 19 * c + b - (a - (a - 17) // 25) // 3) % 30
    f = e - (c + 11 * e) // 319
    g = 22 + f + (140004 - year - year // 4 + b - f) % 7
    return date(year, 3 + g // 32, 1 + (g - 1) % 31)


def eastern_easter(year: int) -> date:
    """Julian computus (US Naval Observatory, algorithm 9), converted to civil Gregorian."""
    a = 22 + (225 - 11 * (year % 19)) % 30
    g = a + (56 + 6 * year - year // 4 - a) % 7
    julian = date(year, 3 + g // 32, 1 + (g - 1) % 31)
    return julian + timedelta(days=year // 100 - year // 400 - 2)


def resolve_theme(theme: str, *, now: datetime | None = None) -> str:
    """Choose one template by the UTC publication day, with explicit overrides."""
    if theme in THEME_TEMPLATES:
        return theme
    if theme != "auto":
        raise ValueError("Unknown banner theme")
    now = datetime.now(timezone.utc) if now is None else now
    if now.tzinfo is None or now.utcoffset() is None:
        raise ValueError("The season comparison requires a timezone")
    day = now.astimezone(timezone.utc).date()
    month_day = (day.month, day.day)

    # Narrow seasonal windows; Christmas takes precedence over New Year.
    if (12, 24) <= month_day < (12, 27) or (1, 6) <= month_day < (1, 8):
        return "christmas"
    if month_day >= (12, 29) or month_day < (1, 8):
        return "new-year"
    lunar = LUNAR_NEW_YEAR.get(day.year)
    if lunar is not None:
        first_day = date(day.year, *lunar)
        if first_day - timedelta(days=1) <= day < first_day + timedelta(days=3):
            return "lunar-new-year"
    # Easter dates use traditional Gregorian and Julian methods, not a local
    # approximation. Restrict movable calendar computation to the documented era.
    if 1900 <= day.year <= 2199:
        for sunday in (western_easter(day.year), eastern_easter(day.year)):
            if sunday - timedelta(days=1) <= day < sunday + timedelta(days=2):
                return "easter"
    if (2, 13) <= month_day < (2, 16):
        return "valentine"
    if (3, 7) <= month_day < (3, 10):
        return "spring"
    if month_day == (4, 1):
        return "april-fools"
    if (10, 30) <= month_day < (11, 2):
        return "halloween"
    return "standard"
