import java.util.*;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.R;

public class SettingsNavigationTest {
    static class Fragment { int page; }
    static class BaseNekoSettingsActivity extends Fragment {
        static final int TYPE_SHADOW=1, TYPE_HEADER=4, TYPE_CHECK=3, TYPE_DETAIL_SETTINGS=6;
        final Map<String,Integer> rowMap = new HashMap<>();
        Fragment opened;
        void updateRows() { rowMap.clear(); }
        int addRow() { return rowMap.size(); }
        int addRow(String key) { rowMap.put(key, rowMap.size()); return rowMap.size()-1; }
        void presentFragment(Fragment target) { opened=target; }
        Object getParentLayout() { return null; }
        Controller getMessagesController() { return new Controller(); }
        Object getParentActivity() { return null; }
        BaseNekoSettingsActivity layout() { return this; }
        void rebuildAllFragmentViews(boolean a, boolean b) {}
    }
    static class Controller { void openByUserName(String name, Object screen, int type) {} }
    static class Flag {
        boolean value;
        boolean Bool() { return value; }
        void toggleConfigBool() { value=!value; }
    }
    static class FloatingDockConfig { static String tr(String ru,String en) { return en; } }
    static class NaConfig {
        static final NaConfig INSTANCE = new NaConfig();
        private final Flag newLoginDesign = new Flag();

        Flag getNewLoginDesign() { return newLoginDesign; }
    }
    static class ChatCardStyle {
        private static boolean enabled = true;

        static boolean enabled() { return enabled; }
        static int getBackdropPreset() { return 0; }
        static void setEnabled(boolean value) { enabled = value; }
    }
    static class AppearanceConfig { static Flag floatingDock=new Flag(),localPremiumFolderIcons=new Flag(); }
    static class ChatsConfig { static Flag textAnimation=new Flag(); }
    static class NekoConfig { static Flag unlimitedFavedStickers=new Flag(),disableVibration=new Flag(),localPremium=new Flag(); }
    static class NewYearHat { static boolean value,tilt; static boolean enabled(){return value;} static void setEnabled(boolean v){value=v;} static boolean tilted(){return tilt;} static void setTilted(boolean v){tilt=v;} }
    static class MslConfig { static final String KEY_ENABLED="list"; static boolean value; static boolean enabled(){return value;} static void setBool(String k,boolean v){value=v;} }
    static class BuiltInFeatures {
        static final String MATERIAL_MOTION="material_motion",PROFILE_DROPDOWN_MOTION="profile_dropdown_motion",SCROLL_APPEAR="scroll_appear",SCROLL_BLUR="scroll_blur",GARLAND="garland";
        static final String GROUP_HEADER_BUTTONS="group_header_buttons";
        static boolean groupHeaderButtons(){return redesignsEnabled() && bool(GROUP_HEADER_BUTTONS);}
        static final String MATERIALLESS_REDESIGNS="materialless_redesigns";
        static boolean redesignsEnabled(){return values.getOrDefault(MATERIALLESS_REDESIGNS,true);}
        static final String SEARCH_LEFT="dialogs_search_left", GHOST_BUTTON="dialogs_ghost_button";
        static boolean searchLeft(){return bool(SEARCH_LEFT);} static boolean ghostButton(){return bool(GHOST_BUTTON);}
        static boolean largeCards(){return large;} static boolean large;
        static int plateStyle(){return style;} static int style;
        static boolean garland(){return bool(GARLAND);} static boolean materialMotion(){return bool(MATERIAL_MOTION);}
        static final String SPRING_NAVIGATION="spring_navigation";
        static boolean springNavigation(){return values.getOrDefault(SPRING_NAVIGATION,true);}
        static boolean profileDropdownMotion(){return values.getOrDefault(PROFILE_DROPDOWN_MOTION,true);}
        static final String CENTERED_PROFILE="centered_profile";
        static boolean centeredProfile(){return expressiveSettings() && values.getOrDefault(CENTERED_PROFILE,true);}
        static boolean scrollAppear(){return values.getOrDefault(SCROLL_APPEAR,true);}
        static boolean scrollBlur(){return values.getOrDefault(SCROLL_BLUR,true);}
        static int scrollBlurStrength(){return 1;}
        static final String NEXT_CHAT_PREVIEW="next_chat_preview";
        static boolean nextChatPreview(){return values.getOrDefault(NEXT_CHAT_PREVIEW, true);}
        static final String EXPRESSIVE_SETTINGS="expressive",INPUT_PLATE="input",INPUT_PLATE_BLUR="blur",HEADER_PLATE="header",HIDE_SHORTCUTS="shortcuts",UNLINKED_STICKERS="unlinked",IN_APP="notifications",HIDE_UNUSED_SETTINGS="unused",HIDE_VIA_BOT="via_bot";
        static final Map<String,Boolean> values=new HashMap<>();
        static boolean bool(String k){return values.getOrDefault(k,false);}
        static void setBool(String k,boolean v){values.put(k,v);}
        static final String HEADER_PLATE_BLUR="header_blur", SEPARATE_MEDIA_ACTIONS="media_actions";
        static final String HEADER_SURFACE="header_surface", BOTTOM_SURFACE="bottom_surface";
        static boolean headerSurface(){return bool(HEADER_SURFACE);}
        static boolean bottomSurface(){return bool(BOTTOM_SURFACE);}
        static boolean headerPlateBlur(){return bool(HEADER_PLATE_BLUR);}
        static boolean separateMediaActions(){return bool(SEPARATE_MEDIA_ACTIONS);}
        static boolean expressiveSettings(){return bool(EXPRESSIVE_SETTINGS);} static boolean inputPlate(){return bool(INPUT_PLATE);} static boolean inputPlateBlur(){return bool(INPUT_PLATE_BLUR);} static boolean headerPlate(){return bool(HEADER_PLATE);} static boolean hideUnusedSettings(){return bool(HIDE_UNUSED_SETTINGS);} static boolean hideViaBot(){return bool(HIDE_VIA_BOT);} static boolean hideShortcuts(){return bool(HIDE_SHORTCUTS);} static boolean unlinkedStickers(){return bool(UNLINKED_STICKERS);} static boolean inAppEnabled(){return bool(IN_APP);} static int splashSpeed(){return 1;}
    }
    static class MessageMotion { static final String ENABLED="motion"; static boolean enabled(){return BuiltInFeatures.bool(ENABLED);} }
    static class QuickStickers { static final String ENABLED="stickers"; static boolean enabled(){return BuiltInFeatures.bool(ENABLED);} }
    static class Browser { static void openUrl(Object a,String u){} }
    static class AndroidUtilities { static void runOnUIThread(Runnable r){r.run();} }
    static class OpenExteraAppearanceActivity extends Fragment {}
    static class MaterialFontsActivity extends Fragment {}
    static class MaterialAccentActivity extends Fragment {}
    static class FloatingDockSettingsActivity extends Fragment {}
    static class FloatingDockStudio {
        static void open(Object activity, String page, String key, Runnable fallback) {
            if (!"home".equals(page) || key != null) throw new AssertionError("Wrong Studio route");
            fallback.run();
        }
    }
    static class MaterialSettingsListActivity extends Fragment {}
    static class OpenExteraChatsActivity extends Fragment { static final int SCREEN_MENUS=1,SCREEN_MEDIA=2,SCREEN_HIDING=3;OpenExteraChatsActivity(){}OpenExteraChatsActivity(int p){page=p;} }
    static class MessageMotionSettingsActivity extends Fragment {}
    static class ScrollAnimationSettingsActivity extends Fragment {}
    static class SectionAnimationSettingsActivity extends Fragment {}
    static class QuickStickersSettingsActivity extends Fragment {}
    static class InAppNotificationsSettingsActivity extends Fragment {}
    static class OpenExteraGeneralActivity extends Fragment { String row;void scrollToRow(String k,Object o){row=k;} }
    static class OpenExteraGlyphActivity extends Fragment {}
    static class OpenExteraAyuMomentsActivity extends Fragment {}
    static class OpenExteraCloudActivity extends Fragment {}
    static class OpenExteraOtherActivity extends Fragment {}
    static class BadgesAdminActivity extends Fragment {
        static boolean owner;
        static boolean canOpen(int account) { return owner; }
    }
    static class MateriallessUpdateActivity extends Fragment {}
    static class MateriallessAboutActivity extends Fragment {}
    static class SetupWizard extends Fragment {
        final boolean fromSettings;
        SetupWizard(boolean fromSettings) { this.fromSettings = fromSettings; }
    }
    static class SharedLocalPremium {
        static boolean hasGiftSession(int account) { return false; }
        static boolean enabled(long userId) { return false; }
        static final Set<Long> hiddenDecorations = new HashSet<>();
        static boolean hideNameDecoration(long userId) {
            return hiddenDecorations.contains(userId);
        }

        static void setHideNameDecoration(int account, boolean hide) {
            long userId = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
            if (hide) hiddenDecorations.add(userId);
            else hiddenDecorations.remove(userId);
        }
    }
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
        int currentAccount;
        boolean linkRequested;
        void toggleLocalPremium() { NekoConfig.localPremium.toggleConfigBool(); }
        org.telegram.messenger.UserConfig getUserConfig() { return org.telegram.messenger.UserConfig.getInstance(currentAccount); }
        void linkLocalPremiumReactions() { linkRequested = true; }
        // PRODUCTION_ROWS
        @Override BaseNekoSettingsActivity getParentLayout(){return null;}
        void changePlate(String key,boolean value){BuiltInFeatures.setBool(key,value);}
        String[] chatBackdropNames(){return new String[]{"Theme default", "Neutral", "Tonal", "High separation"};}
        void chooseChatBackdrop(){}
        void showRestartHint(){} void chooseSplashSpeed(){}
        void toggleRedesigns(){BuiltInFeatures.setBool(BuiltInFeatures.MATERIALLESS_REDESIGNS,!BuiltInFeatures.redesignsEnabled());refreshDesign();}
        void refreshDesign(){updateRows();} void chooseCardSize(){} void choosePlateStyle(){} void chooseScrollBlurStrength(){}
        Row find(String key){for(Row row:rows)if(key.equals(row.key))return row;throw new AssertionError("Missing setting "+key+" on page "+page);}
        Fragment open(String key){opened=null;find(key).action.run();return opened;}
        void verifyRows(){Set<String> seen=new HashSet<>();for(Row row:rows){if(row.key==null)continue;if(!seen.add(row.key))throw new AssertionError("Duplicate key "+row.key);if(row.title==null||row.title.isEmpty()||row.action==null)throw new AssertionError("Unusable setting "+row.key);}}
    }
    static void expect(boolean result,String message){if(!result)throw new AssertionError(message);}
    public static void main(String[] args) {
        MateriallessSettingsActivity root=new MateriallessSettingsActivity();root.updateRows();root.verifyRows();
        Fragment setup = root.open("onboarding");
        expect(setup instanceof SetupWizard && ((SetupWizard) setup).fromSettings,
                "setup wizard remains available from settings in manual mode");
        MateriallessSettingsActivity appearance=(MateriallessSettingsActivity)root.open("interface");appearance.updateRows();appearance.verifyRows();
        MateriallessSettingsActivity chats=(MateriallessSettingsActivity)root.open("messages");chats.updateRows();chats.verifyRows();
        expect(!chats.rowMap.containsKey("localPremiumReactions"), "reactions moved out of chat settings");
        MateriallessSettingsActivity premium = (MateriallessSettingsActivity) root.open("localPremiumMenu");
        premium.updateRows();
        premium.verifyRows();
        expect(premium.rows.stream().noneMatch(row -> "hideLocalPremiumNameDecoration".equals(row.key)),
                "name decoration setting is shown only when Local Premium is enabled");
        premium.open("localPremium");
        premium.updateRows();
        expect(premium.find("localPremium").checked.getAsBoolean(), "Local Premium switch is on its own page");
        expect(!premium.find("hideLocalPremiumNameDecoration").checked.getAsBoolean(), "name decoration is visible by default");
        premium.open("hideLocalPremiumNameDecoration");
        premium.updateRows();
        expect(premium.find("hideLocalPremiumNameDecoration").checked.getAsBoolean()
                        && premium.find("localPremium").checked.getAsBoolean(),
                "hiding the name decoration keeps Local Premium enabled");
        premium.open("hideLocalPremiumNameDecoration");
        expect(!premium.find("hideLocalPremiumNameDecoration").checked.getAsBoolean(), "name decoration can be restored");
        premium.open("localPremiumReactions");
        expect(premium.linkRequested && premium.find("localPremiumReactions").checked == null,
                "account linking is reachable without an extra switch");
        expect(!root.rowMap.containsKey("badges"), "public settings hide badge administration");
        BadgesAdminActivity.owner = true;
        root.updateRows();
        expect(root.open("badges") instanceof BadgesAdminActivity, "owner retains the badge menu");
        BadgesAdminActivity.owner = false;
        root.updateRows();
        MateriallessSettingsActivity notifications=(MateriallessSettingsActivity)root.open("notifications");notifications.updateRows();notifications.verifyRows();
        expect(root.open("privacy") instanceof OpenExteraAyuMomentsActivity,"Ayu privacy features remain reachable");
        expect(root.open("general") instanceof OpenExteraGeneralActivity,"exteraless general features remain reachable");
        expect(root.open("plugins") instanceof app.exteraless.plugins.ui.PluginsActivity,"plugin manager remains reachable");
        expect(appearance.open("appearance") instanceof OpenExteraAppearanceActivity,"original appearance settings remain reachable");
        expect(appearance.open("fontFamily") instanceof MaterialFontsActivity,"font preview route");
        expect(appearance.find("cardSize").subtitle.equals("Compact"),"default card size");
        BuiltInFeatures.large=true;
        for (String style : new String[]{"Classic", "Telegram Liquid Glass", "Frosted glass"}) {
            appearance.updateRows();
            expect(appearance.find("plateStyle").subtitle.equals(style),"selected surface: "+style);
            expect(appearance.find("cardSize").subtitle.equals("Large"),"restored card size");
            BuiltInFeatures.style = (BuiltInFeatures.style + 1) % 3;
        }
        for(String key:new String[]{"headerSurface","bottomSurface","materialMotion","selectionGarland","newYearHat","hatTilt","dialogsSearchLeft","dialogsGhostButton","groupHeaderButtons"}) {
            appearance.open(key); appearance.updateRows();
            expect(appearance.find(key).checked.getAsBoolean(),key+" enabled");
            appearance.open(key); expect(!appearance.find(key).checked.getAsBoolean(),key+" disabled");
        }
        expect(appearance.open("scrollAnimationEditor") instanceof ScrollAnimationSettingsActivity, "animation editor route");
        expect(appearance.open("sectionAnimationEditor") instanceof SectionAnimationSettingsActivity, "section animation presets route");
        expect(appearance.find("springNavigation").checked.getAsBoolean(), "smooth navigation is enabled by default");
        BuiltInFeatures.setBool(BuiltInFeatures.MATERIAL_MOTION, true);
        appearance.open("springNavigation");
        appearance.updateRows();
        expect(!appearance.find("springNavigation").checked.getAsBoolean() && BuiltInFeatures.materialMotion(),
                "smooth navigation can be disabled independently of Material animations");
        appearance.open("springNavigation");
        expect(BuiltInFeatures.springNavigation(), "smooth navigation can be restored");
        expect(appearance.find("profileDropdownMotion").checked.getAsBoolean(), "profile opening animation is enabled by default");
        appearance.open("profileDropdownMotion");
        expect(!BuiltInFeatures.profileDropdownMotion() && BuiltInFeatures.scrollAppear(), "profile animation has its own preference");
        appearance.open("profileDropdownMotion");
        expect(BuiltInFeatures.profileDropdownMotion(), "profile animation can be restored");
        boolean expressiveBeforeProfileCheck = BuiltInFeatures.expressiveSettings();
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, true);
        appearance.updateRows();
        expect(appearance.find("centeredProfile").checked.getAsBoolean(), "centered profile is enabled by default");
        appearance.open("centeredProfile");
        expect(!BuiltInFeatures.centeredProfile(), "side layout can be restored");
        appearance.open("centeredProfile");
        expect(BuiltInFeatures.centeredProfile(), "centered profile can be enabled again");
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, expressiveBeforeProfileCheck);
        appearance.updateRows();
        expect(appearance.find("scrollAppear").checked.getAsBoolean(), "scroll appearance is enabled by default");
        appearance.open("scrollAppear");
        expect(!BuiltInFeatures.scrollAppear(), "scroll appearance can be disabled independently");
        appearance.open("scrollAppear");
        expect(BuiltInFeatures.scrollAppear(), "scroll appearance can be restored");
        expect(appearance.find("scrollBlur").checked.getAsBoolean(), "motion blur is enabled by default");
        expect(appearance.find("scrollBlurStrength").subtitle.equals("Normal"), "motion blur strength defaults to normal");
        appearance.open("scrollBlur");
        expect(!BuiltInFeatures.scrollBlur() && BuiltInFeatures.scrollAppear(), "motion blur is independent");
        expect(appearance.find("chatCards").checked.getAsBoolean(), "chat cards are enabled by default");
        expect(appearance.find("chatBackdrop").subtitle.equals("Theme default"), "shows the current card backdrop");
        appearance.open("chatCards");
        expect(!ChatCardStyle.enabled(), "switch disables chat cards");
        expect(appearance.rows.stream().noneMatch(row -> "chatBackdrop".equals(row.key)), "backdrop setting requires cards");
        expect(!appearance.find("chatCards").checked.getAsBoolean(), "switch reads the disabled state after rebuilding");
        appearance.open("chatCards");
        expect(ChatCardStyle.enabled(), "switch re-enables chat cards");
        expect(appearance.find("chatCards").checked.getAsBoolean(), "switch reads the restored state after rebuilding");
        appearance.open("materiallessRedesigns");
        expect(!appearance.find("materiallessRedesigns").checked.getAsBoolean(), "classic appearance keeps its toggle visible");
        expect(appearance.rows.stream().noneMatch(row -> "profileDropdownMotion".equals(row.key)), "redesign controls are hidden in classic mode");
        appearance.open("materiallessRedesigns");
        expect(appearance.find("profileDropdownMotion").checked.getAsBoolean(), "restoring the redesign keeps the prior preferences");
        expect(!appearance.find("scrollBlur").checked.getAsBoolean(), "restoring the redesign keeps disabled preferences too");
        expect(appearance.open("floatingDockSettings") instanceof FloatingDockSettingsActivity,"disabled dock can still be configured");
        expect(appearance.open("materialSettingsList") instanceof MaterialSettingsListActivity,"disabled list can still be configured");
        expect(chats.find("nextChatPreview").checked.getAsBoolean(), "next chat preview is on by default");
        chats.open("nextChatPreview");
        expect(!BuiltInFeatures.nextChatPreview(), "turning off the card restores the standard preview");
        chats.open("nextChatPreview");
        expect(BuiltInFeatures.nextChatPreview(), "the next chat preview can be restored");
        expect(chats.open("chats") instanceof OpenExteraChatsActivity,"original chat options remain reachable");
        expect(chats.open("media").page==OpenExteraChatsActivity.SCREEN_MEDIA,"media route opens its own page");
        expect(chats.open("menus").page==OpenExteraChatsActivity.SCREEN_MENUS,"menu route opens its own page");
        expect(chats.open("hiding").page==OpenExteraChatsActivity.SCREEN_HIDING,"hidden elements open their own page");
        expect(notifications.open("pushServiceType") instanceof OpenExteraGeneralActivity,"push settings open general options");
        expect("pushServiceType".equals(((OpenExteraGeneralActivity)notifications.opened).row),"push settings highlight the right row");
        appearance.find("expressiveSettings").action.run();
        expect(BuiltInFeatures.expressiveSettings(),"Expressive switch enables the actual preference");
        appearance.find("expressiveSettings").action.run();
        expect(!BuiltInFeatures.expressiveSettings(),"Expressive switch can restore the standard layout");
        chats.find("textAnimation").action.run();expect(ChatsConfig.textAnimation.Bool(),"typing animation controls the real configuration flag");
        for(String key:new String[]{"messageMotion","quickStickers"}){chats.find(key).action.run();expect(chats.find(key).checked.getAsBoolean(),key+" enabled");chats.updateRows();expect(chats.find(key).checked.getAsBoolean(),key+" persists across rebuilding");}
        System.out.println("Unified settings navigation: all checks passed");
    }
}
