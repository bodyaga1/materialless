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
    assert "supporterOf(user.id)" in controller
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
    assert "opening ? 240 : ThreadLocalRandom.current().nextLong(2500, 5201)" in schedule
    spin = java_block(view, "private void startIdleTurn()")
    assert "idlePending = false" in spin and "returnPending || !canAutoRotate()" in spin
    assert "opening = false" in spin and "random.nextBoolean()" in spin
    assert "showcaseProgress(t)" in spin and "1f - progress" in spin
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
