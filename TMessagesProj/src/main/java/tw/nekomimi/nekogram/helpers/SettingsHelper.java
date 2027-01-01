package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.ProfileActivity.sendLogs;

import android.app.Activity;
import android.net.Uri;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LiteModeSettingsActivity;
import org.telegram.ui.PrivacySettingsActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.function.Supplier;

import app.exteraless.ai.ui.AiSettingsActivity;
import app.exteraless.icons.IconPacksActivity;
import app.exteraless.pillstack.pills.weather.WeatherSettingsActivity;
import app.exteraless.settings.OpenExteraCloudActivity;
import app.exteraless.settings.OpenExteraGlyphActivity;
import app.exteraless.pillstack.PillStackSettingsActivity;
import app.exteraless.plugins.ui.PluginsActivity;
import app.exteraless.settings.OpenExteraAppNavigationActivity;
import app.exteraless.settings.OpenExteraAppearanceActivity;
import app.exteraless.settings.OpenExteraAyuMomentsActivity;
import app.exteraless.settings.OpenExteraChatsActivity;
import app.exteraless.settings.OpenExteraGeneralActivity;
import app.exteraless.settings.OpenExteraOtherActivity;
import app.exteraless.settings.MateriallessSettingsActivity;
import app.exteraless.settings.MateriallessUpdateActivity;
import app.exteraless.settings.MateriallessAboutActivity;
import app.exteraless.settings.MessageMotionSettingsActivity;
import app.exteraless.settings.QuickStickersSettingsActivity;
import app.exteraless.settings.InAppNotificationsSettingsActivity;
import app.exteraless.settings.FloatingDockSettingsActivity;
import app.exteraless.settings.MaterialSettingsListActivity;
import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settings.OpenExteraSettingsActivity;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.settings.BaseNekoXSettingsActivity;
import tw.nekomimi.nekogram.settings.NekoEmojiSettingsActivity;
import tw.nekomimi.nekogram.settings.NekoPasscodeSettingsActivity;
import tw.nekomimi.nekogram.settings.NekoTranslatorSettingsActivity;

public class SettingsHelper {

    private static final String HOST_NAGRAM = "nasettings";
    private static final String HOST_EXTERALESS = "exteraless";

    private static final Map<String, String> SEARCH_TITLE_ALIASES = new HashMap<>();
    private static final Map<String, String> TRANSLATOR_ROWS = new HashMap<>();
    private static final Map<String, String> NAGRAM_ROWS = new HashMap<>();
    private static final Map<String, String> MOVED_ROWS = new HashMap<>();

    static {
        SEARCH_TITLE_ALIASES.put("OEGeneral:botPrivacyAccount", "OEBotPrivacyAccount");
        SEARCH_TITLE_ALIASES.put("OEAyu:ayuGhost", "GhostMode");
        SEARCH_TITLE_ALIASES.put("OEAyu:ayuDisableAll", "OEGeneralAyuMomentsDisableAll");
        SEARCH_TITLE_ALIASES.put("OEAyu:ayuClearDatabase", "ClearMessageDatabase");
        SEARCH_TITLE_ALIASES.put("OEAppearance:appNavigation", "OEAppearanceNavigation");
        SEARCH_TITLE_ALIASES.put("OEChats:hideStories", "OEAppearanceStories");
        SEARCH_TITLE_ALIASES.put("OEChats:hideActionBarStatus", "OEAppearanceHideActionBarStatus");
        SEARCH_TITLE_ALIASES.put("OEChats:hideFloatingButton", "OEAppearanceHideFloatingButton");
        SEARCH_TITLE_ALIASES.put("OEChats:hideSearchBar", "OEAppearanceHideSearchBar");
        SEARCH_TITLE_ALIASES.put("OEChats:hideAllChats", "HideAllTab");
        SEARCH_TITLE_ALIASES.put("OEChats:hideShareButton", "HideShareButtonInChannel");
        SEARCH_TITLE_ALIASES.put("OEChats:hideAi", "OEAppearanceHideAi");
        SEARCH_TITLE_ALIASES.put("OEChats:hideAiEditor", "OEAppearanceHideAiEditor");
        SEARCH_TITLE_ALIASES.put("OEChats:hideAiSummary", "OEAppearanceHideAiSummary");
        SEARCH_TITLE_ALIASES.put("OEChats:hideAiIv", "OEAppearanceHideAiIv");
        SEARCH_TITLE_ALIASES.put("OEChats:hideSettingsSections", "OEAppearanceHideSettingsSections");
        SEARCH_TITLE_ALIASES.put("OEChats:disableGreeting", "OEChatsDisableGreetingSticker");
        SEARCH_TITLE_ALIASES.put("OEChats:hideKeyboardOnScroll", "HideKeyboardOnChatScroll");
        SEARCH_TITLE_ALIASES.put("OEChats:transcribeProvider", "PremiumPreviewVoiceToText");
        SEARCH_TITLE_ALIASES.put("OEGeneral:translator", "TranslatorSettings");
        SEARCH_TITLE_ALIASES.put("OEGeneral:translateInSheet", "OEChatsTranslateInSheet");
        SEARCH_TITLE_ALIASES.put("OEGeneral:glyph", "OEGlyphTitle");
        SEARCH_TITLE_ALIASES.put("OpenExtera:channel", "ProfileChannel");
        SEARCH_TITLE_ALIASES.put("OEGeneral:downloadSpeed", "OEGeneralSpeedHeader");
        SEARCH_TITLE_ALIASES.put("OEAppearance:md3Styles", "OEAppearanceMaterialDesign3");
        SEARCH_TITLE_ALIASES.put("OEAppearance:md3Loading", "OEAppearanceNewLoadingStyle");
        SEARCH_TITLE_ALIASES.put("OEAppearance:md3Slider", "OEAppearanceSliderStyle");
        SEARCH_TITLE_ALIASES.put("OEAppearance:md3Switch", "OEAppearanceSwitchStyle");
        SEARCH_TITLE_ALIASES.put("OEAppearance:md3NavBar", "OEAppearanceNewNavigationBarStyle");
        SEARCH_TITLE_ALIASES.put("OEAppearance:md3ListItems", "OEAppearanceM3ListItems");
        SEARCH_TITLE_ALIASES.put("OEAppearance:iosStyles", "OEAppearanceIosDesign");
        SEARCH_TITLE_ALIASES.put("OEAppearance:iosNavBar", "OEAppearanceIosNavigationBarStyle");
        SEARCH_TITLE_ALIASES.put("OEChats:doubleTapReaction", "DoubleTapSetting");
        SEARCH_TITLE_ALIASES.put("OEChats:quickTransition", "OEChatsQuickTransitions");
        SEARCH_TITLE_ALIASES.put("OEChats:inlineMathResult", "OEChatsInlineMath");
        SEARCH_TITLE_ALIASES.put("OEChats:searchHashtagChat", "SearchHashtagDefaultPageChat");
        SEARCH_TITLE_ALIASES.put("OEChats:searchHashtagChannel", "SearchHashtagDefaultPageChannel");
        SEARCH_TITLE_ALIASES.put("OEChats:replaceEdited", "OEChatsReplaceEditedWithIcon");
        SEARCH_TITLE_ALIASES.put("OEChats:videoMessagesCamera", "CameraInVideoMessages");
        SEARCH_TITLE_ALIASES.put("OEChats:voskModels", "VoskModelsShort");
        SEARCH_TITLE_ALIASES.put("OECloud:cloudUpload", "OECloudUpload");
        SEARCH_TITLE_ALIASES.put("OECloud:cloudRestore", "OECloudRestore");
        SEARCH_TITLE_ALIASES.put("OECloud:cloudClear", "OECloudClear");
        SEARCH_TITLE_ALIASES.put("OECloud:cloudAutoSync", "OECloudAutoSync");
        SEARCH_TITLE_ALIASES.put("OEGlyph:glyphPreview", "OEGlyphPreview");
        MOVED_ROWS.put("chats:translateInSheet", "general");
        MOVED_ROWS.put("other:unlimitedPinnedDialogs", "general");
        MOVED_ROWS.put("other:glyph", "general");
        moveRows("chats", "menus", "bottomButton", "adminShortcuts", "chatMenu", "messageMenu",
                "groupedMessageMenu", "textStyle", "TextStyle", "mediaViewerMenu", "actionBarButtons",
                "defaultDeleteMenu", "DefaultDeleteMenu");
        moveRows("chats", "media", "cameraType", "extendedSettings", "videoMessagesCamera",
                "rememberLastUsedCamera", "zoomSlider", "staticZoom", "alwaysSendInHD", "hdrPhotos",
                "disableInstantCamera", "DisableInstantCamera", "doubleTapSeekDuration", "preferOriginalQuality",
                "videoPlayerDecoder", "VideoPlayerDecoder", "swipeToPip", "unmuteWithVolumeButtons", "dontAutoplayWidgets",
                "showSmallGIF", "ShowSmallGIF", "dontAutoPlayNextVoice", "DontAutoPlayNextVoice",
                "disableProximityEvents", "DisableProximityEvents", "pauseOnMinimize", "transcribeProvider",
                "TranscribeProviderShort", "cloudflareCredentials", "CloudflareCredentials", "llmProviderGeminiKey",
                "LlmProviderGeminiKey", "transcribeProviderOpenAI", "TranscribeProviderOpenAI", "voskModels",
                "VoskModelsShort");
        moveRows("chats", "hiding", "disableTrending", "DisableTrending", "hideGroupSticker", "hideReactions",
                "disableGreeting", "hideSendAsPeer", "hideShareButton", "hideGiftButton", "hideSearchButton",
                "hideCameraTile", "premiumElements", "PremiumElements");
        moveRows("other", "media", "noiseSuppressAndVoiceEnhance", "NoiseSuppressAndVoiceEnhance",
                "enhancedVideoBitrate", "EnhancedVideoBitrate");
        moveRows("appearance", "hiding", "hideActionBarStatus", "hideStories", "HideStoriesFromHeader",
                "DisableStories", "hideFloatingButton", "hideSearchBar", "hideAllChats", "hideAi", "hideAiEditor",
                "hideAiSummary", "hideAiIv", "hideSettingsSections", "hidePremiumSection", "HidePremiumSection",
                "hideHelpSection", "HideHelpSection");
        TRANSLATOR_ROWS.put("translateButton", "showTranslate");
        TRANSLATOR_ROWS.put("translateChatButton", "TelegramUIAutoTranslate");
        TRANSLATOR_ROWS.put("translationProvider", "translationProvider");
        TRANSLATOR_ROWS.put("translateToLang", "TranslateTo");
        TRANSLATOR_ROWS.put("doNotTranslate", "DoNotTranslate");
        NAGRAM_ROWS.put("HidePremiumSection", "appearance");
        NAGRAM_ROWS.put("HideHelpSection", "appearance");
        NAGRAM_ROWS.put("HideStoriesFromHeader", "appearance");
        NAGRAM_ROWS.put("DisableStories", "appearance");
        NAGRAM_ROWS.put("MainTabsHideTitles", "navigation");
        NAGRAM_ROWS.put("MainTabsHideContacts", "navigation");
        NAGRAM_ROWS.put("MainTabsHideCallsSettings", "navigation");
        NAGRAM_ROWS.put("MainTabsHideProfile", "navigation");
        NAGRAM_ROWS.put("AlwaysShowDownloadIcon", "navigation");
        NAGRAM_ROWS.put("DisableSystemAccount", "privacy");
        NAGRAM_ROWS.put("PerformanceClass", "powersaving");
        NAGRAM_ROWS.put("VideoPlayerDecoder", "chats");
    }

    private static void moveRows(String from, String to, String... rows) {
        for (String row : rows) {
            MOVED_ROWS.put(from + ":" + row, to);
        }
    }

    private static final String HOST_MATERIALLESS = "materialless";
    private static final String MATERIALLESS_CHANNEL = "oppochatt";
    private static final String MATERIALLESS_SETTINGS_DOMAIN = "materialless.bonanalama.workers.dev";

    private static final Set<String> EXTERALESS_SCREENS = new HashSet<>(Arrays.asList(
            "settings", "general", "appearance", "chats", "plugins", "pillstack", "other",
            "ayumoments", "navigation", "menus", "media", "hiding", "materialless"));

    private static final Set<String> NAGRAM_LEGACY_SCREENS = new HashSet<>(Arrays.asList(
            "about", "emoji", "translator", "translate", "t", "exteraless", "materialless", "quick_stickers",
            "message_motion", "in_app_notifications", "exteraless_general", "exteraless_appearance",
            "exteraless_chats", "exteraless_other", "exteraless_ayumoments", "pillstack", "pillstackweather",
            "iconpacks", "exteraless_ai", "exteraless_cloud", "exteraless_glyph"));
    private static final Set<String> NAGRAM_SHORT_SCREENS = new HashSet<>(Arrays.asList(
            "general", "g", "chat", "chats", "c", "experimental", "e"));

    private static boolean startsWithRoute(String path, String prefix) {
        return path != null && path.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    /** Normalize only recognized public route names, not an opaque or secret path segment. */
    private static String publicRoute(String name, Set<String> routes) {
        for (String route : routes) {
            if (route.equalsIgnoreCase(name)) return route;
        }
        return name;
    }

    private static String rowAlias(Map<String, String> aliases, String row) {
        String exact = aliases.get(row);
        if (exact != null || row == null) return exact;
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(row)) return entry.getValue();
        }
        return null;
    }

    public static boolean isTelegramSettingsLink(String path) {
        if (path == null) return false;
        if (startsWithRoute(path, MATERIALLESS_CHANNEL + "/" + HOST_MATERIALLESS)) {
            return isMateriallessPath(path.substring(MATERIALLESS_CHANNEL.length() + 1));
        }
        return (startsWithRoute(path, HOST_NAGRAM + "/") || startsWithRoute(path, HOST_EXTERALESS + "/")) && isDeepLink(path);
    }

    private static boolean isMateriallessPath(String path) {
        return (HOST_MATERIALLESS.equalsIgnoreCase(path) || startsWithRoute(path, HOST_MATERIALLESS + "/")) && isDeepLink(path);
    }

    public static boolean isDeepLink(String path) {
        if (path == null) {
            return false;
        }
        if (HOST_MATERIALLESS.equalsIgnoreCase(path) || startsWithRoute(path, HOST_NAGRAM + "/")) {
            return true;
        }
        final int separator = path.indexOf('/');
        if (separator <= 0) return false;
        final String namespace = path.substring(0, separator);
        return (HOST_MATERIALLESS.equalsIgnoreCase(namespace) || HOST_EXTERALESS.equalsIgnoreCase(namespace))
                && EXTERALESS_SCREENS.contains(publicRoute(path.substring(separator + 1), EXTERALESS_SCREENS));
    }

    public static String linkPathFor(String key) {
        if (key == null) {
            return null;
        }
        switch (key) {
            case "exteraless":
                return HOST_MATERIALLESS + "/settings";
            case "exteraless_general":
                return HOST_MATERIALLESS + "/general";
            case "exteraless_appearance":
                return HOST_MATERIALLESS + "/appearance";
            case "exteraless_chats":
                return HOST_MATERIALLESS + "/chats";
            case "exteraless_menus":
                return HOST_MATERIALLESS + "/menus";
            case "exteraless_media":
                return HOST_MATERIALLESS + "/media";
            case "exteraless_hiding":
                return HOST_MATERIALLESS + "/hiding";
            case "exteraless_other":
                return HOST_MATERIALLESS + "/other";
            case "exteraless_ayumoments":
                return HOST_MATERIALLESS + "/ayumoments";
            case "pillstack":
                return HOST_MATERIALLESS + "/pillstack";
            case "exteraless_navigation":
                return HOST_MATERIALLESS + "/navigation";
            case "materialless":
                return HOST_MATERIALLESS;
            default:
                return HOST_NAGRAM + "/" + key;
        }
    }

    public static String settingsLink(String telegramDomain, String key, String row, String value) {
        final String path = linkPathFor(key);
        final String base = "https://" + (isMateriallessPath(path) ? HOST_MATERIALLESS : telegramDomain);
        final String link = base + "/" + path + "?r=" + Uri.encode(row);
        return value == null ? link : link + "&v=" + Uri.encode(value);
    }

    public static String withChannelLink(String link) {
        return link.startsWith("https://" + HOST_MATERIALLESS + "/")
                ? link + "\nhttps://t.me/" + MATERIALLESS_CHANNEL : link;
    }

    public static boolean isMateriallessSettingsLink(Uri uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) return false;
        String host = uri.getHost();
        if (!HOST_MATERIALLESS.equalsIgnoreCase(host) && !MATERIALLESS_SETTINGS_DOMAIN.equalsIgnoreCase(host)) return false;
        final String path = uri.getPath();
        return path != null && (("/" + HOST_MATERIALLESS).equalsIgnoreCase(path)
                || startsWithRoute(path, "/" + HOST_MATERIALLESS + "/")) && isDeepLink(path.substring(1));
    }

    public static void processDeepLink(Activity activity, Uri uri, Callback callback, Runnable unknown) {
        if (uri == null) {
            unknown.run();
            return;
        }
        var segments = uri.getPathSegments();
        if (segments.size() >= 2 && MATERIALLESS_CHANNEL.equalsIgnoreCase(segments.get(0)) &&
                HOST_MATERIALLESS.equalsIgnoreCase(segments.get(1)) && isTelegramSettingsLink(String.join("/", segments))) {
            segments = segments.subList(1, segments.size());
        }
        if (segments.isEmpty() || segments.size() > 2) {
            unknown.run();
            return;
        }
        final boolean exteraless = HOST_EXTERALESS.equalsIgnoreCase(segments.get(0)) || HOST_MATERIALLESS.equalsIgnoreCase(segments.get(0));
        if (!exteraless && !HOST_NAGRAM.equalsIgnoreCase(segments.get(0))) {
            unknown.run();
            return;
        }
        if (HOST_EXTERALESS.equalsIgnoreCase(segments.get(0)) && segments.size() < 2) {
            unknown.run();
            return;
        }
        var row = uri.getQueryParameter("r");
        if (TextUtils.isEmpty(row)) {
            row = uri.getQueryParameter("row");
        }
        BaseFragment fragment;
        BaseNekoSettingsActivity neko_fragment = null;
        BaseNekoXSettingsActivity nekox_fragment = null;
        OpenExteraAppNavigationActivity navigation_fragment = null;
        final String segment = segments.size() == 1 ? null : segments.get(1);
        String screen = exteraless ? (segment == null ? HOST_MATERIALLESS : publicRoute(segment, EXTERALESS_SCREENS))
                : nagramScreen(segment, row);
        if ("sharedLocalPremium".equalsIgnoreCase(row)) row = "localPremium";
        if ("localPremium".equalsIgnoreCase(row) || "localPremiumFolderIcons".equalsIgnoreCase(row)
                || "localPremiumReactions".equalsIgnoreCase(row)) {
            screen = HOST_MATERIALLESS;
        }
        if (screen == null && startsWithRoute(segment, "exteraless_")) {
            String base = publicRoute(segment.substring("exteraless_".length()), EXTERALESS_SCREENS);
            if (row != null && rowAlias(MOVED_ROWS, base + ":" + row) != null) {
                screen = base;
            }
        }
        if (screen != null && row != null) {
            String moved = rowAlias(MOVED_ROWS, screen + ":" + row);
            if (moved != null) {
                screen = moved;
            }
        }
        if (screen != null) {
            switch (screen) {
                case "settings":
                    fragment = neko_fragment = new OpenExteraSettingsActivity();
                    break;
                case "general":
                    String translatedRow = rowAlias(TRANSLATOR_ROWS, row);
                    if (translatedRow != null) {
                        fragment = nekox_fragment = new NekoTranslatorSettingsActivity();
                        row = translatedRow;
                    } else {
                        fragment = neko_fragment = new OpenExteraGeneralActivity();
                    }
                    break;
                case "appearance":
                    fragment = neko_fragment = "useSystemEmoji".equalsIgnoreCase(row)
                            ? new NekoEmojiSettingsActivity() : new OpenExteraAppearanceActivity();
                    break;
                case "chats":
                    fragment = neko_fragment = new OpenExteraChatsActivity();
                    break;
                case "menus":
                    fragment = neko_fragment = new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_MENUS);
                    break;
                case "media":
                    fragment = neko_fragment = new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_MEDIA);
                    break;
                case "hiding":
                    fragment = neko_fragment = new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_HIDING);
                    break;
                case "other":
                    fragment = neko_fragment = new OpenExteraOtherActivity();
                    break;
                case "ayumoments":
                    fragment = neko_fragment = new OpenExteraAyuMomentsActivity();
                    break;
                case "pillstack":
                    fragment = neko_fragment = new PillStackSettingsActivity();
                    break;
                case "plugins":
                    fragment = new PluginsActivity();
                    break;
                case "navigation":
                    fragment = navigation_fragment = new OpenExteraAppNavigationActivity();
                    break;
                case "materialless":
                    fragment = neko_fragment = MateriallessSettingsActivity.forRow(row);
                    break;
                case "privacy":
                    fragment = new PrivacySettingsActivity();
                    break;
                case "powersaving":
                    fragment = new LiteModeSettingsActivity();
                    break;
                default:
                    unknown.run();
                    return;
            }
        } else if (PasscodeHelper.getSettingsKey().equals(segment)) {
            fragment = neko_fragment = new NekoPasscodeSettingsActivity();
        } else {
            switch (publicRoute(segment, NAGRAM_LEGACY_SCREENS)) {
                case "about":
                    fragment = new MateriallessAboutActivity();
                    break;
                case "emoji":
                    fragment = neko_fragment = new NekoEmojiSettingsActivity();
                    break;
                case "translator":
                case "translate":
                case "t":
                    fragment = nekox_fragment = new NekoTranslatorSettingsActivity();
                    break;
                case "exteraless":
                    fragment = neko_fragment = new OpenExteraSettingsActivity();
                    break;
                case "materialless":
                    fragment = neko_fragment = MateriallessSettingsActivity.forRow(row);
                    break;
                case "quick_stickers":
                    fragment = neko_fragment = new QuickStickersSettingsActivity();
                    break;
                case "message_motion":
                    fragment = neko_fragment = new MessageMotionSettingsActivity();
                    break;
                case "in_app_notifications":
                    fragment = neko_fragment = new InAppNotificationsSettingsActivity();
                    break;
                case "exteraless_general":
                    String translatedRow = rowAlias(TRANSLATOR_ROWS, row);
                    if (translatedRow != null) {
                        fragment = nekox_fragment = new NekoTranslatorSettingsActivity();
                        row = translatedRow;
                    } else {
                        fragment = neko_fragment = new OpenExteraGeneralActivity();
                    }
                    break;
                case "exteraless_appearance":
                    fragment = neko_fragment = "useSystemEmoji".equalsIgnoreCase(row)
                            ? new NekoEmojiSettingsActivity() : new OpenExteraAppearanceActivity();
                    break;
                case "exteraless_chats":
                    fragment = neko_fragment = new OpenExteraChatsActivity();
                    break;
                case "exteraless_other":
                    fragment = neko_fragment = new OpenExteraOtherActivity();
                    break;
                case "exteraless_ayumoments":
                    fragment = neko_fragment = new OpenExteraAyuMomentsActivity();
                    break;
                case "pillstack":
                    fragment = neko_fragment = new PillStackSettingsActivity();
                    break;
                case "pillstackweather":
                    fragment = neko_fragment = new WeatherSettingsActivity();
                    break;
                case "iconpacks":
                    fragment = neko_fragment = new IconPacksActivity();
                    break;
                case "exteraless_ai":
                    fragment = neko_fragment = new AiSettingsActivity();
                    break;
                case "exteraless_cloud":
                    fragment = neko_fragment = new OpenExteraCloudActivity();
                    break;
                case "exteraless_glyph":
                    fragment = neko_fragment = new OpenExteraGlyphActivity();
                    break;
                case "send_logs":
                    // This action clears the local logcat before presenting its chooser. Keep its exact route.
                    if (HOST_NAGRAM.equals(segments.get(0)) && "send_logs".equals(segment)) {
                        sendLogs(activity, false);
                    } else {
                        unknown.run();
                    }
                    return;
                default:
                    unknown.run();
                    return;
            }
        }
        callback.presentFragment(fragment);
        var value = uri.getQueryParameter("v");
        if (TextUtils.isEmpty(value)) {
            value = uri.getQueryParameter("value");
        }
        if (!TextUtils.isEmpty(row)) {
            var rowFinal = row;
            if (neko_fragment != null) {
                BaseNekoSettingsActivity finalNeko_fragment = neko_fragment;
                AndroidUtilities.runOnUIThread(() -> finalNeko_fragment.scrollToRow(rowFinal, unknown));
            } else if (navigation_fragment != null) {
                OpenExteraAppNavigationActivity finalNavigation_fragment = navigation_fragment;
                AndroidUtilities.runOnUIThread(() -> finalNavigation_fragment.scrollToRow(rowFinal, unknown));
            } else if (nekox_fragment != null) {
                BaseNekoXSettingsActivity finalNekoX_fragment = nekox_fragment;
                if (!TextUtils.isEmpty(value)) {
                    String finalValue = value;
                    AndroidUtilities.runOnUIThread(() -> finalNekoX_fragment.importToRow(rowFinal, finalValue, unknown));
                } else {
                    AndroidUtilities.runOnUIThread(() -> finalNekoX_fragment.scrollToRow(rowFinal, unknown));
                }
            }
        }
    }

    private static String nagramScreen(String segment, String row) {
        if (segment == null) {
            return "settings";
        }
        String fallback;
        switch (publicRoute(segment, NAGRAM_SHORT_SCREENS)) {
            case "general":
            case "g":
                fallback = "general";
                break;
            case "chat":
            case "chats":
            case "c":
                fallback = "chats";
                break;
            case "experimental":
            case "e":
                fallback = "other";
                break;
            default:
                return null;
        }
        String moved = rowAlias(NAGRAM_ROWS, row);
        return moved != null ? moved : fallback;
    }

    private static String rowTitle(BaseNekoSettingsActivity fragment, String key) {
        String title = fragment.getSearchRowTitle(key);
        if (!TextUtils.isEmpty(title)) {
            return title;
        }
        title = resolved(key);
        if (title != null) {
            return title;
        }
        if (key.isEmpty()) {
            return null;
        }
        String capitalized = Character.toUpperCase(key.charAt(0)) + key.substring(1);
        String prefix = fragment.getSearchPrefix();
        if (prefix != null) {
            String alias = SEARCH_TITLE_ALIASES.get(prefix + ":" + key);
            if (alias != null) {
                title = resolved(alias);
                if (title != null) {
                    return title;
                }
            }
            title = resolved(prefix + capitalized);
            if (title != null) {
                return title;
            }
        }
        return resolved(capitalized);
    }

    private static String resolved(String name) {
        if (LocaleController.getStringResId(name) == 0) {
            return null;
        }
        String value = getString(name);
        return value == null || value.isEmpty() || value.startsWith("LOC_ERR") ? null : value;
    }

    public interface Callback {
        void presentFragment(BaseFragment fragment);
    }

    private static final int SEARCH_GUID_UNMAPPED = Integer.MIN_VALUE;
    // Reserved signed v1 namespaces for formerly positional search IDs.
    private static final int PILL_STACK_HISTORY_V1 = 0x8D110000;
    private static final int GLYPH_HISTORY_V1 = 0x8D120000;
    private static final int MATERIALLESS_APPEARANCE_HISTORY_V1 = 0x8D160000;

    private static int stableSettingsSearchGuid(BaseNekoSettingsActivity fragment, int legacyGuid, String key) {
        if (fragment instanceof MateriallessSettingsActivity && fragment.getSearchGuid() == 32100) {
            // The first five historical slots never moved. Other appearance keys use append-only IDs.
            return switch (key) {
                case "materiallessRedesigns" -> 32101;
                case "tapVibration" -> 32102;
                case "appearance" -> 32103;
                case "expressiveSettings" -> 32104;
                case "fontFamily" -> 32105;
                case "cardSize" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 1;
                case "customAccents" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 2;
                case "profileStudio" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 3;
                case "profilePublicDesign" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 4;
                case "floatingDock" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 5;
                case "floatingDockSettings" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 6;
                case "dialogsSearchLeft" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 7;
                case "dialogsDockSearchOnly" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 8;
                case "dialogsGhostButton" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 9;
                case "materialSettingsListSwitch" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 10;
                case "materialSettingsList" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 11;
                case "hideUnusedSettings" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 12;
                case "hideShortcuts" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 13;
                case "animationStudio" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 14;
                case "materialMotion" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 15;
                case "springNavigation" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 16;
                case "sectionAnimationEditor" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 17;
                case "profileDropdownMotion" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 18;
                case "settingsCardCollapse" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 19;
                case "scrollAppear" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 20;
                case "scrollAnimationEditor" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 21;
                case "scrollBlur" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 22;
                case "scrollBlurStrength" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 23;
                case "headerStyle" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 24;
                case "plateStyle" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 25;
                case "headerSurface" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 26;
                case "headerPlate" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 27;
                case "headerPlateBlur" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 28;
                case "chatHeaderStackBlur" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 29;
                // Reserved legacy history ID; the removed row is no longer included in search results.
                case "groupHeaderButtons" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 30;
                case "bottomSurface" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 31;
                case "inputPlate" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 32;
                case "composerButtonShape" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 33;
                case "inputPlateBlur" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 34;
                case "separateMediaActions" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 35;
                case "chatCards" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 36;
                case "chatBackdrop" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 37;
                case "newLoginDesign" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 38;
                case "splashStyle" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 39;
                case "splashSpeed" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 40;
                case "newYearHat" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 41;
                case "newYearAnnouncementPreview" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 42;
                case "hatTilt" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 43;
                case "selectionGarland" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 44;
                case "musicPlayerStyle" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 45;
                case "savedMessagesHeaderButton" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 46;
                case "pinInSelectionBar" -> MATERIALLESS_APPEARANCE_HISTORY_V1 | 47;
                default -> SEARCH_GUID_UNMAPPED;
            };
        }
        if (fragment instanceof PillStackSettingsActivity) {
            return switch (key) {
                case "infiniteScrolling" -> 25000;
                case "activePills" -> PILL_STACK_HISTORY_V1 | 1;
                case "hiddenPills" -> PILL_STACK_HISTORY_V1 | 2;
                case "addRate" -> PILL_STACK_HISTORY_V1 | 3;
                case "weather" -> PILL_STACK_HISTORY_V1 | 4;
                case "reset" -> PILL_STACK_HISTORY_V1 | 5;
                default -> SEARCH_GUID_UNMAPPED;
            };
        }
        if (fragment instanceof OpenExteraGlyphActivity) {
            return switch (key) {
                case "OEGlyphEnabled" -> 25001;
                case "OEGlyphNewMessage" -> GLYPH_HISTORY_V1 | 1;
                case "OEGlyphCalls" -> 25003;
                case "OEGlyphRecording" -> 25004;
                case "OEGlyphScreenOff" -> GLYPH_HISTORY_V1 | 2;
                case "glyphPreview" -> GLYPH_HISTORY_V1 | 3;
                default -> SEARCH_GUID_UNMAPPED;
            };
        }
        return legacyGuid;
    }

    public static boolean isAmbiguousLegacySearchGuid(int guid) {
        // Native search rows sharing IDs moved to the reserved 0x8D13 namespace.
        if (guid == 121 || guid == 122 || guid == 326) return true;
        // Expressive omits the regroup row, shifting these nine Settings List IDs.
        if ((guid >= 31002 && guid <= 31004) || (guid >= 31011 && guid <= 31016)) return true;
        // Appearance rows after the stable prefix shifted with feature availability.
        if (guid >= 32106 && guid < 32200) return true;
        // Both screens used 25000 + row position. Only these four positions
        // had a single meaning for every Pill Stack layout.
        return guid >= 25000 && guid < 26000
                && guid != 25000 && guid != 25001 && guid != 25003 && guid != 25004;
    }

    public static int normalizeLegacySearchGuid(int guid) {
        // Both old Settings List positions represented the same order editor.
        return guid == 31007 ? 31008 : guid;
    }

    public static ArrayList<SettingsSearchResult> onCreateSearchArray(Callback callback) {
        return onCreateSearchArray(UserConfig.selectedAccount, callback);
    }

    public static ArrayList<SettingsSearchResult> onCreateSearchArray(int sourceAccount, Callback callback) {
        ArrayList<SettingsSearchResult> items = new ArrayList<>();
        ArrayList<Supplier<? extends BaseNekoXSettingsActivity>> fragments = new ArrayList<>();
        fragments.add(NekoTranslatorSettingsActivity::new);

        ArrayList<Supplier<? extends BaseNekoSettingsActivity>> exteralessFragments = new ArrayList<>();
        exteralessFragments.add(OpenExteraGeneralActivity::new);
        exteralessFragments.add(OpenExteraAppearanceActivity::new);
        exteralessFragments.add(OpenExteraChatsActivity::new);
        exteralessFragments.add(() -> new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_MENUS));
        exteralessFragments.add(() -> new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_MEDIA));
        exteralessFragments.add(() -> new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_HIDING));
        exteralessFragments.add(OpenExteraOtherActivity::new);
        exteralessFragments.add(OpenExteraAyuMomentsActivity::new);
        exteralessFragments.add(PillStackSettingsActivity::new);
        exteralessFragments.add(AiSettingsActivity::new);
        exteralessFragments.add(MateriallessSettingsActivity::new);
        exteralessFragments.add(() -> new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_INTERFACE));
        exteralessFragments.add(() -> new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_CHATS));
        exteralessFragments.add(() -> new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_NOTIFICATIONS));
        exteralessFragments.add(() -> new MateriallessSettingsActivity(MateriallessSettingsActivity.PAGE_LOCAL_PREMIUM));
        exteralessFragments.add(MessageMotionSettingsActivity::new);
        exteralessFragments.add(QuickStickersSettingsActivity::new);
        exteralessFragments.add(InAppNotificationsSettingsActivity::new);
        exteralessFragments.add(OpenExteraCloudActivity::new);
        exteralessFragments.add(OpenExteraGlyphActivity::new);

        String e_title = "materialless";
        String m_title = getString(R.string.OpenExtera);
        for (Supplier<? extends BaseNekoSettingsActivity> factory : exteralessFragments) {
            BaseNekoSettingsActivity fragment = factory.get();
            final String section = fragment instanceof MateriallessSettingsActivity
                    || fragment instanceof MessageMotionSettingsActivity || fragment instanceof QuickStickersSettingsActivity
                    || fragment instanceof InAppNotificationsSettingsActivity ? m_title : e_title;
            try {
                fragment.buildRowsForSearch();
            } catch (Exception e) {
                continue;
            }
            int uid = fragment.getSearchGuid();
            int drawable = fragment.getSearchIcon();
            String f_title = fragment.getSearchTitle();
            for (Map.Entry<Integer, String> entry : fragment.getSearchRows().entrySet()) {
                String key = entry.getValue();
                if (key == null || key.endsWith("Header") || key.equals("about") || key.equals(String.valueOf(entry.getKey()))) {
                    continue;
                }
                String title = rowTitle(fragment, key);
                if (title == null || title.isEmpty()) {
                    continue;
                }
                int guid = stableSettingsSearchGuid(fragment, uid + entry.getKey(), key);
                if (guid == SEARCH_GUID_UNMAPPED) continue;
                Runnable open = () -> {
                    BaseNekoSettingsActivity target = factory.get();
                    callback.presentFragment(target);
                    AndroidUtilities.runOnUIThread(() -> target.scrollToRow(key, null));
                };
                items.add(new SettingsSearchResult(
                        guid, title, section, f_title, drawable, open));
            }
        }

        addNestedChatSearchRows(items, callback, e_title);

        items.add(new SettingsSearchResult(29900, FloatingDockConfig.tr("Обновления", "Updates"), m_title,
                m_title, R.drawable.msg_download, () -> callback.presentFragment(new MateriallessUpdateActivity())));
        items.add(new SettingsSearchResult(29901, FloatingDockConfig.tr("О приложении", "About"), m_title,
                m_title, R.drawable.msg_info, () -> callback.presentFragment(new MateriallessAboutActivity())));
        items.add(new SettingsSearchResult(29902, FloatingDockConfig.tr("Список настроек", "Settings list"), m_title,
                m_title, R.drawable.msg_reorder, () -> callback.presentFragment(new MaterialSettingsListActivity(sourceAccount))));
        items.add(new SettingsSearchResult(29903, FloatingDockConfig.tr("Навигация приложения", "App navigation"), e_title,
                getString(R.string.OEAppearanceTitle), R.drawable.msg_list, () -> callback.presentFragment(new OpenExteraAppNavigationActivity())));
        for (int page = FloatingDockSettingsActivity.PAGE_MAIN; page <= FloatingDockSettingsActivity.PAGE_LABELS; page++) {
            FloatingDockSettingsActivity dock = new FloatingDockSettingsActivity(page);
            dock.addSearchResults(items, callback);
        }
        new MaterialSettingsListActivity(sourceAccount).addSearchResults(items, callback);

        items.add(new SettingsSearchResult(29000, getString(R.string.OEAppearanceUseSystemEmoji), e_title,
                getString(R.string.EmojiSets), R.drawable.msg_emoji_smiles, () -> {
                    NekoEmojiSettingsActivity emoji = new NekoEmojiSettingsActivity();
                    callback.presentFragment(emoji);
                    AndroidUtilities.runOnUIThread(() -> emoji.scrollToRow("useSystemEmoji", null));
                }));

        String n_title = getString(R.string.Language);
        for (Supplier<? extends BaseNekoXSettingsActivity> factory : fragments) {
            BaseNekoXSettingsActivity fragment = factory.get();
            int uid = fragment.getBaseGuid();
            int drawable = fragment.getDrawable();
            String f_title = fragment.getTitle();
            for (Map.Entry<Integer, String> entry : fragment.getRowMapReverse().entrySet()) {
                Integer i = entry.getKey();
                String key = entry.getValue();
                if (key.equals(String.valueOf(i))) {
                    continue;
                }
                int guid = uid + i;
                String title = resolved(key);
                if (title == null || title.isEmpty()) {
                    continue;
                }
                Runnable open = () -> {
                    BaseNekoXSettingsActivity target = factory.get();
                    callback.presentFragment(target);
                    AndroidUtilities.runOnUIThread(() -> target.scrollToRow(key, null));
                };
                SettingsSearchResult result = new SettingsSearchResult(
                        guid, title, n_title, f_title, drawable, open
                );
                items.add(result);
            }
        }
        return items;
    }
    private static void addNestedChatSearchRows(ArrayList<SettingsSearchResult> items, Callback callback, String section) {
        addNestedChatSearchRow(items, callback, section, 0x8D150001, R.string.OEChatsSearchReplyColors, "replyColors");
        addNestedChatSearchRow(items, callback, section, 0x8D150002, R.string.OEChatsSearchReplyEmoji, "replyEmoji");
        addNestedChatSearchRow(items, callback, section, 0x8D150003, R.string.OEChatsSearchReplyBackground, "replyBackground");
        addNestedChatSearchRow(items, callback, section, 0x8D150004, R.string.OEChatsSearchUnlimitedStickers, "unlimitedRecentStickersOption");
        addNestedChatSearchRow(items, callback, section, 0x8D150005, R.string.OEChatsSearchUnlimitedGifs, "unlimitedSavedGifsOption");
        addNestedChatSearchRow(items, callback, section, 0x8D150006, R.string.OEChatsSearchQuickTransitionChannels, "quickSwipeChannels");
        addNestedChatSearchRow(items, callback, section, 0x8D150007, R.string.OEChatsSearchQuickTransitionTopics, "quickSwipeTopics");
    }

    private static void addNestedChatSearchRow(ArrayList<SettingsSearchResult> items, Callback callback,
                                               String section, int guid, int titleRes, String key) {
        items.add(new SettingsSearchResult(guid, getString(titleRes), section,
                getString(R.string.OpenExteraChats), R.drawable.msg_discussion, () -> {
            OpenExteraChatsActivity target = new OpenExteraChatsActivity();
            callback.presentFragment(target);
            AndroidUtilities.runOnUIThread(() -> target.scrollToRow(key, null));
        }));
    }

    private static final Pattern LOCAL_SETTINGS_LINK = Pattern.compile(
            "(?<![\\p{Alnum}_@/])https://materialless/materialless(?:/[A-Za-z0-9_]+)?\\?r=[A-Za-z0-9._%~!()*'-]+(?:&v=[A-Za-z0-9._%~!()*'-]*)?",
            Pattern.CASE_INSENSITIVE);

    public static boolean addLocalSettingsLinks(Spannable text) {
        if (TextUtils.indexOf(text, "://") < 0) return false;
        var matcher = LOCAL_SETTINGS_LINK.matcher(text);
        boolean added = false;
        while (matcher.find()) {
            String link = matcher.group();
            if (!isMateriallessSettingsLink(Uri.parse(link)) ||
                    text.getSpans(matcher.start(), matcher.end(), ClickableSpan.class).length != 0) continue;
            text.setSpan(new URLSpan(link), matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            added = true;
        }
        return added;
    }
}
