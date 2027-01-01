"""Expressive pinned dialog surfaces and avatar badge: production geometry/palette probes."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CELL = (ROOT / "org/telegram/ui/Cells/DialogCell.java").read_text()
STYLE = (ROOT / "app/exteraless/appearance/ChatCardStyle.java").read_text()


def test_pinned_time_layout_and_card_state_share_one_gate():
    gate = java_block(CELL, "private boolean hasCardPin()")
    assert "isCardStyle() && getIsPinned()" in gate
    assert "currentDialogFolderId == 0" in gate
    assert "timeWidth += dp(getIsPinned() && !hasCardPin() ? 24 : 0);" in CELL
    assert "if (getIsPinned() && !hasCardPin())" in CELL
    assert "final int cardColor = hasCardPin() ? ChatCardStyle.pinnedCardColor(resourcesProvider, backdrop)" in CELL
    assert "if (drawAvatar && hasCardPin())" in CELL
    assert "lastDrawnPinned == getIsPinned()" in CELL
    assert "lastDrawnCardStyle == isCardStyle()" in CELL
    assert "drawPin = false;" in CELL[CELL.index("// A recycled cell without a dialog"):]
    assert "filter.pinnedDialogs.indexOfKey(dialog.id) >= 0" in CELL
    assert "drawPin = currentDialogFolderId == 0 && dialog.pinned" in CELL
    assert "setDrawableBounds(Theme.dialogs_reorderDrawable, pinLeft, pinTop)" in CELL
    assert "getString(R.string.AccDescrStoryPinned)" in CELL


def test_badge_uses_shared_expressive_shape_inside_avatar_transform_and_swipe_color():
    badge = java_block(CELL, "private void drawCardPin(")
    assert "ExpressiveSettings.cookie(cardPinShape, 0, 0, dpf2(11), 6, .091f)" in badge
    assert "pinnedBadgeCenterX" in badge and "pinnedBadgeCenterY" in badge
    assert "reorderIconProgress" in badge and "checkBox.getProgress()" in badge
    assert "onlineProgress" in badge and "chatCallProgress" in badge
    assert "premiumBlockedT.get()" in badge and "showTtl" in badge
    assert "R.drawable.msg_pin_mini" in badge and "cardRenderedColor" in badge
    assert CELL.index("drawAvatarOverlays(canvas)") < CELL.index("drawCardPin(canvas, avatarRect, inForumRail)") < CELL.index("if (fitAvatar) {\n            canvas.restore();")
    assert "Theme.dialogs_pinnedPaint.setColor(isCardStyle() ? cardRenderedColor" in CELL
    assert "ChatCardStyle.pinnedSelectionColor(cardColor, resourcesProvider)" in CELL


def test_typography_inherits_selected_fonts_and_measurement_matches_drawing():
    paint = java_block(CELL, "private void prepareCardTypography()")
    assert "cardNamePaint.set(Theme.dialogs_namePaint[paintIndex])" in paint
    assert "cardMessagePaint.set(Theme.dialogs_messagePaint[paintIndex])" in paint
    assert "cardTimePaint.set(Theme.dialogs_timePaint)" in paint
    assert "cardMessagePaint.setTextSize(cardMessagePaint.getTextSize() - dpf2(.5f))" in paint
    assert "cardNamePaint.setTextSize" not in paint
    assert "setTypeface" not in paint and "cardMessagePaint.setFakeBoldText(false)" in paint
    assert "new StaticLayout(nameStringFinal, getDialogNamePaint()" in CELL
    assert "TextUtils.ellipsize(nameStringFinal, getDialogNamePaint()" in CELL
    assert "currentMessagePaint = getDialogMessagePaint()" in CELL
    assert "AnimatedEmojiSpan.drawAnimatedEmojis" in CELL
    assert "Theme.key_telegram_color_text : Theme.key_chats_date" in CELL


def test_geometry_and_contrast_matrix_compiles_actual_helpers(tmp_path):
    methods = "\n".join(java_block(STYLE, method) for method in (
        "public static float pinnedBadgeCenterX",
        "public static float pinnedBadgeCenterY",
        "public static int pinnedCardColor(Theme.ResourcesProvider provider, int preset)",
        "public static int pinnedSelectionColor",
        "private static int contrastSafeTone",
        "private static boolean preservesContrast",
        "public static int pinnedBadgeInk"))
    methods += "\n" + java_block(STYLE, "private static final class ToneCache")
    constants = "\n".join(line for line in STYLE.splitlines() if "private static final float[] PINNED_" in line
                          or "private static final ThreadLocal<ToneCache>" in line)
    java = tmp_path / "PinnedCardProbe.java"
    java.write_text("""
class PinnedCardProbe {
    static class android { static class graphics { static class Color {
        static int BLACK=0xff000000, WHITE=0xffffffff;
    }}}
    static class ColorUtils {
        static int setAlphaComponent(int c,int a){return (c&0xffffff)|(a<<24);}
        static int blendARGB(int a,int b,float f){
            int result=0;
            for(int i=0;i<32;i+=8) result|=(int)(((a>>>i)&255)*(1-f)+((b>>>i)&255)*f)<<i;
            return result;
        }
        static double linear(int c) { double s=c/255.0; return s<=.04045?s/12.92:Math.pow((s+.055)/1.055,2.4); }
        static double lum(int c) {return .2126*linear((c>>16)&255)+.7152*linear((c>>8)&255)+.0722*linear(c&255);}
        static double calculateContrast(int f,int b){
            if((f>>>24)!=255)f=setAlphaComponent(blendARGB(b,f,(f>>>24)/255f),255);
            double a=lum(f),z=lum(b); return (Math.max(a,z)+.05)/(Math.min(a,z)+.05);
        }
    }
    static class Theme {
        static int key_windowBackgroundWhite=0,key_windowBackgroundWhiteBlackText=1,key_chats_unreadCounter=2,
        key_chats_name=3,key_chats_message=4,key_chats_date=5,key_chats_nameMessage_threeLines=6,
        key_chats_actionMessage=7,key_telegram_color_text=8,key_chats_secretName=9,key_chats_unreadCounterText=10;
        static class ResourcesProvider {int[] colors; ResourcesProvider(int... c){colors=c;}}
        static int getColor(int i,ResourcesProvider p){return p.colors[i];}
    }
    static int cardColor(Theme.ResourcesProvider p){return cardColor(p, 0);}
    static int cardColor(Theme.ResourcesProvider p,int preset){return ColorUtils.blendARGB(p.colors[0],p.colors[1],.07f);}
    CONSTANTS
    METHODS
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) {
        for(float density:new float[]{.75f,1f,1.5f,2f,2.625f,3.5f}) for(int size:new int[]{52,56})
          for(boolean rtl:new boolean[]{false,true}) for(boolean left:new boolean[]{false,true}) for(boolean right:new boolean[]{false,true}){
            float x=pinnedBadgeCenterX(12*density,(12+size)*density,9*density,rtl,right,left);
            float y=pinnedBadgeCenterY(9*density,(9+size)*density,8*density,rtl,right,left);
            boolean onRight=rtl&&(!right||left), onTop=rtl&&right&&left;
            check(Math.abs(x-(onRight?12+size-9:12+9)*density)<.001f);
            check(Math.abs(y-(onTop?9+8:9+size-8)*density)<.001f);
            check(x-11*density>=0 && y-11*density>=0);
            if(rtl&&left&&right)check(onTop);
          }
        int changed=0;
        for(int accent:new int[]{0xffa4b2f3,0xff5578c0,0xffbd9aef,0xffcc674c,0xff808080,0xff357777})
          for(boolean dark:new boolean[]{false,true}){
            int base=dark?0xff131316:0xfffdfbff, fg=dark?0xffeeeeee:0xff171619;
            int sub=dark?0xffc7c7ce:0xff4b4b55, meta=dark?0xffa4a4b3:0xff666575;
            int accentText=dark?0xffd0dbff:0xff23467d;
            Theme.ResourcesProvider p=new Theme.ResourcesProvider(base,fg,accent,fg,sub,meta,sub,accentText,accentText,sub,0xffeeeeee);
            int neutral=cardColor(p), tone=pinnedCardColor(p,0), selected=pinnedSelectionColor(tone,p);
            if(neutral!=tone)changed++;
            for(int i=3;i<=9;i++){
                check(preservesContrast(p.colors[i],neutral,tone));
                check(preservesContrast(p.colors[i],tone,selected));
            }
            check(ColorUtils.calculateContrast(pinnedBadgeInk(accent,p),accent)>=4.5);
        }
        check(changed>=10); // ordinary light and dark themes get a distinct accent surface
    }
}
""".replace("METHODS", methods).replace("CONSTANTS", constants))
    subprocess.run(["javac", str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "PinnedCardProbe"], check=True)
