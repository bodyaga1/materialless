"""The PhotoViewer overlay owns its bottom system inset, not the profile behind it."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/PhotoViewer.java'


def test_viewer_window_and_navigation_backdrop(tmp_path):
    source = SOURCE.read_text()
    assert 'windowView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)' in source
    assert 'windowLayoutParams.setFitInsetsTypes(0);' in source
    assert 'containerView.setPadding(r.left, 0, r.right, bottom - bottomNavigationBarInset);' in source
    block = java_block(source, 'if (isVisible && insets.bottom > 0)')
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'ViewerInsetProbe.java'
    probe.write_text('''public class ViewerInsetProbe {
        boolean isVisible = true;
        int height = 2354;
        static class Insets {int bottom;}
        static class Paint {int alpha;void setAlpha(int a){alpha=a;}int getAlpha(){return alpha;}}
        static class Canvas {
            int[] rect;
            void drawRect(int left,int top,int right,int bottom,Paint paint){rect=new int[]{left,top,right,bottom,paint.alpha};}
        }
        Insets insets = new Insets();
        Paint blackPaint = new Paint(), backgroundDrawable = new Paint();
        int getMeasuredWidth(){return 1080;} int getMeasuredHeight(){return height;}
        void draw(Canvas canvas) {\n''' + block + '''\n}
        void check(int inset, int alpha, int... expected){
            insets.bottom=inset; backgroundDrawable.alpha=alpha;
            Canvas c=new Canvas(); draw(c);
            if(!java.util.Arrays.equals(expected.length==0?null:expected,c.rect)) throw new AssertionError(java.util.Arrays.toString(c.rect));
        }
        public static void main(String[] args){
            ViewerInsetProbe p=new ViewerInsetProbe();
            p.check(48,255,0,2306,1080,2354,255);
            p.check(96,128,0,2258,1080,2354,128);
            p.check(0,255);
            p.height=20;p.check(48,255,0,0,1080,20,255);
            p.isVisible=false;p.check(48,255);
        }
    }''')
    subprocess.run([javac, '-d', str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'ViewerInsetProbe'], check=True, timeout=30)
