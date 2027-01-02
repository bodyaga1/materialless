"""Profile quick actions are optional on ordinary expressive person profiles."""
from pathlib import Path
import subprocess

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
PROFILE = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
EXPRESSIVE = (ROOT / "app/exteraless/settingslist/ExpressiveProfile.java").read_text()


def test_optional_shortcut_uses_current_viewer_and_peer(tmp_path):
    methods = "\n".join(java_block(PROFILE, signature) for signature in (
        "private boolean hasOptionalProfileShortcut()",
        "private String profileShortcutPreference()",
        "private ActionBarMenuSubItem getProfileShortcutItem()",
        "private boolean canPinProfileGiftShortcut()",
        "private void setProfileShortcut(int id)",
    ))
    file = tmp_path / "ProfileQuickAction.java"
    file.write_text('''
import java.util.HashMap;
public class ProfileQuickAction {
    static final int gift_premium=38, edit_color=40, profile_studio=9505, pin_profile_gift_shortcut=9506;
    static class View { static final int VISIBLE=0; }
    static class ActionBarMenuSubItem {
        int visibility=View.VISIBLE, clicks;
        int getVisibility(){return visibility;}
        void performClick(){clicks++;}
    }
    static class Menu {
        final HashMap<Integer,ActionBarMenuSubItem> items=new HashMap<>();
        ActionBarMenuSubItem getSubItem(int id){return items.get(id);}
    }
    static class UserConfig {
        long owner=100;
        long getClientUserId(){return owner;}
    }
    static class Prefs {
        HashMap<String,Integer> data=new HashMap<>();
        int getInt(String key,int fallback){return data.getOrDefault(key,fallback);}
        Prefs edit(){return this;}
        Prefs putInt(String k,int v){data.put(k,v);return this;}
        void apply(){}
    }
    static class MessagesController {
        Prefs prefs=new Prefs();
        Prefs getMainSettings(){return prefs;}
    }
    long userId=200, chatId=0, profileShortcutMenuOwner=100;
    boolean myProfile,isBot,isFinished;
    Object currentEncryptedChat, expressiveProfile=new Object();
    final UserConfig userConfig=new UserConfig();
    final MessagesController controller=new MessagesController();
    final Menu otherItem=new Menu();
    int binds;
    UserConfig getUserConfig(){return userConfig;}
    MessagesController getMessagesController(){return controller;}
    long getDialogId(){return chatId!=0?-chatId:userId;}
    void bindExpressiveActions(){binds++;}
''' + methods + '''
    void check(boolean ok){if(!ok)throw new AssertionError();}
    void run(){
        ActionBarMenuSubItem gift=new ActionBarMenuSubItem(), studio=new ActionBarMenuSubItem();
        otherItem.items.put(gift_premium,gift);otherItem.items.put(profile_studio,studio);
        otherItem.items.put(pin_profile_gift_shortcut,new ActionBarMenuSubItem());
        otherItem.items.put(edit_color,new ActionBarMenuSubItem());
        check(hasOptionalProfileShortcut() && getProfileShortcutItem()==null && canPinProfileGiftShortcut());
        setProfileShortcut(gift_premium); check(getProfileShortcutItem()==gift && gift.clicks==0 && binds==1);
        // Long-press removal changes only the preference, never invokes the gift action.
        setProfileShortcut(-1); check(getProfileShortcutItem()==null && gift.clicks==0 && binds==2);
        // Other existing menu shortcuts remain selectable; synthetic pin command never becomes a shortcut.
        setProfileShortcut(profile_studio); check(getProfileShortcutItem()==studio);
        setProfileShortcut(pin_profile_gift_shortcut); check(getProfileShortcutItem()==studio);
        userId=201;check(getProfileShortcutItem()==null);
        userId=200;check(getProfileShortcutItem()==studio);
        userConfig.owner=101;check(getProfileShortcutItem()==null && !canPinProfileGiftShortcut());
        setProfileShortcut(gift_premium);check(getProfileShortcutItem()==null);
        profileShortcutMenuOwner=101;check(getProfileShortcutItem()==null);
        setProfileShortcut(gift_premium);check(getProfileShortcutItem()==gift);
        gift.visibility=8;check(getProfileShortcutItem()==null && !canPinProfileGiftShortcut());
        setProfileShortcut(-1);setProfileShortcut(gift_premium);gift.visibility=View.VISIBLE;
        check(getProfileShortcutItem()==null); // hidden/unavailable gift could not be pinned
        userConfig.owner=100;profileShortcutMenuOwner=100;check(getProfileShortcutItem()==studio);
        // Classic and non-user profile shortcuts retain the existing default behavior.
        userId=100;check(!hasOptionalProfileShortcut() && getProfileShortcutItem()==otherItem.getSubItem(edit_color));
        userId=0;chatId=42;check(!hasOptionalProfileShortcut() && getProfileShortcutItem()==gift && !canPinProfileGiftShortcut());
        chatId=0; userId=200; isBot=true;check(!hasOptionalProfileShortcut() && !canPinProfileGiftShortcut());
        isBot=false;currentEncryptedChat=new Object();check(!hasOptionalProfileShortcut() && !canPinProfileGiftShortcut());
    }
    public static void main(String[] args){new ProfileQuickAction().run();}
}
''')
    subprocess.run(["javac", str(file)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ProfileQuickAction"], check=True)


def test_quick_action_menu_and_primary_width_wiring():
    menu = java_block(PROFILE, "private void createActionBarMenu(boolean animated)")
    gift = menu[menu.index("StarsController.getInstance(currentAccount).loadStarGifts();"):]
    assert gift.index("otherItem.addSubItem(gift_premium") < gift.index("otherItem.addSubItem(pin_profile_gift_shortcut")
    assert "expressiveProfile != null && hasOptionalProfileShortcut()" in gift
    assert "if (canPinProfileGiftShortcut()) setProfileShortcut(gift_premium);" in PROFILE
    bind = java_block(PROFILE, "private void bindExpressiveActions()")
    assert "hasOptionalProfileShortcut() || selectedId == gift_premium" in bind
    assert "otherItem.setSubItemShown(pin_profile_gift_shortcut" in bind
    assert "selectedId != gift_premium" in bind
    assert "setLeadingShortcut(selectedShortcut == null ? 0" in bind
    assert "this::showProfileShortcutOptions" in bind
    options = java_block(PROFILE, "private boolean showProfileShortcutOptions(View anchor)")
    assert '"Скрыть кнопку", "Hide button"' in options
    assert "() -> setProfileShortcut(-1)" in options
    menu_longpress = java_block(PROFILE, "private void bindProfileShortcutMenu()")
    assert "id != pin_profile_gift_shortcut" in menu_longpress
    assert "setProfileShortcut(id);" in menu_longpress
    # Actual row: expanding message pill has weight=1 while icon buttons take fixed widths.
    profile_bind = java_block(EXPRESSIVE, "public boolean bind(int mask, boolean notifications, boolean inCall, boolean animateActions)")
    assert "mainButton = bindActionButton(key, icon, text, false)" in profile_bind
    assert "trailingShortcut = bindActionButton(shortcut, icon, text, true)" in profile_bind
    reflow = java_block(EXPRESSIVE, "private void syncPrimaryActions()")
    assert "width = isMain ? 0 : dp(52)" in reflow and "weight = isMain ? 1f : 0f" in reflow
    assert reflow.index("wanted.add(leadingShortcut)") < reflow.index("wanted.add(mainButton)")
    leading = java_block(EXPRESSIVE, "public void setLeadingShortcut(")
    assert "leadingShortcut = null" in leading and "syncPrimaryActions();" in leading
