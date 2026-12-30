"""The welcome editor uses the shared full-width Material title, without fake peer badges."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CHAT = (UI / "ChatActivity.java").read_text()
BAR = (UI / "ActionBar/ActionBar.java").read_text()


def test_welcome_entry_reuses_native_header_not_peer_identity():
    owner = (UI / "ChatEditActivity.java").read_text()
    entry = owner[owner.index("welcomeMessagesCell.setOnClickListener") : owner.index("checkWelcomeMessagesValue();", owner.index("welcomeMessagesCell.setOnClickListener"))]
    assert 'args.putInt("chatMode", ChatActivity.MODE_WELCOME_MESSAGES)' in entry
    assert 'args.putLong("welcome_messages_chat_id", chatId)' in entry and 'presentFragment(chatActivity)' in entry
    assert 'actionBar.setCenterTitleAndGlass(true);\n                actionBar.setTitle(getString(R.string.WelcomeMessage));' in CHAT
    assert 'menu.setCenteredTitle(!useMaterialWelcomeHeader() &&' in CHAT
    assert 'chatMode == MODE_WELCOME_MESSAGES && !useMaterialWelcomeHeader()' in CHAT
    title = java_block(CHAT, "public void updateTitle(boolean animated)")
    assert 'titleBadges = chatMode == MODE_WELCOME_MESSAGES\n                    ? Collections.emptyList() : com.exteragram.messenger.badges.BadgesController.INSTANCE.getBadges(owner)' in title
    assert 'avatarContainer.setBadgeDocumentIds(titleBadgeIds)' in title
    assert 'if (!titleBadges.isEmpty())' in title
    visibility = java_block(CHAT, "private void checkUi_avatarContainerVisibility()")
    assert 'if (useMaterialWelcomeHeader())' in visibility and 'avatarContainer.setVisibility(View.GONE);\n                return;' in visibility
    assert 'centerTitleAndGlass && separateGlassButtons' in BAR
    assert 'drawSolidShape(canvas, titleLeft, t, titleLeft + titleWidth, b, p, 1f)' in BAR


def test_welcome_dispatch_and_title_bounds(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    gate = java_block(CHAT, "private boolean useMaterialWelcomeHeader()").replace("app.exteraless.appearance.", "")
    initial = java_block(CHAT, "if (useMaterialWelcomeHeader()) {")
    start = CHAT.index("if (chatMode == MODE_PINNED) {\n            actionBar.setReserveTitleMenuSlot(true);")
    finish = CHAT.index("\n\n        chatInputViewsContainer", start)
    setup = CHAT[start:finish]
    geometry = "\n".join(java_block(BAR, signature) for signature in (
        "private int centeredGlassTitleLeft()", "private int centeredGlassTitleRight(int width)", "private int centeredGlassTitleX(int width)",
    )).replace("app.exteraless.appearance.", "")
    probe = tmp_path / "HeaderProbe.java"
    probe.write_text('''
class HeaderProbe {
    static double density=1;
    static int dp(int d){return (int)Math.ceil(d*density);}
    static int MODE_PINNED=3,MODE_WELCOME_MESSAGES=9;
    int chatMode=MODE_WELCOME_MESSAGES;
    boolean isComments;
    static class ChatHeaderUiHelper {
        static boolean separate=true;
        static boolean isSeparateButtonsStyle(){return separate;}
        static int getEdgeMargin(){return dp(21)/2;}
        static int getRightGap(){return dp(25)/2;}
        static int getTitleInsetWithBackButton(){return getEdgeMargin()+dp(46)+getRightGap();}
    }
    static class R {static class string {static int WelcomeMessage=1;}}
    static String getString(int n){return "Приветствие";}
    static int VISIBLE=0;
    static class View {
        static int GONE=8;
        int visibility=VISIBLE;
        void setVisibility(int value){visibility=value;}
        int getVisibility(){return visibility;}
    }
    static class Avatar extends View {void setActionBar(Bar bar){}}
    static class Bar {
        boolean center,doNotDrawGlassMenu,reserved;
        int forced,minimum;
        String title;
        void setCenterTitleAndGlass(boolean value){center=value;}
        void setTitle(String value){title=value;}
        void setReserveTitleMenuSlot(boolean value){reserved=value;}
        void setChatAvatarContainer(Avatar a){}
        void setForcedMenuWidth(int value){forced=value;}
        void setForcedMenuMinWidth(int value){minimum=value;}
    }
    Bar actionBar=new Bar(); Avatar avatarContainer=new Avatar();
    '''+gate+'''
    void createHeader(){'''+initial+'''}
    void setupHeader(){'''+setup+'''}
    View backButtonImageView=new View();
    Object menu=new Object();
    boolean isSearchFieldVisible,symmetricTitlePill,reserveTitleMenuSlot,separateGlassButtons=true;
    boolean menuHasVisibleItems(){return false;}
    int measuredMenuPillLeft(int width){return width;}
    '''+geometry+'''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(boolean separate:new boolean[]{false,true}) {
            ChatHeaderUiHelper.separate=separate;
            HeaderProbe h=new HeaderProbe();
            h.createHeader();h.setupHeader();
            check(h.actionBar.center==separate);
            check(h.avatarContainer.visibility==(separate?View.GONE:VISIBLE));
            check(h.actionBar.doNotDrawGlassMenu==!separate);
            check(h.actionBar.forced==(separate?0:dp(46)));
            if(separate){
                check("Приветствие".equals(h.actionBar.title));
                for(double scale:new double[]{1,1.25,2,3.5}) {
                    density=scale;
                    for(int dpWidth:new int[]{240,320,400,720}) {
                        int w=dp(dpWidth),left=h.centeredGlassTitleLeft(),right=h.centeredGlassTitleRight(w);
                        check(left==ChatHeaderUiHelper.getEdgeMargin()+dp(46)+ChatHeaderUiHelper.getRightGap());
                        check(right==w-ChatHeaderUiHelper.getEdgeMargin());
                        check(right>left && h.centeredGlassTitleX(w)==(left+right)/2);
                    }
                }
            }
        }
        ChatHeaderUiHelper.separate=true;
        HeaderProbe regular=new HeaderProbe();regular.chatMode=0;regular.createHeader();regular.setupHeader();
        check(regular.actionBar.title==null && regular.actionBar.forced==0 && regular.avatarContainer.visibility==VISIBLE);
    }
}
''')
    subprocess.run([javac, str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "HeaderProbe"], check=True, timeout=30)
