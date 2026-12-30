package app.exteraless.onboarding;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.MotionChoices.*;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.MotionPreset;
import app.exteraless.chats.ChatsConfig;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.features.MessageMotion;
import app.exteraless.settingslist.ExpressiveStyle;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import tw.nekomimi.nekogram.config.ConfigItem;

/** Onboarding-only controls for real client animation settings. All choices remain staged. */
final class OnboardingMotionPanel extends LinearLayout {
    private static final int DEMO_TYPE = 0, DEMO_OPEN = 1, DEMO_SCROLL = 2, DEMO_LIST = 3, DEMO_ROUTE = 4;
    private static final int[] LABELS = {
            R.string.OBMotionTyping, R.string.OBMotionTypingSpeed, R.string.OBMotionBlur, R.string.OBMotionSlide,
            R.string.OBMotionCursor, R.string.OBMotionDelete, R.string.OBMotionParticles, R.string.OBMotionBurst,
            R.string.OBMotionMessages, R.string.OBMotionWave, R.string.OBMotionIncoming, R.string.OBMotionOutgoing,
            R.string.OBMotionChatScroll, R.string.OBMotionIncomingSpeed, R.string.OBMotionOutgoingSpeed,
            R.string.OBMotionChatScrollSpeed, R.string.OBMotionList, R.string.OBMotionListSpeed,
            R.string.OBMotionPreset, R.string.OBMotionRoute
    };
    private static final int[] BOOL_VALUES = {0, 1};
    private static final int[] MESSAGE_STYLES = {0, 1, 2, 3, 4};
    private static final int[] PRESETS = {0, 1, 2, 3};
    private static final int[] SPEEDS = {0, 1, 2};
    private static final int[] PARTICLES = {0, 1, 2, 3, 4, 5};
    private static final int[] TYPE_SPEEDS = {100, 200, 300, 450, 600, 800};
    private static final int[] LIST_SPEEDS = {50, 75, 100, 125, 150};
    private static final int[] EFFECT_LABELS = {R.string.OBMotionNone, R.string.OBMotionSpring,
            R.string.OBMotionSmooth, R.string.OBMotionSlideIn, R.string.OBMotionFade};
    private static final int[] PRESET_LABELS = {R.string.OBMotionSpring, R.string.OBMotionSmooth,
            R.string.OBMotionFast, R.string.OBMotionMinimal};
    private static final int[] SPEED_LABELS = {R.string.OBMotionFast, R.string.OBMotionNormal, R.string.OBMotionSlow};
    private static final int[] PARTICLE_LABELS = {R.string.OBMotionDust, R.string.OBMotionSparks,
            R.string.OBMotionSnow, R.string.OBMotionPetals, R.string.OBMotionLetters, R.string.OBMotionFalling};

    private final OnboardingPreferenceDraft draft;
    private final BaseFragment host;
    private final ExpressiveStyle colors;
    private final Runnable changed;
    private final LinearLayout details, stage;
    private final TextView expand, master, typing, demoTitle;
    private final TextView[] choices = new TextView[COUNT];
    private final TextView[] bubbles = new TextView[3];
    private ValueAnimator typingAnimator;

    OnboardingMotionPanel(Context context, BaseFragment host, ExpressiveStyle colors,
                          OnboardingPreferenceDraft draft, Runnable changed) {
        super(context);
        this.host = host;
        this.colors = colors;
        this.draft = draft;
        this.changed = changed;
        setOrientation(VERTICAL);
        expand = button("");
        expand.setOnClickListener(v -> {
            draft.animations.expanded = !draft.animations.expanded;
            refresh();
            changed.run();
        });
        addView(expand, ExpressiveStyle.row(-1, -2, 0, 12));
        details = new LinearLayout(context);
        details.setOrientation(VERTICAL);
        addView(details, new LinearLayout.LayoutParams(-1, -2));

        heading(R.string.OBMotionGeneral);
        master = button("");
        master.setOnClickListener(v -> {
            draft.motion = !draft.motion;
            refresh();
            changed.run();
        });
        add(details, master);
        option(MOTION_PRESET);
        option(ROUTE);
        option(LIST);
        option(LIST_SPEED);

        heading(R.string.OBMotionLiveDemo);
        demoTitle = ExpressiveStyle.label(context, getString(R.string.OBMotionDemoNotice), 13, colors.secondary, false);
        add(details, demoTitle);
        stage = new LinearLayout(context);
        stage.setOrientation(VERTICAL);
        stage.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
        stage.setBackground(ExpressiveStyle.shape(colors.canvas, 24, 24));
        stage.setClipChildren(false);
        add(details, stage);
        for (int i = 0; i < bubbles.length; i++) {
            boolean outgoing = i == 1;
            TextView bubble = ExpressiveStyle.label(context, getString(i == 0 ? R.string.OBMotionExampleOne
                    : i == 1 ? R.string.OBMotionExampleTwo : R.string.OBMotionExampleThree),
                    14, outgoing ? ExpressiveStyle.ink(colors.primary) : colors.text, true);
            bubble.setPaddingRelative(dp(14), dp(9), dp(14), dp(9));
            bubble.setBackground(ExpressiveStyle.shape(outgoing ? colors.primary : colors.surface, 18, 18));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.gravity = outgoing ? Gravity.END : Gravity.START;
            lp.topMargin = dp(4);
            stage.addView(bubble, lp);
            bubbles[i] = bubble;
        }
        typing = ExpressiveStyle.label(context, getString(R.string.OBMotionTypingSample), 15, colors.text, false);
        typing.setPaddingRelative(dp(12), dp(9), dp(12), dp(9));
        typing.setMinHeight(dp(44));
        typing.setMaxLines(2);
        typing.setBackground(ExpressiveStyle.shape(colors.surface, 20, 20));
        add(stage, typing);
        replayRow(R.string.OBMotionReplayRoute, DEMO_ROUTE, R.string.OBMotionReplayList, DEMO_LIST);
        replayRow(R.string.OBMotionReplayOpen, DEMO_OPEN, R.string.OBMotionReplayScroll, DEMO_SCROLL);
        replayRow(R.string.OBMotionReplayTyping, DEMO_TYPE, 0, 0);

        heading(R.string.OBMotionMessages);
        option(MESSAGES);
        option(WAVE);
        option(IN_STYLE);
        option(IN_SPEED);
        option(OUT_STYLE);
        option(OUT_SPEED);
        option(SCROLL_STYLE);
        option(SCROLL_SPEED);

        heading(R.string.OBMotionTyping);
        option(TYPE);
        option(TYPE_SPEED);
        option(TYPE_BLUR);
        option(TYPE_SLIDE);
        option(TYPE_CURSOR);
        option(TYPE_DELETE);
        option(TYPE_PARTICLES);
        option(TYPE_SEND);
        refresh();
    }

    private static ConfigItem[] typingItems() {
        ChatsConfig.ensureLoaded();
        return new ConfigItem[]{ChatsConfig.textAnimation, ChatsConfig.textAnimSpeed, ChatsConfig.textAnimBlur,
                ChatsConfig.textAnimSlide, ChatsConfig.textAnimCursor, ChatsConfig.textAnimDelete,
                ChatsConfig.textAnimParticleStyle, ChatsConfig.textAnimSendBurst};
    }

    static int[] capture() {
        int[] values = new int[COUNT];
        java.util.Arrays.fill(values, -1);
        try {
            ConfigItem[] items = typingItems();
            for (int i = 0; i < items.length; i++) {
                values[i] = items[i].type == ConfigItem.configTypeBool ? (items[i].Bool() ? 1 : 0) : items[i].Int();
            }
            values[MESSAGES] = BuiltInFeatures.bool(MessageMotion.ENABLED, false) ? 1 : 0;
            values[WAVE] = MessageMotion.cascadeEnabled() ? 1 : 0;
            values[IN_STYLE] = MessageMotion.style(MessageMotion.SIDE_IN);
            values[OUT_STYLE] = MessageMotion.style(MessageMotion.SIDE_OUT);
            values[SCROLL_STYLE] = MessageMotion.style(MessageMotion.SIDE_SCROLL);
            values[IN_SPEED] = MessageMotion.speed(MessageMotion.SIDE_IN);
            values[OUT_SPEED] = MessageMotion.speed(MessageMotion.SIDE_OUT);
            values[SCROLL_SPEED] = MessageMotion.speed(MessageMotion.SIDE_SCROLL);
            values[LIST] = BuiltInFeatures.bool(BuiltInFeatures.SCROLL_APPEAR, true) ? 1 : 0;
            values[LIST_SPEED] = BuiltInFeatures.scrollAppearSpeed();
            values[MOTION_PRESET] = MaterialMotion.preset().ordinal();
            values[ROUTE] = BuiltInFeatures.springNavigation() ? 1 : 0;
        } catch (RuntimeException error) {
            // An invalid old preference must not block first-run. Missing values are only
            // preview defaults, and remain unwritten unless explicitly changed.
            org.telegram.messenger.FileLog.e(error);
        }
        return values;
    }

    /** Check every explicit write; a partial failure is reported by the wizard and never treated as durable success. */
    static boolean save(OnboardingPreferenceDraft.MotionChoices settings) {
        boolean ok = true;
        Map<String, Integer> changes = new LinkedHashMap<>();
        String[] keys = {MessageMotion.ENABLED, MessageMotion.CASCADE,
                MessageMotion.IN_STYLE, MessageMotion.OUT_STYLE, MessageMotion.SCROLL_STYLE,
                MessageMotion.IN_SPEED, MessageMotion.OUT_SPEED, MessageMotion.SCROLL_SPEED,
                BuiltInFeatures.SCROLL_APPEAR, BuiltInFeatures.SCROLL_APPEAR_SPEED,
                MaterialMotion.PRESET, BuiltInFeatures.SPRING_NAVIGATION};
        for (int i = MESSAGES; i < COUNT; i++) {
            if (settings.changed(i)) changes.put(keys[i - MESSAGES], settings.get(i));
        }
        if (!changes.isEmpty()) ok = BuiltInFeatures.commitOnboardingMotion(changes);
        boolean typingChanged = false;
        for (int i = TYPE; i <= TYPE_SEND; i++) typingChanged |= settings.changed(i);
        if (!typingChanged) return ok;
        ConfigItem[] items = typingItems();
        for (int i = 0; i < items.length; i++) {
            if (!settings.changed(i)) continue;
            boolean saved = items[i].type == ConfigItem.configTypeBool
                    ? items[i].setConfigBoolChecked(settings.get(i) != 0)
                    : items[i].setConfigIntChecked(settings.get(i));
            ok = saved && ok;
        }
        return ok;
    }

    static String describe(OnboardingPreferenceDraft.MotionChoices settings) {
        ArrayList<String> changes = new ArrayList<>();
        for (int i = 0; i < COUNT; i++) if (settings.changed(i)) {
            changes.add(getString(LABELS[i]) + ": " + valueLabel(i, settings.get(i)));
        }
        return android.text.TextUtils.join("\n", changes);
    }

    private static int[] options(int key) {
        return switch (key) {
            case TYPE_SPEED -> TYPE_SPEEDS;
            case TYPE_PARTICLES -> PARTICLES;
            case IN_STYLE, OUT_STYLE, SCROLL_STYLE -> MESSAGE_STYLES;
            case IN_SPEED, OUT_SPEED, SCROLL_SPEED -> SPEEDS;
            case LIST_SPEED -> LIST_SPEEDS;
            case MOTION_PRESET -> PRESETS;
            default -> BOOL_VALUES;
        };
    }

    private static String valueLabel(int key, int value) {
        return switch (key) {
            case TYPE_SPEED -> value + " " + getString(R.string.OBMotionMs);
            case LIST_SPEED -> value + "%";
            case TYPE_PARTICLES -> getString(PARTICLE_LABELS[value]);
            case IN_STYLE, OUT_STYLE, SCROLL_STYLE -> getString(EFFECT_LABELS[value]);
            case IN_SPEED, OUT_SPEED, SCROLL_SPEED -> getString(SPEED_LABELS[value]);
            case MOTION_PRESET -> getString(PRESET_LABELS[value]);
            default -> getString(value == 1 ? R.string.OBOn : R.string.OBOff);
        };
    }

    private void heading(int res) {
        TextView header = ExpressiveStyle.label(getContext(), getString(res), 16, colors.text, true);
        header.setPaddingRelative(dp(3), dp(12), dp(3), dp(3));
        if (android.os.Build.VERSION.SDK_INT >= 28) header.setAccessibilityHeading(true);
        add(details, header);
    }

    private TextView button(CharSequence value) {
        TextView text = ExpressiveStyle.label(getContext(), value, 15, colors.text, true);
        text.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        text.setMinHeight(dp(52));
        text.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        text.setBackground(ExpressiveStyle.button(colors.surface, 18, 0));
        text.setFocusable(true);
        MaterialMotion.pressCard(text, false);
        text.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName("android.widget.Button");
            }
        });
        return text;
    }

    private void add(LinearLayout parent, View child) {
        parent.addView(child, ExpressiveStyle.row(-1, -2, 0, 6));
    }

    private void option(int key) {
        TextView row = choices[key] = button("");
        row.setOnClickListener(v -> {
            if (host == null || host.isFinished || !host.isLastFragment() || !isAttachedToWindow()) return;
            int[] values = options(key);
            if (values == BOOL_VALUES) {
                choose(key, 1 - draft.animations.get(key));
                return;
            }
            String[] labels = new String[values.length];
            for (int i = 0; i < values.length; i++) labels[i] = valueLabel(key, values[i]);
            host.showDialog(new AlertDialog.Builder(getContext(), host.getResourceProvider())
                    .setTitle(getString(LABELS[key])).setItems(labels, (dialog, which) -> {
                        if (host.isFinished || !host.isLastFragment() || !isAttachedToWindow()
                                || which < 0 || which >= values.length) return;
                        choose(key, values[which]);
                    }).setNegativeButton(getString(R.string.Cancel), null).create());
        });
        add(details, row);
    }

    private void choose(int key, int value) {
        draft.animations.set(key, value);
        refresh();
        changed.run();
    }

    private void replayRow(int firstLabel, int firstMode, int secondLabel, int secondMode) {
        boolean stack = secondLabel == 0 || getResources().getConfiguration().fontScale > 1.25f
                || getResources().getConfiguration().screenWidthDp < 350;
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(stack ? VERTICAL : HORIZONTAL);
        for (int i = 0; i < (secondLabel == 0 ? 1 : 2); i++) {
            int mode = i == 0 ? firstMode : secondMode;
            TextView control = button(getString(i == 0 ? firstLabel : secondLabel));
            control.setGravity(Gravity.CENTER);
            control.setBackground(ExpressiveStyle.button(ExpressiveStyle.actionSurface(colors.surface, colors.primary, colors.text), 22, 0));
            control.setOnClickListener(v -> play(mode));
            LayoutParams params = new LayoutParams(stack ? -1 : 0, -2, stack ? 0f : 1f);
            if (i > 0) {
                if (stack) params.topMargin = dp(6);
                else params.setMarginStart(dp(6));
            }
            row.addView(control, params);
        }
        add(details, row);
    }

    void refresh() {
        expand.setText(getString(draft.animations.expanded ? R.string.OBMotionHide : R.string.OBMotionTitle));
        details.setVisibility(draft.animations.expanded ? View.VISIBLE : View.GONE);
        if (!draft.animations.expanded || !draft.motion || !draft.appearanceOptionsEnabled()) stop();
        master.setText(getString(R.string.OBMaterialAnimations) + " · " + getString(draft.motion ? R.string.OBOn : R.string.OBOff));
        for (int i = 0; i < COUNT; i++) {
            TextView row = choices[i];
            row.setText(getString(LABELS[i]) + "\n" + valueLabel(i, draft.animations.get(i)));
        }
    }

    private void stop() {
        if (typingAnimator != null) {
            typingAnimator.cancel();
            typingAnimator = null;
        }
        if (bubbles != null) for (TextView bubble : bubbles) {
            if (bubble != null) MessageMotion.stop(bubble);
        }
        if (stage != null) {
            stage.animate().cancel();
            stage.setTranslationX(0);
            stage.setAlpha(1);
        }
        if (typing != null) {
            typing.setTranslationY(0);
            typing.setAlpha(1);
            typing.setText(getString(R.string.OBMotionTypingSample));
        }
    }

    private void play(int mode) {
        stop();
        if (!draft.appearanceOptionsEnabled() || !draft.motion || !MaterialMotion.previewAllowed()) {
            demoTitle.setText(getString(R.string.OBMotionDisabled));
            return;
        }
        demoTitle.setText(getString(R.string.OBMotionDemoNotice));
        int[] styles = {draft.animations.get(IN_STYLE), draft.animations.get(OUT_STYLE), draft.animations.get(IN_STYLE)};
        int[] speeds = {draft.animations.get(IN_SPEED), draft.animations.get(OUT_SPEED), draft.animations.get(IN_SPEED)};
        if (mode == DEMO_TYPE) {
            if (draft.animations.get(TYPE) == 0) return;
            final String sample = getString(R.string.OBMotionTypingSample);
            final boolean delete = draft.animations.get(TYPE_DELETE) != 0;
            final boolean cursor = draft.animations.get(TYPE_CURSOR) != 0;
            final boolean blur = draft.animations.get(TYPE_BLUR) != 0;
            final boolean slide = draft.animations.get(TYPE_SLIDE) != 0;
            int length = sample.length();
            typingAnimator = ValueAnimator.ofInt(0, length + (delete ? 3 : 0));
            typingAnimator.setDuration(Math.max(400L, draft.animations.get(TYPE_SPEED) * 5L));
            typingAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            typingAnimator.addUpdateListener(animation -> {
                int count = (Integer) animation.getAnimatedValue();
                int shown = count <= length ? count : Math.max(0, length - (count - length));
                String value = sample.substring(0, shown);
                String particle = count > length ? switch (draft.animations.get(TYPE_PARTICLES)) {
                    case 1 -> " ✦"; case 2 -> " ❄"; case 3 -> " ❀";
                    case 4 -> " a"; case 5 -> " ↓"; default -> " ·";
                } : "";
                typing.setText(value + (cursor ? "│" : "") + particle);
                float t = animation.getAnimatedFraction();
                typing.setTranslationY(slide ? dp(5) * (1f - t) : 0f);
                typing.setAlpha(blur ? .62f + .38f * t : 1f);
            });
            typingAnimator.start();
        } else if (mode == DEMO_ROUTE) {
            if (draft.animations.get(ROUTE) == 0) return;
            MotionPreset preset = MotionPreset.fromId(draft.animations.get(MOTION_PRESET));
            stage.setTranslationX((getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1 : 1) * dp(36));
            stage.setAlpha(.60f);
            stage.animate().translationX(0).alpha(1).setDuration(preset.duration(310))
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        } else if (mode == DEMO_LIST) {
            if (draft.animations.get(LIST) == 0) return;
            int speed = draft.animations.get(LIST_SPEED) >= 125 ? 0 : draft.animations.get(LIST_SPEED) <= 75 ? 2 : 1;
            for (int i = 0; i < bubbles.length; i++) MessageMotion.playPreview(bubbles[i], MessageMotion.SMOOTH, speed, i * 45L, false);
        } else if (draft.animations.get(MESSAGES) != 0) {
            if (mode == DEMO_OPEN && draft.animations.get(WAVE) == 0) return;
            for (int i = 0; i < bubbles.length; i++) {
                int style = mode == DEMO_SCROLL ? draft.animations.get(SCROLL_STYLE) : styles[i];
                int speed = mode == DEMO_SCROLL ? draft.animations.get(SCROLL_SPEED) : speeds[i];
                MessageMotion.playPreview(bubbles[i], style, speed, (2 - i) * 35L, i == 1);
            }
        }
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) stop();
    }
}
