"""Regression coverage for the three persisted header presets and their shared preview."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
HELPER = (JAVA / "app/exteraless/appearance/ChatHeaderUiHelper.java").read_text()
FEATURES = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
PICKER = (JAVA / "app/exteraless/appearance/HeaderStylePicker.java").read_text()
SETTINGS = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()


def test_picker_is_staged_and_uses_actual_rendering_roles():
    assert 'link("headerStyle"' in SETTINGS
    assert "HeaderStylePicker.create(" in SETTINGS
    assert "BuiltInFeatures.setInt(BuiltInFeatures.HEADER_STYLE, selected[0]);" in PICKER
    assert PICKER.index(".setPositiveButton(") < PICKER.index("BuiltInFeatures.setInt(")
    assert "for (int id = 0; id < 3; id++)" in PICKER
    for method in ("getEdgeMargin(style)", "getHeaderGap(style)",
                   "getHeaderButtonFillColor(provider, style)",
                   "getHeaderPositiveFillColor(provider, style)",
                   "getHeaderOutlineColor(provider, style)"):
        assert method in PICKER
    assert "LocaleController.isRTL" in PICKER
    for source in ("org/telegram/ui/ActionBar/ActionBar.java",
                   "org/telegram/ui/ActionBar/SimpleActionBar.java"):
        body = (JAVA / source).read_text()
        assert "ChatHeaderUiHelper.getHeaderButtonFillColor(" in body
        assert "ChatHeaderUiHelper.drawHeaderOutline(" in body
    assert "ChatHeaderUiHelper.getInputEdgeMargin()" in (
        JAVA / "org/telegram/ui/Components/chat/layouts/ChatActivityChannelButtonsLayout.java"
    ).read_text()


def test_geometry_and_preference_fallback(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    methods = "\n".join(java_block(HELPER, name) for name in (
        "public static int getHeaderStyle()", "public static boolean isSeparateButtonsStyle()",
        "public static int getInputEdgeMargin()", "public static int getInputGap()",
        "public static int getEdgeMargin()", "public static int getEdgeMargin(int style)",
        "public static int getLeftGap()", "public static int getRightGap()",
        "public static int getHeaderGap(int style)", "public static int getTitleInsetWithBackButton()",
    )).replace("app.exteraless.appearance.", "").replace("app.exteraless.features.", "")
    preference = java_block(FEATURES, "public static int headerStyle()")
    source = tmp_path / "HeaderPresetProbe.java"
    source.write_text("""
class HeaderPresetProbe {
    static double density=1;
    static class AndroidUtilities {static int dp(int d){return (int)Math.ceil(d*density);}}
    static boolean legacy=false;
    static boolean isMaterial3ChatHeaderStyle(){return legacy;}
    static class HeaderPlate {static boolean enabled(){return false;}}
    static class ApplicationLoader {static Object applicationContext=new Object();}
    static class BuiltInFeatures {
        static final String HEADER_STYLE="header_style";
        static Object stored=0; static boolean master=true;
        static boolean redesignsEnabled(){return master;}
        static int integer(String key,int fallback){return (Integer)stored;}
    """ + preference + """
    }
    """ + methods + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(double d : new double[]{.75,1,1.25,2,2.625,4}) {
            density=d;
            for(int style=0;style<3;style++){
                BuiltInFeatures.stored=style;
                int edge=AndroidUtilities.dp(21)/2, gap=AndroidUtilities.dp(25)/2;
                check(getHeaderStyle()==style);
                check(getInputEdgeMargin()==edge && getInputGap()==gap);
                check(getEdgeMargin()==(style==1?AndroidUtilities.dp(16):style==2?AndroidUtilities.dp(4):edge));
                check(getRightGap()==getLeftGap());
                check(getRightGap()==(style==0?gap:AndroidUtilities.dp(6)));
                check(getTitleInsetWithBackButton()==getEdgeMargin()+AndroidUtilities.dp(46)+getLeftGap());
                check(isSeparateButtonsStyle()==(style!=0));
            }
        }
        BuiltInFeatures.master=false;
        check(getHeaderStyle()==0 && !isSeparateButtonsStyle() && BuiltInFeatures.headerStyle()==2);
        BuiltInFeatures.master=true;
        check(getHeaderStyle()==2 && isSeparateButtonsStyle());
        for(Object malformed : new Object[]{-1,3,"2"}) {
            BuiltInFeatures.stored=malformed; check(getHeaderStyle()==0);
        }
        legacy=true; check(isSeparateButtonsStyle());
        ApplicationLoader.applicationContext=null; check(getHeaderStyle()==0);
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(source)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "HeaderPresetProbe"], check=True)
