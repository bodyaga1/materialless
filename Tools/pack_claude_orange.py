"""Pack Blender renders into the app's fixed viewpoint atlas and thumbnails."""
from pathlib import Path
from PIL import Image
import sys
import shutil

source = Path(sys.argv[1])
main = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
dest = main / "assets/seals"
for pitch in (0, -25, 25):
    atlas = Image.new("RGBA", (224*12, 224*6))
    for i in range(72):
        with Image.open(source / f"{pitch}_{i:02d}.png") as im:
            assert im.size == (224,224)
            atlas.paste(im.convert("RGBA"), ((i % 12)*224, (i // 12)*224))
    atlas.save(dest / f"claude_orange_{pitch}.webp", quality=91, method=5)
for back, name in [(False,"front"),(True,"back")]:
    suffix = "_back" if back else ""
    shutil.copyfile(source / f"{name}.png", main / f"res/drawable-nodpi/materialless_badge_claude_orange{suffix}.png")
