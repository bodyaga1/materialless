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
    public static void main(String[] args) {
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
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.SealGeometryProbe"], check=True)


def test_native_seal_touch_and_verified_route():
    view = (BASE / "SupporterSealView.java").read_text()
    assert "geometry.project" in view and "drawFace(canvas, facing > 0)" in view
    assert "ACTION_MOVE" in view and "requestDisallowInterceptTouchEvent(true)" in view
    assert "stopMotion();" in view and "MaterialMotion.enabled()" in view
    controller = (BASE.parent.parent.parent / "com/exteragram/messenger/badges/BadgesController.java").read_text()
    assert "supporterOf(user.id)" in controller
    assert "verified.caption().equals(badge.getText())" in controller
    assert "SupporterSheet.show(fragment, user, verified)" in controller
