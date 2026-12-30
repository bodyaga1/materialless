from pathlib import Path
import hashlib
import json
import struct
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
ASSETS = MAIN / "assets/seals"
BADGES = MAIN / "java/app/exteraless/badges"

def test_uploaded_model_is_byte_identical_and_angles_complete():
    original = (ASSETS / "Claude-Orange.glb").read_bytes()
    assert hashlib.sha256(original).hexdigest() == "b22ab34495f39daad7167133247fb8d29d640db8a797950cb3f2f4cfa33acaa3"
    assert struct.unpack_from("<4sII", original) == (b"glTF", 2, len(original))
    length = struct.unpack_from("<I", original, 12)[0]
    scene = json.loads(original[20:20+length])
    assert len(scene["meshes"]) > 10 and scene["materials"] and scene["images"]
    for angle in (0,-25,25):
        with Image.open(ASSETS / f"claude_orange_{angle}.webp") as atlas:
            assert atlas.size == (12*224,6*224)
            assert atlas.mode == "RGBA"
            hashes = set()
            for i in range(72):
                x,y = i%12*224,i//12*224
                tile = atlas.crop((x,y,x+224,y+224))
                bounds = tile.getchannel("A").getbbox()
                assert bounds and 0 < bounds[0] < bounds[2] < 224
                assert 0 < bounds[1] < bounds[3] < 224
                hashes.add(hashlib.sha256(tile.tobytes()).digest())
            assert len(hashes) == 72

def test_claude_bypasses_cookie_mesh_and_uses_existing_particles():
    view = (BADGES / "SupporterSealView.java").read_text()
    assert "if (claudeFrames != null)" in view and "claudeFrames.draw(canvas, yaw, pitch, extent);" in view
    assert "claudeModel.pose(yaw, pitch)" in view and "claudeFrames.drawStatic(canvas, extent)" in view
    assert view.index("} else drawParticles(canvas);") < view.index("claudeFrames.draw(canvas")
    assert "claudeFrames == null && (number != null" in view
    assert "case CLAUDE_ORANGE" in (BADGES / "SupporterSealDrawable.java").read_text()
    assert "claudeFrames.release()" in view
    assert "CLAUDE_ORANGE_BASE" in (BADGES / "BadgesRepository.java").read_text()
