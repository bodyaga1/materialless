"""Existing privacy sheet gains tonal edit cards without duplicating its selection or save flow."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SHEET = (ROOT / "org/telegram/ui/Stories/recorder/StoryPrivacyBottomSheet.java").read_text()
PEER = (ROOT / "org/telegram/ui/Stories/PeerStoriesView.java").read_text()
STYLE = (ROOT / "app/exteraless/settingslist/ExpressiveStyle.java").read_text()


def test_story_privacy_edit_entrypoint_keeps_rule_and_album_callbacks():
    edit = java_block(PEER, "private void editPrivacy(")
    assert ".isEdit(true)" in edit
    assert "editStory.privacy_rules = privacy.rules" in edit
    assert "ConnectionsManager.getInstance(currentAccount).sendRequest(editStory," in edit
    assert "isEdit && !isLive && !liveSettings && BuiltInFeatures.redesignsEnabled()" in SHEET
    assert "ExpressiveStyle.dialog(resourcesProvider)" in SHEET
    factory = java_block(STYLE, "public static ExpressiveStyle dialog(")
    assert "Theme.getColor(Theme.key_dialogBackground, provider)" in factory
    assert "Theme.getColor(Theme.key_featuredStickers_addButton)" in factory
    assert "Theme.getColor(Theme.key_featuredStickers_addButton, provider)" not in factory
    assert "dp(editPrivacyTones != null ? 28 : 14)" in SHEET
    items = java_block(SHEET, "public void updateItems(boolean animated, boolean notify)")
    assert "if (keepOnMyPage && !isLive && !liveSettings)" in items
    assert "ItemInner.asButton(OPTION_EDIT_ALBUMS, getString(R.string.StoriesAlbum), sb)" in items
    for option in ("EVERYONE", "CONTACTS", "CLOSE_FRIENDS", "SELECTED_CONTACTS"):
        assert f"ItemInner.asType(TYPE_{option}, selectedType == TYPE_{option}" in items
        assert f"if (item.type == TYPE_{option})" in SHEET
    assert "selectedAlbums.add(album.album_id)" in SHEET
    assert "onSelectedAlbums.run(new HashSet<>(selectedAlbums))" in SHEET
    assert "activePage = PAGE_TYPE_BLOCKLIST;" in items
    assert "editPrivacyTones != null ? -1 : Theme.key_chat_messageLinkIn" in items
    assert "pad.subtractHeight += dp(64) - dp(56) + 2 * dp(EDIT_CARD_GAP)" in items
    assert "button.setText(getString(R.string.StoryPrivacyButtonSave), animated)" in SHEET
    click = java_block(SHEET, "private void onButton1Click(")
    assert "done(privacy, StoryPrivacyBottomSheet.this::dismiss)" in click
    assert "cell.setChecked(item.checked || item.halfChecked, animated)" in SHEET
    assert "userCell.setPrivacyStyle(privacyCard ? tones : null)" in SHEET
    assert "userCell.setDivider(!privacyCard && divider)" in SHEET
    assert "if (item.type > 0)" in java_block(SHEET, "public void updateLastSeen()")
    assert "setEditCardMargins(cell, tones != null)" in SHEET
    assert "listView.setPadding(0, 0, 0, buttonContainer.getMeasuredHeight())" in SHEET
    assert "LocaleController.isRTL" in java_block(SHEET, "private void updateLayouts()")


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_actual_edit_card_geometry_and_checked_paint(tmp_path):
    margins = java_block(SHEET, "private static void setEditCardMargins(")
    refresh = java_block(SHEET, "private void refreshEditPrivacyTones()")
    style = java_block(SHEET, "private void updatePrivacyCard()")
    checked = java_block(SHEET, "public void setChecked(boolean checked, boolean animated)")
    chrome = java_block(SHEET, "private void applyEditChrome()")
    constants = "\n".join(line for line in SHEET.splitlines() if
                           "private static final int EDIT_CARD_" in line)
    program = r'''
class PrivacyProbe {
    static float density=1f;
    static int dp(float d){return (int)Math.ceil(d*density);}
    static class ViewGroup {
        static class LayoutParams {
            static final int MATCH_PARENT=-1, WRAP_CONTENT=-2;
            int width,height;
            LayoutParams(int w,int h){width=w;height=h;}
        }
    }
    static class RecyclerView {
        static class LayoutParams extends ViewGroup.LayoutParams {
            int leftMargin, rightMargin, topMargin, bottomMargin;
            LayoutParams(int w,int h){super(w,h);}
            void setMargins(int l,int t,int r,int b){leftMargin=l;topMargin=t;rightMargin=r;bottomMargin=b;}
        }
    }
    static class View {
        static final int VISIBLE=0;
        ViewGroup.LayoutParams params=new RecyclerView.LayoutParams(-1,-2);
        int visibility=VISIBLE;
        int getVisibility(){return visibility;}
        ViewGroup.LayoutParams getLayoutParams(){return params;}
        void setLayoutParams(ViewGroup.LayoutParams value){params=value;}
        void requestLayout(){}
    }
    static class ToneColor { int color; void setTextColor(int c){color=c;} }
    record Card(int color,int radius){}
    static class ExpressiveStyle {
        int primary,surface,text,secondary;
        ExpressiveStyle(boolean light){
            primary=light?1:2; surface=light?3:4; text=light?5:6; secondary=light?7:8;
        }
        static ExpressiveStyle dialog(Theme.ResourcesProvider p){return new ExpressiveStyle(p.light);}
        static int ink(int color){return color==1?10:11;}
        static Card button(int surface,int radius,int ignored){return new Card(surface,radius);}
    }
    static class Theme {
        static final int key_featuredStickers_addButton=99,key_featuredStickers_buttonText=98;
        static int getColor(int key,ResourcesProvider p){return key;}
        static class ResourcesProvider {boolean light;}
    }
    static class BuiltInFeatures {static boolean enabled=true;static boolean redesignsEnabled(){return enabled;}}
    static class Checkbox extends View {
        boolean checked;
        int a,b;
        void setChecked(boolean value,boolean animated){checked=value;}
        void setColor(int x,int y){a=x;b=y;}
    }
    static class Button extends View {
        int radius,color,ink;
        static class Font { int size; void setTextSize(int i){size=i;} }
        Font text=new Font();
        void setRoundRadius(int r){radius=r;}
        void setColor(int c){color=c;}
        void setTextColor(int i){ink=i;}
        void setRound(){radius=24;}
        void setTextColorKey(int i){ink=i;}
    }
    static class Buttons extends View{
        int l,t,r,b;
        void setPadding(int left,int top,int right,int bottom){l=left;t=top;r=right;b=bottom;}
    }
    static final int PAGE_TYPE_SHARE=0;
    int pageType=0;
    boolean isEdit,isLive,liveSettings;
    Theme.ResourcesProvider resourcesProvider=new Theme.ResourcesProvider();
    ExpressiveStyle editPrivacyTones,privacyStyle,lastEditChromeTones;
    boolean privacyChecked;
    int backgroundPaddingLeft=6;
    Button button=new Button();
    Buttons buttonContainer=new Buttons();
    ToneColor titleTextView=new ToneColor(),subtitleTextView=new ToneColor();
    Checkbox radioButton=new Checkbox(),checkBox=new Checkbox();
    Card card;
    void setBackground(Card c){card=c;}
    void invalidate(){}
''' + constants + margins + refresh + style + checked + chrome + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            for(boolean light:new boolean[]{false,true}){
                PrivacyProbe p=new PrivacyProbe();
                p.resourcesProvider.light=light;
                p.refreshEditPrivacyTones();check(p.editPrivacyTones==null);
                p.isEdit=true;p.refreshEditPrivacyTones();check(p.editPrivacyTones!=null);
                p.applyEditChrome();
                View row=new View();
                setEditCardMargins(row,true);
                RecyclerView.LayoutParams m=(RecyclerView.LayoutParams)row.getLayoutParams();
                check(m.leftMargin==dp(16)&&m.rightMargin==dp(16)&&m.topMargin==dp(2)&&m.bottomMargin==dp(2));
                check(p.buttonContainer.l==m.leftMargin&&p.buttonContainer.r==m.rightMargin);
                check(p.button.radius==28&&p.button.color==p.editPrivacyTones.primary&&p.button.getLayoutParams().height==dp(56));
                p.privacyStyle=p.editPrivacyTones;
                p.updatePrivacyCard();
                check(p.card.color==p.privacyStyle.surface&&p.card.radius==20&&p.titleTextView.color==p.privacyStyle.text);
                p.setChecked(true,true);
                check(p.card.color==p.privacyStyle.primary&&p.card.radius==28&&p.radioButton.checked&&p.titleTextView.color==ExpressiveStyle.ink(p.card.color));
                p.setChecked(false,true);
                check(!p.radioButton.checked&&p.card.color==p.privacyStyle.surface);
                p.pageType=1;p.applyEditChrome();
                check(p.button.getLayoutParams().height==dp(48)&&p.buttonContainer.l==dp(10)+6);
                p.pageType=PAGE_TYPE_SHARE;p.applyEditChrome();
                p.isLive=true;p.refreshEditPrivacyTones();check(p.editPrivacyTones==null);
                p.applyEditChrome();check(p.button.getLayoutParams().height==dp(48));
                p.isLive=false;BuiltInFeatures.enabled=false;p.refreshEditPrivacyTones();check(p.editPrivacyTones==null);
                BuiltInFeatures.enabled=true;
                setEditCardMargins(row,false);
                check(m.leftMargin==0&&m.rightMargin==0&&m.topMargin==0&&m.bottomMargin==0);
            }
        }
    }
}
'''
    path = tmp_path / "PrivacyProbe.java"
    path.write_text(program)
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "PrivacyProbe"], check=True)
