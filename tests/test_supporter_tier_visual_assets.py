"""All new supporter tier faces match the production seal outline and texture route."""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"
ASSETS = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"


def test_new_tier_artwork_keeps_exact_alpha_and_clear_tiny_status_icon():
    original = Image.open(ASSETS / "materialless_supporter_seal.png")
    original_back = Image.open(ASSETS / "materialless_supporter_seal_back.png")
    images = []
    for tier in ("silver", "gold", "diamond"):
        front = Image.open(ASSETS / f"materialless_badge_supporter_{tier}.png")
        back = Image.open(ASSETS / f"materialless_badge_supporter_{tier}_back.png")
        assert front.mode == back.mode == "RGBA"
        assert front.size == back.size == (512, 512)
        assert front.getchannel("A").tobytes() == original.getchannel("A").tobytes()
        assert back.getchannel("A").tobytes() == original_back.getchannel("A").tobytes()
        assert front.tobytes() != original.tobytes() and back.tobytes() != original_back.tobytes()
        # The recessed rear numeral well is uninterrupted (no plane/serial).
        well = back.crop((200, 200, 312, 312)).convert("RGB")
        assert all(high - low < 55 for low, high in well.getextrema())
        # Ivory/gold or icy-white plane over a dark flower remains visible as
        # a chat-size 24px status badge; foreground is not recolored at runtime.
        icon = front.resize((24, 24), Image.Resampling.LANCZOS)
        assert icon.getpixel((12, 12))[3] == 255
        center = icon.crop((8, 8, 16, 16)).convert("L")
        lo, hi = center.getextrema()
        assert hi-lo > 60
        images.append(front)
    # Gold is warm and Diamond is distinctly icy, not an identical recolor slot.
    silver, gold, diamond = images
    center = silver.getpixel((256,256))[:3]
    assert max(center) - min(center) < 15
    assert gold.getpixel((256,256))[0] > gold.getpixel((256,256))[2]
    assert diamond.getpixel((256,256))[2] > diamond.getpixel((256,256))[0]
    assert len({im.tobytes() for im in images}) == 3


def test_three_tiers_use_own_texture_metal_lighting_particles_and_native_mesh():
    drawable = (BASE / "SupporterSealDrawable.java").read_text()
    view = (BASE / "SupporterSealView.java").read_text()
    for tier in ("SILVER", "GOLD", "DIAMOND"):
        stem = f"materialless_badge_supporter_{tier.lower()}"
        assert f"case SUPPORTER_{tier} -> back ? R.drawable.{stem}_back : R.drawable.{stem}" in drawable
        assert f"case SUPPORTER_{tier} -> new LightingColorFilter" in view
        assert f"case SUPPORTER_{tier} -> lip ?" in view
        assert f"kind == SupporterBadge.Kind.SUPPORTER_{tier}" in view
    assert "case SUPPORTER, SUPPORTER_SILVER, SUPPORTER_GOLD, SUPPORTER_DIAMOND -> SupporterSealGeometry.OUTLINE" in view
    assert "smoothEdge = guitar || supporterTier" in view
    assert "meshDepth = guitar ? GuitarEdgeGeometry.Z : supporterTier ? TIER_Z : Z" in view
    assert "if (smoothEdge && (!canvas.isHardwareAccelerated() || Build.VERSION.SDK_INT >= 29))" in view
    assert "stars.advance(dt, ambientSpeed, geometry, outline)" in view
    assert "drawParticles(canvas)" in view
    assert "if (!front && (number != null || kind == SupporterBadge.Kind.TREE))" in view


def test_actual_tier_particle_drawing_glints_and_keeps_model_on_top(tmp_path):
    """Run the actual tier-only drawing branch, with a host Canvas recorder."""
    import subprocess
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    helper = java_block(view, "private void drawSupporterParticle(")
    draw = java_block(view, "protected void onDraw(Canvas canvas)")
    particles = java_block(view, "private void drawParticles(Canvas canvas)")
    assert draw.index("drawParticles(canvas)") < draw.index("drawFace(canvas")
    assert "if (supporterTier)" in particles and "drawSupporterParticle(" in particles
    assert "ambientTime == 0" in particles and "LiteMode.FLAG_PARTICLES" in particles
    assert "normalSpecular" in helper and "ambientPhase" in helper
    assert "crystalFacet" in helper and "crystalGlyph" in helper
    assert "new Path" not in helper
    probe = tmp_path / "TierParticleProbe.java"
    probe.write_text(r'''
package app.exteraless.badges;
import java.util.*;

class TierParticleProbe {
    static final class SupporterBadge {
        enum Kind {SUPPORTER_SILVER,SUPPORTER_GOLD,SUPPORTER_DIAMOND}
    }
    static class Path { final String key; Path(String key){this.key=key;} }
    static class Paint {
        int color,alpha;
        void setColor(int value){color=value;}
        void setAlpha(int value){alpha=value; check(value>=0&&value<=255);}
    }
    static class Canvas {
        int depth; List<String> shapes=new ArrayList<>(); List<Integer> colors=new ArrayList<>(), alphas=new ArrayList<>();
        void save(){depth++;}
        void restore(){depth--;check(depth>=0);}
        void scale(float x,float y){check(Float.isFinite(x)&&Float.isFinite(y)&&x>0&&y>0);}
        void translate(float x,float y){check(Float.isFinite(x)&&Float.isFinite(y));}
        void rotate(float angle){check(Float.isFinite(angle));}
        void drawPath(Path p,Paint paint){record(p.key,paint);}
        void drawCircle(float x,float y,float r,Paint paint){check(r>0);record("dot",paint);}
        void record(String key,Paint p){shapes.add(key);colors.add(p.color);alphas.add(p.alpha);check(p.alpha>0);}
    }
    static class ColorUtils {
        static int blendARGB(int a,int b,float f){
            check(f>=0&&f<=1); int result=0xff000000;
            for(int i=0;i<24;i+=8)result|=Math.round(((a>>>i)&255)*(1-f)+((b>>>i)&255)*f)<<i;
            return result;
        }
    }
    SupporterBadge.Kind kind;
    final SupporterSealGeometry geometry=new SupporterSealGeometry();
    final Paint ambientPaint=new Paint();
    final Path starGlyph=new Path("star"), crystalGlyph=new Path("crystal"), crystalFacet=new Path("facet");
    float ambientPhase;
    static void check(boolean ok){if(!ok)throw new AssertionError();}
''' + helper + r'''
    public static void main(String[] args) {
        TierParticleProbe p=new TierParticleProbe();
        for(SupporterBadge.Kind tier : SupporterBadge.Kind.values()){
            p.kind=tier;
            Set<Integer> lighting=new HashSet<>();
            boolean sawCrystal=false,sawStar=false,sawDot=false;
            for(int yaw=0;yaw<=360;yaw+=15)
              for(int i=0;i<40;i++){
                p.geometry.rotate(yaw,24);
                var star=new SupporterSealGeometry.StarField.Star(i);
                star.age=.62f;star.phase=i*.29f;
                p.ambientPhase=.37f;
                Canvas canvas=new Canvas();
                p.drawSupporterParticle(canvas,star,80,40,1.3f,2f,.85f,0xff937455);
                check(canvas.depth==0 && canvas.shapes.size()>=1 && canvas.shapes.size()<=2);
                sawCrystal|=canvas.shapes.contains("crystal");
                sawStar|=canvas.shapes.contains("star");
                sawDot|=canvas.shapes.contains("dot");
                if(i==1)lighting.add(canvas.colors.get(0));
            }
            check(sawCrystal==(tier==SupporterBadge.Kind.SUPPORTER_DIAMOND));
            check(sawStar&&sawDot&&lighting.size()>2); // real geometry-driven light during rotation
            // At rest the independent clock changes the sparkle, too.
            p.geometry.rotate(0,0);
            var fixed=new SupporterSealGeometry.StarField.Star(1);fixed.age=.45f;fixed.phase=.25f;
            Set<Integer> idle=new HashSet<>();
            for(int f=0;f<=20;f++){
                p.ambientPhase=f/20f;Canvas c=new Canvas();
                p.drawSupporterParticle(c,fixed,50,80,.2f,2f,.8f,0xff937455);
                idle.add(c.colors.get(0));
            }
            check(idle.size()>2);
        }
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.TierParticleProbe"], check=True)
