"""The fluid transition uses the real geometry and keeps native popup input/navigation."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
POPUP = JAVA / 'org/telegram/ui/ActionBar/ActionBarPopupWindow.java'
GEOMETRY = JAVA / 'app/exteraless/appearance/LiquidMenuGeometry.java'


def test_contour_open_close_and_mirrored_anchor(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    harness = tmp_path / 'LiquidGeometryCheck.java'
    harness.write_text('''
import app.exteraless.appearance.LiquidMenuGeometry;
public class LiquidGeometryCheck {
    static void check(boolean yes) { if (!yes) throw new AssertionError(); }
    public static void main(String[] args) {
        final int n = LiquidMenuGeometry.POINTS;
        float[] right = new float[n*2], left = new float[n*2], reverse = new float[n*2];
        for (int step=0; step<=100; step++) {
            float p=step/100f;
            check(LiquidMenuGeometry.contour(p, 205, 31, 23, 8, 8, 228, 312, 23, right));
            check(LiquidMenuGeometry.contour(p, 31, 31, 23, 8, 8, 228, 312, 23, left));
            check(LiquidMenuGeometry.contour(p, 205, 31, 23, 8, 8, 228, 312, 23, reverse));
            double area=0;
            for(int i=0;i<n;i++) {
                int next=(i+1)%n, mirrored=(n/2-i+n)%n;
                check(Float.isFinite(right[2*i]) && Float.isFinite(right[2*i+1]));
                check(Math.abs(right[2*i]+left[2*mirrored]-236)<.25f);
                check(Math.abs(right[2*i+1]-left[2*mirrored+1])<.25f);
                check(right[2*i]==reverse[2*i] && right[2*i+1]==reverse[2*i+1]);
                check(right[2*i] >= -16 && right[2*i] <= 252 && right[2*i+1]>=-16 && right[2*i+1]<=336);
                area+=(double)right[2*i]*right[2*next+1]-(double)right[2*next]*right[2*i+1];
                if (step==0) check(Math.abs(Math.hypot(right[2*i]-205,right[2*i+1]-31)-23)<.2);
            }
            check(area>0);
        }
        check(LiquidMenuGeometry.rows(0)==0 && LiquidMenuGeometry.rows(.35f)==0 && LiquidMenuGeometry.rows(1)==1);
        check(LiquidMenuGeometry.icon(0)==1 && LiquidMenuGeometry.icon(.5f)==0);
        check(LiquidMenuGeometry.surface(0)==1 && LiquidMenuGeometry.surface(1)==0);
        check(!LiquidMenuGeometry.contour(.5f, 290, 31, 23, 8, 8, 228, 312, 23, right));
    }
}
''')
    subprocess.run(['javac', '-d', str(tmp_path), str(GEOMETRY), str(harness)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'LiquidGeometryCheck'], check=True)


def test_only_header_popups_opt_in_and_reversal_cleans_up():
    popup = POPUP.read_text()
    entry = (JAVA / 'org/telegram/ui/ActionBar/ActionBarMenuItem.java').read_text()
    assert 'setLiquidHeaderMorph(parentMenu != null && parentMenu.parentActionBar != null && container == popupLayout)' in entry
    reveal = java_block(popup, 'public void startAnimation(boolean fromStickersAlert)')
    assert 'MaterialMotion.expressive()' in reveal and 'liquidHeaderEnabled && replaceRevealAnchor' in reveal
    assert 'startLiquidHeaderReveal(viewGroup, content)' in reveal and 'startExpressiveHeaderReveal(viewGroup, content)' in reveal
    open_anim = java_block(popup, 'private void startLiquidHeaderReveal(')
    assert 'ValueAnimator.ofFloat(0f, 1f)' in open_anim and 'group.setScaleX(1f)' in open_anim and 'group.setScaleY(1f)' in open_anim
    assert 'if (!cancelled)' in open_anim and 'content.liquidMorph = null' in open_anim
    close = java_block(popup, 'public void dismiss(boolean animated)')
    assert 'windowAnimatorSet.cancel()' in close and 'ValueAnimator.ofFloat(liquidProgress, 0f)' in close
    assert close.count('clearLiquidMorph();') >= 2
    end = java_block(close, 'public void onAnimationEnd(Animator animation)')
    assert end.index('clearLiquidMorph();') < end.index('ActionBarPopupWindow.super.dismiss();')
    assert 'setOnDismissListener' in popup and 'restoreAnchor()' in popup
