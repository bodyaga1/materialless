"""Asset regression: each original guitar face shares one physical mesh."""
from pathlib import Path
import math
from hashlib import sha256
import re
from PIL import Image, ImageChops, ImageDraw
import pytest

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"
SOURCE = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges/CollectibleGuitarOutline.java"
# Lock the approval-time binary silhouettes, while allowing subpixel edge smoothing.
APPROVED_ALPHA = {
    "yui": "7a21f7a1c9b792893e410782b8c323ef6bfd55b8ed8efbafa14bd6d340467e7b",
    "mio": "6ffde2f11000dda8b87b7b8a33a78ff64dbfe4219feaaf84588f10188daf0b29",
    "azusa": "6c3e1744c83fe571510028ade61db05689f71539a95ac46bf558936a71c52d06",
}


def floats(name):
    values = re.search(r"float\[\] " + name + r" = \{([^}]+)};", SOURCE.read_text()).group(1)
    return [float(s.strip().removesuffix("f")) for s in values.split(",") if s.strip()]


@pytest.mark.parametrize("name", ["yui", "mio", "azusa"])
def test_guitar_faces_mesh_and_engraving(name):
    base = ASSETS / ("materialless_badge_guitar_" + name)
    front = Image.open(str(base) + ".png").convert("RGBA")
    back = Image.open(str(base) + "_back.png").convert("RGBA")
    assert front.size == back.size == (512, 512)
    alpha = front.getchannel("A")
    assert ImageChops.difference(alpha.transpose(Image.Transpose.FLIP_LEFT_RIGHT),
                                 back.getchannel("A")).getbbox() is None
    silhouette = alpha.point(lambda a: 255 if a >= 128 else 0)
    approved = Image.open(ROOT / "tests/baselines" / f"guitar_approved_{name}.png").convert("1")
    assert sha256(approved.tobytes()).hexdigest() == APPROVED_ALPHA[name]
    approved = approved.convert("L")
    area = approved.histogram()[255]
    assert .99 <= silhouette.histogram()[255] / area <= 1.01
    overlap = ImageChops.darker(approved, silhouette).histogram()[255]
    union = ImageChops.lighter(approved, silhouette).histogram()[255]
    assert overlap / union > .985
    # A thin guitar needs a substantially larger outline than a generic round seal.
    values = floats(name.upper())
    points = [(256 + 256*x, 256 + 256*y) for x, y in zip(values[::2], values[1::2])]
    assert len(points) == 320 and all(-1 < v < 1 for v in values)
    next_points = points[1:] + points[:1]
    assert sum(x*v-y*u for (x,y),(u,v) in zip(points,next_points)) > 0
    lengths = [math.dist(a,b) for a,b in zip(points,next_points)]
    assert max(lengths) < 6 and min(lengths) > 3.5
    # Pixel stair-steps generated irregular turn angles. Keep rounded
    # headstock/cutaway details but avoid a noisy perimeter on the wall.
    turns = []
    for (x,y),(u,v),(p,q) in zip(points,next_points,next_points[1:]+next_points[:1]):
        a,b = (u-x,v-y),(p-u,q-v)
        turns.append(math.acos(max(-1,min(1,(a[0]*b[0]+a[1]*b[1])/(math.hypot(*a)*math.hypot(*b))))))
    assert math.sqrt(sum(t*t for t in turns)/len(turns)) < .30
    outline = Image.new("L", silhouette.size)
    ImageDraw.Draw(outline).polygon(points, fill=255)
    union = ImageChops.lighter(outline, silhouette).histogram()[255]
    intersection = ImageChops.darker(outline, silhouette).histogram()[255]
    assert intersection / union > .98
    x,y,width,text_size = floats(name.upper() + "_ENGRAVING")
    rear = back.getchannel("A")
    # Full rear engraving (including edge bearings) falls within body lacquer.
    # Lanczos may introduce a one-level alpha variation in a fully
    # covered pixel near the rim, so allow that harmless 8-bit rounding.
    engraved = rear.crop((round(512*(x-width/2)), round(512*(y-text_size/2)),
                          round(512*(x+width/2))+1, round(512*(y+text_size/2))+1))
    assert engraved.getextrema()[0] >= 250
