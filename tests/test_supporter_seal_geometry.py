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
        // Both material highlights respond to angle; the glaze has a broader lobe than metal.
        g.rotate(0, 0);
        float treeSpec = g.normalSpecular(0,0,1,8);
        float orbitSpec = g.normalSpecular(0,0,1,20);
        require(treeSpec > orbitSpec && orbitSpec > .1f && treeSpec <= 1f);
        g.rotate(90, 0);
        require(g.normalSpecular(0,0,1,8) < orbitSpec);
        g.rotate(180, 0);
        require(Math.abs(g.normalSpecular(0,0,-1,8) - treeSpec) < .001f);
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
    assert "SupporterSealGeometry.StarField" in view
    assert "stars.advance(dt, ambientSpeed, geometry, outline)" in view and "? .20f : 1f" in view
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
    assert "opening ? 160 : continuousShowcase ? 16" in schedule
    assert "ThreadLocalRandom.current().nextLong(2500, 5201)" in schedule
    spin = java_block(view, "private void startIdleTurn()")
    assert "idlePending = false" in spin and "returnPending || !canAutoRotate()" in spin
    assert "opening = false" in spin and "random.nextBoolean()" in spin
    assert "showcaseYaw(style, t, direction)" in spin and "showcasePitch(style, t, tilt)" in spin
    assert "if (intro)" in spin and "SupporterSealGeometry.TURN" in spin
    assert "pick >= lastShowcase ? pick + 1 : pick" in spin
    assert "SupporterSealGeometry.CLASSIC_SHOWCASE_COUNT : SupporterSealGeometry.SHOWCASE_COUNT" in spin
    assert "random.nextInt(styleCount - 1)" in spin
    assert "automaticMotion = true" in spin
    assert "if (!canAutoRotate())" in spin and "stopMotion()" in spin
    end = java_block(spin, "public void onAnimationEnd(Animator animation)")
    assert "if (automaticMotion && motion == animation)" in end
    assert "motion = null" in end and "maybeScheduleIdleTurn()" in end
    stop = java_block(view, "private void stopMotion()")
    assert stop.index("automaticMotion = false") < stop.index("motion.cancel()")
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
    prepare = (java_block(view, "private void prepareEngraving(float w, float h)")
               + java_block(view, "private void appendGlyph(String text, float w, float cy, float textSize, float maxWidth)")
               + java_block(view, "private void appendGlyphAt(String text, float cx, float cy, float textSize, float maxWidth)"))
    guitar = (BASE / "CollectibleGuitarOutline.java").read_text().replace("package app.exteraless.badges;", "").replace("final class CollectibleGuitarOutline", "static final class CollectibleGuitarOutline")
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
    static final class SupporterBadge { enum Kind { SUPPORTER, TREE, ORBIT, GUITAR_YUI, GUITAR_MIO, GUITAR_AZUSA, PIONEER, SUPPORTER_SILVER, SUPPORTER_GOLD, SUPPORTER_DIAMOND } }
    SupporterBadge.Kind kind = SupporterBadge.Kind.SUPPORTER;
    String number;
''' + guitar + prepare + r'''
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
        SupporterBadge.Kind[] types = {SupporterBadge.Kind.GUITAR_YUI, SupporterBadge.Kind.GUITAR_MIO, SupporterBadge.Kind.GUITAR_AZUSA};
        float[][] anchors = {CollectibleGuitarOutline.YUI_ENGRAVING, CollectibleGuitarOutline.MIO_ENGRAVING, CollectibleGuitarOutline.AZUSA_ENGRAVING};
        for (int i=0;i<types.length;i++) {
            for (String label:new String[]{"#0001","#999999999"}) {
                EngravingProbe g = new EngravingProbe();g.kind=types[i];g.number=label;g.prepareEngraving(512,512);
                Rectangle2D b=g.engraving.area.getBounds2D();
                require(Math.abs(b.getCenterX()-512*anchors[i][0])<.02,"guitar serial left body");
                require(Math.abs(b.getCenterY()-512*anchors[i][1])<.02,"guitar serial vertical drift");
                require(b.getWidth()<=512*anchors[i][2]+1,"guitar serial exceeds mount");
                inside(g.engraving,g.engravingShadow);inside(g.engraving,g.engravingHighlight);
            }
        }
        // Every supporter tier is a unique numbered, deeply inset seal.
        for (SupporterBadge.Kind tier : new SupporterBadge.Kind[]{SupporterBadge.Kind.SUPPORTER_SILVER,SupporterBadge.Kind.SUPPORTER_GOLD,SupporterBadge.Kind.SUPPORTER_DIAMOND}) {
            for(String label : new String[]{"#0000","#999999999"}) {
                EngravingProbe probe = new EngravingProbe();
                probe.kind=tier;probe.number=label;probe.prepareEngraving(512,512);
                Rectangle2D b=probe.engraving.area.getBounds2D();
                require(Math.abs(b.getCenterX()-256)<.01 && Math.abs(b.getCenterY()-256)<.01,"tier engraving not centered");
                require(b.getWidth()<=512*.41+1,"tier engraving exceeds well");
                inside(probe.engraving,probe.engravingShadow);inside(probe.engraving,probe.engravingHighlight);
                Area floor=new Area(probe.engraving.area);floor.subtract(probe.engravingShadow.area);floor.subtract(probe.engravingHighlight.area);
                require(!floor.isEmpty(),"tier floor vanished");
            }
        }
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
        check(args[2],SupporterSealGeometry.OUTLINE);
        check(args[3],SupporterSealGeometry.OUTLINE);
        check(args[4],SupporterSealGeometry.OUTLINE);
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"),
                    str(BASE / "CollectibleTreeOutline.java"), str(BASE / "CollectibleOrbitOutline.java"), str(probe)], check=True)
    assets = ROOT / "TMessagesProj/src/main/res/drawable-nodpi"
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.CollectibleMeshProbe",
                    str(assets / "materialless_badge_tree.png"), str(assets / "materialless_badge_orbit.png"),
                    str(assets / "materialless_badge_supporter_gold.png"), str(assets / "materialless_badge_supporter_diamond.png"),
                    str(assets / "materialless_badge_supporter_silver.png")], check=True)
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
    assert "snowSteadyCount = miniature ? (count >= 90 ? 22 : count >= 50 ? 16 : 12)" in view
    assert ": count >= 90 ? 72 : count >= 50 ? 52 : 32" in view
    assert "snowCount = snowSteadyCount +" in view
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


def test_tree_snow_clock_runs_at_rest_and_flakes_leave_the_mesh(tmp_path):
    """Exercise the actual frame clock and snow draw code, including idle frames."""
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    methods = "\n".join(java_block(view, signature) for signature in (
        "private void resetAmbient()", "private void updateAmbient()", "private void drawSnowflakes(Canvas canvas, float extent)"
    ))
    probe = tmp_path / "SnowClockProbe.java"
    probe.write_text(r'''
package app.exteraless.badges;
import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import java.awt.geom.Path2D;

public class SnowClockProbe {
    static final class android { static final class os { static final class SystemClock {
        static long now = 100;
        static long elapsedRealtime() { return now; }
    }}}
    static final class LiteMode {
        static final int FLAG_PARTICLES = 1;
        static boolean on = true;
        static boolean isEnabled(int ignored) { return on; }
    }
    static final class SupporterBadge { enum Kind { SUPPORTER, TREE, ORBIT } }
    static final class Paint {
        enum Style { STROKE, FILL }
        enum Cap { ROUND }
        int alpha;
        void setStyle(Style ignored) {}
        void setStrokeCap(Cap ignored) {}
        void setStrokeWidth(float ignored) {}
        void setColor(int ignored) {}
        void setAlpha(int value) { alpha = value; }
    }
    static final class Canvas {
        final Path2D.Float contour;
        int visible;
        float firstX, firstY;
        boolean first = true;
        Canvas(Path2D.Float contour) { this.contour = contour; }
        void point(float x, float y, Paint paint) {
            if (first) { first = false; firstX = x; firstY = y; }
            if (paint.alpha >= 80 && !contour.contains(x, y)) visible++;
        }
        void drawCircle(float x,float y,float r,Paint paint) { point(x,y,paint); }
        void drawLine(float x,float y,float ex,float ey,Paint paint) { point((x+ex)/2,(y+ey)/2,paint); }
    }
    static final class Motion { boolean isRunning() { return true; } }
    final SupporterBadge.Kind kind = SupporterBadge.Kind.TREE;
    final float[] outline = CollectibleTreeOutline.OUTLINE;
    final int N = outline.length/2, snowSteadyCount = 44, snowCount = 96;
    final float[] snowOrigins = new float[snowCount*3], snowAge = new float[snowCount];
    final float[] Z = {SupporterSealGeometry.HALF_DEPTH,.065f,-.065f,-SupporterSealGeometry.HALF_DEPTH};
    final SupporterSealGeometry geometry = new SupporterSealGeometry();
    final SupporterSealGeometry.StarField stars = null;
    static final class CollectibleModelFrames { void suspend() {} }
    final CollectibleModelFrames collectibleFrames = null; // ordinary tree has no model decoder
    boolean automaticMotion, thumbnailOnly, dragging;
    final Paint ambientPaint = new Paint();
    long ambientTime;
    float ambientPhase, ambientElapsed, ambientSpeed = 1f;
    boolean visible = true;
    Object velocity;
    Motion motion;
    int requests;
    boolean ambientVisible() { return visible; }
    void postInvalidateOnAnimation() { requests++; }
    void postInvalidateDelayed(long delay) { requests++; }
    float dp(float value) { return value; }
    int getWidth() { return 240; }
    int getHeight() { return 240; }
''' + methods + r'''
    static void require(boolean value,String why) { if(!value) throw new AssertionError(why); }
    Canvas frame(Path2D.Float contour) {
        android.os.SystemClock.now += 16;
        updateAmbient();
        Canvas canvas = new Canvas(contour);
        drawSnowflakes(canvas,240);
        return canvas;
    }
    public static void main(String[] args) {
        SnowClockProbe p = new SnowClockProbe();
        p.resetAmbient();
        p.geometry.rotate(0,0);
        Path2D.Float path = new Path2D.Float();
        float[] point = new float[3];
        for (int i=0;i<p.N;i++) {
            p.geometry.project(p.outline[i*2],p.outline[i*2+1],p.Z[0],point,0);
            float x=120+240*.37f*point[0], y=120+240*.37f*point[1];
            if (i==0) path.moveTo(x,y); else path.lineTo(x,y);
        }
        path.closePath();
        Canvas first = p.frame(path);
        Canvas second = p.frame(path);
        require(first.visible > 20 && second.visible > 20,"flakes covered by still front face");
        require(p.requests==2 && p.ambientPhase>0,"idle clock stops requesting frames");
        require(first.firstX!=second.firstX || first.firstY!=second.firstY,"idle flakes do not move");
        float oldOrigin = p.snowOrigins[0];
        p.velocity = new Object();
        p.geometry.rotate(60,0);
        for(int i=0;i<60;i++) p.frame(path);
        require(p.snowOrigins[0]==oldOrigin,"live flakes rotate with tree");
        require(p.ambientSpeed<.25f && p.ambientSpeed>=.20f,"interaction did not slow");
        p.velocity = null;
        for(int i=0;i<60;i++) p.frame(path);
        require(p.ambientSpeed>.95f,"idle speed did not resume");
        p.visible=false;
        int previous=p.requests;
        Canvas offscreen = p.frame(path);
        require(p.ambientTime==0 && p.requests==previous && offscreen.first,"hidden snow keeps running");
        p.visible=true;
        LiteMode.on=false;
        p.frame(path);
        require(p.ambientTime==0 && p.requests==previous,"Lite Mode ignored");
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"),
                    str(BASE / "CollectibleTreeOutline.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.SnowClockProbe"], check=True)


def test_star_field_opening_burst_directions_and_slowdown(tmp_path):
    """Run the exact production particle simulation without Android/Canvas."""
    probe = tmp_path / "StarFieldProbe.java"
    probe.write_text(r'''
package app.exteraless.badges;
import java.util.ArrayList;
import java.util.HashSet;
public class StarFieldProbe {
    static void require(boolean value,String why) { if(!value) throw new AssertionError(why); }
    static int visible(SupporterSealGeometry.StarField field) {
        int count=0;
        for(var star:field.stars) if(star.opacity()>.10f)count++;
        return count;
    }
    static void step(SupporterSealGeometry.StarField field, SupporterSealGeometry geometry, int ms, float speed) {
        for(int i=0;i<ms;i+=16)field.advance(Math.min(16,ms-i),speed,geometry,SupporterSealGeometry.OUTLINE);
    }
    public static void main(String[] args) {
        SupporterSealGeometry geometry=new SupporterSealGeometry();
        geometry.rotate(0,0);
        for(int[] counts : new int[][]{{44,60},{76,100},{110,150}}) {
            var field=new SupporterSealGeometry.StarField(counts[0],counts[1]);
            field.reset(2398);
            field.advance(0f,1f,geometry,SupporterSealGeometry.OUTLINE);
            require(visible(field)>counts[0]*1.3f,"first rendered frame was empty");
            int visibleOutside=0;
            for(var star:field.stars) {
                if(star.opacity()<.20f) continue;
                float r=star.radius();
                float x=(star.originRadius+(r-star.originRadius)*1.6f*1.25f)*(float)Math.cos(star.angle());
                float y=r*(float)Math.sin(star.angle());
                if (Math.abs(x)<.78f && Math.abs(y)<.48f && Math.hypot(x,y)>.39f) visibleOutside++;
            }
            require(visibleOutside>=counts[0]*.45f,"not enough first-frame particles outside the seal: "+visibleOutside);
            step(field,geometry,320,1f);
            int intro=visible(field);
            require(intro>counts[0]*1.3f,"opening not dense enough on visible sheet: "+intro);
            var active=new HashSet<Integer>();
            for(var star:field.stars)if(star.opacity()>.10f){
                active.add(star.flow);
                require(Float.isFinite(star.radius())&&Float.isFinite(star.angle()),"invalid motion");
                float before=star.startAngle, after=star.angle();
                if(star.flow==SupporterSealGeometry.StarField.CLOCKWISE)require(after>before,"clockwise wrong");
                if(star.flow==SupporterSealGeometry.StarField.COUNTERCLOCKWISE)require(after<before,"counterclockwise wrong");
                require(star.radius()>star.originRadius,"star doesn't travel outward");
            }
            require(active.size()==4,"missing variation");
            var slower=new SupporterSealGeometry.StarField(counts[0],counts[1]);
            slower.reset(2398);
            step(slower,geometry,320,1f);
            int tracked=0;
            while(field.stars[tracked].age > .85f) tracked++;
            float oldAge=slower.stars[tracked].age, beforeAge=field.stars[tracked].age;
            float origin=field.stars[tracked].originRadius, direction=field.stars[tracked].startAngle;
            geometry.rotate(60,20);
            step(slower,geometry,80,.20f);
            step(field,geometry,80,1f);
            require(field.stars[tracked].age-beforeAge > 4f*(slower.stars[tracked].age-oldAge),"manual speed does not affect particles");
            require(field.stars[tracked].originRadius==origin&&field.stars[tracked].startAngle==direction,"already emitted stars move with model");
            step(field,geometry,2500,1f);
            int steady=visible(field);
            require(steady>0 && steady<=counts[0] && steady<intro,"opening failed to settle to calm field");
            for(int i=counts[0];i<field.stars.length;i++)require(field.stars[i].finished,"burst particle respawned");
            step(field,geometry,12000,1f);
            require(visible(field)>0&&visible(field)<=counts[0],"steady count not bounded/live");
            field.reset(2398);
            step(field,geometry,320,1f);
            require(visible(field)>counts[0]*1.3f,"opening burst missing after reopening");
        }
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.StarFieldProbe"], check=True)
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    update = java_block(view, "private void updateAmbient()")
    assert "ambientVisible()" in update and "LiteMode.FLAG_PARTICLES" in update
    assert "&& !automaticMotion ? .20f : 1f" in update
    assert "ambientTime == 0 ? 0f" in update
    assert "postInvalidateOnAnimation()" in update
    draw = java_block(view, "private void drawParticles(Canvas canvas)")
    assert "star.opacity()" in draw and "star.radius()" in draw and "star.angle()" in draw
    assert "starGlyph" in draw and "setAlpha(255)" in draw


def test_sheet_translation_wakes_particle_clock_without_touch(tmp_path):
    """The first recorded child draw can occur while the sheet is offscreen."""
    from java_source import java_block
    view = (BASE / "SupporterSealView.java").read_text()
    wake = java_block(view, "private void wakeAmbient()")
    attach = java_block(view, "protected void onAttachedToWindow()")
    detach = java_block(view, "protected void onDetachedFromWindow()")
    assert "addOnPreDrawListener(ambientWakeup)" in attach
    assert "removeOnPreDrawListener(ambientWakeup)" in detach
    assert "wakeAmbient();" in view and "ViewTreeObserver.OnPreDrawListener" in view
    probe = tmp_path / "AmbientWakeProbe.java"
    probe.write_text("""
class AmbientWakeProbe {
 static class SupporterBadge { enum Kind { SUPPORTER, TREE, ORBIT } }
 static class LiteMode { static final int FLAG_PARTICLES=1;static boolean enabled=true;
     static boolean isEnabled(int f){return enabled;} }
 SupporterBadge.Kind kind=SupporterBadge.Kind.SUPPORTER;
 Object collectibleFrames;
 boolean visible, thumbnailOnly; int invalidates,idles,resets;long ambientTime;
 boolean ambientVisible(){return visible;}
 void invalidate(){invalidates++;}
 void maybeScheduleIdleTurn(){idles++;}
 void resetAmbient(){resets++;ambientTime=0;}
 WAKE
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
  AmbientWakeProbe p=new AmbientWakeProbe();
  // First sheet frame is still outside its viewport.
  p.wakeAmbient();check(p.invalidates==0&&p.idles==0);
  // Parent translation reveals the view with no touch or child draw.
  p.visible=true;p.wakeAmbient();check(p.invalidates==1&&p.idles==1);
  p.ambientTime=1;p.wakeAmbient();check(p.invalidates==1);
  p.visible=false;p.wakeAmbient();check(p.resets==1&&p.ambientTime==0);
  p.visible=true;p.wakeAmbient();check(p.invalidates==2);
  LiteMode.enabled=false;p.wakeAmbient();check(p.invalidates==2);
  p.kind=SupporterBadge.Kind.ORBIT;p.wakeAmbient();check(p.invalidates==3);
  p.thumbnailOnly=true;p.wakeAmbient();check(p.invalidates==3);
  LiteMode.enabled=true;p.wakeAmbient();check(p.invalidates==4);
  LiteMode.enabled=false;p.kind=SupporterBadge.Kind.SUPPORTER;p.thumbnailOnly=false;
  p.collectibleFrames=new Object();p.wakeAmbient();check(p.invalidates==5);
 }
}
""".replace("WAKE", wake))
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)],check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AmbientWakeProbe"],check=True)
