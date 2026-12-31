import java.util.*;

public class SettingsDeepLinkTest {
    static final String HOST_NAGRAM="nasettings",HOST_EXTERALESS="exteraless";
    static final String MATERIALLESS_CHANNEL="oppochatt";
    static final String HOST_MATERIALLESS="materialless",MATERIALLESS_SETTINGS_DOMAIN="materialless.bonanalama.workers.dev";
    static final Map<String,String> TRANSLATOR_ROWS=new HashMap<>(),MOVED_ROWS=new HashMap<>(),NAGRAM_ROWS=new HashMap<>(),SEARCH_TITLE_ALIASES=new HashMap<>();
    // PRODUCTION_ALIASES
    // PRODUCTION_SCREENS
    // PRODUCTION_ROUTES
    static class Activity {}
    static class Uri {
        final List<String> segments;
        final String row, host;
        String value;
        Uri(String path,String row){this(MATERIALLESS_SETTINGS_DOMAIN,path,row);}
        Uri(String host,String path,String row){segments=Arrays.asList(path.split("/"));this.row=row;this.host=host;}
        List<String> getPathSegments(){return segments;}
        String getScheme(){return "https";}
        String getHost(){return host;}
        String getPath(){return "/"+String.join("/",segments);}
        static String encode(String value){return value.replace(" ", "%20");}
        String getQueryParameter(String key){return "r".equals(key)?row:"v".equals(key)?value:null;}
    }
    static class TextUtils {static boolean isEmpty(String value){return value==null||value.isEmpty();}}
    static class AndroidUtilities {static void runOnUIThread(Runnable task){task.run();}}
    static class BaseFragment {}
    static class BaseNekoSettingsActivity extends BaseFragment {String target;void scrollToRow(String key,Runnable unknown){target=key;}}
    static class BaseNekoXSettingsActivity extends BaseFragment {
        String target,importedValue;
        void scrollToRow(String key,Runnable unknown){target=key;}
        void importToRow(String key,String value,Runnable unknown){target=key; importedValue=value;}
    }
    interface Callback {void presentFragment(BaseFragment fragment);}
    static class PasscodeHelper {static String getSettingsKey(){return "AbC9_xYzQ1";}}
    static class OpenExteraSettingsActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraGeneralActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraAppearanceActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraOtherActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraAyuMomentsActivity extends BaseNekoSettingsActivity {}
    static class PillStackSettingsActivity extends BaseNekoSettingsActivity {}
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
        String requested;
        static MateriallessSettingsActivity forRow(String row){
            var screen=new MateriallessSettingsActivity();screen.requested=row;return screen;
        }
    }
    static class MessageMotionSettingsActivity extends BaseNekoSettingsActivity {}
    static class QuickStickersSettingsActivity extends BaseNekoSettingsActivity {}
    static class InAppNotificationsSettingsActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraCloudActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraGlyphActivity extends BaseNekoSettingsActivity {}
    static class WeatherSettingsActivity extends BaseNekoSettingsActivity {}
    static class IconPacksActivity extends BaseNekoSettingsActivity {}
    static class AiSettingsActivity extends BaseNekoSettingsActivity {}
    static class NekoPasscodeSettingsActivity extends BaseNekoSettingsActivity {}
    static class NekoEmojiSettingsActivity extends BaseNekoSettingsActivity {}
    static class NekoTranslatorSettingsActivity extends BaseNekoXSettingsActivity {}
    static class MateriallessAboutActivity extends BaseFragment {}
    static class PluginsActivity extends BaseFragment {}
    static class PrivacySettingsActivity extends BaseFragment {}
    static class LiteModeSettingsActivity extends BaseFragment {}
    static class OpenExteraChatsActivity extends BaseNekoSettingsActivity {
        static final int SCREEN_MENUS=1,SCREEN_MEDIA=2,SCREEN_HIDING=3;
        int section;
        OpenExteraChatsActivity(){}OpenExteraChatsActivity(int screen){section=screen;}
    }
    static class OpenExteraAppNavigationActivity extends BaseFragment {String target;void scrollToRow(String key,Runnable unknown){target=key;}}
    static int sendLogsCalls;
    static void sendLogs(Activity activity,boolean value){sendLogsCalls++;}

    static void roundTrip(String key,String row,Class<?> expected) {
        String path=linkPathFor(key);
        if(!isDeepLink(path))throw new AssertionError("Generated link not recognized: "+path);
        BaseFragment[] opened={null};boolean[] unknown={false};
        processDeepLink(new Activity(),new Uri(path,row),screen->opened[0]=screen,()->unknown[0]=true);
        if(unknown[0]||opened[0]==null||opened[0].getClass()!=expected)throw new AssertionError("Broken settings link: "+path);
        if(!row.equals(((BaseNekoSettingsActivity)opened[0]).target))throw new AssertionError("Row was lost: "+row);
        if(opened[0] instanceof MateriallessSettingsActivity s && !row.equals(s.requested))throw new AssertionError("Did not resolve destination before opening");
    }
    static BaseFragment direct(String path, String row, Class<?> expected, String expectedRow) {
        BaseFragment[] opened={null}; boolean[] unknown={false};
        processDeepLink(new Activity(),new Uri(path,row),screen->opened[0]=screen,()->unknown[0]=true);
        if(unknown[0]||opened[0]==null||opened[0].getClass()!=expected)
            throw new AssertionError("Wrong direct route: "+path+" row="+row);
        String target = opened[0] instanceof BaseNekoSettingsActivity screen ? screen.target
                : opened[0] instanceof BaseNekoXSettingsActivity screenX ? screenX.target
                : opened[0] instanceof OpenExteraAppNavigationActivity navigation ? navigation.target : null;
        if(!expectedRow.equals(target)) throw new AssertionError("Wrong target row: "+target);
        return opened[0];
    }
    public static void main(String[] args) {
        roundTrip("materialless","inputPlate",MateriallessSettingsActivity.class);
        BaseFragment[] about = {null};
        processDeepLink(new Activity(), new Uri("nasettings/about",null), screen -> about[0] = screen,
                () -> { throw new AssertionError("Existing legacy About link rejected"); });
        if (!(about[0] instanceof MateriallessAboutActivity)) throw new AssertionError("Wrong About screen");
        if (!isMateriallessSettingsLink(new Uri("MATERIALLESS","MATERIALLESS/ApPeArAnCe","MD3LOADING"))
                || !isTelegramSettingsLink("OPPOCHATT/MATERIALLESS/APPEARANCE")
                || isMateriallessSettingsLink(new Uri("notmaterialless","MATERIALLESS/APPEARANCE","MD3LOADING"))
                || isTelegramSettingsLink("OPPOCHATT/MATERIALLESS/UNKNOWN"))
            throw new AssertionError("Case-insensitive known settings route rejected (or external/unknown admitted)");
        direct("MATERIALLESS","INPUTPLATE",MateriallessSettingsActivity.class,"INPUTPLATE");
        direct("OPPOCHATT/MATERIALLESS/APPEARANCE","MD3LOADING",OpenExteraAppearanceActivity.class,"MD3LOADING");
        direct("materialless/appearance","USESYSTEMEMOJI",NekoEmojiSettingsActivity.class,"USESYSTEMEMOJI");
        BaseFragment moved = direct("materialless/chats","DEFAULTDELETEMENU",OpenExteraChatsActivity.class,"DEFAULTDELETEMENU");
        if (((OpenExteraChatsActivity)moved).section != OpenExteraChatsActivity.SCREEN_MENUS)
            throw new AssertionError("Mixed-case moved row did not open menus");
        moved = direct("NASETTINGS/EXTERALESS_CHATS","VIDEOPLAYERDECODER",OpenExteraChatsActivity.class,"VIDEOPLAYERDECODER");
        if (((OpenExteraChatsActivity)moved).section != OpenExteraChatsActivity.SCREEN_MEDIA)
            throw new AssertionError("Mixed-case legacy scoped row did not open media");
        direct("NASETTINGS/GENERAL","MAINTABSHIDETITLES",OpenExteraAppNavigationActivity.class,"MAINTABSHIDETITLES");
        direct("NASETTINGS/QUICK_STICKERS","qsSpeed",QuickStickersSettingsActivity.class,"qsSpeed");
        direct("materialless/chats","SHAREDLOCALPREMIUM",MateriallessSettingsActivity.class,"localPremium");
        direct("materialless/general","TRANSLATETOLANG",NekoTranslatorSettingsActivity.class,"TranslateTo");
        Uri importUri = new Uri("NASETTINGS/EXTERALESS_GENERAL","TRANSLATIONPROVIDER");
        importUri.value="AbC_9";
        BaseFragment[] imported={null};
        processDeepLink(new Activity(), importUri, screen->imported[0]=screen, ()->{throw new AssertionError("legacy translator import route rejected");});
        if (!(imported[0] instanceof NekoTranslatorSettingsActivity translator)
                || !"translationProvider".equals(translator.target) || !"AbC_9".equals(translator.importedValue))
            throw new AssertionError("Translator row alias or opaque value changed");
        direct("NASETTINGS/"+PasscodeHelper.getSettingsKey(),"OpaqueRow",NekoPasscodeSettingsActivity.class,"OpaqueRow");
        boolean[] wrongSecretRejected={false};
        processDeepLink(new Activity(), new Uri("nasettings/"+PasscodeHelper.getSettingsKey().toLowerCase(Locale.ROOT),"OpaqueRow"),
                screen->{throw new AssertionError("Case-folded passcode secret unexpectedly accepted");},()->wrongSecretRejected[0]=true);
        if (!wrongSecretRejected[0]) throw new AssertionError("Wrong-case passcode token was not rejected");
        processDeepLink(new Activity(), new Uri("nasettings/send_logs",null),
                screen->{throw new AssertionError("Log action unexpectedly navigated");},
                ()->{throw new AssertionError("Exact existing log action rejected");});
        if(sendLogsCalls != 1) throw new AssertionError("Exact log action not called");
        for (String path : new String[]{"NASETTINGS/send_logs", "NaSettings/send_logs", "nasettings/SEND_LOGS", "NASETTINGS/SEND_LOGS"}) {
            boolean[] rejected={false};
            processDeepLink(new Activity(), new Uri(path,null),
                    screen->{throw new AssertionError("Mixed-case log action opened a fragment");},()->rejected[0]=true);
            if (!rejected[0] || sendLogsCalls != 1) throw new AssertionError("Log action broadened: "+path);
        }
        if (!isMateriallessSettingsLink(new Uri("materialless","inputPlate"))
                || !isTelegramSettingsLink("exteraless/materialless")
                || isTelegramSettingsLink("materialless")
                || !isTelegramSettingsLink("oppochatt/materialless")
                || !isTelegramSettingsLink("oppochatt/materialless/appearance")
                || isTelegramSettingsLink("oppochatt/materialless/unknown")
                || isTelegramSettingsLink("oppochatt/1234")
                || isMateriallessSettingsLink(new Uri("v1/profiles","inputPlate"))
                || !settingsLink("t.me","materialless","inputPlate",null)
                        .equals("https://materialless/materialless?r=inputPlate")
                || !isMateriallessSettingsLink(new Uri("materialless","materialless","hideViaBot"))
                || isMateriallessSettingsLink(new Uri("materialless.invalid","materialless","hideViaBot"))
                || !withChannelLink(settingsLink("t.me","materialless","hideViaBot",null))
                        .equals("https://materialless/materialless?r=hideViaBot\nhttps://t.me/oppochatt")) {
            throw new AssertionError("Wrong materialless settings link");
        }
        BaseFragment[] opened = {null};
        processDeepLink(new Activity(), new Uri("oppochatt/materialless", "inputPlate"),
                screen -> opened[0] = screen, () -> { throw new AssertionError("Channel URL was rejected"); });
        if (!(opened[0] instanceof MateriallessSettingsActivity screen) || !"inputPlate".equals(screen.target)) {
            throw new AssertionError("Channel URL lost the target row");
        }
        roundTrip("exteraless_general","pushServiceType",OpenExteraGeneralActivity.class);
        roundTrip("quick_stickers","qsSpeed",QuickStickersSettingsActivity.class);
        roundTrip("message_motion","message_motion_in_style",MessageMotionSettingsActivity.class);
        roundTrip("in_app_notifications","in_app_private",InAppNotificationsSettingsActivity.class);
        System.out.println("Settings links and row navigation: all checks passed");
    }
}
