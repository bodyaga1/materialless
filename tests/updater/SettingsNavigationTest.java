import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import org.telegram.messenger.R;
import org.telegram.ui.Components.AlertsCreator;

public class SettingsNavigationTest {
    static class HeaderStylePicker { static String title(){return "Header style";} static String name(int s){return "Materialless";} static Object create(Object a,Object b,Runnable r){return new Object();} }
    record SurfaceEditor(String area) {}
    static class SurfaceControlsPicker {
        static String headerSummary(){return "Header options";}
        static String composerSummary(){return "Composer options";}
        static Object header(Object a,Object b,Runnable r){return new SurfaceEditor("header");}
        static Object composer(Object a,Object b,Runnable r){return new SurfaceEditor("composer");}
    }
    static class SurfaceStylePicker {static Object create(Object a,Object b,Runnable r){return new SurfaceEditor("material");}}
    static class ChatCardStylePicker {static String summary(){return "Standard · Standard";} static Object create(Object a,Object b,Runnable r){return new SurfaceEditor("cards");}}

    static class Fragment { int page; boolean isFinished; }
    static class Adapter { int notifications; void notifyDataSetChanged() { notifications++; } }
    static class BaseNekoSettingsActivity extends Fragment {
        static final int TYPE_SHADOW=1, TYPE_HEADER=4, TYPE_CHECK=3, TYPE_DETAIL_SETTINGS=6;
        final Map<String,Integer> rowMap = new HashMap<>();
        final HashMap<Integer,String> rowMapReverse = new HashMap<>();
        int rowCount;
        Fragment opened;
        Adapter listAdapter = new Adapter();
        protected void updateRows() { rowCount=0; rowMap.clear(); rowMapReverse.clear(); }
        int addRow() { return rowCount++; }
        int addRow(String key) {
            int row = rowCount++;
            rowMap.put(key, row);
            rowMapReverse.put(row, key);
            return row;
        }
        public String getSearchRowTitle(String key) { return null; }
        // PRODUCTION_SEARCH_ROWS
        // PRODUCTION_RESOLVE_KEY
        void presentFragment(Fragment target) { opened=target; }
        Object getParentLayout() { return null; }
        Controller getMessagesController() { return new Controller(); }
        Object activity, dialog;
        Object getParentActivity() { return activity; }
        Object getResourceProvider() { return null; }
        void showDialog(Object shown) { dialog = shown; }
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
    static class AppearanceConfig {
        static Flag floatingDock=new Flag(),localPremiumFolderIcons=new Flag(),savedMessagesHeaderButton=new Flag(),pinInSelectionBar=new Flag();
        static boolean materialPlayer = true, exteraPlayer;
        static boolean md3Player() { return BuiltInFeatures.redesignsEnabled() && materialPlayer; }
        static boolean useExteraMusicPlayer() { return exteraPlayer; }
        static void setUseExteraMusicPlayer(boolean enabled) { exteraPlayer = enabled; }
    }
    static class ChatsConfig { static Flag textAnimation=new Flag(); }
    static class NekoConfig { static Flag unlimitedFavedStickers=new Flag(),disableVibration=new Flag(),localPremium=new Flag(),saveCameraToGallery=new Flag(),dontScrollOnSend=new Flag(); }
    static class NewYearHat { static boolean value,tilt; static boolean enabled(){return value;} static void setEnabled(boolean v){value=v;} static boolean tilted(){return tilt;} static void setTilted(boolean v){tilt=v;} }
    static class MslConfig { static final String KEY_ENABLED="list"; static boolean value; static boolean enabled(){return value;} static void setBool(String k,boolean v){value=v;} }
    static class BuiltInFeatures {
        static final String MATERIAL_MOTION="material_motion",PROFILE_DROPDOWN_MOTION="profile_dropdown_motion",SCROLL_APPEAR="scroll_appear",SCROLL_BLUR="scroll_blur",GARLAND="garland";
        static final String MATERIALLESS_REDESIGNS="materialless_redesigns";
        static boolean redesignsEnabled(){return values.getOrDefault(MATERIALLESS_REDESIGNS,true);}
        static boolean originalTelegramHeaders(){return headerStyle()==3;}
        static final String SEARCH_LEFT="dialogs_search_left", GHOST_BUTTON="dialogs_ghost_button", DOCK_SEARCH_ONLY="dialogs_dock_search_only";
        static boolean dockSearchOnly(){return redesignsEnabled() && bool(DOCK_SEARCH_ONLY);}
        static boolean searchLeft(){return bool(SEARCH_LEFT);} static boolean ghostButton(){return bool(GHOST_BUTTON);}
        static boolean largeCards(){return large;} static boolean large;
        static int plateStyle(){return style;} static int style;
        static boolean garland(){return bool(GARLAND);} static boolean materialMotion(){return bool(MATERIAL_MOTION);}
        static final String SPRING_NAVIGATION="spring_navigation";
        static boolean springNavigation(){return values.getOrDefault(SPRING_NAVIGATION,true);}
        static boolean profileDropdownMotion(){return values.getOrDefault(PROFILE_DROPDOWN_MOTION,true);}
        static final String SETTINGS_CARD_COLLAPSE="settings_card_collapse";
        static boolean settingsCardCollapse(){return values.getOrDefault(SETTINGS_CARD_COLLAPSE,true);}
        static final String CENTERED_PROFILE="centered_profile";
        static int avatarPosition=1;
        static int profileAvatarPosition(){return avatarPosition;}
        static int profileAvatarShape(){return 2;}
        static int composerButtonShape(){return 0;}
        static int headerStyleValue;
        static int headerStyle(){return headerStyleValue;}
        static final String PROFILE_AVATAR_PALETTE="profile_avatar_palette";
        static boolean profileAvatarPalette(){return expressiveSettings() && bool(PROFILE_AVATAR_PALETTE);}
        static boolean centeredProfile(){return expressiveSettings() && avatarPosition==1;}
        static boolean scrollAppear(){return values.getOrDefault(SCROLL_APPEAR,true);}
        static boolean scrollBlur(){return values.getOrDefault(SCROLL_BLUR,true);}
        static int blur=1; static int scrollBlurStrength(){return blur;}
        static final String NEXT_CHAT_PREVIEW="next_chat_preview", ROUND_RECORDER_PANEL="round_recorder_panel";
        static boolean roundRecorderPanel(){return bool(ROUND_RECORDER_PANEL);}
        static int recorderStyle;
        static int roundRecorderStyle(){return recorderStyle;}
        static boolean nextChatPreview(){return values.getOrDefault(NEXT_CHAT_PREVIEW, true);}
        static final String EXPRESSIVE_SETTINGS="expressive",INPUT_PLATE="input",INPUT_PLATE_BLUR="blur",HEADER_PLATE="header",HIDE_SHORTCUTS="shortcuts",UNLINKED_STICKERS="unlinked",IN_APP="notifications",HIDE_UNUSED_SETTINGS="unused",HIDE_VIA_BOT="via_bot";
        static final Map<String,Boolean> values=new HashMap<>();
        static boolean bool(String k){return values.getOrDefault(k,false);}
        static boolean bool(String k,boolean fallback){return values.getOrDefault(k,fallback);}
        static final String LARGE_CARDS="large_cards", SCROLL_BLUR_STRENGTH="scroll_blur_strength", PLATE_STYLE="plate_style", SPLASH_SPEED="splash_speed";
        static void setBool(String k,boolean v){values.put(k,v);if(k.equals(LARGE_CARDS))large=v;}
        static void setInt(String k,int v){if(k.equals(SCROLL_BLUR_STRENGTH))blur=v;else if(k.equals(PLATE_STYLE))style=v;else if(k.equals(SPLASH_SPEED))splash=v;else if(k.equals("round_recorder_style"))recorderStyle=v;else throw new AssertionError(k);}
        static final String HEADER_PLATE_BLUR="header_blur", CHAT_HEADER_STACK_BLUR="chat_header_stack_blur", SEPARATE_MEDIA_ACTIONS="media_actions";
        static final String HEADER_SURFACE="header_surface", BOTTOM_SURFACE="bottom_surface";
        static boolean headerSurface(){return bool(HEADER_SURFACE);}
        static boolean bottomSurface(){return bool(BOTTOM_SURFACE);}
        static boolean headerPlateBlur(){return bool(HEADER_PLATE_BLUR);}
        static boolean chatHeaderStackBlur(){return values.getOrDefault(CHAT_HEADER_STACK_BLUR, headerPlateBlur());}
        static boolean separateMediaActions(){return bool(SEPARATE_MEDIA_ACTIONS);}
        static boolean expressiveSettings(){return bool(EXPRESSIVE_SETTINGS);} static boolean inputPlate(){return bool(INPUT_PLATE);} static boolean inputPlateBlur(){return bool(INPUT_PLATE_BLUR);} static boolean headerPlate(){return bool(HEADER_PLATE);} static boolean hideUnusedSettings(){return bool(HIDE_UNUSED_SETTINGS);} static boolean hideViaBot(){return bool(HIDE_VIA_BOT);} static boolean hideShortcuts(){return bool(HIDE_SHORTCUTS);} static boolean unlinkedStickers(){return bool(UNLINKED_STICKERS);} static boolean inAppEnabled(){return bool(IN_APP);} static int splashStyle(){return 0;} static int splash=1; static int splashSpeed(){return splash;}
    }
    static class ProfileStudioEditor { static String title(){return "Profile studio";} }
    static class ComposerButtonShape {
        static String title(){return "Composer button shape";}
        static String name(int id){return "Default";}
        static Object create(Object context, Object provider, Runnable change){return new Object();}
    }
    static class AvatarShapePicker {
        static String title(){return "Avatar shape";}
        static String name(int id){return id == 2 ? "Squircle" : "Shape " + id;}
    }
    static class AvatarFramePicker {
        static String title(){return "Avatar frame";}
        static String summary(){return "Single";} static String summary(Object frame){return summary();}
    }
    static class AvatarPhotoCropPicker {
        static String title(){return "Avatar photo crop";}
        static String summary(){return "Default";} static String summary(Object crop){return summary();}
    }
    static class AvatarPhotoCropValues { static Object decode(Object encoded){return encoded;} }
    static class PublicProfileDesign {
        int style(){return 0;} int shape(){return BuiltInFeatures.profileAvatarShape();}
        String frame(){return "";} String crop(){return "";} boolean palette(){return BuiltInFeatures.bool(BuiltInFeatures.PROFILE_AVATAR_PALETTE);}
        PublicProfileDesign withPalette(boolean value){return this;}
    }
    static class ProfileDesignSync {
        static PublicProfileDesign own(int account){return new PublicProfileDesign();}
        static void editOwn(int account,long owner,java.util.function.UnaryOperator<PublicProfileDesign> apply){apply.apply(own(account));}
    }
    static class ProfileStudioStyle { static int effectivePosition(int style,int fallback){return fallback;} }
    static class LaunchAnimationPicker {static String title(){return "Launch animation";}static String name(int n){return "Default";}}
    static class MessageMotion { static final String ENABLED="motion"; static boolean enabled(){return BuiltInFeatures.bool(ENABLED);} }
    static class QuickStickers { static final String ENABLED="stickers"; static boolean enabled(){return BuiltInFeatures.bool(ENABLED);} }
    static class Browser { static void openUrl(Object a,String u){} }
    static class AndroidUtilities { static void runOnUIThread(Runnable r){r.run();} }
    static class OpenExteraAppearanceActivity extends Fragment {}
    static class MaterialFontsActivity extends Fragment {}
    static class MaterialAccentActivity extends Fragment {}
    static class FloatingDockSettingsActivity extends Fragment {}
    static class FloatingDockStudio {
        static class StudioActivity extends Fragment {
            StudioActivity(String page, String key) {
                if (!"home".equals(page) || key != null) throw new AssertionError("Wrong Studio route");
            }
        }
    }
    static class MaterialSettingsListActivity extends Fragment {}
    static class OpenExteraChatsActivity extends Fragment { static final int SCREEN_MENUS=1,SCREEN_MEDIA=2,SCREEN_HIDING=3;OpenExteraChatsActivity(){}OpenExteraChatsActivity(int p){page=p;} }
    static class MessageMotionSettingsActivity extends Fragment {}
    static class ScrollAnimationSettingsActivity extends Fragment {}
    static class SectionAnimationSettingsActivity extends Fragment {}
    static class MaterialMotion { static int preset(){ return 0; } }
    static class AnimationStudioActivity extends Fragment {
        static String title(){return "Animation studio";} static String name(int preset){return "Springy";}
    }
    static class LongRoundConfig {
        static final String ENABLED="long_round_enabled", RING="long_round_ring", PROGRESS="long_round_progress";
        static boolean enabled(){return BuiltInFeatures.bool(ENABLED);}
        static boolean ring(){return BuiltInFeatures.values.getOrDefault(RING,true);}
        static boolean progress(){return BuiltInFeatures.values.getOrDefault(PROGRESS,true);}
        static int minutes(){return 5;} static int seconds(){return 59;}
    }
    static class QuickStickersSettingsActivity extends Fragment {}
    static class InAppNotificationsSettingsActivity extends Fragment {}
    static class LocalRoundVideoShape { static int selected(){return 0;} }
    static class LiveUpdates { static final String PREF_KEY="live_updates"; static int changes; static void onPreferenceChanged(){changes++;} }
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
    static class MateriallessStatsActivity extends Fragment {}
    static class SupporterSheet {
        static void showSelf(MateriallessSettingsActivity screen) { screen.supporterShown = true; }
    }
    static class SealCollectionActivity extends Fragment {
        final long owner;
        SealCollectionActivity(long owner) { this.owner = owner; }
    }
    static class SetupWizard extends Fragment {
        final boolean fromSettings;
        SetupWizard(boolean fromSettings) { this.fromSettings = fromSettings; }
    }
    static class SharedLocalPremium {
        static final Set<Integer> linkedAccounts = new HashSet<>();
        static final Set<Long> publishedUsers = new HashSet<>(), pendingUsers = new HashSet<>(), reviewUsers = new HashSet<>();
        static boolean hasGiftSession(int account) { return linkedAccounts.contains(account); }
        static boolean enabled(long userId) { return publishedUsers.contains(userId); }
        static boolean pendingRevocation(long userId) { return pendingUsers.contains(userId); }
        static boolean needsAppearanceReview(long userId) { return reviewUsers.contains(userId); }
        static boolean otherPendingRevocations(long userId) { return pendingUsers.stream().anyMatch(id -> id != userId); }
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
        boolean linkRequested, supporterShown;
        void toggleLocalPremium() { NekoConfig.localPremium.toggleConfigBool(); }
        org.telegram.messenger.UserConfig getUserConfig() { return org.telegram.messenger.UserConfig.getInstance(currentAccount); }
        void linkLocalPremiumReactions() { linkRequested = true; }
        // PRODUCTION_ROWS
        @Override BaseNekoSettingsActivity getParentLayout(){return null;}
        void changePlate(String key,boolean value){BuiltInFeatures.setBool(key,value);}
        String[] chatBackdropNames(){return new String[]{"Theme default", "Neutral", "Tonal", "High separation"};}
        void chooseChatBackdrop(){}
        void choosePublicProfileDesign(){} String publicDesignSubtitle(){return "Off";}
        void chooseSplashStyle(){}
        void chooseLongRoundDuration(boolean minutes){}
        int roundShapeChoiceOpened;
        void chooseLocalRoundVideoShape(){roundShapeChoiceOpened++;}
        void showRestartHint(){}
        void toggleRedesigns(){BuiltInFeatures.setBool(BuiltInFeatures.MATERIALLESS_REDESIGNS,!BuiltInFeatures.redesignsEnabled());refreshDesign();}
        int avatarChoiceOpen;
        void chooseAvatarPosition(){avatarChoiceOpen++;}
        void chooseProfileStudio(){avatarChoiceOpen++;}
        void chooseAvatarShape(){avatarChoiceOpen++;}
        void chooseAvatarFrame(){avatarChoiceOpen++;}
        void chooseAvatarCrop(){avatarChoiceOpen++;}
        void refreshDesign(){updateRows();}
        Row find(String key){for(Row row:rows)if(key.equals(row.key))return row;throw new AssertionError("Missing setting "+key+" on page "+page);}
        Fragment open(String key){opened=null;find(key).action.run();return opened;}
        void verifyRows(){Set<String> seen=new HashSet<>();for(Row row:rows){if(row.key==null)continue;if(!seen.add(row.key))throw new AssertionError("Duplicate key "+row.key);if(row.title==null||row.title.isEmpty()||row.action==null)throw new AssertionError("Unusable setting "+row.key);}}
    }
    static void expect(boolean result,String message){if(!result)throw new AssertionError(message);}
    static void verifyMusicPlayerSelection(MateriallessSettingsActivity screen) {
        String key = "musicPlayerStyle";
        expect(screen.find(key).subtitle.equals("materialless"), "the installed player's default changed");
        expect(screen.find(key).title.equals("Music player"), "the choice should have a searchable localized title");
        MateriallessSettingsActivity route = MateriallessSettingsActivity.forRow("MUSICPLAYERSTYLE");
        expect(route.page == MateriallessSettingsActivity.PAGE_INTERFACE && key.equals(route.resolveRowKey("MUSICPLAYERSTYLE")),
                "search should land on the music player choice");
        screen.open(key);
        expect(screen.dialog == null && !AppearanceConfig.useExteraMusicPlayer(), "no context must not write a preference");
        screen.activity = new Object();
        screen.open(key);
        var dialog = (AlertsCreator.Choice) screen.dialog;
        expect(dialog.selected() == 0 && Arrays.equals(dialog.options(), new String[]{"materialless", "exteraGram style"}),
                "both choices should be available with the current one selected");
        int refreshes = screen.listAdapter.notifications;
        dialog.click().select(null, 1);
        expect(AppearanceConfig.useExteraMusicPlayer() && screen.find(key).subtitle.equals("exteraGram style")
                && screen.listAdapter.notifications == refreshes + 1, "choosing exteraGram did not update preference and display");
        AppearanceConfig.materialPlayer = false;
        screen.updateRows();
        expect(!screen.rowMap.containsKey(key) && AppearanceConfig.useExteraMusicPlayer(),
                "classic override should hide (not erase) the modern player style");
        AppearanceConfig.materialPlayer = true;
        screen.updateRows();
        screen.open(key);
        dialog = (AlertsCreator.Choice) screen.dialog;
        expect(dialog.selected() == 1, "the previous choice should survive switching away from Material");
        dialog.click().select(null, 0);
        expect(!AppearanceConfig.useExteraMusicPlayer() && screen.find(key).subtitle.equals("materialless"),
                "switching back did not restore the original player");
        // Expressive design opens a bottom sheet for the setting, not the player itself.
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, true);
        screen.open(key);
        var sheet = (app.exteraless.settingslist.ExpressiveChoiceSheet.Choice) screen.dialog;
        expect(Arrays.equals(sheet.options(), new String[]{"materialless", "exteraGram style"}) && sheet.selected() == 0,
                "material choices must show the current selection");
        expect(!AppearanceConfig.useExteraMusicPlayer(), "opening must not change style");
        sheet.click().accept(1);
        expect(AppearanceConfig.useExteraMusicPlayer() && screen.find(key).subtitle.equals("exteraGram style"),
                "material choice must use the same persistent preference");
        screen.open(key);
        sheet = (app.exteraless.settingslist.ExpressiveChoiceSheet.Choice) screen.dialog;
        expect(sheet.selected() == 1, "sheet must restore current selection");
        sheet.click().accept(0);
        expect(!AppearanceConfig.useExteraMusicPlayer(), "sheet cannot restore original style");
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, false);
        screen.listAdapter.notifications = refreshes; // Keep existing assertions about unrelated refreshes independent.
        screen.activity = null;
    }
    static void verifyInterfaceChoices(MateriallessSettingsActivity screen) {
        screen.activity = new Object();
        int refreshes = screen.listAdapter.notifications;
        for (String key : List.of("cardSize", "scrollBlurStrength", "splashSpeed", "musicPlayerStyle")) {
            for (boolean expressive : new boolean[]{false,true}) {
                BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, expressive);
                screen.updateRows();
                String initial = screen.find(key).subtitle;
                screen.open(key);
                String[] options;
                int original;
                if (expressive) {
                    var sheet = (app.exteraless.settingslist.ExpressiveChoiceSheet.Choice)screen.dialog;
                    options=sheet.options(); original=sheet.selected();
                } else {
                    var dialog=(AlertsCreator.Choice)screen.dialog;
                    options=dialog.options(); original=dialog.selected();
                }
                expect(options[original].equals(initial), "selection mismatch " + key);
                expect(screen.find(key).subtitle.equals(initial), "opening changed preference " + key);
                for (int i=0;i<options.length;i++) {
                    screen.open(key);
                    if (expressive) ((app.exteraless.settingslist.ExpressiveChoiceSheet.Choice)screen.dialog).click().accept(i);
                    else ((AlertsCreator.Choice)screen.dialog).click().select(null,i);
                    expect(screen.find(key).subtitle.equals(options[i]), "preference did not change " + key + " #" + i);
                    screen.open(key);
                    int selected=expressive?((app.exteraless.settingslist.ExpressiveChoiceSheet.Choice)screen.dialog).selected():((AlertsCreator.Choice)screen.dialog).selected();
                    expect(selected==i, "selection was not restored " + key);
                }
                // Restore original so other regression expectations are unaffected.
                if (expressive) ((app.exteraless.settingslist.ExpressiveChoiceSheet.Choice)screen.dialog).click().accept(original);
                else ((AlertsCreator.Choice)screen.dialog).click().select(null,original);
            }
        }
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, false);
        screen.listAdapter.notifications = refreshes;
        screen.activity = null;
    }
    static void verifyLegacyAppearanceSearch(MateriallessSettingsActivity screen,
                                              boolean redesign, boolean expressive, boolean cards, int sdk) {
        try {
            // The shared editorial IA patch provides the remap; the grouping patch can also be tested alone.
            screen.getClass().getDeclaredMethod("getSearchRows");
        } catch (NoSuchMethodException groupingOnly) {
            return;
        }
        String[][] old = {
                {"materiallessRedesigns", "tapVibration", "appearance", "expressiveSettings", "fontFamily", "customAccents",
                        "cardSize", "materialMotion", "springNavigation", "sectionAnimationEditor", "profileDropdownMotion",
                        "centeredProfile", "scrollAppear", "scrollAnimationEditor", "scrollBlur", "scrollBlurStrength",
                        "newLoginDesign", "chatCards", "chatBackdrop"},
                {"headerSurface", "bottomSurface", "plateStyle", "inputPlate", "inputPlateBlur", "headerPlateBlur",
                        "separateMediaActions", "groupHeaderButtons", "headerPlate"},
                {"dialogsSearchLeft", "dialogsGhostButton", "floatingDock", "floatingDockSettings",
                        "materialSettingsListSwitch", "materialSettingsList", "hideShortcuts"},
                {"splashSpeed", "newYearHat", "hatTilt", "selectionGarland", "hideUnusedSettings"}
        };
        HashMap<Integer,String> expected = new HashMap<>();
        int offset = 1;
        for (int group = 0; group < old.length; group++) {
            if (group > 0) {
                if (!redesign) break;
                offset += 2; // shadow + heading in the original screen
            }
            for (String key : old[group]) {
                if (!redesign && !key.equals("materiallessRedesigns") && !key.equals("tapVibration")) continue;
                if (sdk < 31 && List.of("customAccents", "scrollBlur", "scrollBlurStrength").contains(key)) continue;
                if (!expressive && List.of("centeredProfile", "hideUnusedSettings").contains(key)) continue;
                if (List.of("centeredProfile","groupHeaderButtons","headerPlate","headerPlateBlur","bottomSurface","inputPlateBlur","chatBackdrop").contains(key)) { offset++; continue; } // retired but its search ID is not reused
                expected.put(offset++, key);
            }
        }
        // The new chat-only blur row is appended to the stable search IDs, rather than shifting any old result.
        if (redesign) expected.put(offset++, "animationStudio");
        if (redesign && AppearanceConfig.md3Player()) expected.put(offset++, "musicPlayerStyle");
        if (redesign && expressive) {
            offset += 4; // preserve the removed avatar rows' slots
            expected.put(offset++, "profileStudio");
        }
        if (redesign) expected.put(offset++, "composerButtonShape");
        if (redesign) expected.put(offset++, "headerStyle");
        if (redesign) expected.put(offset++, "profilePublicDesign");
        if (redesign) expected.put(offset++, "splashStyle");
        if (redesign) expected.put(offset++, "dialogsDockSearchOnly");
        if (redesign) expected.put(offset++, "settingsCardCollapse");
        if (redesign) expected.put(offset++, "savedMessagesHeaderButton");
        if (redesign) expected.put(offset++, "pinInSelectionBar");
        expect(screen.getSearchRows().equals(expected), "visual grouping changed legacy search GUID offsets");
        for (String key : expected.values()) {
            expect(key.equals(screen.rows.get(screen.rowMap.get(key)).key), "deep link no longer points to visible row: " + key);
        }
    }

    static void verifySectionPalette(MateriallessSettingsActivity screen) {
        int[] seeds = {0, 5, 10, 3, 2, 1, 4, 6, 7, 8, 9, 11};
        for (int rebuild = 0; rebuild < 2; rebuild++) {
            screen.updateRows();
            int heading = -1;
            for (MateriallessSettingsActivity.Row row : screen.rows) {
                if (row.type == BaseNekoSettingsActivity.TYPE_HEADER) heading++;
                if (row.key == null) continue;
                if (heading < 0) {
                    expect(row.style == row.key.hashCode(), "standalone preference style changed " + row.key);
                } else {
                    expect(row.style == seeds[heading % seeds.length], "mismatched group style " + row.key);
                }
            }
        }
    }

    static void verifyFirstVisit() {
        MateriallessSettingsActivity screen = new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_INTERFACE);
        screen.updateRows();
        expect(screen.rowMap.containsKey("floatingDockSettings"), "navigation must be discoverable without expanding advanced groups");
        expect(!screen.rowMap.containsKey("animationStudio") && !screen.rowMap.containsKey("inputPlate")
                && !screen.rowMap.containsKey("splashSpeed"), "advanced appearance groups must start collapsed");
        var preferences = new HashMap<>(BuiltInFeatures.values);
        screen.buildRowsForSearch();
        for (String key : List.of("animationStudio", "headerSurface", "inputPlate", "chatCards", "splashSpeed")) {
            expect(!screen.rowMap.containsKey(key), "building the search index opened the collapsed UI: " + key);
            expect(screen.getSearchRows().containsValue(key), "collapsed row disappeared from search: " + key);
            expect(screen.getSearchRowTitle(key) != null, "collapsed search row lost its localized title: " + key);
            MateriallessSettingsActivity deepLink = MateriallessSettingsActivity.forRow(key.toUpperCase(Locale.ROOT));
            expect(deepLink.page == MateriallessSettingsActivity.PAGE_INTERFACE && deepLink.resolveRowKey(key) != null,
                    "deep link did not open the correct collapsed group: " + key);
        }
        var motion = screen.rows.stream().filter(r -> "Customize animations".equals(r.title)).findFirst().orElseThrow();
        expect(motion.subtitle.startsWith("Expand"), "collapsed state is not explained");
        motion.action.run();
        expect(screen.rowMap.containsKey("animationStudio") && !screen.rowMap.containsKey("inputPlate"),
                "expanding motion must not expand surface controls");
        motion = screen.rows.stream().filter(r -> "Customize animations".equals(r.title)).findFirst().orElseThrow();
        expect(motion.subtitle.startsWith("Collapse"), "expanded state is not explained");
        screen.buildRowsForSearch();
        expect(screen.rowMap.containsKey("animationStudio") && !screen.rowMap.containsKey("inputPlate"),
                "indexing must preserve an already expanded group");
        motion.action.run();
        expect(!screen.rowMap.containsKey("animationStudio"), "collapse did not hide motion options");
        expect(preferences.equals(BuiltInFeatures.values), "group navigation modified a persistent preference");
    }

    static void expandAllAppearance(MateriallessSettingsActivity screen) {
        screen.buildRowsForSearch();
        for (String key : List.of("animationStudio", "headerSurface", "inputPlate", "chatCards", "splashSpeed")) {
            if (screen.getSearchRows().containsValue(key)) {
                expect(screen.expandGroupFor(key), "cannot expand available group: " + key);
            }
        }
    }

    static void verifyAppearanceGroups() {
        for (int page = MateriallessSettingsActivity.PAGE_MAIN; page <= MateriallessSettingsActivity.PAGE_LOCAL_PREMIUM; page++) {
            verifySectionPalette(new MateriallessSettingsActivity(page));
        }
        Map<String,Boolean> previous = new HashMap<>(BuiltInFeatures.values);
        boolean previousCards = ChatCardStyle.enabled();
        int previousSdk = android.os.Build.VERSION.SDK_INT;
        try {
            for (int sdk : new int[]{30, 37}) {
                android.os.Build.VERSION.SDK_INT = sdk;
                for (boolean redesign : new boolean[]{false, true}) {
                    BuiltInFeatures.setBool(BuiltInFeatures.MATERIALLESS_REDESIGNS, redesign);
                    for (boolean expressive : new boolean[]{false, true}) {
                        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, expressive);
                        for (boolean cards : new boolean[]{false, true}) {
                            ChatCardStyle.setEnabled(cards);
                            MateriallessSettingsActivity screen = new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_INTERFACE);
                            screen.updateRows();
                            expandAllAppearance(screen);
                            screen.verifyRows();
                            verifySectionPalette(screen);
                            ArrayList<String> actual = new ArrayList<>();
                            for (MateriallessSettingsActivity.Row row : screen.rows) {
                                if (row.type == BaseNekoSettingsActivity.TYPE_HEADER) actual.add("@" + row.title);
                                else if (row.key != null) actual.add(row.key);
                            }
                            ArrayList<String> expected = new ArrayList<>(List.of("@Client style",
                                    "materiallessRedesigns", "tapVibration"));
                            if (redesign) {
                                expected.addAll(List.of("expressiveSettings", "appearance", "cardSize", "fontFamily"));
                                if (sdk >= 31) expected.add("customAccents");
                                if (expressive) expected.add("profileStudio");
                                expected.addAll(List.of("profilePublicDesign", "savedMessagesHeaderButton", "pinInSelectionBar"));
                                expected.addAll(List.of("@Navigation and settings", "floatingDock", "floatingDockSettings", "dialogsSearchLeft", "dialogsDockSearchOnly", "dialogsGhostButton",
                                        "materialSettingsListSwitch", "materialSettingsList"));
                                if (expressive) expected.add("hideUnusedSettings");
                                expected.add("hideShortcuts");
                                expected.addAll(List.of("@Motion and transitions", "animationStudio", "materialMotion", "springNavigation",
                                        "sectionAnimationEditor", "profileDropdownMotion", "settingsCardCollapse", "scrollAppear", "scrollAnimationEditor"));
                                if (sdk >= 31) expected.addAll(List.of("scrollBlur", "scrollBlurStrength"));
                                expected.addAll(List.of("@Headers", "headerStyle", "headerSurface",
                                        "@Surfaces and composer", "plateStyle", "inputPlate", "composerButtonShape", "separateMediaActions",
                                        "@Chat list", "chatCards"));
                                expected.addAll(List.of("@Launch and decoration", "newLoginDesign", "splashStyle", "splashSpeed",
                                        "newYearHat", "hatTilt", "selectionGarland"));
                                if (AppearanceConfig.md3Player()) expected.addAll(List.of("@Music", "musicPlayerStyle"));
                            }
                            expect(actual.equals(expected), "appearance rows/groups lost at SDK " + sdk + ", redesign=" + redesign
                                    + ", expressive=" + expressive + ", cards=" + cards + ": " + actual);
                            // Direct case-insensitive links must resolve before presentation, but never invent a gated row.
                            for (String key : List.of("inputPlate", "customAccents", "centeredProfile", "chatBackdrop",
                                    "headerPlate", "headerPlateBlur", "chatHeaderStackBlur", "bottomSurface", "inputPlateBlur",
                                    "scrollBlur", "hideUnusedSettings", "musicPlayerStyle", "profileAvatarShape", "profileAvatarFrame", "profileAvatarCrop", "profileAvatarPalette", "profileStudio", "dialogsDockSearchOnly", "settingsCardCollapse")) {
                                boolean relocated = List.of("centeredProfile","profileAvatarShape","profileAvatarFrame","profileAvatarCrop","profileAvatarPalette").contains(key);
                                String target = relocated ? "profileStudio" : switch(key) {
                                    case "chatBackdrop" -> "chatCards";
                                    case "headerPlate", "headerPlateBlur", "chatHeaderStackBlur" -> "headerSurface";
                                    case "bottomSurface", "inputPlateBlur" -> "inputPlate";
                                    default -> key;
                                };
                                boolean available = screen.rowMap.containsKey(target);
                                MateriallessSettingsActivity destination =
                                        MateriallessSettingsActivity.forRow(key.toUpperCase(Locale.ROOT));
                                expect(destination.page == (available ? MateriallessSettingsActivity.PAGE_INTERFACE
                                        : MateriallessSettingsActivity.PAGE_MAIN), "case-insensitive route bypassed visibility for " + key);
                                if (available) {
                                    String resolved = destination.resolveRowKey(key.toUpperCase(Locale.ROOT));
                                    expect(target.equals(resolved) && target.equals(destination.rows.get(destination.rowMap.get(resolved)).key),
                                            "case-insensitive route did not identify actual row " + key);
                                }
                            }
                            verifyLegacyAppearanceSearch(screen, redesign, expressive, cards, sdk);
                            if (redesign) {
                                expect(screen.open("appearance") instanceof OpenExteraAppearanceActivity, "theme and components route");
                                expect(screen.open("fontFamily") instanceof MaterialFontsActivity, "font route");
                                if (sdk >= 31) expect(screen.open("customAccents") instanceof MaterialAccentActivity, "accents route");
                                expect(screen.open("animationStudio") instanceof AnimationStudioActivity, "animation studio route");
                                expect(screen.open("sectionAnimationEditor") instanceof SectionAnimationSettingsActivity, "screen transition route");
                                expect(screen.open("scrollAnimationEditor") instanceof ScrollAnimationSettingsActivity, "list motion route");
                                expect(screen.open("floatingDockSettings") instanceof FloatingDockSettingsActivity, "native dock Studio route");
                                expect(screen.open("materialSettingsList") instanceof MaterialSettingsListActivity, "settings layout route");
                            }
                        }
                    }
                }
            }
        } finally {
            BuiltInFeatures.values.clear();
            BuiltInFeatures.values.putAll(previous);
            ChatCardStyle.setEnabled(previousCards);
            android.os.Build.VERSION.SDK_INT = previousSdk;
        }
    }

    public static void main(String[] args) {
        verifyFirstVisit();
        verifyAppearanceGroups();
        BadgesAdminActivity.owner=false;
        expect(MateriallessSettingsActivity.forRow("BADGES").resolveRowKey("BADGES") == null,
                "case-insensitive deep link bypassed badge authorization");
        BadgesAdminActivity.owner=true;
        expect("badges".equals(MateriallessSettingsActivity.forRow("BADGES").resolveRowKey("BADGES")),
                "authorized badge row did not resolve");
        BadgesAdminActivity.owner=false;
        MateriallessSettingsActivity root=new MateriallessSettingsActivity();root.updateRows();root.verifyRows();
        Fragment setup = root.open("onboarding");
        expect(setup instanceof SetupWizard && ((SetupWizard) setup).fromSettings,
                "setup wizard remains available from settings in manual mode");
        MateriallessSettingsActivity appearance=(MateriallessSettingsActivity)root.open("interface");appearance.updateRows();expandAllAppearance(appearance);appearance.verifyRows();
        MateriallessSettingsActivity chats=(MateriallessSettingsActivity)root.open("messages");chats.updateRows();chats.verifyRows();
        for(String key:List.of("saveCameraToGallery","dontScrollOnSend")) {
            int position=chats.rowMap.get(key);
            expect(position>chats.rowMap.get("quickStickers"),"new chat preferences must not shift older search IDs");
            chats.open(key);expect(chats.find(key).checked.getAsBoolean(),"enable "+key);
            chats.open(key);expect(!chats.find(key).checked.getAsBoolean(),"disable "+key);
        }
        expect(!chats.rowMap.containsKey("localPremiumReactions"), "reactions moved out of chat settings");
        MateriallessSettingsActivity premium = (MateriallessSettingsActivity) root.open("localPremiumMenu");
        premium.updateRows();
        premium.verifyRows();
        expect(premium.rows.stream().anyMatch(row -> "hideLocalPremiumNameDecoration".equals(row.key)),
                "signed-in account can hide the premium star independently of Local Premium");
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
        // Real row builder and observer: a pending removal must remain visible
        // independently of the global Local Premium switch or linked session.
        long userId = premium.getUserConfig().getClientUserId();
        SharedLocalPremium.pendingUsers.add(userId);
        SharedLocalPremium.pendingUsers.add(userId + 1);
        premium.premiumStateChanged.accept(userId);
        expect(premium.listAdapter.notifications == 1, "premium update did not refresh the existing list");
        MateriallessSettingsActivity.Row pending = premium.find("localPremiumReactions");
        expect(pending.title.equals("Shared appearance removal not confirmed")
                && pending.subtitle.contains("Relink your account solely to remove shared appearance.")
                && pending.subtitle.contains("Appearance removal for other accounts is not confirmed."),
                "unlinked pending revocation or another account's pending state was hidden");
        SharedLocalPremium.linkedAccounts.add(premium.currentAccount);
        premium.premiumStateChanged.accept(userId);
        expect(premium.find("localPremiumReactions").subtitle.contains("Tap to retry removal."),
                "linked pending revocation lost its retry route");
        SharedLocalPremium.pendingUsers.clear();
        SharedLocalPremium.reviewUsers.add(userId);
        premium.premiumStateChanged.accept(userId);
        expect(premium.find("localPremiumReactions").subtitle.contains("Previously shared appearance may still be visible."),
                "unconfirmed appearance review state was not disclosed");
        SharedLocalPremium.reviewUsers.clear();
        SharedLocalPremium.publishedUsers.add(userId);
        premium.premiumStateChanged.accept(userId);
        expect(premium.find("localPremiumReactions").subtitle.startsWith("Appearance is published."),
                "verified linked publication not shown");
        int updates = premium.listAdapter.notifications;
        premium.isFinished = true;
        SharedLocalPremium.publishedUsers.clear();
        premium.premiumStateChanged.accept(userId);
        expect(premium.listAdapter.notifications == updates && premium.find("localPremiumReactions").subtitle.startsWith("Appearance is published."),
                "finished premium page reacted to stale observer");
        premium.isFinished = false;
        premium.listAdapter = null;
        premium.premiumStateChanged.accept(userId);
        expect(!premium.find("localPremiumReactions").subtitle.startsWith("Appearance is published."),
                "premium observer did not rebuild rows before list attachment");
        root.premiumStateChanged.accept(userId);
        expect(root.listAdapter.notifications == 0, "premium observer refreshed unrelated settings");
        SharedLocalPremium.linkedAccounts.clear();
        expect(!root.rowMap.containsKey("badges"), "public settings hide badge administration");
        BadgesAdminActivity.owner = true;
        root.updateRows();
        expect(root.open("badges") instanceof BadgesAdminActivity, "owner retains the badge menu");
        BadgesAdminActivity.owner = false;
        root.updateRows();
        MateriallessSettingsActivity notifications=(MateriallessSettingsActivity)root.open("notifications");notifications.updateRows();notifications.verifyRows();
        expect(root.open("privacy") instanceof OpenExteraAyuMomentsActivity,"Ayu privacy features remain reachable");
        expect(root.open("general") instanceof OpenExteraGeneralActivity,"exteraless general features remain reachable");
        expect(root.open("activeInstallStats") instanceof MateriallessStatsActivity,"voluntary usage statistics remain reachable");
        root.open("supporter");
        expect(root.supporterShown, "support still opens the native seal sheet");
        Fragment collection = root.open("collectibleSeals");
        expect(collection instanceof SealCollectionActivity
                && ((SealCollectionActivity) collection).owner == root.getUserConfig().getClientUserId(),
                "collectible settings must open the current account's own collection");
        for (String key : List.of("activeInstallStats","supporter","collectibleSeals")) {
            MateriallessSettingsActivity target = MateriallessSettingsActivity.forRow(key.toUpperCase(Locale.ROOT));
            expect(target.page == MateriallessSettingsActivity.PAGE_MAIN && key.equals(target.resolveRowKey(key.toUpperCase(Locale.ROOT))),
                    "new setting must resolve case-insensitively: " + key);
        }
        expect(root.open("plugins") instanceof app.exteraless.plugins.ui.PluginsActivity,"plugin manager remains reachable");
        expect(appearance.open("appearance") instanceof OpenExteraAppearanceActivity,"original appearance settings remain reachable");
        verifyMusicPlayerSelection(appearance);
        verifyInterfaceChoices(appearance);
        expect(appearance.open("fontFamily") instanceof MaterialFontsActivity,"font preview route");
        expect(appearance.find("cardSize").subtitle.equals("Compact"),"default card size");
        BuiltInFeatures.large=true;
        for (String style : new String[]{"Classic", "Telegram Liquid Glass", "Frosted glass"}) {
            appearance.updateRows();
            expect(appearance.find("plateStyle").subtitle.equals(style),"selected surface: "+style);
            expect(appearance.find("cardSize").subtitle.equals("Large"),"restored card size");
            BuiltInFeatures.style = (BuiltInFeatures.style + 1) % 3;
        }
        for(String key:new String[]{"savedMessagesHeaderButton","pinInSelectionBar","materialMotion","selectionGarland","newYearHat","hatTilt","dialogsSearchLeft","dialogsDockSearchOnly","dialogsGhostButton"}) {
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
        expect(appearance.find("settingsCardCollapse").checked.getAsBoolean(), "settings card collapse defaults on");
        appearance.open("settingsCardCollapse");
        appearance.updateRows();
        expect(!BuiltInFeatures.settingsCardCollapse() && BuiltInFeatures.profileDropdownMotion(), "collapse is independent");
        appearance.open("settingsCardCollapse");
        expect(BuiltInFeatures.settingsCardCollapse(), "collapse can be restored");
        boolean expressiveBeforeProfileCheck = BuiltInFeatures.expressiveSettings();
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, true);
        appearance.updateRows();
        expect(!appearance.rowMap.containsKey("centeredProfile"), "avatar position is only in Studio");
        appearance.open("profileStudio");
        expect(appearance.avatarChoiceOpen == 1, "studio opens the editor");
        for (String moved : List.of("centeredProfile","profileAvatarShape","profileAvatarFrame","profileAvatarCrop","profileAvatarPalette")) {
            expect(!appearance.rowMap.containsKey(moved) && "profileStudio".equals(appearance.resolveRowKey(moved)),
                    "old links route to Studio without duplicate rows");
        }
        BuiltInFeatures.avatarPosition=1;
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
        expect(appearance.find("chatCards").subtitle.startsWith("On"), "chat cards are enabled by default");
        appearance.activity = new Object();
        for(String key:List.of("headerSurface","plateStyle","inputPlate","chatCards")) {
            appearance.open(key);
            expect(appearance.dialog instanceof SurfaceEditor, "editor route lost: "+key);
        }
        ChatCardStyle.setEnabled(false); appearance.updateRows();
        expect(appearance.find("chatCards").subtitle.startsWith("Off"), "disabled cards still have editor");
        expect("chatCards".equals(appearance.resolveRowKey("chatBackdrop")), "old backdrop link must open unified editor");
        ChatCardStyle.setEnabled(true); appearance.updateRows();
        appearance.activity = null;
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
        expect(chats.find("localRoundVideoShape").subtitle.equals("Circle · Local only"),"round-video shape default and scope");
        chats.open("localRoundVideoShape");
        expect(chats.roundShapeChoiceOpened==1,"local video shapes open the picker");
        expect(!notifications.find("liveUpdates").checked.getAsBoolean(),"Live Updates opt-in default off");
        notifications.open("liveUpdates");
        expect(notifications.find("liveUpdates").checked.getAsBoolean() && LiveUpdates.changes==1,"Live Updates switch applies and refreshes");
        notifications.open("liveUpdates");
        expect(!notifications.find("liveUpdates").checked.getAsBoolean() && LiveUpdates.changes==2,"Live Updates switch turns off");
        expect(notifications.open("pushServiceType") instanceof OpenExteraGeneralActivity,"push settings open general options");
        expect("pushServiceType".equals(((OpenExteraGeneralActivity)notifications.opened).row),"push settings highlight the right row");
        appearance.find("expressiveSettings").action.run();
        expect(BuiltInFeatures.expressiveSettings(),"Expressive switch enables the actual preference");
        appearance.find("expressiveSettings").action.run();
        expect(!BuiltInFeatures.expressiveSettings(),"Expressive switch can restore the standard layout");
        chats.find("textAnimation").action.run();expect(ChatsConfig.textAnimation.Bool(),"typing animation controls the real configuration flag");
        for(String key:new String[]{"messageMotion","quickStickers"}){chats.find(key).action.run();expect(chats.find(key).checked.getAsBoolean(),key+" enabled");chats.updateRows();expect(chats.find(key).checked.getAsBoolean(),key+" persists across rebuilding");}
        BuiltInFeatures.values.put(BuiltInFeatures.MATERIALLESS_REDESIGNS,true);
        BuiltInFeatures.headerStyleValue=3;
        MateriallessSettingsActivity nativeHeader = new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_INTERFACE);
        nativeHeader.updateRows();
        nativeHeader.buildRowsForSearch();
        expect(!nativeHeader.getSearchRows().containsValue("headerSurface"), "Native headers must hide materialless backdrop options from search");
        BuiltInFeatures.headerStyleValue=0;
        nativeHeader.updateRows();
        nativeHeader.buildRowsForSearch();
        expect(nativeHeader.getSearchRows().containsValue("headerSurface"), "Materialless headers must restore backdrop options");
        System.out.println("Unified settings navigation: all checks passed");
    }
}
