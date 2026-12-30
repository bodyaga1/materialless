"""Generate the original materialless Orbit seal, its mirrored reverse and mesh outline."""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges/CollectibleOrbitOutline.java"
S = 3
N = 512 * S
yy, xx = np.mgrid[:N, :N]
x, y = ((v + .5) / N * 2 - 1 for v in (xx, yy))
CENTER = N / 2
angles = np.arange(12) * np.pi / 6 - np.pi / 2
vertices = np.stack((np.cos(angles), np.sin(angles)), axis=1)
vertices *= np.array([.95, .53] * 6)[:, None]


def rounded(scale=1):
    """Quadratic round-over of the alternating outer and valley vertices."""
    vertices_scaled = vertices * scale
    points = []
    for i, current in enumerate(vertices_scaled):
        factor = .18 if i % 2 == 0 else .13
        start = current + (vertices_scaled[(i - 1) % 12] - current) * factor
        end = current + (vertices_scaled[(i + 1) % 12] - current) * factor
        points.extend((1 - t) ** 2 * start + 2 * t * (1 - t) * current + t**2 * end
                      for t in np.linspace(0, 1, 16))
    return np.array(points)


def polygon_mask(points):
    im = Image.new("L", (N, N))
    ImageDraw.Draw(im).polygon([tuple(p * CENTER + CENTER) for p in points], fill=255)
    return im


def rgb_image(colors):
    return Image.fromarray(np.uint8(np.clip(colors, 0, 255)))


def lerp(a, b, t):
    return np.array(a) + (np.array(b) - a) * t[..., None]


def gradient(a, b, c=None):
    v = np.clip(.50 + y * .50 + x * .25, 0, 1)
    if c is None:
        return lerp(a, b, v)
    return np.where((v < .48)[..., None],
                    lerp(a, b, np.clip(v / .48, 0, 1)),
                    lerp(b, c, np.clip((v - .48) / .52, 0, 1)))


def layer(im, colors, mask):
    im.paste(rgb_image(colors), (0, 0), mask)


def base():
    im = Image.new("RGB", (N, N))
    layer(im, gradient((155, 150, 210), (73, 56, 117), (31, 24, 66)), polygon_mask(rounded()))
    layer(im, gradient((235, 231, 255), (129, 128, 191), (80, 52, 144)), polygon_mask(rounded(.973)))
    layer(im, gradient((170, 143, 225), (62, 65, 143), (130, 81, 183)), polygon_mask(rounded(.925)))
    return im


def finish(im, alpha):
    rgba = im.convert("RGBA")
    rgba.putalpha(alpha)
    return rgba.resize((512, 512), Image.Resampling.LANCZOS)


def front():
    im = base()
    # Broad, soft but distinct gemstone facets with iridescent blue/lilac reflection.
    face = polygon_mask(rounded(.835))
    layer(im, gradient((237, 218, 255), (106, 104, 198), (64, 45, 122)), face)
    palette = np.array([
        (222, 209, 250), (162, 162, 241), (136, 139, 218), (88, 98, 182),
        (77, 84, 146), (106, 79, 181), (138, 106, 199), (113, 90, 182),
        (145, 118, 206), (189, 147, 226), (215, 187, 249), (238, 222, 255),
    ], dtype=float)
    a = (np.arctan2(y + .04, x + .055) + np.pi/2) % (2*np.pi)
    facet_index = np.floor(a/(np.pi/6)).astype(int) % 12
    radial = np.hypot(x + .055, y + .04)
    basec = palette[facet_index]
    # The central raised facet is brightest at the centre, softer at the tips.
    spread = .77 + .24 * np.exp(-radial * 2.8)
    hue_shift = np.sin((x * .9 - y * .5 + .17) * 3.2)
    lit = basec * spread[..., None] + np.stack((12*hue_shift, 6*hue_shift, 0*hue_shift), axis=-1)
    layer(im, lit, face)
    # Thin specular rim around the faceted face; keep the six tips softly round.
    outer = np.array(polygon_mask(rounded(.850)), dtype=np.int16)
    inner = np.array(polygon_mask(rounded(.835)), dtype=np.int16)
    rim = Image.fromarray(np.uint8(np.clip(outer-inner, 0, 255)))
    layer(im, gradient((245, 240, 255), (140, 128, 205), (67, 55, 121)), rim)
    return finish(im, polygon_mask(rounded()))


def back():
    im = base()
    layer(im, gradient((105, 88, 159), (52, 43, 105), (32, 24, 76)), polygon_mask(rounded(.835)))
    # A calm recessed field leaves the middle clear for a real engraved serial.
    radius = np.hypot(x, y)
    ring_mask = Image.fromarray(np.uint8((radius <= .445) * 255))
    layer(im, gradient((30, 25, 65), (65, 53, 117), (138, 118, 189)), ring_mask)
    inner = Image.fromarray(np.uint8((radius <= .427) * 255))
    field = lerp((72, 59, 127), (43, 32, 84), np.clip(radius/.44, 0, 1))
    layer(im, field, inner)
    return finish(im, polygon_mask(rounded())).transpose(Image.Transpose.FLIP_LEFT_RIGHT)


def main():
    fg, bg = front(), back()
    fg.save(OUT/"materialless_badge_orbit.png", optimize=True)
    bg.save(OUT/"materialless_badge_orbit_back.png", optimize=True)
    alpha = np.asarray(fg)[:, :, 3]
    assert np.array_equal(alpha[:, ::-1], np.asarray(bg)[:,:,3])
    # Clockwise radial boundary sampling, from the alpha mask at 50% coverage.
    values = []
    for a in np.linspace(0, 2*np.pi, 144, endpoint=False):
        radii = np.arange(0, 257, .25)
        px = np.clip(np.floor(256 + radii*np.cos(a)).astype(int), 0, 511)
        py = np.clip(np.floor(256 + radii*np.sin(a)).astype(int), 0, 511)
        r = radii[np.where(alpha[py, px] >= 128)[0][-1]]
        values.extend((r*np.cos(a)/256, r*np.sin(a)/256))
    lines = ["        "+", ".join(f"{v:.5f}f" for v in values[i:i+12])+","
             for i in range(0,len(values),12)]
    JAVA.write_text("package app.exteraless.badges;\n\n"
                    "/** Clockwise outer edge sampled from the 50% alpha contour of Orbit. */\n"
                    "final class CollectibleOrbitOutline {\n"
                    "    static final float[] OUTLINE = {\n"+"\n".join(lines)+"\n    };\n}\n")


if __name__ == "__main__":
    main()
