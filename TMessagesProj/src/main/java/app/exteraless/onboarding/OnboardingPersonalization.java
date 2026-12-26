package app.exteraless.onboarding;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.ChatCardStyle;
import app.exteraless.appearance.InterfaceFonts;
import app.exteraless.appearance.MainTabsUiHelper;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

/**
 * Roll-your-own materialless: a local-only, interactive preview and a draft of real
 * appearance preferences. Nothing is persisted until the wizard explicitly calls apply().
 * UI state can be reconstructed after layout or configuration changes with snapshot().
 */
public final class OnboardingPersonalization {
    private static final int PREVIEW_CHATS = 0, PREVIEW_SETTINGS = 1;
    private static final int PREVIEW_INLINE_DP = 216, PREVIEW_PINNED_DP = 166, PREVIEW_COMPACT_DP = 160;

    public static final class Draft {
        private final OnboardingPreferenceDraft value;
        private final boolean advancedExpanded;
        private final int previewTab;

        private Draft(OnboardingPreferenceDraft value, boolean advancedExpanded, int previewTab) {
            this.value = value.copy();
            this.advancedExpanded = advancedExpanded;
            this.previewTab = previewTab == PREVIEW_SETTINGS ? PREVIEW_SETTINGS : PREVIEW_CHATS;
        }

        public boolean hasChanges() { return value.hasChanges(); }
        public boolean needsNavigationRestart() { return value.dockChanges(); }

        /** Native, text-only recap of requested deltas, never a success claim. */
        public String describeChanges() {
            int mask = value.changeMask();
            ArrayList<String> changes = new ArrayList<>();
            if ((mask & CHANGE_STYLE) != 0) {
                changes.add(formatString(R.string.OBReviewStyle, (value.style == STYLE_CLASSIC
                        ? getString(R.string.OBClassicRedesignsOff)
                        : value.style == STYLE_EXPRESSIVE ? "Material 3 Expressive" : "Material")));
            }
            if ((mask & CHANGE_THEME) != 0) {
                changes.add(formatString(R.string.OBReviewColor, (value.theme == THEME_SYSTEM
                        ? getString(R.string.OBFollowSystem)
                        : value.theme == THEME_DARK ? getString(R.string.OBDark) : getString(R.string.OBLight))));
            }
            if ((mask & CHANGE_DOCK) != 0) changes.add(formatString(R.string.OBReviewDock, onOff(value.dock)));
            if ((mask & CHANGE_CARDS) != 0) changes.add(formatString(R.string.OBReviewCards, onOff(value.cards)));
            if ((mask & CHANGE_FONT) != 0) changes.add(formatString(R.string.OBReviewFont, fontName(value.font)));
            if ((mask & CHANGE_MOTION) != 0) changes.add(formatString(R.string.OBReviewMotion, onOff(value.motion)));
            if ((mask & CHANGE_LARGE) != 0) changes.add(formatString(R.string.OBReviewDensity, getString(value.large ? R.string.OBSettingsCardsLarge : R.string.OBSettingsCardsStandard)));
            if ((mask & CHANGE_STYLE) != 0 && value.style == STYLE_CLASSIC) {
                changes.add(getString(R.string.OBHiddenRedesignPreferencesAreKept));
            } else if (value.initialStyle == STYLE_CLASSIC && value.appearanceOptionsEnabled()) {
                changes.add(getString(R.string.OBStoredRedesignPreferencesBecomeActive));
                if ((mask & CHANGE_DOCK) == 0) changes.add(formatString(R.string.OBReviewDock, onOff(value.dock)));
                if ((mask & CHANGE_CARDS) == 0) changes.add(formatString(R.string.OBReviewCards, onOff(value.cards)));
            }
            if (value.dockChanges()) {
                changes.add(getString(R.string.OBNavigationChangesMayNeedA));
            }
            return changes.isEmpty() ? getString(R.string.OBYourCurrentAppearanceWillStay)
                    : android.text.TextUtils.join("\n", changes);
        }

        private static String onOff(boolean enabled) {
            return enabled ? getString(R.string.OBOn) : getString(R.string.OBOff);
        }

        private static String fontName(int id) {
            if (id == InterfaceFonts.DEFAULT) return getString(R.string.OBDefault);
            if (id == InterfaceFonts.ROBOTO) return "Roboto";
            if (id == InterfaceFonts.CONDENSED) return "Roboto Condensed";
            if (id == InterfaceFonts.SERIF) return getString(R.string.OBSerif);
            if (id == InterfaceFonts.SYSTEM) return getString(R.string.OBSystem);
            for (InterfaceFonts.BundledFont font : InterfaceFonts.BundledFont.values()) {
                if (font.id() == id) return font.label;
            }
            return getString(R.string.OBSelectedLocalFont);
        }

        public Bundle toBundle() {
            Bundle b = new Bundle();
            b.putInt("initialStyle", value.initialStyle);
            b.putInt("initialFont", value.initialFont);
            b.putBoolean("initialDock", value.initialDock);
            b.putBoolean("initialCards", value.initialCards);
            b.putBoolean("initialMotion", value.initialMotion);
            b.putBoolean("initialLarge", value.initialLarge);
            b.putInt("style", value.style);
            b.putInt("theme", value.theme);
            b.putInt("font", value.font);
            b.putBoolean("dock", value.dock);
            b.putBoolean("cards", value.cards);
            b.putBoolean("motion", value.motion);
            b.putBoolean("large", value.large);
            b.putInt("layoutPreset", value.selectedLayoutPreset());
            b.putBoolean("advancedExpanded", advancedExpanded);
            // Preview selection is view state only; it is never an appearance setting.
            b.putInt("previewTab", previewTab);
            return b;
        }

        public static Draft fromBundle(Bundle b) {
            if (b == null || !b.containsKey("initialStyle")) return null;
            OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(
                    validStyle(b.getInt("initialStyle")), b.getBoolean("initialDock"),
                    b.getBoolean("initialCards", true), b.getBoolean("initialMotion", true),
                    b.getBoolean("initialLarge"), validFont(b.getInt("initialFont"), InterfaceFonts.DEFAULT));
            d.style = validStyle(b.getInt("style", d.initialStyle));
            d.theme = validTheme(b.getInt("theme", THEME_KEEP));
            d.font = validFont(b.getInt("font", FONT_KEEP), FONT_KEEP);
            d.dock = b.getBoolean("dock", d.initialDock);
            d.cards = b.getBoolean("cards", d.initialCards);
            d.motion = b.getBoolean("motion", d.initialMotion);
            d.large = b.getBoolean("large", d.initialLarge);
            d.restoreLayoutPreset(b.getInt("layoutPreset", PRESET_CUSTOM));
            return new Draft(d, b.getBoolean("advancedExpanded", false), b.getInt("previewTab", PREVIEW_CHATS));
        }
    }

    private final Context context;
    private final ExpressiveStyle colors;
    private final Theme.ResourcesProvider provider;
    private final OnboardingPreferenceDraft draft;
    private final LinearLayout root, previewPanel, advancedOptions, appearanceOptions;
    private final List<View> readingAnchors;
    private Runnable readingInteractionCallback;
    private Consumer<View> previewReturnCallback;
    private final MiniPreview preview;
    private final TextView restartHint, advancedToggle, layoutHint, previewLabel, fontSample;
    private final TextView quickPreviewLink, advancedPreviewLink;
    private final ArrayList<Choice> choices = new ArrayList<>();
    private final ArrayList<LayoutChoice> layoutChoices = new ArrayList<>();
    private final ArrayList<Runnable> toggleRefreshers = new ArrayList<>();
    private boolean advancedExpanded, refreshing, applied, restartRequired, fontApplyFailed, booleanApplyFailed, themeApplyFailed;
    private boolean fontApplyUnconfirmed;
    private int previewTab = PREVIEW_CHATS;
    private Runnable onDraftChanged;

    public OnboardingPersonalization(Context context, Theme.ResourcesProvider provider) {
        this(context, provider, null);
    }

    public OnboardingPersonalization(Context context, Theme.ResourcesProvider provider, Draft restored) {
        this.context = context;
        this.provider = provider;
        this.colors = new ExpressiveStyle(provider);
        this.draft = restored == null ? readInitial(context) : restored.value.copy();
        this.advancedExpanded = restored != null && restored.advancedExpanded;
        this.previewTab = restored == null ? PREVIEW_CHATS : restored.previewTab;
        root = column(context);

        // One real, staged preview. Native radio controls are outside the decorative art.
        previewPanel = column(context);
        previewPanel.setPaddingRelative(dp(12), dp(12), dp(12), dp(12));
        previewPanel.setBackground(ExpressiveStyle.shape(colors.surface, 28, 28));
        TextView previewHeading = label(getString(R.string.OBStudioPreview), 16, colors.text, true);
        if (Build.VERSION.SDK_INT >= 28) previewHeading.setAccessibilityHeading(true);
        add(previewPanel, previewHeading, 0);
        LinearLayout previewTabs = row(previewPanel, 8);
        chip(previewTabs, getString(R.string.OBChats), PREVIEW_CHATS,
                () -> previewTab, v -> previewTab = v, true, false);
        chip(previewTabs, getString(R.string.OBSettings), PREVIEW_SETTINGS,
                () -> previewTab, v -> previewTab = v, true, false);
        preview = new MiniPreview(context);
        previewPanel.addView(preview, ExpressiveStyle.row(-1, dp(PREVIEW_COMPACT_DP), 0, 8));
        previewLabel = label("", 13, colors.secondary, false);
        previewLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        add(previewPanel, previewLabel, 6);
        root.addView(previewPanel, new LinearLayout.LayoutParams(-1, -2));

        heading(root, getString(R.string.OBStudioLayoutTitle));
        LinearLayout tiles = row(root, 8);
        layoutCard(tiles, PRESET_CURRENT, getString(R.string.OBStudioCurrent),
                getString(initialMatchesRecommended() ? R.string.OBStudioRecommended : R.string.OBStudioCurrentDetail));
        layoutCard(tiles, PRESET_CLASSIC, getString(R.string.OBStudioClassic),
                getString(R.string.OBStudioClassicDetail));
        tiles = row(root, 8);
        layoutCard(tiles, PRESET_COMPACT, getString(R.string.OBStudioCompact),
                getString(R.string.OBStudioCompactDetail));
        layoutCard(tiles, PRESET_SIGNATURE, getString(R.string.OBStudioExpressiveDock),
                getString(R.string.OBStudioExpressiveDockDetail));
        layoutHint = label("", 13, colors.secondary, false);
        add(root, layoutHint, 6);

        heading(root, getString(R.string.OBColorMode));
        LinearLayout row = row(root, 6);
        chip(row, getString(R.string.OBKeepCurrent), THEME_KEEP, () -> draft.theme, v -> draft.theme = v, true);
        chip(row, getString(R.string.OBSystem2), THEME_SYSTEM, () -> draft.theme, v -> draft.theme = v, true);
        row = row(root, 6);
        chip(row, getString(R.string.OBLight2), THEME_LIGHT, () -> draft.theme, v -> draft.theme = v, true);
        chip(row, getString(R.string.OBDark2), THEME_DARK, () -> draft.theme, v -> draft.theme = v, true);

        quickPreviewLink = previewReturn(root);
        advancedToggle = label("", 15, colors.text, true);
        advancedToggle.setGravity(Gravity.CENTER);
        advancedToggle.setMinHeight(dp(48));
        advancedToggle.setPadding(dp(12), dp(10), dp(12), dp(10));
        advancedToggle.setBackground(ExpressiveStyle.button(colors.surface, 18, colors.outline));
        advancedToggle.setFocusable(true);
        advancedToggle.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
        advancedToggle.setOnClickListener(v -> {
            readingInteraction();
            advancedExpanded = !advancedExpanded;
            refresh(false);
        });
        add(root, advancedToggle, 16);

        advancedOptions = column(context);
        root.addView(advancedOptions, new LinearLayout.LayoutParams(-1, -2));
        heading(advancedOptions, getString(R.string.OBInterfaceAndSettingsStyle));
        oneChoice(advancedOptions, getString(R.string.OBClassicFamiliarLayout),
                STYLE_CLASSIC, () -> draft.style, v -> draft.style = v);
        oneChoice(advancedOptions, getString(R.string.OBMaterialSofterShapes),
                STYLE_MATERIAL, () -> draft.style, v -> draft.style = v);
        oneChoice(advancedOptions, getString(R.string.OBMaterial3ExpressiveSettingsStyling), STYLE_EXPRESSIVE, () -> draft.style, v -> draft.style = v);

        appearanceOptions = column(context);
        advancedOptions.addView(appearanceOptions, new LinearLayout.LayoutParams(-1, -2));
        heading(appearanceOptions, getString(R.string.OBDetails));
        toggle(appearanceOptions, getString(R.string.OBFloatingDock),
                getString(R.string.OBCompactNavigationBar),
                () -> draft.dock, v -> { draft.dock = v; previewTab = PREVIEW_CHATS; });
        toggle(appearanceOptions, getString(R.string.OBChatCards),
                getString(R.string.OBSeparateRoundedChatRows),
                () -> draft.cards, v -> { draft.cards = v; previewTab = PREVIEW_CHATS; });
        toggle(appearanceOptions, getString(R.string.OBMaterialAnimations),
                getString(R.string.OBSmoothTransitionsAndDecorativeMotion),
                () -> draft.motion, v -> draft.motion = v);
        toggle(appearanceOptions, getString(R.string.OBLargeSettingsCards),
                getString(R.string.OBMoreSpaceInSettingsNot),
                () -> draft.large, v -> { draft.large = v; previewTab = PREVIEW_SETTINGS; });


        heading(appearanceOptions, getString(R.string.OBInterfaceFont));
        row = row(appearanceOptions, 6);
        chip(row, getString(R.string.OBCurrent), FONT_KEEP, () -> draft.font, v -> draft.font = v, true);
        chip(row, getString(R.string.OBDefault), InterfaceFonts.DEFAULT, () -> draft.font, v -> draft.font = v, true);
        row = row(appearanceOptions, 6);
        chip(row, "Inter", InterfaceFonts.BundledFont.INTER.id(), () -> draft.font, v -> draft.font = v, true);
        chip(row, "Rubik", InterfaceFonts.BundledFont.RUBIK.id(), () -> draft.font, v -> draft.font = v, true);
        row = row(appearanceOptions, 6);
        chip(row, "Manrope", InterfaceFonts.BundledFont.MANROPE.id(), () -> draft.font, v -> draft.font = v, true);
        chip(row, "Golos Text", InterfaceFonts.BundledFont.GOLOS_TEXT.id(), () -> draft.font, v -> draft.font = v, true);
        fontSample = label(getString(R.string.OBFontSampleMaterialless123), 17, colors.text, false);
        fontSample.setPadding(dp(14), dp(12), dp(14), dp(12));
        fontSample.setBackground(ExpressiveStyle.shape(colors.surface, 18, 18));
        add(appearanceOptions, fontSample, 8);
        advancedPreviewLink = previewReturn(advancedOptions);


        restartHint = label(getString(R.string.OBChangingTheNavigationBarMay), 13, colors.secondary, false);
        add(root, restartHint, 12);
        refresh(false);
        ArrayList<View> anchors = new ArrayList<>();
        collectReadingAnchors(root, anchors);
        readingAnchors = Collections.unmodifiableList(anchors);
    }

    private void collectReadingAnchors(LinearLayout container, List<View> anchors) {
        for (int i = 0; i < container.getChildCount(); i++) {
            View row = container.getChildAt(i);
            if (row == advancedOptions || row == appearanceOptions) {
                collectReadingAnchors((LinearLayout) row, anchors);
            } else {
                anchors.add(row);
            }
        }
    }

    // Fixed construction order, including currently hidden rows. Adaptive
    // preview reparenting cannot change ordinal identity.
    List<View> getReadingAnchors() { return readingAnchors; }

    View getPreviewPanel() { return previewPanel; }

    View getPreviewLabel() { return previewLabel; }

    void setPreviewReturnCallback(Consumer<View> callback) { previewReturnCallback = callback; }

    boolean isPreviewReturnSource(View source) {
        return (source == quickPreviewLink || source == advancedPreviewLink) && source != null
                && source.isShown() && source.isEnabled() && previewPanel.getParent() == root;
    }

    void setReadingInteractionCallback(Runnable callback) { readingInteractionCallback = callback; }

    private void readingInteraction() {
        if (readingInteractionCallback != null) readingInteractionCallback.run();
    }

    private static int validFont(int id, int fallback) {
        return id >= FONT_KEEP && id <= InterfaceFonts.LAST_FAMILY ? id : fallback;
    }

    private static OnboardingPreferenceDraft readInitial(Context context) {
        // Read raw values for switches hidden behind the master redesign setting. This
        // avoids resetting an existing user's preferences when they reopen the wizard.
        AppearanceConfig.floatingDock(); // ensure lazily loaded ConfigItems are initialized
        boolean redesigns = BuiltInFeatures.redesignsEnabled();
        boolean expressive = BuiltInFeatures.bool(BuiltInFeatures.EXPRESSIVE_SETTINGS, false);
        int style = !redesigns ? STYLE_CLASSIC : expressive ? STYLE_EXPRESSIVE : STYLE_MATERIAL;
        int font = redesigns ? InterfaceFonts.selected() :
                context.getSharedPreferences("materialless_fonts", Context.MODE_PRIVATE)
                        .getInt("family", InterfaceFonts.DEFAULT);
        return new OnboardingPreferenceDraft(style, AppearanceConfig.floatingDock.Bool(),
                MessagesController.getGlobalMainSettings().getBoolean("exteraless_chat_cards", true),
                BuiltInFeatures.bool(BuiltInFeatures.MATERIAL_MOTION, true),
                BuiltInFeatures.bool(BuiltInFeatures.LARGE_CARDS, false),
                Math.max(InterfaceFonts.DEFAULT, validFont(font, InterfaceFonts.DEFAULT)));
    }

    public View getView() { return root; }

    /** Natural wrapped panel height at the actual pinned width, not the current artwork height. */
    public int measurePinnedPreview(int width) {
        // Count the entire deck, including native tabs and wrapped caption, not just its artwork.
        int innerWidth = Math.max(0, width - previewPanel.getPaddingLeft() - previewPanel.getPaddingRight());
        int height = previewPanel.getPaddingTop() + previewPanel.getPaddingBottom();
        for (int i = 0; i < previewPanel.getChildCount(); i++) {
            View child = previewPanel.getChildAt(i);
            if (child.getVisibility() == View.GONE) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
            int childWidth = Math.max(0, innerWidth - lp.leftMargin - lp.rightMargin);
            if (child == preview) {
                height += dp(PREVIEW_PINNED_DP);
            } else {
                child.measure(View.MeasureSpec.makeMeasureSpec(childWidth, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                height += child.getMeasuredHeight();
            }
            height += lp.topMargin + lp.bottomMargin;
        }
        return height;
    }

    /** Use the inset window height, not the scroll body's changing content height. */
    private static int inlinePreviewArtworkHeight(int availableHeight, float fontScale) {
        return availableHeight >= dp(780) && fontScale <= 1.15f ? PREVIEW_INLINE_DP : PREVIEW_COMPACT_DP;
    }

    boolean needsInlinePreviewViewport(int availableHeight, float fontScale) {
        return previewPanel.getParent() == root
                && preview.getLayoutParams().height != dp(inlinePreviewArtworkHeight(availableHeight, fontScale));
    }

    public void setInlinePreviewViewport(int availableHeight, float fontScale) {
        if (previewPanel.getParent() != root) return;
        setPreviewArtworkHeight(inlinePreviewArtworkHeight(availableHeight, fontScale));
    }

    private void setPreviewArtworkHeight(int heightDp) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) preview.getLayoutParams();
        int height = dp(heightDp);
        if (lp.height != height) {
            lp.height = height;
            preview.setLayoutParams(lp);
        }
    }

    public View placePreview(boolean pinned) {
        if (!pinned && previewPanel.getParent() == root) return previewPanel;
        if (previewPanel.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) previewPanel.getParent()).removeView(previewPanel);
        }
        setPreviewArtworkHeight(pinned ? PREVIEW_PINNED_DP : PREVIEW_COMPACT_DP);
        quickPreviewLink.setVisibility(pinned ? View.GONE : View.VISIBLE);
        advancedPreviewLink.setVisibility(pinned ? View.GONE : View.VISIBLE);
        if (!pinned) root.addView(previewPanel, 0, new LinearLayout.LayoutParams(-1, -2));
        return previewPanel;
    }

    private TextView previewReturn(LinearLayout parent) {
        TextView link = label(getString(R.string.OBSeeLivePreview), 14, colors.text, true);
        link.setGravity(Gravity.CENTER);
        link.setMinHeight(dp(48));
        link.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
        link.setBackground(ExpressiveStyle.button(colors.surface, 18, colors.outline));
        link.setFocusable(true);
        link.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
        link.setOnClickListener(v -> {
            if (isPreviewReturnSource(v) && previewReturnCallback != null) previewReturnCallback.accept(v);
        });
        add(parent, link, 6);
        return link;
    }

    public Draft snapshot() { return new Draft(draft, advancedExpanded, previewTab); }
    public void setOnDraftChanged(Runnable listener) { onDraftChanged = listener; }
    public boolean hasChanges() { return draft.hasChanges(); }
    public boolean allowsMotion() { return draft.appearanceOptionsEnabled() && draft.motion; }
    public boolean didFontApplyFail() { return fontApplyFailed; }
    public boolean didFontApplyUnconfirmed() { return fontApplyUnconfirmed; }
    public boolean didBooleanApplyFail() { return booleanApplyFailed; }
    public boolean didThemeApplyFail() { return themeApplyFailed; }
    public boolean didApplyFail() { return booleanApplyFailed || fontApplyFailed || themeApplyFailed; }

    private boolean checkedBooleanWrite(BooleanSupplier write) {
        try {
            if (write.getAsBoolean()) return true;
        } catch (RuntimeException error) {
            org.telegram.messenger.FileLog.e(error);
        }
        booleanApplyFailed = true;
        return false;
    }

    /** @return true only for a confirmed effective dock change safe for optional restart. */
    public boolean apply() {
        if (applied) return restartRequired;
        applied = true;
        int changes = draft.changeMask();
        if (changes == 0) return false;
        boolean dockRelevant = (changes & (CHANGE_STYLE | CHANGE_DOCK)) != 0;
        boolean dockBefore = dockRelevant && MainTabsUiHelper.isFloatingDock();
        boolean styleChanged = (changes & CHANGE_STYLE) != 0;
        boolean optionsEnabled = draft.appearanceOptionsEnabled();
        // One editor for the master style and its related feature switches.
        // Classic and unchanged raw values must not be written.
        if ((changes & (CHANGE_STYLE | CHANGE_MOTION | CHANGE_LARGE)) != 0) {
            checkedBooleanWrite(() -> BuiltInFeatures.commitAppearanceBooleans(
                    styleChanged ? optionsEnabled : null,
                    styleChanged && optionsEnabled ? draft.style == STYLE_EXPRESSIVE : null,
                    (changes & CHANGE_MOTION) != 0 ? draft.motion : null,
                    (changes & CHANGE_LARGE) != 0 ? draft.large : null));
        }
        if ((changes & CHANGE_DOCK) != 0) {
            checkedBooleanWrite(() -> AppearanceConfig.floatingDock.setConfigBoolChecked(draft.dock));
        }
        if ((changes & CHANGE_CARDS) != 0) {
            checkedBooleanWrite(() -> ChatCardStyle.setEnabledChecked(draft.cards));
        }
        if (styleChanged) {
            AndroidUtilities.clearTypefaceCache();
            Theme.refreshInterfaceFonts();
        }
        if (draft.fontChanges()) {
            int family = draft.font;
            try {
                InterfaceFonts.ApplyResult result = InterfaceFonts.applyChecked(family, InterfaceFonts.weight(family), null);
                fontApplyFailed = result != InterfaceFonts.ApplyResult.APPLIED;
                fontApplyUnconfirmed = result == InterfaceFonts.ApplyResult.UNCONFIRMED;
            } catch (RuntimeException e) {
                org.telegram.messenger.FileLog.e(e);
                fontApplyFailed = true;
                fontApplyUnconfirmed = true;
            }
        }
        try {
            themeApplyFailed = !applyThemeChoice(draft.theme);
        } catch (RuntimeException error) {
            org.telegram.messenger.FileLog.e(error);
            themeApplyFailed = true;
        }
        // commit(false) is not proof of persistence, even if the new value is
        // live in memory. Do not offer an intentional process kill when any
        // boolean, theme or font persistence was unconfirmed; independent accepted changes remain.
        // A known pre-write font rejection does not invalidate a verified dock save.
        restartRequired = !booleanApplyFailed && !themeApplyFailed && !fontApplyUnconfirmed && dockRelevant
                && dockBefore != MainTabsUiHelper.isFloatingDock();
        return restartRequired;
    }

    private static boolean applyThemeChoice(int choice) {
        if (choice == THEME_KEEP) return true;
        if (choice == THEME_SYSTEM) {
            boolean saved = Theme.setAutoNightThemeModeChecked(Theme.AUTO_NIGHT_TYPE_SYSTEM);
            // The normal condition check may legitimately defer a visual
            // switch during a preview or wallpaper change.
            if (Theme.selectedAutoNightType == Theme.AUTO_NIGHT_TYPE_SYSTEM) Theme.checkAutoNightThemeConditions(true);
            return saved && Theme.isOnboardingThemeModeCurrent(Theme.AUTO_NIGHT_TYPE_SYSTEM);
        }
        if (!Theme.canApplyOnboardingTheme()) return false;
        boolean dark = choice == THEME_DARK;
        // Prefer a configured theme of the requested brightness over a new default theme.
        Theme.ThemeInfo active = Theme.getActiveTheme();
        Theme.ThemeInfo target = active != null && active.isDark() == dark ? active :
                dark ? Theme.getCurrentNightTheme() : Theme.getCurrentTheme();
        if (target == null || target.isDark() != dark) target = Theme.getTheme(dark ? "Night" : "Blue");
        if (target == null || target.isDark() != dark) return false;
        // One checked mode+theme commit, then the existing visual apply when
        // needed. Even an already-live manual day theme gets its key checked.
        return Theme.applyThemeCheckedForOnboarding(target);
    }

    private static void setTextIfChanged(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private void refresh(boolean animate) {
        refreshing = true;
        try {
            for (Choice choice : choices) choice.refresh();
            for (LayoutChoice choice : layoutChoices) choice.refresh();
            for (Runnable refreshToggle : toggleRefreshers) refreshToggle.run();
        } finally {
            refreshing = false;
        }
        advancedOptions.setVisibility(advancedExpanded ? View.VISIBLE : View.GONE);
        setTextIfChanged(advancedToggle, advancedExpanded ? getString(R.string.OBHideAdvancedOptions)
                : getString(R.string.OBAdvancedOptions));
        if (Build.VERSION.SDK_INT >= 30) {
            String state = advancedExpanded ? getString(R.string.OBExpanded) : getString(R.string.OBCollapsed);
            if (!android.text.TextUtils.equals(advancedToggle.getStateDescription(), state)) advancedToggle.setStateDescription(state);
        }
        appearanceOptions.setVisibility(draft.appearanceOptionsEnabled() ? View.VISIBLE : View.GONE);
        setTextIfChanged(layoutHint, getString(draft.selectedLayoutPreset() == PRESET_CUSTOM
                ? R.string.OBCustomPresetHint : R.string.OBPresetsOnlyChangeStyleList));
        boolean material = draft.appearanceOptionsEnabled();
        String layout = material && draft.cards ? getString(R.string.OBChatCards) : getString(R.string.OBFlatChatList);
        String navigation = org.telegram.ui.MainTabsLayout.isBottomNavigationHidden()
                ? getString(R.string.OBNavigationHidden)
                : material && draft.dock ? getString(R.string.OBFloatingDock) : getString(R.string.OBStandardNavigation);
        String style = draft.style == STYLE_EXPRESSIVE ? "Material 3 Expressive"
                : draft.style == STYLE_MATERIAL ? "Material" : getString(R.string.OBStudioClassic);
        String density = getString(!material ? R.string.OBStudioClassicSpacing
                : draft.large ? R.string.OBSettingsCardsLarge : R.string.OBStudioCompact);
        setTextIfChanged(previewLabel, previewTab == PREVIEW_SETTINGS
                ? formatString(R.string.OBStudioSettingsCaption, style, density)
                : formatString(R.string.OBStudioChatsCaption, layout, navigation));
        restartHint.setVisibility(draft.dockChanges() ? View.VISIBLE : View.GONE);
        preview.updateFont();
        if (fontSample.getTypeface() != preview.regular) fontSample.setTypeface(preview.regular);
        preview.refreshDrawing();
        if (animate && onDraftChanged != null) onDraftChanged.run();
    }

    private TextView label(CharSequence text, int sp, int color, boolean bold) {
        return ExpressiveStyle.label(context, text, sp, color, bold);
    }

    private static LinearLayout column(Context context) {
        LinearLayout result = new LinearLayout(context);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private static void add(LinearLayout parent, View child, int marginTop) {
        parent.addView(child, ExpressiveStyle.row(-1, -2, 0, marginTop));
    }

    private LinearLayout row(LinearLayout parent, int marginTop) {
        LinearLayout result = new LinearLayout(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (getChildCount() == 2) {
                    boolean stack = MeasureSpec.getSize(widthSpec) < dp(288)
                            || getResources().getConfiguration().fontScale > 1.3f;
                    int direction = stack ? VERTICAL : HORIZONTAL;
                    if (getOrientation() != direction) {
                        setOrientation(direction);
                        for (int i = 0; i < getChildCount(); i++) {
                            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) getChildAt(i).getLayoutParams();
                            lp.width = stack ? -1 : 0;
                            lp.weight = stack ? 0f : 1f;
                            lp.setMarginStart(i == 1 && !stack ? dp(6) : 0);
                            lp.topMargin = i == 1 && stack ? dp(6) : 0;
                        }
                    }
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        result.setOrientation(LinearLayout.HORIZONTAL);
        add(parent, result, marginTop);
        return result;
    }

    private void heading(LinearLayout parent, CharSequence text) {
        TextView title = label(text, 16, colors.text, true);
        title.setPaddingRelative(dp(2), 0, dp(2), 0);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        add(parent, title, 20);
    }

    private boolean initialMatchesRecommended() {
        return draft.initialStyle == STYLE_EXPRESSIVE && draft.initialCards && !draft.initialDock
                && draft.initialMotion && !draft.initialLarge;
    }

    private void layoutCard(LinearLayout parent, int preset, String title, String detail) {
        LinearLayout card = column(context);
        card.setPaddingRelative(dp(12), dp(10), dp(12), dp(12));
        card.setMinimumHeight(dp(120));
        card.setFocusable(true);
        card.setContentDescription(title + ". " + detail);
        card.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(host.isSelected());
            }
        });
        card.addView(new LayoutSwatch(context, preset), ExpressiveStyle.row(-1, dp(40), 0, 0));
        TextView name = label(title, 14, colors.text, true);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        add(card, name, 8);
        TextView description = label(detail, 12, colors.secondary, false);
        description.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        add(card, description, 4);
        card.setOnClickListener(v -> {
            readingInteraction();
            draft.chooseLayoutPreset(preset);
            refresh(true);
        });
        layoutChoices.add(new LayoutChoice(card, name, description, title, preset));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (parent.getChildCount() != 0) lp.setMarginStart(dp(6));
        parent.addView(card, lp);
    }

    private final class LayoutChoice {
        final LinearLayout card;
        final TextView name, description;
        final String title;
        final int preset;
        Boolean lastChecked;

        LayoutChoice(LinearLayout card, TextView name, TextView description, String title, int preset) {
            this.card = card;
            this.name = name;
            this.description = description;
            this.title = title;
            this.preset = preset;
        }

        void refresh() {
            boolean checked = draft.selectedLayoutPreset() == preset;
            if (Boolean.valueOf(checked).equals(lastChecked)) return;
            lastChecked = checked;
            card.setSelected(checked);
            setTextIfChanged(name, checked ? "✓ " + title : title);
            description.setTextColor(checked ? colors.text : colors.secondary);
            int background = checked ? ExpressiveStyle.actionSurface(colors.surface, colors.primary, colors.text)
                    : colors.surface;
            card.setBackground(ExpressiveStyle.button(background, checked ? 24 : 18,
                    checked ? colors.primary : colors.outline));
        }
    }

    /** Tiny layout thumbnails are illustrative; real controls and labels remain native views. */
    private final class LayoutSwatch extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean cards, dock, expressive;

        LayoutSwatch(Context context, int preset) {
            super(context);
            int style = preset == PRESET_CURRENT ? draft.initialStyle
                    : preset == PRESET_CLASSIC ? STYLE_CLASSIC : preset == PRESET_SIGNATURE ? STYLE_EXPRESSIVE : STYLE_MATERIAL;
            expressive = style == STYLE_EXPRESSIVE;
            cards = style != STYLE_CLASSIC && (preset == PRESET_SIGNATURE || preset == PRESET_CURRENT && draft.initialCards);
            dock = style != STYLE_CLASSIC && (preset == PRESET_SIGNATURE || preset == PRESET_CURRENT && draft.initialDock);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getWidth() <= 0 || getHeight() <= 0) return;
            float scale = Math.min(getWidth() / 120f, getHeight() / 46f);
            canvas.save();
            canvas.translate((getWidth() - 120 * scale) / 2f, (getHeight() - 46 * scale) / 2f);
            canvas.scale(scale, scale);
            if (getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                canvas.translate(120, 0);
                canvas.scale(-1, 1);
            }
            p.setColor(colors.canvas);
            canvas.drawRoundRect(0, 0, 120, 46, 9, 9, p);
            p.setColor(colors.primary);
            canvas.drawRoundRect(8, 5, 39, 8, 1.5f, 1.5f, p);
            for (int i = 0; i < 2; i++) {
                float y = 12 + i * 11;
                if (cards) {
                    p.setColor(expressive ? colors.hero : colors.surface);
                    canvas.drawRoundRect(5, y, 115, y + 10, 4, 4, p);
                } else {
                    p.setColor(colors.outline);
                    canvas.drawRect(20, y + 10, 113, y + 11, p);
                }
                p.setColor(colors.primary);
                canvas.drawCircle(13, y + 5, 3.2f, p);
                p.setColor(colors.secondary);
                canvas.drawRoundRect(20, y + 3, 73 - i * 10, y + 6, 1.5f, 1.5f, p);
            }
            p.setColor(colors.surface);
            canvas.drawRoundRect(dock ? 20 : 2, 36, dock ? 100 : 118, 44, dock ? 4 : 0, dock ? 4 : 0, p);
            if (dock) {
                p.setColor(colors.primary);
                canvas.drawRoundRect(24, 37, 46, 43, 3, 3, p);
            }
            canvas.restore();
        }
    }

    private final class Choice {
        final TextView text;
        final int value;
        final IntSupplier selected;
        final CharSequence title;
        Boolean lastChecked;

        Choice(TextView text, int value, IntSupplier selected) {
            this.text = text;
            this.value = value;
            this.selected = selected;
            this.title = text.getText();
            text.setContentDescription(title);
        }

        void refresh() {
            boolean checked = selected.getAsInt() == value;
            if (Boolean.valueOf(checked).equals(lastChecked)) return;
            lastChecked = checked;
            int color = checked ? colors.primary : colors.surface;
            // Color is not the only selection signal.
            CharSequence displayed = checked ? "✓ " + title : title;
            if (!displayed.toString().contentEquals(text.getText())) text.setText(displayed);
            // The checked-state node conveys selection; don't read the visual tick as part of the name.
            text.setSelected(checked);
            text.setTextColor(checked ? ExpressiveStyle.ink(color) : colors.text);
            text.setBackground(ExpressiveStyle.button(color, checked ? 24 : 16, checked ? 0 : colors.outline));
        }
    }

    private void chip(LinearLayout parent, String title, int value, IntSupplier selected,
                      IntConsumer selection, boolean weighted) {
        chip(parent, title, value, selected, selection, weighted, true);
    }

    private void chip(LinearLayout parent, String title, int value, IntSupplier selected,
                      IntConsumer selection, boolean weighted, boolean changesDraft) {
        TextView text = label(title, 14, colors.text, true);
        text.setGravity(Gravity.CENTER);
        text.setMinHeight(dp(48));
        text.setPadding(dp(12), dp(10), dp(12), dp(10));
        text.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(host.isSelected());
            }
        });
        text.setFocusable(true);
        text.setOnClickListener(v -> {
            readingInteraction();
            selection.accept(value);
            refresh(changesDraft);
        });
        choices.add(new Choice(text, value, selected));
        LinearLayout.LayoutParams lp = weighted ? new LinearLayout.LayoutParams(0, -2, 1f) :
                new LinearLayout.LayoutParams(-1, -2);
        if (weighted && parent.getChildCount() != 0) lp.setMarginStart(dp(6));
        parent.addView(text, lp);
    }

    private void oneChoice(LinearLayout parent, String title, int value, IntSupplier selected, IntConsumer setter) {
        LinearLayout line = row(parent, 6);
        chip(line, title, value, selected, setter, false);
    }

    private void toggle(LinearLayout parent, String title, String subtitle, BooleanSupplier current,
                        Consumer<Boolean> setter) {
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setBackground(ExpressiveStyle.button(colors.surface, 18, 0));
        item.setPadding(dp(14), dp(10), dp(12), dp(10));
        item.setMinimumHeight(dp(60));

        LinearLayout labels = column(context);
        TextView name = label(title, 15, colors.text, true);
        TextView sub = label(subtitle, 12, colors.secondary, false);
        labels.addView(name);
        add(labels, sub, 3);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));

        Switch toggle = new Switch(context);
        toggle.setShowText(false);
        toggle.setMinWidth(dp(48));
        toggle.setMinHeight(dp(48));
        toggle.setFocusable(true);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{
                ExpressiveStyle.ink(colors.primary), colors.secondary}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{colors.primary, colors.outline}));
        toggle.setChecked(current.getAsBoolean());
        toggle.setContentDescription(title + ". " + subtitle);
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(-2, -2);
        switchParams.setMarginStart(dp(8));
        item.addView(toggle, switchParams);
        toggleRefreshers.add(() -> {
            boolean expected = current.getAsBoolean();
            if (toggle.isChecked() != expected) toggle.setChecked(expected);
        });
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (refreshing) return;
            readingInteraction();
            setter.accept(checked);
            refresh(true);
        });
        item.setOnClickListener(v -> toggle.toggle());
        item.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        add(parent, item, 6);
    }

    private boolean previewDark(ExpressiveStyle currentColors) {
        if (draft.theme == THEME_LIGHT) return false;
        if (draft.theme == THEME_DARK) return true;
        if (draft.theme == THEME_SYSTEM) {
            return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        }
        return currentColors.dark;
    }

    /** Decorative live sample. Only staged settings and localized fictional content are drawn. */
    private final class MiniPreview extends View {
        private static final float DESIGN_WIDTH = 320, DESIGN_HEIGHT = 210;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint measureText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private Typeface regular = Typeface.DEFAULT, bold = Typeface.DEFAULT_BOLD;
        private int cachedFont = Integer.MIN_VALUE, cachedWeight = Integer.MIN_VALUE;
        private final String[] names = new String[3], messages = new String[3], tabs = new String[3];
        private final String[] settingsRows = new String[4];
        private final int[] shifts = new int[4], surfaces = new int[4], shiftInk = new int[4];
        private String settingsTitle, chatsTitle, searchTitle;
        private int neutral, panel, primary, ink, muted, divider;
        private boolean navigationHidden, rtl;

        MiniPreview(Context context) {
            super(context);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void updateFont() {
            int id = draft.appearanceOptionsEnabled() ?
                    draft.font == FONT_KEEP ? draft.initialFont : draft.font : InterfaceFonts.DEFAULT;
            int weight = InterfaceFonts.weight(id);
            if (id == cachedFont && weight == cachedWeight) return;
            cachedFont = id;
            cachedWeight = weight;
            try {
                regular = InterfaceFonts.sample(id, weight, false, null);
                bold = InterfaceFonts.sample(id, weight, true, null);
            } catch (RuntimeException ignored) {
                regular = null;
                bold = null;
            }
            if (regular == null) regular = Typeface.DEFAULT;
            if (bold == null) bold = Typeface.DEFAULT_BOLD;
        }

        private String fit(String value, int width, int size, boolean heavy) {
            measureText.setTypeface(heavy ? bold : regular);
            measureText.setTextSize(size);
            return TextUtils.ellipsize(value, measureText, width, TextUtils.TruncateAt.END).toString();
        }

        /** Cache localized illustration data and palette outside the draw pass. */
        void refreshDrawing() {
            navigationHidden = org.telegram.ui.MainTabsLayout.isBottomNavigationHidden();
            rtl = org.telegram.messenger.LocaleController.isRTL;
            settingsTitle = fit(getString(R.string.OBSettings), 170, 18, true);
            chatsTitle = fit(getString(R.string.OBChats), 176, 18, true);
            searchTitle = fit(getString(R.string.OBSearch), 70, 10, false);
            names[0] = fit(getString(R.string.OBSavedMessages), 188, 13, true);
            names[1] = fit(getString(R.string.OBFriends), 188, 13, true);
            names[2] = fit(getString(R.string.OBStudioWork), 188, 13, true);
            messages[0] = fit(getString(R.string.OBYourOwnLook), 204, 11, false);
            messages[1] = fit(getString(R.string.OBANewLook), 204, 11, false);
            messages[2] = fit(getString(R.string.OBStudioMeetLater), 204, 11, false);
            tabs[0] = fit(getString(R.string.OBChats), 82, 10, true);
            tabs[1] = fit(getString(R.string.OBContacts), 82, 10, false);
            tabs[2] = fit(getString(R.string.OBProfile), 82, 10, false);
            settingsRows[0] = fit(getString(R.string.OBAppearance), 218, 13, true);
            settingsRows[1] = fit(getString(R.string.OBChats), 218, 13, true);
            settingsRows[2] = fit(getString(R.string.OBNotifications), 218, 13, true);
            settingsRows[3] = fit(getString(R.string.OBStudioNavigation), 218, 13, true);
            ExpressiveStyle currentColors = new ExpressiveStyle(provider);
            boolean dark = previewDark(currentColors);
            neutral = dark ? 0xff16171b : 0xfff9f8ff;
            panel = ColorUtils.blendARGB(dark ? 0xff24262d : 0xffebeaf5, currentColors.primary, .09f) | 0xff000000;
            primary = ColorUtils.blendARGB(dark ? 0xffd0d5ff : 0xff33458a, currentColors.primary, .45f) | 0xff000000;
            if (ColorUtils.calculateContrast(primary, neutral) < 3) primary = dark ? 0xffb8c5ff : 0xff33458a;
            ink = ExpressiveStyle.ink(neutral);
            muted = ColorUtils.blendARGB(ink, neutral, .27f);
            if (ColorUtils.calculateContrast(muted, panel) < 4.5f) muted = ink;
            divider = ColorUtils.blendARGB(ink, neutral, .88f);
            shifts[0] = currentColors.pastel(15);
            shifts[1] = currentColors.pastel(110);
            shifts[2] = currentColors.pastel(215);
            shifts[3] = currentColors.pastel(290);
            for (int i = 0; i < shifts.length; i++) {
                shiftInk[i] = ExpressiveStyle.ink(shifts[i]);
                surfaces[i] = ExpressiveStyle.actionSurface(panel, shifts[i], ink);
            }
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            refreshDrawing();
        }

        @Override protected void onConfigurationChanged(Configuration configuration) {
            super.onConfigurationChanged(configuration);
            refreshDrawing();
        }

        private float x(float value) { return rtl ? DESIGN_WIDTH - value : value; }

        private void box(Canvas c, float l, float t, float r, float b, float radius, int color) {
            p.setColor(color);
            c.drawRoundRect(rtl ? x(r) : l, t, rtl ? x(l) : r, b, radius, radius, p);
        }

        private void circle(Canvas c, float x, float y, float radius, int color) {
            p.setColor(color);
            c.drawCircle(x(x), y, radius, p);
        }

        private void line(Canvas c, float x1, float y1, float x2, float y2, int color) {
            p.setColor(color);
            p.setStrokeWidth(1.7f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(x(x1), y1, x(x2), y2, p);
        }

        private void words(Canvas c, String text, float x, float y, float size, int color, boolean heavy) {
            p.setColor(color);
            p.setTextSize(size);
            p.setTypeface(heavy ? bold : regular);
            p.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
            c.drawText(text, x(x), y, p);
        }

        private void centerWords(Canvas c, String text, float x, float y, float size, int color, boolean heavy) {
            p.setColor(color);
            p.setTextSize(size);
            p.setTypeface(heavy ? bold : regular);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(text, x(x), y, p);
        }

        private void chevron(Canvas c, float centerX, float centerY, int color) {
            line(c, centerX - 2, centerY - 4, centerX + 2, centerY, color);
            line(c, centerX + 2, centerY, centerX - 2, centerY + 4, color);
        }

        private void drawSettings(Canvas c, boolean material) {
            words(c, settingsTitle, 16, 29, 18, ink, true);
            circle(c, 294, 22, 10, panel);
            line(c, 291, 22, 297, 22, muted);
            line(c, 294, 19, 294, 25, muted);
            boolean roomy = material && draft.large;
            float h = roomy ? 51 : 36;
            float spacing = material ? 4 : 2;
            boolean expressive = material && draft.style == STYLE_EXPRESSIVE;
            // A compact list fits an extra category in the same viewport.
            for (int i = 0; i < (roomy ? 3 : settingsRows.length); i++) {
                float y = 40 + i * (h + spacing);
                if (material) {
                    box(c, 8, y, 312, y + h, expressive ? 14 : 9, expressive ? surfaces[i] : panel);
                } else {
                    box(c, 45, y + h, 310, y + h + 1, 0, divider);
                }
                if (expressive) box(c, 18, y + h / 2f - 12, 42, y + h / 2f + 12, i == 1 ? 12 : 7, shifts[i]);
                else circle(c, 30, y + h / 2f, 10, material ? shifts[i] : panel);
                for (int j = 0; j < 3; j++) {
                    line(c, 25, y + h / 2f - 3 + j * 3, 35, y + h / 2f - 3 + j * 3,
                            material ? shiftInk[i] : muted);
                }
                words(c, settingsRows[i], 52, y + h / 2f + 4, 13, ink, true);
                chevron(c, 293, y + h / 2f, muted);
            }
        }

        private void drawChats(Canvas c, boolean material) {
            boolean cards = material && draft.cards, dock = material && draft.dock;
            words(c, chatsTitle, 16, 29, 18, ink, true);
            box(c, 207, 11, 307, 33, 11, panel);
            p.setColor(muted);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f);
            c.drawCircle(x(217), 22, 3.1f, p);
            p.setStyle(Paint.Style.FILL);
            line(c, 219, 24, 222, 27, muted);
            words(c, searchTitle, 225, 26, 10, muted, false);
            float top = 40, height = 41;
            for (int i = 0; i < names.length; i++) {
                float y = top + i * (height + 3);
                if (cards) {
                    box(c, 8, y, 312, y + height, draft.style == STYLE_EXPRESSIVE ? 14 : 10,
                            draft.style == STYLE_EXPRESSIVE ? surfaces[i] : panel);
                } else {
                    box(c, 57, y + height, 306, y + height + 1, 0, divider);
                }
                circle(c, 31, y + height / 2f, 14, shifts[i]);
                int avatarInk = shiftInk[i];
                circle(c, 31, y + height / 2f - 3, 4, avatarInk);
                box(c, 23, y + height / 2f + 2, 39, y + height / 2f + 7, 3, avatarInk);
                words(c, names[i], 54, y + 17, 13, ink, true);
                words(c, messages[i], 54, y + 32, 11, muted, false);
                if (i == 1) {
                    circle(c, 291, y + height / 2f, 9, primary);
                    centerWords(c, "2", 291, y + height / 2f + 3, 10, ExpressiveStyle.ink(primary), true);
                } else {
                    line(c, 287, y + 18, 290, y + 21, muted);
                    line(c, 290, y + 21, 296, y + 16, muted);
                }
            }
            if (!navigationHidden) {
                box(c, dock ? 18 : 0, 174, dock ? 302 : 320, dock ? 207 : 210, dock ? 16 : 0, panel);
                if (dock) box(c, 28, 178, 98, 204, 15, primary);
                else box(c, 34, 178, 90, 193, 8, surfaces[0]);
                for (int i = 0; i < tabs.length; i++) {
                    int color = i == 0 ? dock ? ExpressiveStyle.ink(primary) : primary : muted;
                    float cx = 63 + i * 97;
                    circle(c, cx, 185, 3, color);
                    centerWords(c, tabs[i], cx, 200, 10, color, i == 0);
                }
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getWidth() <= 0 || getHeight() <= 0) return;
            // Design coordinates independent of font scale. All essential controls/copy are native.
            float scale = Math.min(getWidth() / DESIGN_WIDTH, getHeight() / DESIGN_HEIGHT);
            canvas.save();
            canvas.translate((getWidth() - DESIGN_WIDTH * scale) / 2f, (getHeight() - DESIGN_HEIGHT * scale) / 2f);
            canvas.scale(scale, scale);
            box(canvas, 0, 0, DESIGN_WIDTH, DESIGN_HEIGHT, 22, neutral);
            boolean material = draft.appearanceOptionsEnabled();
            if (previewTab == PREVIEW_SETTINGS) drawSettings(canvas, material);
            else drawChats(canvas, material);
            canvas.restore();
        }
    }
}
