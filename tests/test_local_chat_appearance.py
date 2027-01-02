"""Per-dialog appearance persistence, colors and native draw/rebind paths."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SRC = JAVA / "app/exteraless/chats"


def test_local_appearance_entry_and_rendering_paths():
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    menu = java_block(chat, "private void showLocalChatAppearance()")
    assert "LocalChatAppearanceSheet.create(getParentActivity(), themeDelegate, themeDelegate::getBaseColor" in menu
    assert "canCustomizeLocalChatAppearance()" in menu
    assert "headerItem.lazilyAddSubItem(local_chat_appearance" in chat
    assert "showLocalChatAppearance();" in chat
    refresh = java_block(chat, "private void refreshLocalChatAppearance()")
    assert "ThemeBind.updateTree(contentView, false)" in refresh
    assert "updateVisibleRows();" in refresh
    assert "Theme.applyTheme" not in refresh and "ThemeBind.updateAll" not in refresh
    assert "refreshLocalChatAppearance();" in java_block(chat, "public void onResume()")
    delegate = java_block(chat, "public class ThemeDelegate implements")
    assert "LocalChatAppearanceStore.read(currentAccount, dialog_id)" in delegate
    assert "localAppearanceOwner == getUserConfig().getClientUserId()" in delegate
    assert "LocalChatAppearanceColors.resolve(value, key, this::getBaseColor" in delegate
    assert "return nativeDrawable != null ? nativeDrawable : localMessageDrawable(drawableKey)" in delegate
    assert delegate.count("new MessageDrawable(MessageDrawable.TYPE_") >= 8
    for route in ["key_drawable_msgIn", "key_drawable_msgInSelected", "key_drawable_msgInMedia",
                  "key_drawable_msgInMediaSelected", "key_drawable_msgOut", "key_drawable_msgOutSelected",
                  "key_drawable_msgOutMedia", "key_drawable_msgOutMediaSelected"]:
        assert route in java_block(delegate, "private Drawable localMessageDrawable(")

    theme = (JAVA / "org/telegram/ui/ActionBar/Theme.java").read_text()
    assert "return app.exteraless.chats.LocalChatAppearance.DEFAULT" in java_block(theme, "default app.exteraless.chats.LocalChatAppearance localChatAppearance()")
    drawable = (JAVA / "org/telegram/ui/ActionBar/MessageDrawable.java").read_text()
    assert "Theme.getChatBubbleRadius(resourcesProvider)" in drawable
    assert "lastRadius != radius || lastNearRadius != nearRadius" in drawable
    assert drawable.count("invalidatePath(bounds, drawFullBottom, drawFullTop, rad, nearRad)") == 2
    cell = (JAVA / "org/telegram/ui/Cells/ChatMessageCell.java").read_text()
    assert "Theme.getChatBubbleRadius(resourcesProvider)" in cell
    bind = java_block(cell, "private void setMessageContent(")
    assert "lastBoundBubbleRadius != bubbleRadius || lastBoundLocalAppearance != localAppearance" in bind
    assert "boolean messageChanged = appearanceChanged ||" in bind
    composer = (JAVA / "org/telegram/ui/Components/ChatActivityEnterView.java").read_text()
    assert composer.count("ComposerButtonShape.active(resourcesProvider)") >= 2
    assert "starsPrice <= 0 ? ComposerButtonShape.active(resourcesProvider)" in composer
    bar = (JAVA / "org/telegram/ui/ActionBar/ActionBar.java").read_text()
    assert "localCornerRadius(" in java_block(bar, "private void drawSolidShape(")
    grouped = (JAVA / "app/exteraless/appearance/HeaderButtonPills.java").read_text()
    assert "localCornerRadius(provider, halfHeight)" in grouped
    assert "localCornerRadius(themeDelegate, dp(23))" in java_block(chat, "private void drawPinnedTextPlate(")
    sheet = (SRC / "LocalChatAppearanceSheet.java").read_text()
    assert "LocalChatAppearanceStore.write" in java_block(sheet, "public static ExpressiveActionSheet create(")
    assert "LocalChatAppearanceStore.write" not in java_block(sheet, "private void update(LocalChatAppearance value)")
    assert "update(LocalChatAppearance.DEFAULT)" in sheet
    assert "AvatarShapeIds.composerSelectable()" in sheet
    assert "getParentActivity(), themeDelegate, themeDelegate::getBaseColor" in menu


def test_local_appearance_scrolls_back_before_dismissal():
    editor = (SRC / "LocalChatAppearanceSheet.java").read_text()
    create = java_block(editor, "public static ExpressiveActionSheet create(")
    assert create.index("sheet.prioritizeContentScrolling()") < create.index("sheet.addContentView(editor)")
    # This is the shared native nested-scroll route, not a second ScrollView or
    # a custom touch listener competing with the horizontal preset galleries.
    sheet = (JAVA / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    policy = java_block(sheet, "public void prioritizeContentScrolling()")
    assert "setCanDismissWithSwipe(false)" in policy
    assert "scroll.setNestedScrollingEnabled(true)" in policy
    bottom = (JAVA / "org/telegram/ui/ActionBar/BottomSheet.java").read_text()
    intercept = java_block(bottom, "public boolean onInterceptTouchEvent(MotionEvent event)")
    assert "if (canDismissWithSwipe() || canSwipeToBack(event))" in intercept
    nested = java_block(bottom, "public void onNestedScroll(@NonNull View target")
    assert "currentTranslation -= dyUnconsumed" in nested
    assert "new HorizontalScrollView" in java_block(editor, "private HorizontalScrollView newStrip()")


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_actual_preset_storage_and_color_resolution(tmp_path):
    keys = sorted(set(re.findall(r"Theme\.(key_\w+)", (SRC / "LocalChatAppearanceColors.java").read_text())))
    files = {
        "org/telegram/ui/ActionBar/Theme.java": "package org.telegram.ui.ActionBar; public class Theme {"
            + "".join(f"public static final int {key}={i};" for i, key in enumerate(keys)) + "}",
        "android/content/SharedPreferences.java": '''
package android.content;
public interface SharedPreferences { int getInt(String key,int fallback); Editor edit();
    interface Editor { Editor putInt(String k,int v); Editor remove(String k); void apply(); }
}
''',
        "org/telegram/messenger/UserConfig.java": '''
package org.telegram.messenger;
public class UserConfig {
    public static long[] ids={123,456};
    final int account; UserConfig(int a){account=a;}
    public static UserConfig getInstance(int a){return new UserConfig(a);}
    public long getClientUserId(){return ids[account];}
}
''',
        "org/telegram/messenger/MessagesController.java": '''
package org.telegram.messenger;
import android.content.SharedPreferences;
public class MessagesController {
    public static final Store[] stores={new Store(),new Store()};
    public static SharedPreferences getMainSettings(int a){return stores[a];}
    public static class Store implements SharedPreferences {
        public final java.util.Map<String,Object> data=new java.util.HashMap<>();
        public int getInt(String k,int f){return data.containsKey(k)?(Integer)data.get(k):f;}
        public Editor edit(){return new Editor(){
            public Editor putInt(String k,int v){data.put(k,v);return this;}
            public Editor remove(String k){data.remove(k);return this;}
            public void apply(){}
        };}
    }
}
''',
        "android/graphics/Color.java": '''
package android.graphics;
public class Color {public static final int WHITE=0xffffffff;
    public static int alpha(int c){return c>>>24;}}
''',
        "androidx/core/graphics/ColorUtils.java": '''
package androidx.core.graphics;
public class ColorUtils {
    public static int setAlphaComponent(int c,int a){return (c&0xffffff)|(a<<24);}
    public static int blendARGB(int a,int b,float f){
        int c=0; for(int s=0;s<32;s+=8)c|=Math.round(((a>>>s)&255)*(1-f)+((b>>>s)&255)*f)<<s;return c;
    }
    public static int compositeColors(int f,int b){return setAlphaComponent(blendARGB(b,f,(f>>>24)/255f),255);}
    static double linear(double x){x/=255;return x<=.03928?x/12.92:Math.pow((x+.055)/1.055,2.4);}
    static double luminance(int c){return .2126*linear((c>>>16)&255)+.7152*linear((c>>>8)&255)+.0722*linear(c&255);}
    public static double calculateContrast(int f,int b){
        double x=luminance(f),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
}
''',
        "app/exteraless/chats/Probe.java": '''
package app.exteraless.chats;
import app.exteraless.features.AvatarShapeIds;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.Theme;
import androidx.core.graphics.ColorUtils;
import java.util.function.IntUnaryOperator;
public class Probe {
    static void yes(boolean value,String label){if(!value)throw new AssertionError(label);}
    static int base(int k,boolean dark) {
        if(k==Theme.key_chat_outBubbleGradient1)return 0xffaa44bb;
        if(k==Theme.key_chat_outBubbleGradientAnimated)return 1;
        if(k==Theme.key_chat_messagePanelSend)return dark?0xff6484ba:0xff2780bb;
        if(k==Theme.key_chat_outBubble || k==Theme.key_chat_outBubbleSelected ||
            k==Theme.key_chat_inBubble || k==Theme.key_chat_inBubbleSelected ||
            k==Theme.key_chat_messagePanelBackground || k==Theme.key_actionBarDefault)
             return dark?0xff26262e:0xfff4f4f4;
        if(k==Theme.key_chat_messageLinkIn || k==Theme.key_chat_messageLinkOut ||
           k==Theme.key_chat_outTimeText || k==Theme.key_chat_inTimeText ||
           k==Theme.key_chat_messagePanelIcons || k==Theme.key_actionBarDefaultIcon ||
           k==Theme.key_actionBarDefaultSubtitle)
            return dark?0xffc7c7c7:0xff444444;
        return dark?0xffeeeeee:0xff181818;
    }
    public static void main(String[] args) {
        int count=0;
        int[] composer=AvatarShapeIds.composerSelectable();
        for(int b=0;b<LocalChatAppearance.BUBBLE_COUNT;b++)
            for(int p=0;p<LocalChatAppearance.PALETTE_COUNT;p++)
                for(int h=0;h<LocalChatAppearance.HEADER_COUNT;h++)
                    for(int i=-1;i<composer.length;i++) {
                        int c=i<0?-1:composer[i];
                        LocalChatAppearance v=new LocalChatAppearance(b,p,c,h);
                        yes(v.valid()&&LocalChatAppearance.decode(v.encode()).equals(v),"roundtrip");
                        yes(v.bubbleRadius(15)>=0&&v.bubbleRadius(15)<=17,"native supported radii");
                        yes(v.composerShape(2)==(c==-1?2:c),"inherit vs explicit default contour");
                        yes(v.withPalette(0).bubble()==b&&v.withHeader(0).composer()==c,"orthogonal fields");
                        count++;
                    }
        yes(count==2380,"all combinations");
        yes(LocalChatAppearance.DEFAULT.encode()==0,"inherit canonical");
        for(int invalid:new int[]{-1,5,7<<3,5<<6,63<<6,1<<14})
             if(invalid!=(5<<6))yes(LocalChatAppearance.decode(invalid).equals(LocalChatAppearance.DEFAULT),"invalid preference");
        yes(LocalChatAppearance.decode(5<<6).equals(LocalChatAppearance.DEFAULT),"retired composer shape rejected");
        LocalChatAppearance a=new LocalChatAppearance(2,1,39,3), b=new LocalChatAppearance(4,3,0,2);
        yes(LocalChatAppearanceStore.write(0,123,777,a),"save first chat");
        yes(LocalChatAppearanceStore.write(0,123,-777,b),"save group separately");
        yes(LocalChatAppearanceStore.write(1,456,777,b),"save other account separately");
        yes(LocalChatAppearanceStore.write(0,123,5L<<32,b),"secret dialog scoped");
        yes(LocalChatAppearanceStore.read(0,777).equals(a)&&LocalChatAppearanceStore.read(0,-777).equals(b),"peer isolation");
        yes(LocalChatAppearanceStore.read(1,777).equals(b)&&LocalChatAppearanceStore.read(0,5L<<32).equals(b),"account/secret isolation");
        UserConfig.ids[0]=789;
        yes(LocalChatAppearanceStore.read(0,777).equals(LocalChatAppearance.DEFAULT),"account replaced inherits");
        yes(!LocalChatAppearanceStore.write(0,123,777,b),"stale draft denied");
        UserConfig.ids[0]=123;
        yes(LocalChatAppearanceStore.read(0,777).equals(a),"previous owner untouched");
        yes(LocalChatAppearanceStore.write(0,123,777,LocalChatAppearance.DEFAULT),"reset");
        yes(!MessagesController.stores[0].data.containsKey(LocalChatAppearance.key(123,777)),"reset removes");
        MessagesController.stores[0].data.put(LocalChatAppearance.key(123,777),"bad");
        yes(LocalChatAppearanceStore.read(0,777).equals(LocalChatAppearance.DEFAULT),"malformed type handled");
        for(boolean dark:new boolean[]{false,true}) {
            IntUnaryOperator base=k->base(k,dark);
            for(int k=0;k<KEY_COUNT;k++)
                yes(LocalChatAppearanceColors.resolve(LocalChatAppearance.DEFAULT,k,base,false)==base.applyAsInt(k),"inherited base unchanged");
            for(int palette=1;palette<7;palette++) {
                LocalChatAppearance v=a.withPalette(palette);
                int bubble=LocalChatAppearanceColors.resolve(v,Theme.key_chat_outBubble,base,false);
                int text=base.applyAsInt(Theme.key_chat_messageTextOut);
                yes(ColorUtils.calculateContrast(text,bubble)>=4.5-1e-6,"readable outgoing text");
                yes(ColorUtils.calculateContrast(base.applyAsInt(Theme.key_chat_messageLinkOut),bubble)>=3,"readable outgoing link");
                yes(bubble!=base.applyAsInt(Theme.key_chat_outBubble),"chosen hue visible");
                yes(LocalChatAppearanceColors.resolve(v,Theme.key_chat_messageTextOut,base,false)==text,"text preserved");
                yes(LocalChatAppearanceColors.resolve(v,Theme.key_chat_outBubbleGradient1,base,false)==0,"palette uses solid bubble");
                yes(LocalChatAppearanceColors.resolve(v,Theme.key_chat_outBubble,base,true)==base.applyAsInt(Theme.key_chat_outBubble),"compact bubble unchanged");
                yes(LocalChatAppearanceColors.resolve(v,Theme.key_chat_outBubbleGradient1,base,true)==base.applyAsInt(Theme.key_chat_outBubbleGradient1),"compact gradient unchanged");
            }
        }
    }
}
'''.replace("KEY_COUNT", str(len(keys))),
    }
    paths = []
    for path, content in files.items():
        dest = tmp_path / path
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(content)
        paths.append(str(dest))
    paths.extend(str(SRC / name) for name in ("LocalChatAppearance.java", "LocalChatAppearanceStore.java", "LocalChatAppearanceColors.java"))
    paths.append(str(JAVA / "app/exteraless/features/AvatarShapeIds.java"))
    subprocess.run(["javac", "-d", str(tmp_path), *paths], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.chats.Probe"], check=True, timeout=30)


def test_local_palette_does_not_retint_animated_theme_colors():
    source=(JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    delegate=source[source.index("public int getColor(int key) {",source.index("ThemeDelegate() {")):]
    assert delegate.index("if (index >= 0) return animatingColors.valueAt(index);") < delegate.index("LocalChatAppearanceColors.resolve")
    current=delegate[delegate.index("public int getCurrentColor(int key, boolean ignoreAnimation) {"):]
    assert "!ignoreAnimation && animatingColors != null" in current[:400]
    assert current.index("if (index >= 0) return animatingColors.valueAt(index);") < current.index("LocalChatAppearanceColors.resolve")
