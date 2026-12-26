"""Measured layout policies and native accessibility guardrails."""
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

BASE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/onboarding"

def test_measured_viewport_policy(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    footer = java_block(source, "private static boolean canPinFooter(")
    preview = java_block(source, "private static boolean canPinPreview(")
    art = java_block(source, "private static boolean shouldPutWelcomeArtBeforeActions(")
    harness = """
public class ViewportHarness {
    static int dp(int d) { return d; }
    static void expect(boolean b) { if (!b) throw new AssertionError(); }
""" + footer + "\n" + preview + "\n" + art + """
    public static void main(String[] args) {
        expect(!canPinFooter(320, 900, 140, 1));
        expect(!canPinFooter(520, 360, 140, 1));
        expect(!canPinFooter(420, 800, 140, 2));
        expect(!canPinFooter(420, 620, 280, 1));
        expect(canPinFooter(420, 700, 140, 1.15f));
        expect(!canPinPreview(420, 700, 140));
        expect(!canPinPreview(420, 800, 230));
        expect(canPinPreview(420, 820, 140));
        expect(shouldPutWelcomeArtBeforeActions(720, 1));
        expect(shouldPutWelcomeArtBeforeActions(550, 1.15f));
        expect(!shouldPutWelcomeArtBeforeActions(480, 1));
        expect(!shouldPutWelcomeArtBeforeActions(360, 1));
        expect(!shouldPutWelcomeArtBeforeActions(820, 2));
        expect(canPinFooter(340, 570, 210, 1.25f));
        expect(!canPinFooter(339, 570, 210, 1.25f));
        expect(!canPinFooter(340, 569, 209, 1.25f));
        expect(!canPinFooter(340, 570, 211, 1.25f));
        expect(!canPinFooter(340, 570, 210, Math.nextUp(1.25f)));
        expect(canPinPreview(360, 760, 180));
        expect(!canPinPreview(359, 760, 180));
        expect(!canPinPreview(360, 759, 179));
        expect(!canPinPreview(360, 760, 181));
    }
}
"""
    java = tmp_path / "ViewportHarness.java"
    java.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "ViewportHarness"], check=True)

def test_single_scroll_fallback_and_accessible_preview():
    host = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    prefs = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    assert "screen.getHeight() - screen.getPaddingTop() - screen.getPaddingBottom()" in host
    assert "scrollContent.addView(header" in host and "scrollContent.addView(footer" in host
    assert "scrollContent.indexOfChild(welcomeArt)" in host
    adapt = java_block(host, "private void adaptToWindow()")
    assert "int jumpVisibility = !pinFooter && page != WELCOME ? View.VISIBLE : View.GONE" in adapt
    assert "jumpToActions.setVisibility(jumpVisibility)" in adapt
    assert "previewPinned = pinPreview" in host and "body.setAccessibilityPaneTitle" in host
    assert "quickPreviewLink.setVisibility(pinned" in prefs
    assert "advancedPreviewLink = previewReturn" in prefs
    assert "toggle.setMinHeight(dp(48))" in prefs
    preview_return = java_block(prefs, "private TextView previewReturn(")
    assert "isPreviewReturnSource(v)" in preview_return and "previewReturnCallback.accept(v)" in preview_return
    assert "ACTION_ACCESSIBILITY_FOCUS" not in preview_return, "only the current host can reveal/focus the live destination"
    reveal = java_block(host, "private void performShortcutReveal(")
    assert "manager.isTouchExplorationEnabled()" in reveal and "ACTION_ACCESSIBILITY_FOCUS" in reveal
    assert reveal.rindex("shortcutLeadingVisible(destination, leading)") < reveal.index("ACTION_ACCESSIBILITY_FOCUS")
    assert "updateJumpToActionsEnabled();" in adapt
    assert "updateJumpToActionsEnabled();" in java_block(host, "private void updateChrome()")
    assert "text.setContentDescription(title)" in prefs and "info.setChecked(host.isSelected())" in prefs


def test_preview_panel_moves_without_recreation_or_control_loss(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source=(BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    relocate=java_block(source,"public View placePreview(boolean pinned)").replace("android.view.ViewGroup", "ViewGroup")
    sizing = "\n".join(java_block(source, name) for name in (
        "private static int inlinePreviewArtworkHeight(",
        "boolean needsInlinePreviewViewport(",
        "public void setInlinePreviewViewport(",
        "private void setPreviewArtworkHeight(",
    ))
    constants = next(line for line in source.splitlines() if "private static final int PREVIEW_INLINE_DP" in line)
    fixture="""
import java.util.ArrayList;
public class PreviewParentHarness {
    // PREVIEW_SIZE
    static int dp(int d){return d;}
    static void expect(boolean v,String label){if(!v)throw new AssertionError(label);}
    static class View {
        static final int VISIBLE=0,GONE=8;int visibility=VISIBLE;ViewGroup parent;LinearLayout.LayoutParams params;
        ViewGroup getParent(){return parent;}LinearLayout.LayoutParams getLayoutParams(){return params;}
        void setVisibility(int value){visibility=value;}void setLayoutParams(LinearLayout.LayoutParams p){params=p;}
    }
    static class ViewGroup extends View {
        final ArrayList<View> children=new ArrayList<>();
        void removeView(View view){expect(children.remove(view),"remove exact present view");view.parent=null;}
        void addView(View view,int index,LinearLayout.LayoutParams p){expect(view.parent==null,"no duplicate view parenting");children.add(index,view);view.parent=this;view.params=p;}
    }
    static class LinearLayout extends ViewGroup {static class LayoutParams{int width,height;LayoutParams(int w,int h){width=w;height=h;}}}
    final LinearLayout root=new LinearLayout(),previewPanel=new LinearLayout(),slot=new LinearLayout();
    final View preview=new View(),quickPreviewLink=new View(),advancedPreviewLink=new View();
    final View firstControl=new View(),lastControl=new View();
    PreviewParentHarness(){previewPanel.addView(preview,0,new LinearLayout.LayoutParams(-1,PREVIEW_COMPACT_DP));root.addView(previewPanel,0,new LinearLayout.LayoutParams(-1,-2));root.addView(firstControl,1,new LinearLayout.LayoutParams(-1,-2));root.addView(lastControl,2,new LinearLayout.LayoutParams(-1,-2));}
    // PRODUCTION
    // ADAPTIVE
    void toggleRepeatedly(){
        for(int i=0;i<5;i++) {
            expect(needsInlinePreviewViewport(780,1.15f),"tall inline viewport expands the artwork");
            setInlinePreviewViewport(780,1.15f);
            expect(preview.params.height==PREVIEW_INLINE_DP&&!needsInlinePreviewViewport(780,1.15f),"full inline height is stable");
            View pinned=placePreview(true);expect(pinned==previewPanel&&pinned.parent==null,"same preview instance detached for pin");
            slot.addView(pinned,0,new LinearLayout.LayoutParams(-1,-2));
            expect(root.children.size()==2&&root.children.get(0)==firstControl&&root.children.get(1)==lastControl,"inline controls retain exact order while pinned");
            expect(preview.params.height==PREVIEW_PINNED_DP&&quickPreviewLink.visibility==View.GONE&&advancedPreviewLink.visibility==View.GONE,"pinned preview compact, jump links not misleading");
            setInlinePreviewViewport(800,1);
            expect(preview.params.height==PREVIEW_PINNED_DP,"inline sizing never resizes the pinned panel");
            View inline=placePreview(false);expect(inline==pinned&&inline.parent==root&&root.children.get(0)==previewPanel,"unpin reattaches same preview at original start");
            expect(root.children.get(1)==firstControl&&root.children.get(2)==lastControl&&slot.children.isEmpty(),"no control recreation, duplication or orphan panel");
            expect(preview.params.height==PREVIEW_COMPACT_DP&&quickPreviewLink.visibility==View.VISIBLE&&advancedPreviewLink.visibility==View.VISIBLE,"inline restores normal preview and both jump controls");
            expect(!needsInlinePreviewViewport(779,1.15f),"short inline viewport stays compact");
            expect(!needsInlinePreviewViewport(780,Math.nextUp(1.15f)),"large text stays compact");
        }
    }
    public static void main(String[] args){new PreviewParentHarness().toggleRepeatedly();}
}
""".replace("// PRODUCTION",relocate).replace("// ADAPTIVE",sizing).replace("// PREVIEW_SIZE",constants)
    java=tmp_path/"PreviewParentHarness.java"
    java.write_text(fixture,encoding="utf-8")
    subprocess.run(["javac","-encoding","UTF-8","-d",tmp_path,java],check=True)
    subprocess.run(["java","-ea","-cp",tmp_path,"PreviewParentHarness"],check=True)
