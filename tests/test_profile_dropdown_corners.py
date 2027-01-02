"""Profile dropdown uses physical bottom corners and restores its previous outline."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CORNERS = (ROOT / "app/exteraless/appearance/ProfileDropdownCorners.java").read_text()


def test_physical_bottom_radii_and_cleanup(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    production = CORNERS[CORNERS.index("public final class ProfileDropdownCorners"):].replace(
        "public final class ProfileDropdownCorners", "static final class ProfileDropdownCorners", 1)
    source = f"""
    class Probe {{
        static class Build {{
            static class VERSION {{static int SDK_INT=37;}}
            static class VERSION_CODES {{static int S=31;}}
        }}
        static class AndroidUtilities {{static int dp(int d){{return d;}}}}
        static class RectF {{void set(float a,float b,float c,float d){{}}}}
        static class Path {{
            enum Direction {{CW}}
            float[] values;
            void rewind(){{}}
            void addRoundRect(RectF r,float[] radii,Direction d){{values=radii.clone();}}
        }}
        static class Outline {{
            float[] radii;int top;float radius;
            void setPath(Path path){{radii=path.values;}}
            void setRoundRect(int l,int t,int r,int b,float f){{top=t;radius=f;}}
        }}
        static abstract class ViewOutlineProvider {{abstract void getOutline(View v,Outline o);}}
        static class RoundedCorner {{
            static int POSITION_BOTTOM_RIGHT=2,POSITION_BOTTOM_LEFT=3;
            int value;RoundedCorner(int v){{value=v;}}int getRadius(){{return value;}}
        }}
        static class WindowInsets {{
            RoundedCorner left=new RoundedCorner(42),right=new RoundedCorner(36);
            RoundedCorner getRoundedCorner(int pos){{return pos==3?left:right;}}
        }}
        static class View {{
            int width=400,height=800;
            ViewOutlineProvider provider;boolean clip;WindowInsets insets=new WindowInsets();
            int getWidth(){{return width;}}int getHeight(){{return height;}}
            ViewOutlineProvider getOutlineProvider(){{return provider;}}
            void setOutlineProvider(ViewOutlineProvider p){{provider=p;}}
            boolean getClipToOutline(){{return clip;}}void setClipToOutline(boolean c){{clip=c;}}
            WindowInsets getRootWindowInsets(){{return insets;}}
        }}
        {production}
        static void check(boolean b){{if(!b)throw new AssertionError();}}
        public static void main(String[] args){{
            View v=new View();ViewOutlineProvider old=new ViewOutlineProvider(){{void getOutline(View v,Outline o){{}}}};
            v.provider=old;v.clip=false;
            ProfileDropdownCorners c=new ProfileDropdownCorners(v);Outline o=new Outline();
            check(v.clip&&v.provider==c);c.getOutline(v,o);
            check(java.util.Arrays.equals(o.radii,new float[]{{0,0,0,0,36,36,42,42}}));
            v.width=40;c.getOutline(v,o);check(o.radii[4]==20&&o.radii[6]==20);
            c.clear();check(v.provider==old&&!v.clip);
            v.width=400;v.insets.left=null;v.insets.right=null;
            c=new ProfileDropdownCorners(v);c.getOutline(v,o);check(o.radii[4]==0&&o.radii[6]==0);c.clear();
            Build.VERSION.SDK_INT=31;v.insets=new WindowInsets();
            c=new ProfileDropdownCorners(v);c.getOutline(v,o);check(o.top==-42&&o.radius==42);c.clear();
            Build.VERSION.SDK_INT=30;v.clip=true;c=new ProfileDropdownCorners(v);
            c.getOutline(v,o);check(o.top==-24&&o.radius==24);c.clear();check(v.provider==old&&v.clip);
        }}
    }}
    """
    f = tmp_path / "Probe.java"
    f.write_text(source)
    subprocess.run(["javac", str(f)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "Probe"], check=True, timeout=30)


def test_close_button_and_gesture_use_same_clipping():
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    layout = (ROOT / "org/telegram/ui/ActionBar/ActionBarLayout.java").read_text()
    dropdown = java_block(profile, "private AnimatorSet animateProfileDropdown(")
    assert "corners = isOpen ? null" in dropdown
    assert "new app.exteraless.appearance.ProfileDropdownCorners(panel)" in dropdown
    assert "if (corners != null) corners.clear();" in dropdown
    assert "panel.setAlpha(originalAlpha * app.exteraless.appearance.ProfileDropdownMotion.alpha(value))" in java_block(dropdown, "if (isOpen) {")
    gesture = java_block(layout, "private void applyProfileBackProgress(float progress)")
    assert "containerView.setAlpha(1f)" in gesture
    assert "profileBackMotion.update(visible)" in gesture
    assert "profileBackCorners = new ProfileDropdownCorners(containerView)" in layout
    end = java_block(layout, "private void onSlideAnimationEnd(")
    assert "profileBackCorners.clear()" in end and "profileBackCorners = null" in end
