"""Count actual MainTabs fade invalidations, including explicit theme refresh."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
def test_fade_color_changes_invalidate_once_and_explicit_refresh_survives(tmp_path):
    tabs = (JAVA / "org/telegram/ui/MainTabsActivity.java").read_text(encoding="utf-8")
    source = (JAVA / "org/telegram/utils/glass/source/GlassSourceColor.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(tabs, signature) for signature in (
        "private void blur3_updateFadeColors()", "private void blur3_updateColors()"))
    color = "\n".join(java_block(source, signature) for signature in (
        "public void setColor(int color)", "public int getColor()"))
    harness = """
class MainTabsFadeProbe {
    static class Paint { int color,writes; void setColor(int c){color=c;writes++;} }
    static class GlassSourceColor {
        final Paint paint=new Paint(); int color;
        COLOR_SOURCE
    }
    static class View { int invalidations,colorUpdates; void invalidate(){invalidations++;} void updateColors(){colorUpdates++;} }
    static class GlassTabView extends View { void updateColorsLottie(){colorUpdates++;} }
    final GlassSourceColor iBlur3SourceColor=new GlassSourceColor();
    View fadeView=new View(),tabsViewBackground=new View(),tabsView=new View();
    GlassTabView[] tabs={new GlassTabView(),new GlassTabView()};
    int color,blurUpdates;
    int getEstBackgroundColor(){return color;}
    void blur3_invalidateBlur(){blurUpdates++;}
    METHODS
    static void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    public static void main(String[] args){
        MainTabsFadeProbe x=new MainTabsFadeProbe();
        x.color=0xff1a1718;
        x.blur3_updateFadeColors();
        check(x.fadeView.invalidations==1&&x.iBlur3SourceColor.getColor()==x.color,"initial color not applied");
        int before=x.fadeView.invalidations;
        for(int i=0;i<10000;i++)x.blur3_updateFadeColors();
        check(x.fadeView.invalidations==before,"unchanged frames added "+(x.fadeView.invalidations-before)+" invalidations");
        check(x.iBlur3SourceColor.paint.writes==1,"same color mutated Paint");
        for(int i=0;i<10000;i++){
            x.color=0xff000000|i;
            x.blur3_updateFadeColors();
            check(x.fadeView.invalidations==before+i+1,"real color change suppressed");
            check(x.iBlur3SourceColor.getColor()==x.color&&x.iBlur3SourceColor.paint.color==x.color,"stale fade color");
        }
        // Resume/theme refresh must still refresh drawables, including when RGB doesn't change.
        before=x.fadeView.invalidations;
        x.blur3_updateColors();
        check(x.fadeView.invalidations>before,"explicit refresh lost");
        check(x.blurUpdates==1&&x.tabsViewBackground.colorUpdates==1&&x.tabsView.invalidations==1,"explicit theme refresh incomplete");
        check(x.tabs[0].colorUpdates==1&&x.tabs[1].colorUpdates==1,"explicit Lottie refresh lost");
        x.fadeView=null;x.color=0xffaabccc;x.blur3_updateFadeColors();
        check(x.iBlur3SourceColor.getColor()==x.color,"no fade view prevented source update");
    }
}
""".replace("COLOR_SOURCE", color).replace("METHODS", methods)
    java = tmp_path / "MainTabsFadeProbe.java"
    java.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", str(java)], check=True, capture_output=True, text=True)
    subprocess.run(["java", "-cp", str(tmp_path), "MainTabsFadeProbe"], check=True, capture_output=True, text=True)
