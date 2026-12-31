"""The edit-history viewer has its own expressive header, not a chat search title."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
HISTORY = (JAVA / "com/radolyn/ayugram/ui/AyuMessageHistory.java").read_text()


class AyuHistoryHeaderTest(unittest.TestCase):
    def test_scoped_entry_and_native_search(self):
        chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
        assert "presentFragment(new AyuMessageHistory(selectedObject));" in chat
        assert "final boolean materialHeader = ChatHeaderUiHelper.isSeparateButtonsStyle();" in HISTORY
        assert "setupGlassActionBar(frameLayout, listView);\n        if (materialHeader)" in HISTORY
        assert "searchItem.setSearchPaddingStart(materialHeader ? 23 : 12);" in HISTORY
        assert "menu.addItem(0, R.drawable.outline_header_search).setIsSearchField(true)" in HISTORY
        assert "searchItem.setContentDescription(getString(R.string.Search))" in HISTORY
        for callback in ("onSearchExpand()", "onSearchCollapse()", "onTextChanged(EditText editText)", "onSearchPressed(EditText editText)"):
            assert callback in HISTORY
        assert "applySearchFilter();" in HISTORY

    def test_header_title_id_and_style_in_both_modes(self):
        java = shutil.which("java")
        if not java:
            self.skipTest("Java runtime required")
        content = HISTORY[HISTORY.index("        final String historyTitle"):HISTORY.index("        actionBar.setActionBarMenuOnItemClick")]
        style_start = HISTORY.index("        if (materialHeader) {", HISTORY.index("setupGlassActionBar(frameLayout, listView);"))
        styling = HISTORY[style_start:HISTORY.index("\n\n        return fragmentView;", style_start)]
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "HistoryHeaderProbe.java"
            path.write_text("""
class HistoryHeaderProbe {
    static boolean modern;
    static String getString(int n) { return "История изменений"; }
    static class R {
        static class string {static int EditsHistoryMenuText=1;}
        static class drawable {static int ic_ab_back=2;}
    }
    static class Theme {
        static int key_chat_messagePanelIcons=1, key_windowBackgroundWhiteBlackText=2, key_windowBackgroundWhiteGrayText2=3;
    }
    static class TextUtils {static boolean isEmpty(String s) {return s==null || s.isEmpty();}}
    static class ChatHeaderUiHelper {static boolean isSeparateButtonsStyle(){return modern;}}
    static class Message {int getId(){return 73608;}}
    static class Bar {
        String title, subtitle; int flags;
        void setBackButtonImage(int res){if(res!=2)throw new AssertionError();}
        void setAllowOverlayTitle(boolean a){}
        void setTitle(String s){title=s;} void setSubtitle(String s){subtitle=s;}
        void setSeparateGlassButtons(boolean a){flags|=1;}
        void setCenterTitleAndGlass(boolean a){flags|=2;}
        void setDrawGlassMiddlePill(boolean a){flags|=4;}
        void setTransparentHeaderSurface(boolean a){flags|=8;}
        void setAlignChatMenuToEdge(boolean a){flags|=16;}
    }
    static class ThemeBind {
        static void actionBarItemsColor(Bar a,int key,Object res,boolean mode){a.flags|=32;if(key!=1||mode)throw new AssertionError();}
        static void actionBarTitleColor(Bar a,int key,Object res){a.flags|=64;if(key!=2)throw new AssertionError();}
        static void actionBarSubtitleColor(Bar a,int key,Object res){a.flags|=128;if(key!=3)throw new AssertionError();}
    }
    Bar actionBar = new Bar();
    Message messageObject=new Message();
    Object getResourceProvider(){return null;}
    void apply(String name) {
""" + content + styling + """
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for (boolean m : new boolean[]{true,false}) {
            modern=m;
            for (String name : new String[]{null, "", "Дашуля🕊❤️", "A long chat name"}){
                HistoryHeaderProbe h=new HistoryHeaderProbe();
                h.apply(name);
                boolean missing=TextUtils.isEmpty(name);
                check(h.actionBar.title.equals(m||missing?"История изменений":name));
                check(h.actionBar.subtitle.equals(m?(missing?"#73608":name+" · #73608"):"73608"));
                check(h.actionBar.flags==(m?255:0));
            }
        }
    }
}
""", encoding="utf-8")
            subprocess.run([java, str(path)], check=True, timeout=30)
