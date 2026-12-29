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
# Lock the approved traced silhouettes while materials and hardware evolve.
APPROVED_ALPHA = {
    "yui": "cbfd80ac384bc7483fff7317091c7f77f1857783356e289ae6d7b9cc989219ba",
    "mio": "498c630c107c1af6d8c83fb6adf446a59a47ece8738700bb78f31bde33cb5301",
    "azusa": "41dbdc61f0bdce326758f64d77f43de6dcea9fc5451e2d2af1005c23c4ed5948",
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
    assert sha256(alpha.tobytes()).hexdigest() == APPROVED_ALPHA[name]
    assert ImageChops.difference(alpha.transpose(Image.Transpose.FLIP_LEFT_RIGHT),
                                 back.getchannel("A")).getbbox() is None
    silhouette = alpha.point(lambda a: 255 if a >= 128 else 0)
    # A thin guitar needs a substantially larger outline than a generic round seal.
    values = floats(name.upper())
    points = [(256 + 256*x, 256 + 256*y) for x, y in zip(values[::2], values[1::2])]
    assert len(points) == 320 and all(-1 < v < 1 for v in values)
    next_points = points[1:] + points[:1]
    assert sum(x*v-y*u for (x,y),(u,v) in zip(points,next_points)) > 0
    assert max(math.dist(a,b) for a,b in zip(points,next_points)) < 8
    outline = Image.new("L", silhouette.size)
    ImageDraw.Draw(outline).polygon(points, fill=255)
    union = ImageChops.lighter(outline, silhouette).histogram()[255]
    intersection = ImageChops.darker(outline, silhouette).histogram()[255]
    assert intersection / union > .98
    x,y,width,text_size = floats(name.upper() + "_ENGRAVING")
    rear = back.getchannel("A")
    # Full rear engraving (including edge bearings) falls within body lacquer.
    for u in (x - width/2, x, x + width/2):
        for v in (y - text_size/2, y, y + text_size/2):
            assert rear.getpixel((round(512*u), round(512*v))) == 255
