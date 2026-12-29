"""Offline behavior checks for the release banner renderer."""
from pathlib import Path

import pytest
from PIL import Image, ImageChops, ImageDraw, ImageFont

from Tools.release_poster.generate_banner import generate_banner, split_version


ROOT = Path(__file__).resolve().parents[1]


@pytest.mark.parametrize(
    "version,channel,expected",
    [
        ("1.9.3", None, ("1.9.3", "STABLE")),
        ("v1.10.0-beta.2", None, ("1.10.0", "BETA 2")),
        ("1.12.10", None, ("1.12.10", "STABLE")),
        ("1.9.4 v2", "stable", ("1.9.4", "STABLE")),
        ("1.9.4-v2", "stable", ("1.9.4", "STABLE")),
        ("1.9.4-beta", None, ("1.9.4", "BETA")),
        ("1.9.4", "beta", ("1.9.4", "BETA")),
    ],
)
def test_split_version(version, channel, expected):
    assert split_version(version, channel) == expected


@pytest.mark.parametrize("version,channel", [("latest", "stable"), ("1.2.3-beta.1", "stable"),
                                            ("1.2.3 v2", "beta"), ("1.2.3", "alpha")])
def test_bad_version_or_channel_is_rejected(version, channel):
    with pytest.raises(ValueError):
        split_version(version, channel)


@pytest.fixture
def test_font():
    # The full CI checkout has licensed app fonts; a sparse checkout can use
    # standard DejaVu Sans. No custom release assets or network are needed.
    bundled = ROOT / "TMessagesProj/src/main/assets/fonts/interface/manrope/extrabold.ttf"
    if bundled.is_file():
        return bundled
    return Path(ImageFont.truetype("DejaVuSans-Bold.ttf", 24).path)


@pytest.mark.parametrize("size", [(1200, 675), (320, 240), (801, 451)])
@pytest.mark.parametrize(
    "version,channel,pill_color",
    [("1.12.10", "stable", (201, 138, 85)), ("v1.10.0-beta.2", "beta", (143, 168, 200))],
)
def test_render_preserves_template_and_fits_left_half(
    tmp_path, test_font, size, version, channel, pill_color
):
    width, height = size
    base = tmp_path / "banner_base.png"
    output = tmp_path / "poster.png"
    template = Image.new("RGB", size, "#211510")
    draw = ImageDraw.Draw(template)
    draw.line((width // 2, 0, width // 2, height), fill="#FCE2BA", width=1)
    draw.ellipse((width * .61, height * .23, width * .88, height * .77), fill="#C98A55")
    template.save(base)
    assert generate_banner(
        version, channel, output,
        base_path=base, bold_path=test_font, extra_bold_path=test_font,
    ) == output

    with Image.open(output) as image:
        assert image.format == "PNG"
        assert image.size == size
        result = image.convert("RGB")
    # Supersampling must apply to the drawn overlay, not blur the logo/template.
    assert not ImageChops.difference(
        result.crop((width // 2, 0, width, height)),
        template.crop((width // 2, 0, width, height)),
    ).getbbox()

    # Title, version, and pill must be rendered on their own left-hand bands.
    for top, bottom in ((.05, .28), (.28, .70), (.70, .97)):
        box = (0, int(top * height), width // 2, int(bottom * height))
        assert ImageChops.difference(result.crop(box), template.crop(box)).getbbox()

    # Distinct channel colors are visible in their respective pill.
    colors = result.crop((0, int(.70 * height), width // 2, height)).getcolors(width * height)
    assert colors is not None
    assert any(color == pill_color for _, color in colors)


@pytest.mark.parametrize("which", ["base", "bold", "extra"])
def test_missing_asset_identifies_file(tmp_path, test_font, which):
    base = tmp_path / "banner_base.png"
    Image.new("RGB", (320, 240), "#211510").save(base)
    paths = dict(base_path=base, bold_path=test_font, extra_bold_path=test_font)
    missing = tmp_path / ("missing.png" if which == "base" else "missing.ttf")
    paths[{"base": "base_path", "bold": "bold_path", "extra": "extra_bold_path"}[which]] = missing
    with pytest.raises(FileNotFoundError, match=missing.name.replace(".", r"\.")):
        generate_banner("1.9.3", "stable", tmp_path / "poster.png", **paths)


def test_production_banner_assets_and_revision_identity(tmp_path):
    """The approved template/font set runs without manual asset overrides."""
    from Tools.release_poster.generate_banner import ASSET_DIR
    from PIL import ImageChops

    base = Image.open(ASSET_DIR / "banner_base.png").convert("RGB")
    assert base.size == (1440, 810)
    assert (ASSET_DIR / "OFL.txt").is_file()
    paths = [tmp_path / f"render-{i}.png" for i in range(4)]
    for version, channel, output in [
        ("1.9.4 v1", "stable", paths[0]),
        ("1.9.4 v2", "stable", paths[1]),
        ("v1.9.4-beta.6", "beta", paths[2]),
        ("v1.12.10-beta.23", "beta", paths[3]),
    ]:
        generate_banner(version, channel, output)
        with Image.open(output) as image:
            assert image.size == base.size and image.format == "PNG"
            assert not ImageChops.difference(
                image.convert("RGB").crop((720, 0, 1440, 810)),
                base.crop((720, 0, 1440, 810)),
            ).getbbox()
            assert output.stat().st_size < 10 * 1024 * 1024
    first, second = [Image.open(path).convert("RGB") for path in paths[:2]]
    # Stable revisions have distinct printed labels, not identical imagery.
    box = ImageChops.difference(first, second).getbbox()
    assert box is not None
    assert box[2] < 720
    assert 180 < box[1] < box[3] < 320


def test_new_year_template_is_an_independent_renderable_asset(tmp_path):
    """The holiday artwork stays optional and keeps the text overlay contract."""
    from Tools.release_poster.generate_banner import ASSET_DIR

    standard_path = ASSET_DIR / "banner_base.png"
    seasonal_path = ASSET_DIR / "banner_new_year.png"
    assert seasonal_path.is_file()
    with Image.open(standard_path) as source, Image.open(seasonal_path) as holiday:
        standard = source.convert("RGB")
        seasonal = holiday.convert("RGB")
        assert holiday.format == "PNG"
        assert standard.size == seasonal.size == (1440, 810)
        assert ImageChops.difference(standard, seasonal).getbbox()
    for i, (version, channel) in enumerate((("1.9.4 v1", "stable"), ("1.9.4 v2", "stable"),
                                            ("1.12.10", "stable"), ("v1.12.10-beta.23", "beta"))):
        output = tmp_path / f"holiday-{i}.png"
        generate_banner(version, channel, output, base_path=seasonal_path)
        with Image.open(output) as image:
            actual = image.convert("RGB")
            assert image.format == "PNG"
            assert actual.size == seasonal.size
            assert not ImageChops.difference(actual.crop((720, 0, 1440, 810)),
                                              seasonal.crop((720, 0, 1440, 810))).getbbox()
            assert ImageChops.difference(actual.crop((0, 0, 720, 810)),
                                         seasonal.crop((0, 0, 720, 810))).getbbox()
        assert output.stat().st_size < 10 * 1024 * 1024
