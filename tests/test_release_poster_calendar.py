"""Automatic release dates, manual overrides and calendar boundaries (offline)."""
from datetime import datetime, timezone
from pathlib import Path
import hashlib

import pytest
from PIL import Image, ImageChops

from Tools.release_poster import publish_release as poster


UTC = timezone.utc
ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "Tools" / "release_poster"


@pytest.mark.parametrize("value,expected", [
    ("2027-12-23T23:59:59Z", "standard"),
    ("2027-12-24T00:00:00Z", "christmas"),
    ("2027-12-26T23:59:59Z", "christmas"),
    ("2027-12-27T00:00:00Z", "standard"),
    ("2027-12-28T23:59:59Z", "standard"),
    ("2027-12-29T00:00:00Z", "new-year"),
    ("2028-01-05T23:59:59Z", "new-year"),
    ("2028-01-06T00:00:00Z", "christmas"),
    ("2028-01-07T23:59:59Z", "christmas"),
    ("2028-01-08T00:00:00Z", "standard"),
    ("2027-02-12T23:59:59Z", "standard"),
    ("2027-02-13T00:00:00Z", "valentine"),
    ("2027-02-15T23:59:59Z", "valentine"),
    ("2027-02-16T00:00:00Z", "standard"),
    ("2027-03-06T23:59:59Z", "standard"),
    ("2027-03-07T00:00:00Z", "spring"),
    ("2027-03-09T23:59:59Z", "spring"),
    ("2027-03-10T00:00:00Z", "standard"),
    ("2026-03-31T23:59:59Z", "standard"),
    ("2026-04-01T00:00:00Z", "april-fools"),
    ("2026-04-01T23:59:59Z", "april-fools"),
    ("2026-04-02T00:00:00Z", "standard"),
    ("2027-10-29T23:59:59Z", "standard"),
    ("2027-10-30T00:00:00Z", "halloween"),
    ("2027-11-01T23:59:59Z", "halloween"),
    ("2027-11-02T00:00:00Z", "standard"),
    ("2027-02-04T23:59:59Z", "standard"),
    ("2027-02-05T00:00:00Z", "lunar-new-year"),
    ("2027-02-08T23:59:59Z", "lunar-new-year"),
    ("2027-02-09T00:00:00Z", "standard"),
    ("2028-01-25T00:00:00Z", "lunar-new-year"),
    ("2029-02-14T00:00:00Z", "lunar-new-year"),
    ("2029-02-16T00:00:00Z", "standard"),
    ("2100-02-09T00:00:00Z", "lunar-new-year"),
    ("2101-02-09T00:00:00Z", "standard"),
    ("2027-03-26T23:59:59Z", "standard"),
    ("2027-03-27T00:00:00Z", "easter"),
    ("2027-03-29T23:59:59Z", "easter"),
    ("2027-03-30T00:00:00Z", "standard"),
    ("2027-05-01T00:00:00Z", "easter"),
    ("2027-05-03T23:59:59Z", "easter"),
    ("2027-05-04T00:00:00Z", "standard"),
    ("2029-04-01T00:00:00Z", "easter"),
    ("2027-07-14T12:00:00Z", "standard"),
    ("2027-12-29T01:00:00+03:00", "standard"),
    ("2027-12-28T23:00:00-03:00", "new-year"),
])
def test_auto_calendar_windows(value, expected):
    date = datetime.fromisoformat(value)
    assert poster.resolve_theme("auto", now=date) == expected
    assert poster.resolve_theme("standard", now=date) == "standard"
    assert poster.resolve_theme("new-year", now=date) == "new-year"


@pytest.mark.parametrize("theme", [
    "standard", "new-year", "christmas", "valentine", "spring",
    "april-fools", "halloween", "lunar-new-year", "easter",
])
def test_manual_theme_always_wins(theme):
    assert poster.resolve_theme(theme, now=datetime(2027, 7, 14, tzinfo=UTC)) == theme


def test_strict_timestamp_normalization():
    from Tools.release_poster.seasonal_calendar import parse_published_at
    assert parse_published_at("2027-12-29T01:02:03.123456+03:00") == datetime(2027,12,28,22,2,3,123456,tzinfo=UTC)
    assert parse_published_at("2027-02-14T23:59:59-05:00") == datetime(2027,2,15,4,59,59,tzinfo=UTC)
    assert parse_published_at("2027-01-01T00:00:00Z").tzinfo == UTC
    for invalid in ("2027-01-01T00:00:00-00:00", "2027-01-01T00:00:00+24:00",
                    "0001-01-01T00:00:00+01:00", "2027-01-01T00:00:00.1234567Z"):
        with pytest.raises(ValueError):
            parse_published_at(invalid)


def test_bad_manual_theme_and_naive_time_rejected():
    with pytest.raises(ValueError):
        poster.resolve_theme("unknown", now=datetime(2027, 1, 1, tzinfo=UTC))
    with pytest.raises(ValueError):
        poster.resolve_theme("auto", now=datetime(2027, 1, 1))


@pytest.fixture
def prepared_args(tmp_path):
    apk = tmp_path / "test.apk"
    apk.write_bytes(b"offline seasonal fixture")
    notes = tmp_path / "revisions-ru.md"
    notes.write_text("## 2.15.101 v9\n- Проверка исходного текста.\n", encoding="utf-8")
    return [
        "--apk", str(apk), "--sha256", hashlib.sha256(apk.read_bytes()).hexdigest(),
        "--version", "2.15.101 v9", "--channel", "stable",
        "--release-url", "https://github.com/bodyaga1/materialless/releases/tag/v2.15.101",
        "--revisions", str(notes),
    ]


@pytest.mark.parametrize("value,theme,snowflake", [
    ("2027-12-25T11:00:00Z", "christmas", True),
    ("2027-02-06T11:00:00Z", "lunar-new-year", False),
    ("2027-02-14T11:00:00Z", "valentine", False),
    ("2027-03-08T11:00:00Z", "spring", False),
    ("2027-04-01T11:00:00Z", "april-fools", False),
    ("2027-05-02T11:00:00Z", "easter", False),
    ("2027-10-31T11:00:00Z", "halloween", False),
    ("2027-12-31T11:00:00Z", "new-year", True),
    ("2027-11-14T11:00:00Z", "standard", False),
])
def test_prepare_release_uses_pinned_artwork(prepared_args, tmp_path, value, theme, snowflake):
    from Tools.release_poster.premium_holiday import generate_premium_banner
    from Tools.release_poster.generate_banner import generate_banner
    args = poster.parser().parse_args(prepared_args + ["--published-at", value, "--dry-run"])
    result = poster.prepare_release(args, tmp_path / "preview.png")
    expected = tmp_path / "expected.png"
    if theme == "standard":
        # No verified history snapshot was passed; ordinary fallback must be exact.
        generate_banner(args.version, args.channel, expected, base_path=ASSETS / "banner_base.png")
    else:
        generate_premium_banner(args.version, args.channel, expected, theme)
    assert result.banner.read_bytes() == expected.read_bytes()
    with Image.open(result.banner) as rendered:
        assert rendered.format == "PNG"
        assert rendered.size == (1440,810)
        rendered.verify()
    assert ("❄️" in result.photo_caption) == snowflake
    assert "Проверка исходного текста." in result.photo_caption


def test_explicit_base_wins_over_auto_season_and_disables_snowflake(prepared_args, tmp_path):
    args = poster.parser().parse_args(prepared_args + [
        "--published-at", "2027-12-31T11:00:00Z", "--theme", "christmas",
        "--base", str(ASSETS / "banner_valentine.png"), "--dry-run",
    ])
    result = poster.prepare_release(args, tmp_path / "preview.png")
    assert "❄️" not in result.photo_caption
    with Image.open(result.banner) as rendered, Image.open(ASSETS / "banner_valentine.png") as base:
        right = (720,0,1440,810)
        assert not ImageChops.difference(rendered.convert("RGB").crop(right), base.convert("RGB").crop(right)).getbbox()


@pytest.mark.parametrize("value", [
    "", "2027-01-01", "2027-01-01T00:00:00", "2027-02-30T00:00:00Z",
    "2027-01-01 00:00:00Z", "2027-01-01T00:00:00+03:60", "2027-01-01T00:00:00+0300",
    "2027-01-01T00:00:00Z\n2027-01-01T03:00:00Z",
])
def test_cli_rejects_noncanonical_or_naive_published_date(prepared_args, value):
    with pytest.raises(SystemExit) as error:
        poster.parser().parse_args(prepared_args + ["--published-at", value])
    assert error.value.code == 2


def test_ci_live_requires_pinned_date_before_preparation(prepared_args, tmp_path, monkeypatch, capsys):
    def unexpected(*args, **kwargs):
        pytest.fail("A live CI release without published_at must not prepare or send")
    monkeypatch.setattr(poster, "prepare_release", unexpected)
    monkeypatch.setattr(poster, "_publish_live", unexpected)
    env = {"TG_BOT_TOKEN": "dummy", "TG_API_ID": "1", "TG_API_HASH": "dummy",
           "TG_CHAT_ID": "@PublicChannel", "GITHUB_ACTIONS": "true",
           "GITHUB_RUN_ID": "123", "GITHUB_RUN_ATTEMPT": "1"}
    assert poster.main(prepared_args + ["--release-id", "42", "--receipt", str(tmp_path / "receipt.json")], env=env) == 1
    assert "--published-at" in capsys.readouterr().err
    assert not (tmp_path / "receipt.json").exists()


def test_offline_lunar_table_year_range_and_easter_computus():
    from Tools.release_poster.seasonal_calendar import LUNAR_NEW_YEAR, western_easter, eastern_easter
    assert list(LUNAR_NEW_YEAR) == list(range(2026, 2101))
    assert LUNAR_NEW_YEAR[2029] == (2, 13)
    for year, (month, day) in LUNAR_NEW_YEAR.items():
        assert (month == 1 and 21 <= day <= 31) or (month == 2 and 1 <= day <= 20)
        assert western_easter(year).weekday() == eastern_easter(year).weekday() == 6
    from datetime import date
    assert western_easter(2026) == date(2026,4,5)
    assert eastern_easter(2026) == date(2026,4,12)
    assert western_easter(2027) == date(2027,3,28)
    assert eastern_easter(2027) == date(2027,5,2)
    assert western_easter(2029) == date(2029,4,1)
    assert eastern_easter(2100).year == 2100
