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
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.ChatCardStyle;
import app.exteraless.appearance.InterfaceFonts;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

/**
 * Roll-your-own materialless: a local-only, interactive preview and a draft of real
 * appearance preferences. Nothing is persisted until the wizard explicitly calls apply().
 * UI state can be reconstructed after layout or configuration changes with snapshot().
 */
public final class OnboardingPersonalization {
    public static final class Draft {
        private final OnboardingPreferenceDraft value;
        private final boolean advancedExpanded;

        private Draft(OnboardingPreferenceDraft value, boolean advancedExpanded) {
            this.value = value.copy();
            this.advancedExpanded = advancedExpanded;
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
            return new Draft(d, b.getBoolean("advancedExpanded", false));
        }
    }

    private final Context context;
    private final ExpressiveStyle colors;
    private final Theme.ResourcesProvider provider;
    private final OnboardingPreferenceDraft draft;
    private final LinearLayout root, previewPanel, advancedOptions, appearanceOptions;
    private final MiniPreview preview, settingsPreview;
    private final TextView restartHint, advancedToggle, layoutHint, previewLabel, fontSample;
    private final TextView quickPreviewLink, advancedPreviewLink;
    private final ArrayList<Choice> choices = new ArrayList<>();
    private final ArrayList<Runnable> toggleRefreshers = new ArrayList<>();
    private boolean advancedExpanded, refreshing, applied, restartRequired, fontApplyFailed;

    public OnboardingPersonalization(Context context, Theme.ResourcesProvider provider) {
        this(context, provider, null);
    }

    public OnboardingPersonalization(Context context, Theme.ResourcesProvider provider, Draft restored) {
        this.context = context;
        this.provider = provider;
        this.colors = new ExpressiveStyle(provider);
        this.draft = restored == null ? readInitial(context) : restored.value.copy();
        this.advancedExpanded = restored != null && restored.advancedExpanded;
        root = column(context);

        previewPanel = column(context);
        preview = new MiniPreview(context);
        previewPanel.addView(preview, new LinearLayout.LayoutParams(-1, dp(178)));
        previewLabel = label("", 12, colors.secondary, false);
        previewLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        add(previewPanel, previewLabel, 4);
        root.addView(previewPanel, new LinearLayout.LayoutParams(-1, -2));

        heading(root, getString(R.string.OBQuickLayout));
        oneChoice(root, getString(R.string.OBCurrentKeepMyExistingLayout),
                PRESET_CURRENT, draft::selectedLayoutPreset, draft::chooseLayoutPreset);
        oneChoice(root, getString(R.string.OBClassicWithoutRedesigns),
                PRESET_CLASSIC, draft::selectedLayoutPreset, draft::chooseLayoutPreset);
        oneChoice(root, getString(R.string.OBPresetCompact),
                PRESET_COMPACT, draft::selectedLayoutPreset, draft::chooseLayoutPreset);
        oneChoice(root, getString(R.string.OBPresetExpressive),
                PRESET_SIGNATURE, draft::selectedLayoutPreset, draft::chooseLayoutPreset);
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
                () -> draft.dock, v -> draft.dock = v);
        toggle(appearanceOptions, getString(R.string.OBChatCards),
                getString(R.string.OBSeparateRoundedChatRows),
                () -> draft.cards, v -> draft.cards = v);
        toggle(appearanceOptions, getString(R.string.OBMaterialAnimations),
                getString(R.string.OBSmoothTransitionsAndDecorativeMotion),
                () -> draft.motion, v -> draft.motion = v);
        toggle(appearanceOptions, getString(R.string.OBLargeSettingsCards),
                getString(R.string.OBMoreSpaceInSettingsNot),
                () -> draft.large, v -> draft.large = v);
        settingsPreview = new MiniPreview(context, true);
        add(appearanceOptions, label(getString(R.string.OBSettingsSpacingExample), 12, colors.secondary, false), 8);
        appearanceOptions.addView(settingsPreview, ExpressiveStyle.row(-1, dp(112), 0, 4));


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

    /** One preview instance; the host can pin it on tall windows or return it to scrolling. */
    /** Natural wrapped label height at the actual pinned panel width, not the current preview height. */
    public int measurePinnedPreview(int width) {
        previewLabel.measure(View.MeasureSpec.makeMeasureSpec(Math.max(0, width), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return dp(148 + 4) + previewLabel.getMeasuredHeight();
    }

    public View placePreview(boolean pinned) {
        if (previewPanel.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) previewPanel.getParent()).removeView(previewPanel);
        }
        preview.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(pinned ? 148 : 178)));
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
            previewLabel.setFocusable(true);
            previewLabel.requestFocus();
            previewPanel.requestRectangleOnScreen(new android.graphics.Rect(0, 0, previewPanel.getWidth(),
                    previewPanel.getHeight()), true);
            android.view.accessibility.AccessibilityManager manager =
                    (android.view.accessibility.AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (manager != null && manager.isTouchExplorationEnabled())
                previewLabel.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        });
        add(parent, link, 6);
        return link;
    }

    public Draft snapshot() { return new Draft(draft, advancedExpanded); }
    public boolean hasChanges() { return draft.hasChanges(); }
    public boolean allowsMotion() { return draft.appearanceOptionsEnabled() && draft.motion; }
    public boolean didFontApplyFail() { return fontApplyFailed; }

    /** @return true only if changing the effective dock requires restarting navigation. */
    public boolean apply() {
        if (applied) return restartRequired;
        applied = true;
        restartRequired = draft.dockChanges();
        if (!draft.hasChanges()) return false;
        if (draft.style != draft.initialStyle) {
            BuiltInFeatures.setBool(BuiltInFeatures.MATERIALLESS_REDESIGNS, draft.appearanceOptionsEnabled());
            // Do not touch the user's stored Expressive choice when they hide redesigns.
            if (draft.appearanceOptionsEnabled()) {
                BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, draft.style == STYLE_EXPRESSIVE);
            }
            AndroidUtilities.clearTypefaceCache();
            Theme.refreshInterfaceFonts();
        }
        // Classic hides these controls but keeps their last values for re-enabling.
        if (draft.appearanceOptionsEnabled()) {
            if (draft.dock != draft.initialDock) AppearanceConfig.floatingDock.setConfigBool(draft.dock);
            if (draft.cards != draft.initialCards) ChatCardStyle.setEnabled(draft.cards);
            if (draft.motion != draft.initialMotion) BuiltInFeatures.setBool(BuiltInFeatures.MATERIAL_MOTION, draft.motion);
            if (draft.large != draft.initialLarge) BuiltInFeatures.setBool(BuiltInFeatures.LARGE_CARDS, draft.large);
            if (draft.fontChanges()) {
                int family = draft.font;
                try {
                    fontApplyFailed = !InterfaceFonts.apply(family, InterfaceFonts.weight(family), null);
                } catch (RuntimeException e) {
                    org.telegram.messenger.FileLog.e(e);
                    fontApplyFailed = true;
                }
            }
        }
        applyThemeChoice(draft.theme);
        return restartRequired;
    }

    private static void applyThemeChoice(int choice) {
        if (choice == THEME_KEEP) return;
        if (choice == THEME_SYSTEM) {
            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_SYSTEM;
            Theme.saveAutoNightThemeConfig();
            Theme.checkAutoNightThemeConditions(true);
            return;
        }
        boolean dark = choice == THEME_DARK;
        // Prefer a configured theme of the requested brightness over a new default theme.
        Theme.ThemeInfo active = Theme.getActiveTheme();
        Theme.ThemeInfo target = active != null && active.isDark() == dark ? active :
                dark ? Theme.getCurrentNightTheme() : Theme.getCurrentTheme();
        if (target == null || target.isDark() != dark) target = Theme.getTheme(dark ? "Night" : "Blue");
        // A missing theme must be reported as a failed/partial save, not silently
        // counted as a completed appearance change in the host.
        if (target == null) throw new IllegalStateException("Requested theme unavailable");
        Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
        Theme.saveAutoNightThemeConfig();
        Theme.cancelAutoNightThemeCallbacks();
        // Synchronous persistence before the host optionally restarts to recreate the dock.
        // The host rebuilds fragment views after Apply, as the normal settings screen does.
        if (target != active || Theme.isCurrentThemeNight()) Theme.applyTheme(target, true, false);
    }

    private static void setTextIfChanged(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private void refresh(boolean animate) {
        refreshing = true;
        try {
            for (Choice choice : choices) choice.refresh();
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
        setTextIfChanged(previewLabel, formatString(R.string.OBLayoutPreview, layout, navigation, getString(R.string.OBLiveExampleNotSavedSettings)));
        restartHint.setVisibility(draft.dockChanges() ? View.VISIBLE : View.GONE);
        preview.updateFont();
        settingsPreview.regular = preview.regular;
        settingsPreview.bold = preview.bold;
        if (fontSample.getTypeface() != preview.regular) fontSample.setTypeface(preview.regular);
        preview.refreshDrawing();
        settingsPreview.refreshDrawing();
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
            selection.accept(value);
            refresh(true);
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

    /** Decorative, responsive mock interface. All previews use fictional chats, never account data. */
    private final class MiniPreview extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Typeface regular = Typeface.DEFAULT, bold = Typeface.DEFAULT_BOLD;
        private int cachedFont = Integer.MIN_VALUE, cachedWeight = Integer.MIN_VALUE;
        private final String[] names = new String[2], messages = new String[2], tabs = new String[3];
        private final int[] shifts = new int[2];
        private String settingsTitle, appearanceTitle, notificationsTitle, chatsTitle, searchTitle;
        private int neutral, panel, primary, ink, muted, divider;

        private final boolean settingsExample;
        private boolean navigationHidden;

        MiniPreview(Context context) { this(context, false); }

        MiniPreview(Context context, boolean settingsExample) {
            super(context);
            this.settingsExample = settingsExample;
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

        /** Cache localized illustration data and palette outside the draw pass. */
        void refreshDrawing() {
            navigationHidden = org.telegram.ui.MainTabsLayout.isBottomNavigationHidden();
            settingsTitle = getString(R.string.OBSettings);
            appearanceTitle = getString(R.string.OBAppearance);
            notificationsTitle = getString(R.string.OBNotifications);
            chatsTitle = getString(R.string.OBChats);
            searchTitle = getString(R.string.OBSearch);
            names[0] = getString(R.string.OBSavedMessages);
            names[1] = getString(R.string.OBFriends);
            messages[0] = getString(R.string.OBYourOwnLook);
            messages[1] = getString(R.string.OBANewLook);
            tabs[0] = chatsTitle;
            tabs[1] = getString(R.string.OBContacts);
            tabs[2] = getString(R.string.OBProfile);
            ExpressiveStyle currentColors = new ExpressiveStyle(provider);
            boolean dark = previewDark(currentColors);
            neutral = dark ? 0xff16171b : 0xfff9f8ff;
            panel = ColorUtils.blendARGB(dark ? 0xff24262d : 0xffebeaf5, currentColors.primary, .09f);
            primary = ColorUtils.blendARGB(dark ? 0xffd0d5ff : 0xff33458a, currentColors.primary, .45f);
            if (ColorUtils.calculateContrast(primary, neutral) < 3) primary = dark ? 0xffb8c5ff : 0xff33458a;
            ink = ExpressiveStyle.ink(neutral);
            muted = ColorUtils.blendARGB(ink, neutral, .27f);
            divider = ColorUtils.blendARGB(ink, neutral, .88f);
            shifts[0] = currentColors.pastel(15);
            shifts[1] = currentColors.pastel(110);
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

        private void box(Canvas c, float l, float t, float r, float b, float radius, int color) {
            p.setColor(color);
            c.drawRoundRect(l, t, r, b, radius, radius, p);
        }

        private void circle(Canvas c, float x, float y, float radius, int color) {
            p.setColor(color);
            c.drawCircle(x, y, radius, p);
        }

        private void words(Canvas c, String text, float x, float y, float size, int color,
                           boolean heavy) {
            p.setColor(color);
            p.setTextSize(size);
            p.setTypeface(heavy ? bold : regular);
            c.drawText(text, x, y, p);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getWidth() <= 0 || getHeight() <= 0) return;
            // Design coordinates independent of device density/font scale. Essential labels
            // and controls remain real native text widgets outside this illustration.
            float designHeight = settingsExample ? 112f : 174f;
            float scale = Math.min(getWidth() / 320f, getHeight() / designHeight);
            canvas.save();
            canvas.translate((getWidth() - 320 * scale) / 2f, (getHeight() - designHeight * scale) / 2f);
            canvas.scale(scale, scale);

            boolean material = draft.appearanceOptionsEnabled();
            boolean cards = material && draft.cards, dock = material && draft.dock;

            if (settingsExample) {
                box(canvas, 0, 0, 320, 112, 22, neutral);
                words(canvas, settingsTitle, 12, 21, 14, ink, true);
                float h = draft.large && material ? 37 : 27;
                for (int i = 0; i < 2; i++) {
                    float y = 31 + i * (h + 3);
                    box(canvas, 10, y, 310, y + h, draft.style == STYLE_EXPRESSIVE ? 14 : 9, panel);
                    circle(canvas, 27, y + h / 2f, 9, primary);
                    words(canvas, i == 0 ? appearanceTitle : notificationsTitle,
                            44, y + h / 2f + 4, 12, ink, true);
                }
                canvas.restore();
                return;
            }

            box(canvas, 0, 0, 320, 174, 24, neutral);
            words(canvas, chatsTitle, 16, 29, 19, ink, true);
            box(canvas, 196, 13, 304, 35, 11, panel);
            words(canvas, searchTitle, 211, 28, 11, muted, false);
            float top = 40;
            // The large-card preference applies to settings, not the chat list.
            float height = 40;
            for (int i = 0; i < names.length; i++) {
                float y = top + i * (height + 3);
                if (cards) {
                    box(canvas, 9, y, 311, y + height, 12, panel);
                } else {
                    p.setColor(divider);
                    canvas.drawRect(57, y + height, 306, y + height + 1, p);
                }
                circle(canvas, 32, y + height / 2f, 14, shifts[i]);
                words(canvas, names[i], 55, y + 17, 13, ink, true);
                words(canvas, messages[i], 55, y + 32, 11, muted, false);
                circle(canvas, 288, y + height / 2f, 5, primary);
            }
            if (!navigationHidden) {
                float dockY = 133;
                box(canvas, dock ? 22 : 0, dockY, dock ? 298 : 320, dock ? 169 : 174, dock ? 17 : 0, panel);
                if (dock) box(canvas, 35, dockY + 6, 105, 169, 18, primary);
                words(canvas, tabs[0], 51, 157, 11, dock ? ExpressiveStyle.ink(primary) : primary, true);
                words(canvas, tabs[1], 132, 157, 11, muted, false);
                words(canvas, tabs[2], 235, 157, 11, muted, false);
            }
            canvas.restore();
        }
    }
}
