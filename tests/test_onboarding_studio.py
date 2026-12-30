"""Studio keeps real draft controls, an honest preview, and measured responsive sizing."""
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
RES = ROOT / "TMessagesProj/src/main/res"


def test_studio_localized_native_controls_and_ui_only_preview_state():
    source = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    keys = set(re.findall(r"R\.string\.(OBStudio\w+)", source))
    translations = []
    for locale in ("values", "values-ru-rRU"):
        entries = ET.parse(RES / locale / "strings_oe_onboarding_studio.xml").getroot()
        values = {entry.attrib["name"]: entry.text for entry in entries}
        assert len(values) == len(entries)
        assert set(values) == keys
        assert all(value.strip() for value in values.values())
        translations.append(values)
    for key in keys:
        assert sorted(re.findall(r"%\d+\$s", translations[0][key])) == sorted(re.findall(r"%\d+\$s", translations[1][key]))

    assert source.count("new MiniPreview(context)") == 1
    assert "previewTab == PREVIEW_SETTINGS) drawSettings(canvas, material)" in source
    assert "row(previewPanel, 8)" in source
    assert source.count("() -> previewTab, v -> previewTab = v, true, false") == 4
    assert 'b.putInt("previewTab", previewTab)' in source
    assert 'b.getInt("previewTab", PREVIEW_CHATS)' in source
    assert "previewTab >= PREVIEW_CHATS && previewTab <= PREVIEW_PROFILE ? previewTab : PREVIEW_CHATS" in source
    apply = java_block(source, "public boolean apply()")
    assert "previewTab" not in apply
    assert "if (animate && onDraftChanged != null) onDraftChanged.run();" in source
    assert "refresh(changesDraft);" in source
    assert "public void setOnDraftChanged(Runnable listener)" in source

    layout = java_block(source, "private void layoutCard(")
    assert 'info.setClassName("android.widget.RadioButton")' in layout
    assert "info.setChecked(host.isSelected())" in layout
    assert "card.setContentDescription(title" in layout
    assert "card.setFocusable(true)" in layout
    assert "draft.chooseLayoutPreset(preset)" in layout
    assert 'View.LAYOUT_DIRECTION_RTL' in source and "LocaleController.isRTL" in source
    assert "TextUtils.ellipsize(value" in source
    assert "fontScale > 1.3f" in source
    assert "roomy ? 3 : settingsRows.length" in source


def test_recommended_current_label_is_exact_baseline_not_a_preset_write(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    method = java_block(source, "private boolean initialMatchesRecommended()")
    code = '''
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;
public class TestRecommended {
    OnboardingPreferenceDraft draft;
    METHOD
    static void expect(boolean b, String why) { if (!b) throw new AssertionError(why); }
    public static void main(String[] args) {
        TestRecommended t = new TestRecommended();
        t.draft = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, false, true, true, false, 1);
        expect(t.initialMatchesRecommended() && !t.draft.hasChanges(), "clean screenshot layout label");
        t.draft.chooseLayoutPreset(PRESET_SIGNATURE);
        expect(t.draft.dock && t.draft.cards && t.initialMatchesRecommended(), "signature remains an explicit dock preset");
        t.draft.chooseLayoutPreset(PRESET_CURRENT);
        expect(!t.draft.dock && !t.draft.hasChanges(), "current returns to baseline, not dock on");
        t.draft = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, true, true, true, false, 1);
        expect(!t.initialMatchesRecommended(), "old dock layout not incorrectly recommended");
        t.draft = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, false, true, false, false, 1);
        expect(!t.initialMatchesRecommended(), "old animation choice preserved");
        t.draft = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, false, true, true, true, 1);
        expect(!t.initialMatchesRecommended(), "old density choice preserved");
        t.draft = new OnboardingPreferenceDraft(STYLE_MATERIAL, false, true, true, false, 1);
        expect(!t.initialMatchesRecommended(), "old style choice preserved");
    }
}
'''.replace("METHOD", method)
    path = tmp_path / "TestRecommended.java"
    path.write_text(code, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    str(BASE / "OnboardingPreferenceDraft.java"), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "TestRecommended"], check=True)


def test_pinned_deck_measures_tabs_padding_art_and_wrapped_caption(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    measurement = java_block(source, "public int measurePinnedPreview(int width)")
    constant = re.search(r"private static final int PREVIEW_INLINE_DP.*?;", source).group()
    harness = '''
import java.util.ArrayList;
public class DeckMeasureTest {
    CONSTANT
    static int dp(int d) { return d; }
    static class View {
        static final int GONE=8;
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams();
        int visibility, height, measuredWidth;
        View(int height, int margin) { this.height=height; lp.topMargin=margin; }
        int getVisibility(){return visibility;}
        Object getLayoutParams(){return lp;}
        int getMeasuredHeight(){return height;}
        void measure(int width,int height){measuredWidth=width;}
        static class MeasureSpec {
            static final int EXACTLY=1, UNSPECIFIED=0;
            static int makeMeasureSpec(int size,int mode){return size;}
        }
    }
    static class LinearLayout {
        static class LayoutParams { int topMargin,bottomMargin,leftMargin,rightMargin; }
        final ArrayList<View> children = new ArrayList<>();
        int getPaddingTop(){return 12;} int getPaddingBottom(){return 12;}
        int getPaddingLeft(){return 12;} int getPaddingRight(){return 12;}
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
    }
    final LinearLayout previewPanel = new LinearLayout();
    final View heading = new View(20,0), tabs = new View(48,8),
        preview = new View(216,8), caption = new View(32,6);
    DeckMeasureTest(){
        previewPanel.children.add(heading); previewPanel.children.add(tabs);
        previewPanel.children.add(preview); previewPanel.children.add(caption);
    }
    MEASUREMENT
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        DeckMeasureTest t=new DeckMeasureTest();
        int expected=12+12+20+48+8+PREVIEW_PINNED_DP+8+32+6;
        check(t.measurePinnedPreview(320)==expected,"measure whole pinned deck");
        check(t.tabs.measuredWidth==296&&t.caption.measuredWidth==296,"respect content insets");
        t.caption.height=65;t.tabs.height=106;
        check(t.measurePinnedPreview(280)==expected+33+58,"wrapped tabs and caption counted");
        t.tabs.visibility=View.GONE;
        check(t.measurePinnedPreview(280)==expected+33-48-8,"hidden tabs do not consume viewport");
    }
}
'''.replace("CONSTANT", constant).replace("MEASUREMENT", measurement)
    path = tmp_path / "DeckMeasureTest.java"
    path.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "DeckMeasureTest"], check=True)


def test_inline_deck_height_is_compact_then_measured_without_reparent_or_layout_loop(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    host = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    assert "previewPanel.addView(preview, ExpressiveStyle.row(-1, dp(PREVIEW_COMPACT_DP)" in source
    adapt = java_block(host, "private void adaptToWindow()")
    assert "if (page == APPEARANCE && personalization != null && !pinPreview)" in adapt
    assert "personalization.setInlinePreviewViewport(availableHeight, fontScale);" in adapt
    methods = "\n".join(java_block(source, method) for method in (
        "private static int inlinePreviewArtworkHeight(",
        "public void setInlinePreviewViewport(", "private void setPreviewArtworkHeight(",
        "public View placePreview("))
    constant = re.search(r"private static final int PREVIEW_INLINE_DP.*?;", source).group()
    harness = '''
public class InlineDeckTest {
    CONSTANT
    static int dp(int d) { return d; }
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static class View {
        static final int GONE=8,VISIBLE=0;
        ViewGroup parent;
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, PREVIEW_COMPACT_DP);
        int layouts, visibility;
        ViewGroup getParent(){return parent;}
        Object getLayoutParams(){return lp;}
        void setLayoutParams(LinearLayout.LayoutParams p){check(p==lp,"same params");layouts++;}
        void setVisibility(int v){visibility=v;}
        View findFocus(){return null;}
        void post(Runnable r){r.run();}
        boolean isAttachedToWindow(){return parent!=null;}
        boolean requestFocus(){return true;}
    }
    static class ViewGroup extends View {
        int added,removed;
        void removeView(View v){check(v.parent==this,"parent to remove");v.parent=null;removed++;}
        void addView(View v,int n,LinearLayout.LayoutParams p){check(v.parent==null,"not double parented");v.parent=this;added++;}
    }
    static class LinearLayout extends ViewGroup {
        static class LayoutParams { int width,height; LayoutParams(int w,int h){width=w;height=h;} }
    }
    final LinearLayout root=new LinearLayout(), previewPanel=new LinearLayout(), slot=new LinearLayout();
    final View preview=new View(), quickPreviewLink=new View(), advancedPreviewLink=new View();
    InlineDeckTest(){root.addView(previewPanel,0,new LinearLayout.LayoutParams(-1,-2));}
    METHODS
    public static void main(String[] args){
        InlineDeckTest t=new InlineDeckTest();
        check(t.preview.lp.height==160,"compact before first measure");
        t.setInlinePreviewViewport(750,1f);t.setInlinePreviewViewport(779,1f);
        check(t.preview.layouts==0 && t.root.added==1 && t.root.removed==0,"ordinary phone unchanged");
        t.setInlinePreviewViewport(780,1f);t.setInlinePreviewViewport(920,1.15f);
        check(t.preview.lp.height==216 && t.preview.layouts==1,"tall inline art once");
        t.placePreview(false);
        check(t.preview.lp.height==216 && t.root.removed==0,"same inline parent preserves measured height");
        t.setInlinePreviewViewport(920,1.25f);t.setInlinePreviewViewport(920,2f);
        check(t.preview.lp.height==160 && t.preview.layouts==2,"large text keeps native controls visible");
        t.setInlinePreviewViewport(950,1f);
        t.slot.addView(t.placePreview(true),0,new LinearLayout.LayoutParams(-1,-2));
        check(t.preview.lp.height==166 && t.root.removed==1,"pinned unchanged");
        int pinnedLayouts=t.preview.layouts;
        t.setInlinePreviewViewport(700,2f);
        check(t.preview.lp.height==166 && t.preview.layouts==pinnedLayouts,"inline request cannot resize pinned panel");
        check(t.quickPreviewLink.visibility==View.GONE && t.advancedPreviewLink.visibility==View.GONE,"pinned native links hidden");
        t.placePreview(false);t.setInlinePreviewViewport(750,1f);t.setInlinePreviewViewport(750,1f);
        check(t.preview.lp.height==160 && t.preview.layouts==pinnedLayouts+1,"unpin settles in one resize");
        check(t.previewPanel.parent==t.root && t.slot.removed==1 && t.root.added==2,"one reparent per transition only");
        check(t.quickPreviewLink.visibility==View.VISIBLE && t.advancedPreviewLink.visibility==View.VISIBLE,"inline native links restored");
    }
}
'''.replace("CONSTANT", constant).replace("METHODS", methods.replace("android.view.ViewGroup", "ViewGroup"))
    path = tmp_path / "InlineDeckTest.java"
    path.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "InlineDeckTest"], check=True)
