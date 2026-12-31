"""Channel type editor uses the actual Material settings header and native save state."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
EDITOR = (UI / "ChatEditTypeActivity.java").read_text()
BAR = (UI / "ActionBar/SimpleActionBar.java").read_text()
BUTTON = (UI / "ActionBar/SimpleActionBarDoneButton.java").read_text()


def test_channel_type_entry_reuses_settings_header_and_native_save():
    owner = (UI / "ChatEditActivity.java").read_text()
    assert "typeCell.setOnClickListener(v -> {\n                    ChatEditTypeActivity fragment = new ChatEditTypeActivity" in owner
    assert "return RecyclerListView.materialSettingsEnabled();" in java_block(EDITOR, "protected boolean useMaterialSettingsHeaderContinuation()")
    create = java_block(EDITOR, "public View createView(Context context)")
    assert "simpleActionBar.createDoneButton(done_button, LocaleController.getString(R.string.Save))" in create
    assert "if (useMaterialSettingsHeaderContinuation()) {" in create
    assert "simpleActionBar.setFitTitlePlateToButtons(true);" in create
    assert "doneButton.useMaterialIconStyle();" in create
    assert "doneButton.isLoading()" in create and "processDone()" in create
    assert "doneButton.setActive(isPrivate || usernameTextView.length() > 0 || hasActiveLink(), true);" in EDITOR
    assert "doneButton.setLoading(loading, true);" in EDITOR
    assert "setContentDescription(text)" in BUTTON
    assert "final int color = drawsGlass() ? glassContentColor : contentColor" in BUTTON
    assert "glassContentColor = parentBar.getItemsColor(false)" in BUTTON
    assert "if (!drawsGlass())" in java_block(BUTTON, "protected void onDraw(")
    assert "Math.max(0, width - sideInset * 2)" in BAR
    assert "simpleActionBar.setTitleColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))" in EDITOR


def test_done_only_title_geometry_and_save_state(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    geometry = BAR[BAR.index("settingsTitleInset = solidEdge() + (hasBack ? dp(46)") : BAR.index("titleLayout.setSideInset(dp(10));")]
    geometry = geometry.replace("app.exteraless.appearance.", "")
    button_methods = "\n".join(java_block(BUTTON, method) for method in (
        "public void useIconShape()", "public void useMaterialIconStyle()", "public Shape getShape()",
        "private void onClick()", "float getVisibleFactor()", "float getTargetVisibleFactor()",
        "private int headerPreset()", "boolean drawsGlass()", "int getButtonWidth()",
    )).replace("app.exteraless.features.", "").replace("app.exteraless.appearance.", "")
    src = tmp_path / "HeaderProbe.java"
    src.write_text('''
class HeaderProbe {
    static double density=1;
    static int dp(int d) { return (int)Math.ceil(d*density); }
    static int solidEdge() { return dp(21)/2; }
    static class ChatHeaderUiHelper {
        static int getHeaderStyle(){return 0;}
        static int getLeftGap(){return dp(25)/2;}
        static int getRightGap(){return dp(25)/2;}
    }
    static class LocaleController { static String getString(int n){return "Speichern";} }
    static class R { static class string {static int Save=1;} }
    static class TextUtils {
        static boolean equals(CharSequence a, CharSequence b){return java.util.Objects.equals(a,b);}
        static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}
    }
    static class BuiltInFeatures {static boolean expressiveSettings(){return false;}}
    static class AndroidUtilities {static void shakeViewSpring(Object view,int n){}}
    static class Animator {
        boolean value=true;
        boolean getValue(){return value;}
        float getFloatValue(){return value?1:0;}
    }
    static class Parent {
        int clicks;
        boolean isSolidButtons(){return false;}
        void requestLayout(){}
        void onItemClick(int id){if(id!=1)throw new AssertionError(); clicks++;}
    }
    static class DoneButton {
        enum Style {ACCENT,GLASS}
        enum Shape {TEXT,ICON}
        Style style;
        Shape shape=Shape.TEXT;
        boolean materialIconStyle;
        int id=1;
        CharSequence text="Speichern";
        float textWidth=100;
        Animator activeAnimator=new Animator(), loadingAnimator=new Animator(), shownAnimator=new Animator();
        Parent parentBar=new Parent();
        DoneButton(Style s){style=s;loadingAnimator.value=false;shownAnimator.value=true;}
        void updateColors(){}
        void invalidate(){}
        void requestLayout(){}
        '''+button_methods+'''
    }
    DoneButton doneButton;
    int settingsTitleInset,settingsTitleRightInset;
    void measure(boolean hasBack,float menuWidth,float doneSpace){
        '''+geometry+'''
    }
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        HeaderProbe p=new HeaderProbe();
        for(DoneButton.Style style:DoneButton.Style.values()) {
            DoneButton b=p.doneButton=new DoneButton(style);
            check(b.getShape()==DoneButton.Shape.TEXT);
            check(b.drawsGlass()==(style==DoneButton.Style.GLASS));
            b.useMaterialIconStyle();
            check(b.getShape()==DoneButton.Shape.ICON && b.drawsGlass());
            for(double scale:new double[]{1,1.25,2,3.5}) {
                density=scale;
                for(boolean active:new boolean[]{false,true}) {
                    b.activeAnimator.value=active;
                    for(boolean loading:new boolean[]{false,true}) {
                        b.loadingAnimator.value=loading;
                        p.measure(true,0,(b.getButtonWidth()+dp(12))*b.getTargetVisibleFactor());
                        check(p.settingsTitleInset==p.settingsTitleRightInset);
                        check(p.settingsTitleInset-solidEdge()-dp(46)==ChatHeaderUiHelper.getLeftGap());
                        for(int width:new int[]{240,320,400,720}) {
                            int left=p.settingsTitleInset,right=dp(width)-p.settingsTitleRightInset;
                            check(left<right && left+right==dp(width)); // centered even under RTL
                            check(Math.max(0,right-left-2*dp(10))<=right-left);
                        }
                    }
                }
            }
            b.activeAnimator.value=false; b.loadingAnimator.value=false; b.onClick(); check(b.parentBar.clicks==0);
            b.activeAnimator.value=true; b.loadingAnimator.value=true; b.onClick(); check(b.parentBar.clicks==0);
            b.loadingAnimator.value=false; b.onClick(); check(b.parentBar.clicks==1);
                b.shownAnimator.value=false; b.onClick(); check(b.parentBar.clicks==1 && b.getTargetVisibleFactor()==0f);
        }
        // Fit-to-buttons for ordinary menu headers retains the existing separate geometry.
        density=1; p.doneButton=null; p.measure(true,48,0);
        check(p.settingsTitleInset==10+46+12 && p.settingsTitleRightInset==10+48-6+12);
    }
}
''')
    subprocess.run([javac, str(src)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "HeaderProbe"], check=True, timeout=30)
