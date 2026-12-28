"""Test actual projection math and the mesh/texture alignment."""
from pathlib import Path


import subprocess

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"


def test_extruded_mesh_projects_both_faces(tmp_path):
    probe = tmp_path / "SealGeometryProbe.java"
    probe.write_text("""
package app.exteraless.badges;
public class SealGeometryProbe {
    static void require(boolean value) {
        if (!value) throw new AssertionError("projection");
    }
    public static void main(String[] args) throws Exception {
        SupporterSealGeometry g = new SupporterSealGeometry();
        float[] p = new float[6];
        g.rotate(0, 0);
        require(g.frontFacing() > .99f);
        g.project(1, 0, SupporterSealGeometry.HALF_DEPTH, p, 0);
        g.project(1, 0, -SupporterSealGeometry.HALF_DEPTH, p, 3);
        require(p[0] > p[3] && p[2] > p[5]);
        g.rotate(90, 0);
        g.project(0, 0, SupporterSealGeometry.HALF_DEPTH, p, 0);
        g.project(0, 0, -SupporterSealGeometry.HALF_DEPTH, p, 3);
        require(p[0] > .1f && p[3] < -.1f);
        g.rotate(180, 0);
        require(g.frontFacing() < -.99f);
        for (int yaw = -360; yaw <= 360; yaw += 15) {
            for (int pitch = -360; pitch <= 360; pitch += 15) {
                g.rotate(yaw, pitch);
                for (int i = 0; i < SupporterSealGeometry.COUNT; i++) {
                    g.project(SupporterSealGeometry.OUTLINE[i * 2], SupporterSealGeometry.OUTLINE[i * 2 + 1],
                            SupporterSealGeometry.HALF_DEPTH, p, 0);
                    require(Float.isFinite(p[0]) && Float.isFinite(p[1]) && Float.isFinite(p[2]));
                    require(Math.abs(p[0]) < 1.4 && Math.abs(p[1]) < 1.4);
                }
            }
        }
        require(SupporterSealGeometry.wrap(721) == 1);
        require(SupporterSealGeometry.nearestRest(350) == 360);
        require(SupporterSealGeometry.nearestRest(-350) == -360);
        require(SupporterSealGeometry.nearestRest(40) == 0);
        require(SupporterSealGeometry.nearestRest(-40) == 0);
        require(SupporterSealGeometry.showcaseProgress(0) == 0);
        require(SupporterSealGeometry.showcaseProgress(1) == 1);
        require(SupporterSealGeometry.showcaseProgress(.42f) == .5f);
        require(SupporterSealGeometry.showcaseProgress(.58f) == .5f);
        float previous = 0;
        for (int i = 0; i <= 1000; i++) {
            float t = i / 1000f;
            float progress = SupporterSealGeometry.showcaseProgress(t);
            require(progress >= previous && progress <= 1f);
            require(Math.abs(progress + SupporterSealGeometry.showcaseProgress(1-t) - 1) < .00001f);
            float reversed = progress > .5f ? 1f-progress : progress;
            g.rotate(360f * progress, 0);
            if (t >= .42f && t <= .58f) require(g.frontFacing() < -.99f);
            g.rotate(-360f * reversed, 0);
            if (t >= .42f && t <= .58f) require(g.frontFacing() < -.99f);
            if (i == 0 || i == 1000) require(g.frontFacing() > .99f);
            previous = progress;
        }
        // Each random idle style returns exactly to the front, from either
        // direction; motion and the world-space illumination stay finite.
        for (int style = 0; style < SupporterSealGeometry.SHOWCASE_COUNT; style++) {
            for (float direction : new float[]{-1f, 1f}) {
                float maxYaw = 0f, maxPitch = 0f;
                for (int i = 0; i <= 1000; i++) {
                    float t = i / 1000f;
                    float yaw = SupporterSealGeometry.showcaseYaw(style, t, direction);
                    float pitch = SupporterSealGeometry.showcasePitch(style, t, 14f);
                    maxYaw = Math.max(maxYaw, Math.abs(yaw));
                    maxPitch = Math.max(maxPitch, Math.abs(pitch));
                    g.rotate(yaw, pitch);
                    if (i == 0 || i == 1000) require(g.frontFacing() > .9999f);
                    float light = g.normalLight(0, 0, g.frontFacing() > 0 ? 1 : -1);
                    require(Float.isFinite(light) && light >= .28f && light <= 1f);
                }
                require(maxYaw > 25f && maxPitch > 7f);
                if (style == SupporterSealGeometry.ROCK) require(maxYaw < 60f);
                if (style == SupporterSealGeometry.BACKTRACK) require(maxYaw == 180f);
                if (style == SupporterSealGeometry.DOUBLE_TURN) require(maxYaw == 720f);
            }
        }
        // The highlight follows the viewer's stationary key, rather than
        // remaining baked into one model-side edge when the badge rotates.
        g.rotate(0, 0);
        float nearLight = g.normalLight(0, 0, 1);
        float litEdge = g.edgeLight(0, -.1f, .018f, -.05f, -1, 0);
        float unlitEdge = g.edgeLight(0, .1f, .018f, -.05f, 1, 0);
        require(nearLight > .70f && litEdge > unlitEdge);
        g.rotate(180, 0);
        require(Math.abs(g.normalLight(0, 0, -1) - nearLight) < .001f);
        require(g.edgeLight(0, -.1f, 0, -.1f, -1, 0) < g.edgeLight(0, .1f, 0, -.1f, 1, 0));
        // Pixel-exact mirror of the asymmetric mask: the same world silhouette
        // is used by front and reverse projection. An unmirrored back used to
        // leave visible rim polygons outside the image.
        var face = javax.imageio.ImageIO.read(new java.io.File(args[0]));
        var back = javax.imageio.ImageIO.read(new java.io.File(args[1]));
        require(face.getWidth() == back.getWidth() && face.getHeight() == back.getHeight());
        int bright = 0;
        for (int y = 0; y < face.getHeight(); y++) {
            for (int x = 0; x < face.getWidth(); x++) {
                require((face.getRGB(x,y) >>> 24) == (back.getRGB(face.getWidth() - 1 - x,y) >>> 24));
                if (Math.abs(x - face.getWidth()/2) < 38 && Math.abs(y - face.getHeight()/2) < 38) {
                    if (((face.getRGB(x,y) >> 16) & 255) > 160) bright++;
                    require(((back.getRGB(x,y) >> 16) & 255) < 100);
                }
            }
        }
        require(bright > 100);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"), str(probe)], check=True)
    assets = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.SealGeometryProbe",
                    str(assets / "materialless_supporter_seal.png"),
                    str(assets / "materialless_supporter_seal_back.png")], check=True)


def test_native_seal_touch_and_verified_route():
    view = (BASE / "SupporterSealView.java").read_text()
    assert "geometry.project" in view and "drawFace(canvas, facing > 0)" in view
    assert "ACTION_MOVE" in view and "requestDisallowInterceptTouchEvent(true)" in view
    assert "stopMotion();" in view and "MaterialMotion.enabled()" in view
    controller = (BASE.parent.parent.parent / "com/exteragram/messenger/badges/BadgesController.java").read_text()
    assert "collectibleOf(user.id, badge.getDocumentId())" in controller
    assert "verified.caption().equals(badge.getText())" in controller
    assert "SupporterSheet.show(fragment, user, verified)" in controller


def test_supporter_particles_and_lifecycle_routes():
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    assert "Bitmap face = front ? bitmap : backside" in view
    assert "StarParticlesView.Drawable" in view
    assert "particles.speedScale" in view and "? .20f : 1f" in view
    assert "postDelayed(returnToFront, RETURN_DELAY_MS)" in view
    assert "removeCallbacks(returnToFront)" in java_block(view, "protected void onDetachedFromWindow()")
    touch = java_block(view, "public boolean onTouchEvent(MotionEvent event)")
    assert touch.index("removeCallbacks(returnToFront)") < touch.index("velocity = VelocityTracker.obtain()")
    assert "scheduleReturn();" in touch
    draw = (BASE / "SupporterSealDrawable.java").read_text()
    assert "StarsReactionsSheet.Particles.TYPE_RADIAL, 5" in draw
    assert "host.isAttachedToWindow()" in draw and "host.isShown()" in draw
    assert "LiteMode.FLAG_PARTICLES" in draw and "host.postInvalidateDelayed(66)" in draw
    java = BASE.parent.parent.parent
    for name in ("ProfileActivity", "DialogsActivity", "SettingsActivity"):
        source = (java / "org/telegram/ui" / (name + ".java")).read_text()
        assert "addListener(supporterBadgesChanged)" in source
        assert "removeListener(supporterBadgesChanged)" in source
    cell = (java / "org/telegram/ui/Cells/DialogCell.java").read_text()
    assert "companion.add(null); // slot zero already displays the real status" in cell
    assert "companion.add(seal)" in cell
    settings = (java / "app/exteraless/settingslist/ExpressiveSettings.java").read_text()
    assert "nameView.setRightDrawable2(supporterSeal)" in settings
    assert "supporterSeal.detach()" in settings
    drawer = (java / "app/exteraless/drawer/DrawerHeaderView.java").read_text()
    assert "nameView.setRightDrawable2(supporterSeal)" in drawer


def test_idle_seal_rotations_respect_interaction_and_visibility():
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    attach = java_block(view, "protected void onAttachedToWindow()")
    assert "opening = true" in attach and "invalidate()" in attach
    schedule = java_block(view, "private void maybeScheduleIdleTurn()")
    assert "idlePending || returnPending || velocity != null" in schedule
    assert "motion.isRunning()" in schedule and "!canAutoRotate()" in schedule
    assert "opening ? 160 : ThreadLocalRandom.current().nextLong(2500, 5201)" in schedule
    spin = java_block(view, "private void startIdleTurn()")
    assert "idlePending = false" in spin and "returnPending || !canAutoRotate()" in spin
    assert "opening = false" in spin and "random.nextBoolean()" in spin
    assert "showcaseYaw(style, t, direction)" in spin and "showcasePitch(style, t, tilt)" in spin
    assert "if (intro)" in spin and "SupporterSealGeometry.TURN" in spin
    assert "pick >= lastShowcase ? pick + 1 : pick" in spin
    assert "if (!canAutoRotate())" in spin and "stopMotion()" in spin
    visible = java_block(view, "private boolean canAutoRotate()")
    for guard in ("isAttachedToWindow()", "isShown()", "getWindowVisibility() == VISIBLE",
                  "MaterialMotion.enabled()", "getLocalVisibleRect(visibleRect)", "velocity == null"):
        assert guard in visible
    touch = java_block(view, "public boolean onTouchEvent(MotionEvent event)")
    assert touch.index("cancelIdleTurn()") < touch.index("velocity = VelocityTracker.obtain()")
    assert "scheduleReturn()" in touch
    for signature in ("protected void onDetachedFromWindow()", "public void onVisibilityAggregated(boolean visible)"):
        lifecycle = java_block(view, signature)
        assert "cancelIdleTurn()" in lifecycle and "stopMotion()" in lifecycle
    assert "maybeScheduleIdleTurn()" in java_block(view, "protected void onDraw(Canvas canvas)")


def test_engraving_inner_bevel_geometry(tmp_path):
    """Run the actual path construction on equivalent JDK vector operations."""
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    prepare = java_block(view, "private void prepareEngraving(float w, float h)") + java_block(view, "private void appendGlyph(String text, float w, float cy, float textSize, float maxWidth)")
    probe = tmp_path / "EngravingProbe.java"
    probe.write_text(r'''
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.geom.*;

public class EngravingProbe {
    static final class Typeface { static final Typeface DEFAULT_BOLD = new Typeface(); }
    static final class RectF {
        Rectangle2D bounds;
        float centerX() { return (float) bounds.getCenterX(); }
        float centerY() { return (float) bounds.getCenterY(); }
    }
    static final class Path {
        enum Op { DIFFERENCE }
        Area area = new Area();
        Path() {}
        Path(Path other) { set(other); }
        void set(Path other) { area = new Area(other.area); }
        void addPath(Path other) { area.add(other.area); }
        void offset(float x,float y) { area.transform(AffineTransform.getTranslateInstance(x,y)); }
        void computeBounds(RectF out,boolean exact) { out.bounds = area.getBounds2D(); }
        void op(Path a,Path b,Op op) { set(a); area.subtract(b.area); }
    }
    static final class Paint {
        enum Align { LEFT }
        final FontRenderContext context = new FontRenderContext(null, true, true);
        float size;
        void setTypeface(Typeface ignored) {}
        void setTextAlign(Align ignored) {}
        void setTextSize(float value) { size = value; }
        float getTextSize() { return size; }
        Font font() { return new Font("SansSerif",Font.BOLD,1).deriveFont(size); }
        float measureText(String value) { return (float) font().getStringBounds(value,context).getWidth(); }
        void getTextPath(String text,int start,int end,float x,float y,Path out) {
            out.area = new Area(font().createGlyphVector(context,text.substring(start,end)).getOutline(x,y));
        }
    }
    final Paint paint = new Paint();
    final Path engraving = new Path(), engravingShadow = new Path(), engravingHighlight = new Path();
    static final class SupporterBadge { enum Kind { SUPPORTER, TREE, ORBIT } }
    SupporterBadge.Kind kind = SupporterBadge.Kind.SUPPORTER;
    String number;
''' + prepare + r'''
    static void require(boolean value,String why) { if(!value) throw new AssertionError(why); }
    static void inside(Path opening,Path rim) {
        require(!rim.area.isEmpty(),"missing bevel");
        Area escaped = new Area(rim.area);
        escaped.subtract(opening.area);
        // java.awt Area can retain microscopic curve-rounding slivers after
        // repeated boolean operations. Test the actual visible coverage.
        var pixels = new java.awt.image.BufferedImage(1024,1024,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics = pixels.createGraphics();
        graphics.scale(2,2);
        graphics.fill(escaped);
        graphics.dispose();
        Rectangle2D b = rim.area.getBounds2D();
        for (int y=(int)b.getMinY()*2; y<=Math.ceil(b.getMaxY())*2; y++)
            for (int x=(int)b.getMinX()*2; x<=Math.ceil(b.getMaxX())*2; x++)
                require(pixels.getRGB(x,y) == 0,"bevel escapes the engraved outline");
    }
    public static void main(String[] args) {
        for (String label : new String[]{"#0001","#1010","#999999999"}) {
            EngravingProbe p = new EngravingProbe();
            p.number = label;
            p.prepareEngraving(512,512);
            Rectangle2D box = p.engraving.area.getBounds2D();
            require(Math.abs(box.getCenterX()-256)<.01 && Math.abs(box.getCenterY()-256)<.01,"not centered");
            require(box.getWidth()<=512*.41+1,"serial exceeds safe width");
            inside(p.engraving,p.engravingShadow);
            inside(p.engraving,p.engravingHighlight);
            Area floor = new Area(p.engraving.area);
            floor.subtract(p.engravingShadow.area);
            floor.subtract(p.engravingHighlight.area);
            require(!floor.isEmpty(),"bevel obliterates recessed floor");
        }
        EngravingProbe tree = new EngravingProbe();
        tree.number = "#999999999";
        tree.kind = SupporterBadge.Kind.TREE;
        tree.prepareEngraving(512,512);
        Rectangle2D treeBox = tree.engraving.area.getBounds2D();
        require(treeBox.getMinY() > 265 && treeBox.getMaxY() < 370,"tree engraving outside lower branches");
        inside(tree.engraving,tree.engravingShadow);
        inside(tree.engraving,tree.engravingHighlight);
        tree = new EngravingProbe();
        tree.kind = SupporterBadge.Kind.TREE;
        tree.prepareEngraving(512,512);
        require(!tree.engraving.area.isEmpty(),"year missing from tree preview");
        // A straight vertical stem proves the light and shadow are on the
        // inside edges and in the recessed (rather than raised) direction.
        EngravingProbe p = new EngravingProbe();
        p.number = "I";
        p.prepareEngraving(512,512);
        require(p.engravingShadow.area.getBounds2D().getMinX() <= p.engravingHighlight.area.getBounds2D().getMinX(),
                "lighting reversed");
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-Djava.awt.headless=true", "-cp", str(tmp_path), "EngravingProbe"], check=True)
    draw = java_block(view, "private void drawFace(Canvas canvas, boolean front)")
    assert "if (!front && (number != null || kind == SupporterBadge.Kind.TREE))" in draw and "canvas.concat(matrix)" in draw
    assert "canvas.drawText" not in draw
    assert draw.index("canvas.drawPath(engraving, paint)") < draw.index("canvas.drawPath(engravingShadow, paint)") < draw.index("canvas.drawPath(engravingHighlight, paint)")


def test_collectible_textures_and_meshes(tmp_path):
    probe = tmp_path / "CollectibleMeshProbe.java"
    probe.write_text(r'''
package app.exteraless.badges;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
public class CollectibleMeshProbe {
    static void require(boolean value,String why){ if(!value) throw new AssertionError(why); }
    static void check(String file, float[] outline) throws Exception {
        BufferedImage front = ImageIO.read(new File(file)), rear = ImageIO.read(new File(file.replace(".png","_back.png")));
        require(front.getWidth()==512 && front.getHeight()==512 && rear.getWidth()==512 && rear.getHeight()==512,"texture size");
        int area=0;
        for(int y=0;y<512;y++) for(int x=0;x<512;x++) {
            int alpha = front.getRGB(x,y)>>>24;
            require(alpha==(rear.getRGB(511-x,y)>>>24),"reverse contour");
            if(alpha>127)area++;
        }
        require(area>40000 && area<190000,"shape absent or opaque rectangle");
        float winding=0;
        for(int i=0;i<outline.length;i+=2){
            int j=(i+2)%outline.length;
            winding+=outline[i]*outline[j+1]-outline[i+1]*outline[j];
            int x=Math.round(256+256*outline[i]), y=Math.round(256+256*outline[i+1]);
            boolean inside=false,outside=false;
            for(int dy=-5;dy<=5;dy++)for(int dx=-5;dx<=5;dx++){
                if(x+dx<0||x+dx>=512||y+dy<0||y+dy>=512)continue;
                if((front.getRGB(x+dx,y+dy)>>>24)>127)inside=true;else outside=true;
            }
            require(inside&&outside,"mesh not on artwork boundary");
        }
        require(winding>0,"incorrect side mesh winding");
        SupporterSealGeometry g=new SupporterSealGeometry();
        float[] p=new float[3];
        for(int yaw=0;yaw<360;yaw+=15)for(int pitch=0;pitch<360;pitch+=30){
            g.rotate(yaw,pitch);
            for(int i=0;i<outline.length;i+=2){
                g.project(outline[i],outline[i+1],SupporterSealGeometry.HALF_DEPTH,p,0);
                require(Float.isFinite(p[0])&&Float.isFinite(p[1])&&Float.isFinite(p[2]),"invalid projected point");
            }
        }
    }
    public static void main(String[] args) throws Exception {
        check(args[0],CollectibleTreeOutline.OUTLINE);
        check(args[1],CollectibleOrbitOutline.OUTLINE);
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"),
                    str(BASE / "CollectibleTreeOutline.java"), str(BASE / "CollectibleOrbitOutline.java"), str(probe)], check=True)
    assets = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.CollectibleMeshProbe",
                    str(assets / "materialless_badge_tree.png"), str(assets / "materialless_badge_orbit.png")], check=True)
    view = (BASE / "SupporterSealView.java").read_text()
    assert "case TREE -> CollectibleTreeOutline.OUTLINE" in view
    assert "case ORBIT -> CollectibleOrbitOutline.OUTLINE" in view
    assert view.index("drawOrbit(canvas, orbitFar, false)") < view.index("drawFace(canvas, facing > 0)") < view.index("drawOrbit(canvas, orbitNear, true)")
    assert "drawSnowflakes(canvas, extent)" in view and "MaterialMotion.enabled()" in view
    assert 'appendGlyph("2027"' in view
    sheet = (BASE / "SupporterSheet.java").read_text()
    assert "collectibleOf(user.id, kind.displayId)" in sheet and "Collection preview" in sheet
    assert "showCollection(BaseFragment fragment)" in sheet
    drawable = (BASE / "SupporterSealDrawable.java").read_text()
    assert "seal.kind != kind" in drawable and "Kind.fromDisplayId(id)" in drawable

def test_tree_snow_emerges_from_projected_outline_and_lighting_is_dynamic():
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    assert "snowCount = count >= 90 ? 44 : count >= 50 ? 32 : 22" in view
    draw = java_block(view, "protected void onDraw(Canvas canvas)")
    assert draw.index("geometry.rotate(yaw, pitch)") < draw.index("drawSnowflakes(canvas, extent)")
    snow = java_block(view, "private void drawSnowflakes(Canvas canvas, float extent)")
    assert "geometry.project(outline[point * 2]" in snow
    assert "drift * nx / radius" in snow and "drift * ny / radius" in snow
    assert "ambientTime == 0" in snow
    assert "geometry.edgeLight" in draw
    face = java_block(view, "private void drawFace(Canvas canvas, boolean front)")
    assert "geometry.normalLight" in face and "paint.setColorFilter(null)" in face
    orbit = java_block(view, "private void drawOrbit(Canvas canvas, Path segment, boolean front)")
    assert "nearRingLight : farRingLight" in orbit and "setShader(null)" in orbit
