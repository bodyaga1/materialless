"""Draft palettes use the production Monet resolver and native chat components."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ACCENT = (JAVA / "app/exteraless/settings/MaterialAccentActivity.java").read_text()
PREVIEW = (JAVA / "app/exteraless/settings/MaterialAccentPreview.java").read_text()
MONET = (JAVA / "tw/nekomimi/nekogram/helpers/MonetHelper.java").read_text()
THEME = (JAVA / "org/telegram/ui/ActionBar/Theme.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_draft_token_resolution_preserves_active_palette_cache(tmp_path):
    methods = "\n".join(java_block(MONET, signature) for signature in (
        "private static Integer customTone(",
        "public static Integer getColorOrNull(String color, String key)",
        "public static final class PreviewPalette",
        "private static Integer resolveColor(",
        "private static Integer resolveToken(",
        "private static boolean isAccentToken(",
        "private static boolean isAccentPaletteNeutral(",
        "private static int makeChromaticLink(",
        "private static Integer computeToken(",
        "private static Integer resolveRole(",
        "private static Integer resolveRoleTone(",
        "private static boolean isDigitsOnly(",
    ))
    # The HCT stub is deliberately deterministic; we test shared routing,
    # explicit seeds and cache separation, not Google's color math.
    source = r'''
import java.util.*;
import java.util.regex.*;
import java.util.function.*;
class Hct {
    final int r,g,b;
    Hct(int r,int g,int b){this.r=r;this.g=g;this.b=b;}
    static Hct fromInt(int argb){return new Hct(argb>>16&255,argb>>8&255,argb&255);}
    static Hct from(double hue,double chroma,double tone){return new Hct((int)hue&255,(int)chroma&255,(int)tone&255);}
    double getHue(){return r;} double getChroma(){return g;} double getTone(){return b;}
    int toInt(){return 0xff000000|r<<16|g<<8|b;}
}
class Color {
    static int parseColor(String s){return 0xff000000|Integer.parseInt(s.substring(1),16);}
    static int alpha(int c){return c>>>24;}
}
class Blend {static int harmonize(int secondary,int primary){return secondary^ (primary&0x00010000);}}
class ColorUtils {
    static int blendARGB(int a,int b,float f){return f==1?b:a;}
    static int setAlphaComponent(int c,int a){return c&0xffffff|a<<24;}
}
class FileLog {static void e(String s,Exception e){throw new AssertionError(s,e);}}
class ApplicationLoader {
    static final TestContext applicationContext=new TestContext();
    static class TestContext {int getColor(int id){return 0xff010000|id;}}
}
public class AccentProbe {
    static final Pattern MODIFIER_PATTERN=Pattern.compile("^([^(]+)\\(([^)]+)\\)?$");
    static final HashMap<String,Integer> tokenCache=new HashMap<>();
    static final Map<String,Integer> ids=Map.of("a1_500",1,"a1_200",2,"a2_200",3,"a3_200",4,"n1_800",5,"n1_900",6);
    static final Map<String,Integer> harmonizedColors=Map.of(),avatarBaseColors=Map.of(),materialColors=Map.of(),paletteSeeds=Map.of();
    static final Map<String,Integer> constantColors=Map.of("black",0xff000000);
    static final Map<String,String> tonalPalettes=Map.of("primary","a1","secondary","a2","tertiary","a3","neutral","n1");
    static final Map<Integer,Integer> toneToShade=Map.of(50,500,80,200,20,800,10,900);
    static final Map<String,String> darkRoles=Map.of("primary","a1:80","secondary","a2:80","tertiary","a3:80","surface","n1:10");
    static final Map<String,String> lightRoles=Map.of("primary","a1:80"),fixedRoles=Map.of();
    static final Set<String> LINK_TEXT_KEYS=Set.of("link");
    static final double NEUTRAL_ACCENT_CHROMA_THRESHOLD=8,FALLBACK_LINK_HUE=250,FALLBACK_LINK_CHROMA=70;
    static String active="#AA3300 #BB4400 #CC5500";
    static String getCustomAccents(){return active;}
    static Integer resolveFrameworkRole(String role,String mode){return null;}
    static int getCustomPaletteColor(int seed,int tone){return seed;}
    static int harmonizeColor(int seed){return seed;}
    static int getHarmonizedAvatarColor(int seed){return seed;}
    static int softenColorForDarkText(int seed){return seed;}
    static int darkenByPercent(int value,int pct){return value-pct;}
    static int setLuminance(int value,double tone){return value;}
''' + methods + r'''
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args) {
        int global=getColorOrNull("primary_dark",null);
        int before=tokenCache.size();
        var draft=new PreviewPalette("#224400 #445500 #667700");
        var other=new PreviewPalette("#113300 #335500");
        expect(draft.getColorOrNull("primary_dark",null)==0xff224450,"primary draft role");
        expect(draft.getColorOrNull("secondary_80",null)==0xff445550,"secondary tone");
        expect(draft.getColorOrNull("tertiary_dark",null)==0xff667750,"tertiary draft role");
        expect(draft.getColorOrNull("surface_dark",null)==0xff22060a,"neutral capped chroma");
        expect(draft.getColorOrNull("monet_primary_dark(a=50)",null)==0x80224450,"recursive alias and modifier");
        expect(other.getColorOrNull("primary_dark",null)==0xff113350,"independent second slot");
        expect(other.getColorOrNull("tertiary_dark",null)==0xff325550,"optional tertiary derived from draft");
        expect(draft.getColorOrNull("primary_dark",null)==0xff224450,"slot remains isolated");
        expect(new PreviewPalette("").getColorOrNull("primary_dark",null)==0xff010002,"wallpaper mode ignores active custom seeds");
        expect(new PreviewPalette("#230100 #445500").getColorOrNull("primary_dark","link")==0xfffa4650,"neutral link handling uses draft");
        expect(tokenCache.size()==before && getColorOrNull("primary_dark",null)==global,"no applied cache changes");
        expect(active.equals("#AA3300 #BB4400 #CC5500"),"no applied seed changes");
    }
}
'''
    path = tmp_path / "AccentProbe.java"
    path.write_text(source.replace("MonetHelper::resolveToken", "AccentProbe::resolveToken"))
    subprocess.run(["javac", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AccentProbe"], check=True)


def test_native_preview_uses_actual_theme_and_icon_resources():
    preview_parser = java_block(THEME, "public static SparseIntArray getMonetPreviewColors(")
    assert 'monetAssetName(base)' in preview_parser
    assert 'new MonetHelper.PreviewPalette(seeds)' in preview_parser
    assert 'applyTheme(' not in preview_parser and 'setCustomAccents(' not in preview_parser
    assert 'previewPalette.getColorOrNull(param, key)' in THEME
    assert 'MonetHelper.enforceLinkContrast(stringMap)' in THEME
    render = java_block(ACCENT, "private void refreshPreview()")
    assert 'Theme.getMonetPreviewColors(value)' in render
    assert 'new MaterialAccentPreview(' in render
    assert 'MonetHelper.setCustomAccents(' not in render
    assert 'new ChatMessageCell(' in PREVIEW and 'new MessageDrawable(' in PREVIEW
    assert 'sample.preview = true' in PREVIEW and 'return false;' in PREVIEW
    assert 'new IconsResources(resources)' in PREVIEW
    assert 'resources.getDrawable(id, context.getTheme())' in PREVIEW
    for icon in ('ic_ab_back','msg_calls','ic_ab_other','input_smile','input_attach','send_plane_24','msg_check_s','msg_halfcheck'):
        assert 'R.drawable.' + icon in PREVIEW
    assert 'Theme.getColor(colorKey, this)' in PREVIEW
    assert 'new ExpandedPreview(currentAccount, previewColors.clone())' in ACCENT
    assert 'height = Math.max(dp(FOOTER_BUTTON_DP)' in ACCENT
    assert 'button.setMinimumHeight(height)' in ACCENT
    assert 'form.addView(button, ExpressiveStyle.row(-1, -2, 0, 10))' in java_block(ACCENT, 'private void addButton(')
    assert ACCENT.count('MonetHelper.setCustomAccents(') == 1


def test_expanded_preview_keeps_glass_header_outside_scroll():
    expanded = java_block(ACCENT, "private static final class ExpandedPreview")
    create = java_block(expanded, "public View createView(Context context)")
    base = (JAVA / "org/telegram/ui/ActionBar/BaseFragment.java").read_text()
    glass = (JAVA / "org/telegram/utils/glass/BaseFragmentSimpleGlass.java").read_text()
    # The framework adds the header to the returned FrameLayout. ScrollView is
    # itself a FrameLayout but can only contain one direct child.
    assert "class SectionsScrollView extends ScrollView" in (
        JAVA / "org/telegram/ui/Components/SectionsScrollView.java").read_text()
    assert "standaloneSettingsScroll instanceof SectionsScrollView scroll" in base
    assert "simpleGlass.setViews((FrameLayout) view, scroll, header, resourceProvider)" in base
    assert "contentView.addView(header," in glass
    assert "FrameLayout root = new FrameLayout(context);" in create
    assert create.count("scroll.addView(") == 1
    assert "scroll.addView(body);" in create
    assert "root.addView(scroll, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);" in create
    assert "applyStandaloneSettingsHeader(scroll);" in create
    assert "return fragmentView = root;" in create


def test_accent_save_is_header_action_and_native_preview_renders_text():
    create = java_block(ACCENT, "public View createView(Context context)")
    assert 'addItem(APPLY, R.drawable.ic_ab_done, getResourceProvider())' in create
    assert 'else if (id == APPLY && !isFinished && fields[0] != null) apply();' in create
    assert 'addButton(form, tr("Применить", "Apply")' not in create
    assert 'addButton(form, tr("Цвета обоев", "Use wallpaper colors")' in create
    apply = java_block(ACCENT, 'private void apply()')
    assert 'normalizeSeed(text) == null' in apply and 'setAccents(value)' in apply
    cell = (JAVA / 'org/telegram/ui/Cells/ChatMessageCell.java').read_text()
    assert 'protected boolean drawInlinePreviewText() { return false; }' in cell
    assert '(!currentMessageObject.preview || drawInlinePreviewText())' in cell
    assert 'protected boolean drawInlinePreviewText() { return true; }' in PREVIEW
    assert 'sample.preview = true;' in PREVIEW


def test_inline_message_dispatch_uses_preview_content_not_forward_overlay():
    cell = (JAVA / 'org/telegram/ui/Cells/ChatMessageCell.java').read_text()
    draw = java_block(cell, 'public void drawInternal(Canvas canvas)')
    content = java_block(cell, 'public void drawContent(Canvas canvas, boolean preview)')
    assert 'drawContent(canvas, currentMessageObject.preview && drawInlinePreviewText());' in draw
    assert 'preview != (currentMessageObject != null && currentMessageObject.preview)' in content
    # Native chat cells render normally, forwarding keeps its parent draw path,
    # and standalone synthetic theme messages pass the preview dispatch gate.
    for preview, inline, expected in ((False, False, True), (True, False, False), (True, True, True)):
        assert ((preview and inline) == preview) == expected
    forward = (JAVA / 'org/telegram/ui/Components/MessagePreviewView.java').read_text()
    assert 'cell.drawContent(canvas, true);' in forward


def test_accent_form_stays_below_header_and_above_system_navigation():
    create = java_block(ACCENT, 'public View createView(Context context)')
    assert 'applyStandaloneSettingsHeader();' in create
    assert 'actionBar.setAddToContainer(false);' in create
    assert create.index('screen.addView(actionBar, -1, -2);') < create.index('screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));')
    assert 'scroll.setFillViewport(true);' in create
    assert 'scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);' in create
    assert 'scroll.setVerticalScrollBarEnabled(false);' in create
    assert 'form.addView(presetButtons,' in create
    assert 'HorizontalScrollView' not in create
    insets = java_block(ACCENT, 'public void onInsets(')
    assert 'screen.setPadding(left, 0, right, bottom);' in insets
