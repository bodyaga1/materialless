"""Pioneer is a distinct 3D medallion and only the owner-confirmed route may issue it."""
from pathlib import Path
import math
import re
from PIL import Image, ImageChops, ImageDraw
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"
ASSETS = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"

def test_pioneer_alpha_and_mesh_are_consistent_with_rear_view():
    front = Image.open(ASSETS / "materialless_badge_pioneer.png")
    back = Image.open(ASSETS / "materialless_badge_pioneer_back.png")
    assert front.size == back.size == (640, 640)
    assert ImageChops.difference(front.getchannel("A"), back.getchannel("A")).getbbox() is None
    alpha = front.getchannel("A").point(lambda a: 255 if a >= 128 else 0)
    values = re.search(r"float\[\] OUTLINE = \{([^}]+)};", (JAVA / "CollectiblePioneerOutline.java").read_text()).group(1)
    values = [float(s.strip().removesuffix("f")) for s in values.split(",") if s.strip()]
    points = [(320+320*x,320+320*y) for x,y in zip(values[::2],values[1::2])]
    assert len(points) == 56 and all(-1 < v < 1 for v in values)
    assert sum(x*v-y*u for (x,y),(u,v) in zip(points,points[1:]+points[:1])) > 0
    silhouette = Image.new("L",front.size)
    ImageDraw.Draw(silhouette).polygon(points,fill=255)
    assert ImageChops.darker(silhouette,alpha).histogram()[255] / ImageChops.lighter(silhouette,alpha).histogram()[255] > .99
    assert ImageChops.difference(front.convert("RGB"),back.convert("RGB")).getbbox()
    # rear's serial plate contains the full engraving area and is unobstructed.
    assert back.getpixel((320,320))[3] == 255
    assert back.getpixel((320,320)) == back.getpixel((250,320))

def test_pioneer_user_entry_is_manually_verified_then_signed_and_rendered():
    grant=(JAVA/"BadgeGrant.java").read_text()
    action=java_block(grant,"private static void confirmPioneer(")
    assert "BadgesConfig.canPublishClientAccess()" in action and "validClientUserId(id)" in action
    assert "Доказательство проверено" in action
    assert "promptSupporter(f, id, SupporterBadge.Kind.PIONEER, true)" in action
    assert "Одиночный скрин, самоотчёт" in action
    assert "grantPioneerAfterVerification(id, supporter, account)" in grant
    assert "case PIONEER -> tr(\"Первопроходец\"" in (JAVA/"SupporterSheet.java").read_text()
    view=(JAVA/"SupporterSealView.java").read_text()
    assert "case PIONEER -> CollectiblePioneerOutline.OUTLINE;" in view
    assert "kind == SupporterBadge.Kind.PIONEER" in java_block(view,"private void drawParticles(")
    assert "prepareEngraving" in view and "drawFace(canvas, facing > 0)" in view
    drawable=(JAVA/"SupporterSealDrawable.java").read_text()
    assert "case PIONEER -> back ? R.drawable.materialless_badge_pioneer_back : R.drawable.materialless_badge_pioneer;" in drawable
