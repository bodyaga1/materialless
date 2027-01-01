package app.exteraless.textanimation;

import android.graphics.Canvas;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Layout;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Анимация набора и удаления текста в поле ввода чата (порт плагина «Text Animation»).
 *
 * В плагине точки входа были Xposed-хуками. Здесь клиент зовёт их напрямую:
 * {@link #onDrawBefore}/{@link #onDrawAfter} из EditTextBoldCursor.onDraw, {@link #onFocusChanged}
 * и {@link #onTouch} оттуда же, {@link #onSendMessage} из ChatActivityEnterView.sendMessageInternal.
 * Всё вызывается только с главного потока.
 */
public final class TextAnimationCore {
    private static final long WORD_TRIGGER_COOLDOWN = 900;
    private static final String[] WORD_TRIGGERS = {"снег", "snow", "сакура", "sakura", "ура", "hooray", "wow", "огонь", "fire"};
    private static final int[] WORD_TRIGGER_STYLES = {2, 2, 3, 3, 1, 1, 1, 1, 1};
    private static TextAnimationCore instance;

    private final CharAnimator chars;
    private final GraphemeClusters clusters;
    private final CursorRenderer cursor;
    private final ViewHelper helper;
    private final ParticleOverlay overlay;
    private final ParticleRenderer particles;
    private final PowerMode power;
    private final Settings settings;
    private final ParticleSpawner spawner;
    private final TelegramReflection telegram;
    private final TiltSensor tilt;
    private final WeakHashMap<View, AnimationState> states = new WeakHashMap<>();
    private final int[] locationA = new int[2];
    private final int[] locationB = new int[2];

    private TextAnimationCore() {
        Settings settings = new Settings();
        this.settings = settings;
        TelegramReflection telegramReflection = new TelegramReflection();
        this.telegram = telegramReflection;
        ViewHelper viewHelper = new ViewHelper(settings, telegramReflection);
        this.helper = viewHelper;
        GraphemeClusters graphemeClusters = new GraphemeClusters();
        this.clusters = graphemeClusters;
        TiltSensor tiltSensor = new TiltSensor(settings);
        this.tilt = tiltSensor;
        PowerMode powerMode = new PowerMode(settings, viewHelper);
        this.power = powerMode;
        ParticleSpawner particleSpawner = new ParticleSpawner(settings, viewHelper, graphemeClusters);
        this.spawner = particleSpawner;
        ParticleRenderer particleRenderer = new ParticleRenderer(settings, viewHelper, tiltSensor);
        this.particles = particleRenderer;
        this.overlay = new ParticleOverlay(settings, particleRenderer);
        this.cursor = new CursorRenderer(settings, telegramReflection, viewHelper);
        this.chars = new CharAnimator(settings, viewHelper, graphemeClusters, powerMode, particleSpawner);
    }

    private static TextAnimationCore get() {
        if (instance == null) {
            instance = new TextAnimationCore();
        }
        return instance;
    }

    // ------------------------------------------------------------------ точки входа из клиента

    /** Включена ли анимация (главный переключатель в настройках). */
    public static boolean isEnabled() {
        TextAnimationCore core = get();
        core.settings.load();
        return core.settings.enabled;
    }

    public static void onDrawBefore(EditText view, Canvas canvas) {
        TextAnimationCore core = get();
        core.settings.load();
        if (!core.settings.enabled || core.isSensitiveInput(view)) {
            core.release(view);
            return;
        }
        core.handleBeforeDraw(view, canvas);
    }

    /** Обязательно вызывать в finally после {@link #onDrawBefore}, он сам ничего не делает без состояния. */
    public static void onDrawAfter(EditText view, Canvas canvas) {
        TextAnimationCore core = instance;
        if (core != null) {
            core.handleAfterDraw(view, canvas);
        }
    }

    /** При сдвиге курсора калькулятором поле само рисует весь текст, включая скрытые на время анимации буквы. */
    public static void onDrawSkipped(EditText view) {
        TextAnimationCore core = instance;
        if (core != null) core.release(view);
    }

    public static void onFocusChanged(EditText view) {
        TextAnimationCore core = instance;
        if (core == null || !core.settings.enabled || core.states.get(view) == null) {
            return;
        }
        AnimationState state = core.getState(view);
        if (!view.isFocused()) {
            core.cursor.resetCursorEffects(state);
        }
        view.invalidate();
    }

    public static void onTouch(EditText view) {
        TextAnimationCore core = instance;
        if (core == null || !core.settings.enabled || core.states.get(view) == null) {
            return;
        }
        core.getState(view).cursorBlinkAnchor = SystemClock.uptimeMillis();
        view.invalidate();
    }

    /** Перед отправкой сообщения: запоминаем, куда лететь частицам (к кнопке отправки). */
    public static void onSendMessage(EditText view, View sendButton) {
        try {
            TextAnimationCore core = get();
            core.settings.load();
            if (!core.settings.enabled || view == null || core.isSensitiveInput(view)) {
                return;
            }
            AnimationState state = core.getState(view);
            state.sendPendingTime = System.currentTimeMillis();
            core.captureSendTarget(view, state, sendButton);
        } catch (Throwable th) {
            AnimLog.report("onSendMessage", th);
        }
    }

    // ------------------------------------------------------------------ освобождение

    /** Снимает всё с одного поля: вернуть системный курсор, убрать скрытые символы и слушатель текста. */
    private void release(View view) {
        AnimationState state = states.remove(view);
        if (state != null) {
            cleanupView(view, state);
        }
    }

    private void cleanupView(View view, AnimationState animationState) {
        animationState.animationGeneration++;
        animationState.animationRunning = false;
        tilt.release();
        try {
            cursor.restoreSystemCursor(view, animationState);
            chars.removeHiddenSpans(view, animationState);
            overlay.detach(animationState);
            animationState.ghosts.clear();
            if ((view instanceof EditText) && animationState.textWatcher != null) {
                ((EditText) view).removeTextChangedListener(animationState.textWatcher);
            }
            animationState.textWatcher = null;
            animationState.charStartTimes.clear();
            animationState.particles.clear();
            animationState.hasAnimatingChars = false;
            view.invalidate();
        } catch (Throwable th) {
            AnimLog.report("cleanupView", th);
        }
    }

    public void captureSendTarget(View view, AnimationState animationState, View sendButton) {
        animationState.hasSendTarget = false;
        try {
            if (sendButton != null && sendButton.isShown() && sendButton.getWidth() > 0 && sendButton.getHeight() > 0) {
                sendButton.getLocationInWindow(locationA);
                view.getLocationInWindow(locationB);
                animationState.sendTargetX = (locationA[0] - locationB[0]) + (sendButton.getWidth() / 2.0f) + view.getScrollX();
                animationState.sendTargetY = (locationA[1] - locationB[1]) + (sendButton.getHeight() / 2.0f) + view.getScrollY();
                animationState.hasSendTarget = true;
            }
        } catch (Throwable th) {
            AnimLog.report("captureSendTarget", th);
        }
    }

    private AnimationState getState(View view) {
        AnimationState animationState = states.get(view);
        if (animationState == null) {
            animationState = new AnimationState();
            states.put(view, animationState);
            if (view instanceof EditText) {
                // A draft or an inline result was already visible before we started watching.
                EditText field = (EditText) view;
                animationState.prevText = field.getText().toString();
                animationState.prevLen = animationState.prevText.length();
                animationState.prevLastLineStart = helper.getLastLineStart(field);
                animationState.textWatcher = new DirtyWatcher(animationState);
                field.addTextChangedListener(animationState.textWatcher);
            }
        }
        return animationState;
    }

    private static final class DirtyWatcher implements TextWatcher {
        private final AnimationState state;

        DirtyWatcher(AnimationState animationState) {
            this.state = animationState;
        }

        @Override
        public void beforeTextChanged(CharSequence charSequence, int i, int i2, int i3) {
        }

        @Override
        public void onTextChanged(CharSequence charSequence, int i, int i2, int i3) {
            this.state.textDirty = true;
        }

        @Override
        public void afterTextChanged(Editable editable) {
        }
    }

    private boolean isSensitiveInput(EditText editText) {
        return editText != null && (editText.getTransformationMethod() instanceof PasswordTransformationMethod);
    }

    private void handleBeforeDraw(EditText editText, Canvas canvas) {
        AnimationState state = getState(editText);
        state.lastDrawTime = System.currentTimeMillis();
        state.drawingDepth++;
        if (state.drawingDepth == 1) {
            state.shakeSaveCount = -1;
            power.applyShake(editText, state, canvas);
        }
        try {
            if (settings.cursorEnabled) {
                cursor.hideSystemCursor(editText, state);
            } else {
                cursor.restoreSystemCursor(editText, state);
                cursor.resetCursorEffects(state);
            }
            int lastLineStart = helper.getLastLineStart(editText);
            boolean lineChanged = !settings.animateAllLines && lastLineStart != state.prevLastLineStart;
            if (!state.textDirty && !lineChanged) {
                return;
            }
            state.textDirty = false;
            Editable text = editText.getText();
            if (text == null) {
                return;
            }
            String string = text.toString();
            int length = string.length();
            if (lineChanged) {
                resetAnimationState(editText, state, string, length, lastLineStart);
                return;
            }
            // Что изменилось: общий префикс и суффикс старого и нового текста.
            int minLength = Math.min(length, state.prevLen);
            int prefix = 0;
            while (prefix < minLength && string.charAt(prefix) == state.prevText.charAt(prefix)) {
                prefix++;
            }
            int suffix = 0;
            while (suffix < length - prefix && suffix < state.prevLen - prefix
                    && string.charAt((length - 1) - suffix) == state.prevText.charAt((state.prevLen - 1) - suffix)) {
                suffix++;
            }
            int oldEnd = state.prevLen - suffix;
            int newEnd = length - suffix;
            int removed = oldEnd - prefix;
            int inserted = newEnd - prefix;
            boolean changed = removed > 0 || inserted > 0;
            long now = System.currentTimeMillis();
            if (removed > 0 && (settings.deleteAnimEnabled || settings.deleteGhostEnabled)) {
                boolean sendClear = length == 0 && inserted == 0 && removed == state.prevLen && isSendClear(state, now);
                boolean burst = settings.sendBurstEnabled && sendClear;
                String removedText = state.prevText.substring(prefix, oldEnd);
                if (!(settings.ignoreSpaces && removedText.trim().isEmpty())) {
                    Layout deletionLayout = spawner.deletionLayout(editText, state, prefix, removedText);
                    if (settings.deleteAnimEnabled) {
                        spawner.spawnDeleteParticles(editText, state, deletionLayout, prefix, removedText, burst);
                        helper.haptic(editText, burst);
                    }
                    boolean fallingLetters = settings.deleteAnimEnabled && settings.particleCount > 0 && settings.particleStyle == 5;
                    if (settings.deleteGhostEnabled && !sendClear && !fallingLetters && inserted == 0) {
                        chars.addDeletedGhosts(editText, state, deletionLayout, prefix, removedText, now);
                    }
                }
            }
            if (changed && !state.charStartTimes.isEmpty()) {
                chars.shiftExistingAnimations(state, string, state.prevLen, prefix, suffix, inserted - removed);
            }
            if (!settings.animateAllLines && !state.charStartTimes.isEmpty()) {
                Iterator<Integer> it = state.charStartTimes.keySet().iterator();
                while (it.hasNext()) {
                    if (it.next().intValue() < lastLineStart) {
                        it.remove();
                    }
                }
            }
            if (inserted > 0) {
                power.registerTypingCombo(editText, state, inserted, now);
                chars.addInsertedAnimations(editText, state, string, prefix, newEnd, lastLineStart, now);
                cursor.triggerSpaceCursorJump(editText, state, string, prefix, newEnd);
                cursor.triggerEnterCursorDive(editText, state, string, prefix, newEnd);
                if (settings.charTriggersEnabled) {
                    checkWordTriggers(editText, state, string, newEnd, now);
                }
            } else if (removed > 0) {
                cursor.triggerBackspaceCursorPulse(editText, state);
            }
            if (changed) {
                state.cursorBlinkAnchor = SystemClock.uptimeMillis();
                if (!state.charStartTimes.isEmpty() || !state.particles.isEmpty() || !state.ghosts.isEmpty()) {
                    state.hasAnimatingChars = true;
                    chars.updateHiddenSpans(editText, state);
                    startAnimationLoop(editText, state);
                } else {
                    state.hasAnimatingChars = false;
                    chars.removeHiddenSpans(editText, state);
                }
            }
            state.prevText = string;
            state.prevLen = length;
            state.prevLastLineStart = lastLineStart;
        } catch (Throwable th) {
            AnimLog.report("before draw", th);
        }
    }

    private void handleAfterDraw(EditText editText, Canvas canvas) {
        AnimationState state = states.get(editText);
        if (state == null) {
            return;
        }
        state.drawingDepth = Math.max(0, state.drawingDepth - 1);
        if (state.drawingDepth > 0) {
            return;
        }
        try {
            if (!state.ghosts.isEmpty()) {
                chars.drawGhosts(editText, canvas, state);
            }
            if (state.hasAnimatingChars) {
                chars.drawAnimatedChars(editText, canvas, state);
            }
            if (!overlay.sync(editText, state) && !state.particles.isEmpty()) {
                particles.drawParticles(editText, canvas, state);
            }
            if (settings.cursorEnabled) {
                cursor.drawCursor(editText, canvas, state);
            }
            power.drawComboLabel(editText, canvas, state, System.currentTimeMillis());
        } catch (Throwable th) {
            AnimLog.report("after draw", th);
        } finally {
            if (state.shakeSaveCount >= 0) {
                try {
                    canvas.restoreToCount(state.shakeSaveCount);
                } catch (Throwable th) {
                    AnimLog.report("handleAfterDraw", th);
                }
            }
            state.shakeSaveCount = -1;
        }
    }

    private void resetAnimationState(EditText editText, AnimationState animationState, String str, int i, int i2) {
        animationState.animationGeneration++;
        tilt.release();
        animationState.charStartTimes.clear();
        animationState.particles.clear();
        animationState.ghosts.clear();
        this.overlay.detach(animationState);
        animationState.lastParticleUpdateTime = 0L;
        this.cursor.resetCursorEffects(animationState);
        animationState.hasAnimatingChars = false;
        animationState.animationRunning = false;
        this.chars.removeHiddenSpans(editText, animationState);
        animationState.prevText = str;
        animationState.prevLen = i;
        animationState.prevLastLineStart = i2;
    }

    private void checkWordTriggers(EditText editText, AnimationState animationState, String str, int i, long j) {
        int iMax;
        int length;
        try {
            if (j - animationState.lastWordTriggerTime < WORD_TRIGGER_COOLDOWN || (iMax = Math.max(0, Math.min(i, str.length()))) <= 0) {
                return;
            }
            String lowerCase = str.substring(Math.max(0, iMax - 12), iMax).toLowerCase(Locale.ROOT);
            int i2 = 0;
            while (true) {
                String[] strArr = WORD_TRIGGERS;
                if (i2 < strArr.length && i2 < WORD_TRIGGER_STYLES.length) {
                    String str2 = strArr[i2];
                    if (lowerCase.endsWith(str2) && (length = iMax - str2.length()) >= 0 && (length <= 0 || !Character.isLetterOrDigit(str.charAt(length - 1)))) {
                        animationState.lastWordTriggerTime = j;
                        int iMax2 = Math.max(1, Math.min(4, 16 / Math.max(1, str2.length())));
                        for (int i3 = length; i3 < iMax; i3++) {
                            this.spawner.spawnStyledParticles(editText, animationState, i3, String.valueOf(str.charAt(i3)), iMax2, WORD_TRIGGER_STYLES[i2], 1.0f);
                        }
                        this.helper.haptic(editText, false);
                        return;
                    }
                    i2++;
                } else {
                    return;
                }
            }
        } catch (Throwable th) {
            AnimLog.report("word trigger", th);
        }
    }

    private void startAnimationLoop(final EditText editText, final AnimationState animationState) {
        if (animationState.animationRunning) {
            return;
        }
        animationState.animationRunning = true;
        final int generation = ++animationState.animationGeneration;
        editText.postOnAnimationDelayed(new Runnable() {
            @Override
            public void run() {
                if (generation != animationState.animationGeneration) {
                    return;
                }
                try {
                    long jCurrentTimeMillis = System.currentTimeMillis();
                    if (editText.getWindowToken() != null) {
                        if (!animationState.particles.isEmpty() && animationState.lastDrawTime > 0 && jCurrentTimeMillis - animationState.lastDrawTime > 2000) {
                            animationState.animationRunning = false;
                            animationState.hasAnimatingChars = false;
                            animationState.charStartTimes.clear();
                            animationState.particles.clear();
                            animationState.ghosts.clear();
                            TextAnimationCore.this.overlay.detach(animationState);
                            TextAnimationCore.this.chars.removeHiddenSpans(editText, animationState);
                            TextAnimationCore.this.tilt.release();
                            return;
                        }
                        int iMax = Math.max(TextAnimationCore.this.settings.duration, TextAnimationCore.this.settings.blurDuration);
                        Iterator<Map.Entry<Integer, CharAnimData>> it = animationState.charStartTimes.entrySet().iterator();
                        while (it.hasNext()) {
                            Map.Entry<Integer, CharAnimData> next = it.next();
                            if (jCurrentTimeMillis - next.getValue().startTime >= iMax) {
                                it.remove();
                                TextAnimationCore.this.chars.removeHiddenSpan(editText, animationState, next.getKey().intValue());
                            }
                        }
                        int iGhostDuration = TextAnimationCore.this.chars.ghostDuration();
                        Iterator<GhostGlyph> it2 = animationState.ghosts.iterator();
                        while (it2.hasNext()) {
                            if (jCurrentTimeMillis - it2.next().startTime >= iGhostDuration) {
                                it2.remove();
                            }
                        }
                        editText.invalidate();
                        if (animationState.particles.isEmpty()) {
                            TextAnimationCore.this.overlay.detach(animationState);
                        } else {
                            TextAnimationCore.this.overlay.invalidate(animationState);
                        }
                        if (animationState.charStartTimes.isEmpty() && animationState.particles.isEmpty() && animationState.ghosts.isEmpty()) {
                            animationState.animationRunning = false;
                            animationState.hasAnimatingChars = false;
                            TextAnimationCore.this.chars.removeHiddenSpans(editText, animationState);
                            TextAnimationCore.this.tilt.release();
                        } else {
                            editText.postOnAnimationDelayed(this, 16L);
                        }
                        return;
                    }
                    animationState.animationRunning = false;
                    animationState.hasAnimatingChars = false;
                    animationState.charStartTimes.clear();
                    animationState.particles.clear();
                    animationState.ghosts.clear();
                    TextAnimationCore.this.overlay.detach(animationState);
                    TextAnimationCore.this.chars.removeHiddenSpans(editText, animationState);
                    TextAnimationCore.this.tilt.release();
                } catch (Throwable th) {
                    AnimLog.report("startAnimationLoop", th);
                    animationState.animationRunning = false;
                    animationState.hasAnimatingChars = false;
                    animationState.ghosts.clear();
                    TextAnimationCore.this.overlay.detach(animationState);
                    TextAnimationCore.this.chars.removeHiddenSpans(editText, animationState);
                }
            }
        }, 16L);
    }

    private boolean isSendClear(AnimationState animationState, long j) {
        if (animationState.sendPendingTime > 0 && j - animationState.sendPendingTime < 1500) {
            animationState.sendPendingTime = 0L;
            return true;
        }
        return false;
    }
}
