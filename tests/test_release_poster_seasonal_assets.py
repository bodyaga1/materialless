"""Contract checks for the optional seasonal artwork."""
import hashlib

import pytest
from PIL import Image, ImageChops

from Tools.release_poster.generate_banner import ASSET_DIR, generate_banner


@pytest.mark.parametrize("filename,sha256", [
    ("banner_base.png", "30a0956266d40ee34027374a688626076147f314d778948a4165bb0711bea061"),
    ("banner_new_year.png", "6befd136d5d078d8f8fdab41ce5ab3abea322a1323123c67250099cbf0fe4a73"),
])
def test_original_assets_are_unchanged(filename, sha256):
    assert hashlib.sha256((ASSET_DIR / filename).read_bytes()).hexdigest() == sha256


def _luminance(rgb):
    values = [value / 255 for value in rgb]
    linear = [
        value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4
        for value in values
    ]
    return sum(weight * value for weight, value in zip((0.2126, 0.7152, 0.0722), linear))


@pytest.mark.parametrize("season", [
    "base", "new_year", "valentine", "spring", "halloween", "christmas",
    "lunar_new_year", "easter", "april_fools",
])
def test_text_and_badge_contrast(season):
    with Image.open(ASSET_DIR / f"banner_{season}.png") as source:
        # Component-wise maxima give a conservative upper bound for the
        # brightest background pixel in the text region.
        max_rgb = tuple(high for _, high in source.convert("RGB").crop((0, 0, 660, 810)).getextrema())
    background = _luminance(max_rgb)
    for ink in [(252, 226, 186), (215, 182, 145)]:
        assert (_luminance(ink) + 0.05) / (background + 0.05) >= 7.0
    assert (_luminance((201, 138, 85)) + 0.05) / (_luminance((33, 21, 16)) + 0.05) >= 4.5


@pytest.mark.parametrize("season", ["valentine", "spring", "halloween", "christmas", "lunar_new_year", "easter", "april_fools"])
def test_seasonal_template_preserves_logo_and_typography(season, tmp_path):
    base = ASSET_DIR / f"banner_{season}.png"
    with Image.open(ASSET_DIR / "banner_base.png") as original, Image.open(base) as art:
        assert art.format == "PNG"
        assert art.size == original.size == (1440, 810)
        a = art.convert("RGB")
        b = original.convert("RGB")
        assert ImageChops.difference(a, b).getbbox()
        # All original warm logo surface pixels in the centerpiece are exact.
        for y in range(150, 665, 2):
            for x in range(792, 1360, 2):
                if b.getpixel((x, y))[0] >= 79:
                    assert a.getpixel((x, y)) == b.getpixel((x, y))
        # Keep the entire left typography area dark; contrast must survive.
        assert max(high for low, high in a.crop((0, 0, 660, 810)).getextrema()) < 70
    for i, (version, channel) in enumerate([
        ("1.9.4 v1", "stable"),
        ("1.12.10 v23", "stable"),
        ("v1.12.10-beta.23", "beta"),
    ]):
        output = tmp_path / f"{season}-{i}.png"
        generate_banner(version, channel, output, base_path=base)
        with Image.open(output) as rendered:
            assert rendered.format == "PNG"
            assert rendered.size == (1440, 810)
            actual = rendered.convert("RGB")
            assert ImageChops.difference(actual.crop((0,0,720,810)), a.crop((0,0,720,810))).getbbox()
            assert not ImageChops.difference(actual.crop((720,0,1440,810)), a.crop((720,0,1440,810))).getbbox()
        assert output.stat().st_size < 10 * 1024 * 1024
