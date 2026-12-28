"""Render a release-specific text overlay over the project's banner template."""
from __future__ import annotations

import argparse
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


THEMES = {
    "stable": {"text": "#FCE2BA", "pill": "#C98A55", "pill_text": "#211510", "eyebrow": "#D7B691"},
    "beta": {"text": "#FCE2BA", "pill": "#8FA8C8", "pill_text": "#211510", "eyebrow": "#D7B691"},
}
ASSET_DIR = Path(__file__).resolve().parent
VERSION = re.compile(
    r"v?(?P<base>\d+\.\d+\.\d+)(?:(?P<beta>-beta)(?:\.(?P<number>\d+))?"
    r"|(?P<revision>[ -]v[1-9]\d*))?"
)
SUPERSAMPLING = 2


def split_version(version: str, channel: str | None = None) -> tuple[str, str]:
    """Return the version number and badge label, never mixing release channels."""
    match = VERSION.fullmatch(version.strip())
    if not match:
        raise ValueError(f"Invalid release version: {version!r}")
    if channel is None:
        channel = "beta" if match["beta"] else "stable"
    else:
        channel = channel.strip().lower()
    if channel not in THEMES:
        raise ValueError(f"Unknown release channel: {channel!r}")
    if match["beta"] and channel != "beta" or match["revision"] and channel != "stable":
        raise ValueError("Release version and channel do not match")
    if channel == "beta":
        badge = f"BETA {match['number']}" if match["number"] is not None else "BETA"
    else:
        badge = "STABLE"
    # Stable revision labels (e.g. 1.9.4 v2) share the major.minor.patch number;
    # the release caption retains the full revision label.
    return match["base"], badge


def _asset(path: Path | str | None, name: str) -> Path:
    path = Path(path) if path is not None else ASSET_DIR / name
    if not path.is_file():
        raise FileNotFoundError(f"Required banner asset not found: {path}")
    return path


def _fit_font(draw, text, path, max_size, width, height, *, tracking=0):
    """Fit actual glyph bounds rather than assuming an average character width."""
    smallest, largest = 1, max(1, int(max_size))
    fitted = None
    while smallest <= largest:
        size = (smallest + largest) // 2
        try:
            font = ImageFont.truetype(str(path), size)
        except OSError as error:
            raise ValueError(f"Cannot load banner font: {path}") from error
        left, top, right, bottom = draw.textbbox((0, 0), text, font=font)
        if right - left + max(0, len(text) - 1) * tracking <= width and bottom - top <= height:
            fitted = font, (left, top, right, bottom)
            smallest = size + 1
        else:
            largest = size - 1
    if fitted is None:
        raise ValueError("Banner template is too small to fit the release text")
    return fitted


def _draw_ink(draw, text, font, bbox, x, y, color):
    # Ink alignment stays consistent even when a font has descenders or bearings.
    draw.text((int(x) - bbox[0], int(y) - bbox[1]), text, font=font, fill=color)


def generate_banner(
    version: str,
    channel: str,
    output: Path | str,
    *,
    base_path: Path | str | None = None,
    bold_path: Path | str | None = None,
    extra_bold_path: Path | str | None = None,
) -> Path:
    """Save a PNG of the same dimensions, with the original right half intact."""
    number, badge = split_version(version, channel)
    theme = THEMES[channel.strip().lower()]
    base_path = _asset(base_path, "banner_base.png")
    bold_path = _asset(bold_path, "PlusJakartaSans-Bold.ttf")
    extra_bold_path = _asset(extra_bold_path, "PlusJakartaSans-ExtraBold.ttf")
    output = Path(output)
    if output.resolve() == base_path.resolve():
        raise ValueError("Output must not overwrite banner_base.png")

    with Image.open(base_path) as source:
        base = source.convert("RGBA")
    width, height = base.size
    if width < 32 or height < 32:
        raise ValueError("Banner template is too small (minimum 32 × 32 px)")

    # Supersample only the overlay. Resampling the template itself could soften
    # its divider and logo, even on the half untouched by release typography.
    w, h = width * SUPERSAMPLING, height * SUPERSAMPLING
    overlay = Image.new("RGBA", (w, h))
    draw = ImageDraw.Draw(overlay)
    # Optical grid for the approved editorial layout. Keep a substantial
    # divider gutter, even for long versions and alternate template ratios.
    left = round(w * .0715)
    right = min(round(w * .458), w // 2 - 4 * SUPERSAMPLING)
    available = right - left

    title_font, title_bbox = _fit_font(
        draw, "materialless", bold_path, h * .082, available, h * .10,
    )
    _draw_ink(draw, "materialless", title_font, title_bbox,
              left, h * .137, theme["text"])

    # Stable revisions must be distinguishable visually even if their base
    # semver is identical. The status pill remains exactly STABLE / BETA N.
    revision = VERSION.fullmatch(version.strip())["revision"]
    eyebrow = f"RELEASE · REV {revision[2:]}" if revision else "NEW RELEASE"
    tracking = min(h * .0045, available / max(1, len(eyebrow) * 4))
    eyebrow_font, eyebrow_bbox = _fit_font(
        draw, eyebrow, bold_path, h * .032, available, h * .05,
        tracking=tracking,
    )
    cursor = left - eyebrow_bbox[0]
    top = round(h * .303) - eyebrow_bbox[1]
    for character in eyebrow:
        draw.text((round(cursor), top), character, font=eyebrow_font,
                  fill=theme["eyebrow"])
        cursor += draw.textlength(character, font=eyebrow_font) + tracking

    version_font, version_bbox = _fit_font(
        draw, number, extra_bold_path, h * .268, available, h * .22,
    )
    version_height = version_bbox[3] - version_bbox[1]
    _draw_ink(
        draw, number, version_font, version_bbox,
        left, h * .516 - version_height / 2, theme["text"],
    )

    pill_height = round(h * .084)
    pill_y = round(h * .80 - pill_height / 2)
    pad_x = max(SUPERSAMPLING, min(round(w * .022), round(pill_height * .48)))
    pill_font, pill_bbox = _fit_font(
        draw, badge, bold_path, pill_height * .50,
        available - 2 * pad_x, pill_height * .60,
    )
    pill_width = pill_bbox[2] - pill_bbox[0] + 2 * pad_x
    pill_text_height = pill_bbox[3] - pill_bbox[1]
    draw.rounded_rectangle(
        (left, pill_y, left + pill_width, pill_y + pill_height),
        radius=pill_height // 2, fill=theme["pill"],
    )
    _draw_ink(
        draw, badge, pill_font, pill_bbox, left + pad_x,
        pill_y + (pill_height - pill_text_height) / 2, theme["pill_text"],
    )

    base = Image.alpha_composite(base, overlay.resize(base.size, Image.Resampling.LANCZOS))
    output.parent.mkdir(parents=True, exist_ok=True)
    base.save(output, format="PNG")
    return output


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--channel", choices=THEMES)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--base", type=Path)
    parser.add_argument("--bold-font", type=Path)
    parser.add_argument("--extra-bold-font", type=Path)
    args = parser.parse_args()
    try:
        # CLI defaults to the channel encoded in the version if not explicit.
        _, badge = split_version(args.version, args.channel)
        channel = args.channel or ("beta" if badge.startswith("BETA") else "stable")
        generate_banner(
            args.version, channel, args.output, base_path=args.base,
            bold_path=args.bold_font, extra_bold_path=args.extra_bold_font,
        )
    except (OSError, ValueError) as error:
        parser.exit(1, f"Banner generation failed: {error}\n")


if __name__ == "__main__":
    main()
