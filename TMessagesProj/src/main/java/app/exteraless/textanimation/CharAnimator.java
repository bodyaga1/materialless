package app.exteraless.textanimation;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.util.SparseArray;
import android.view.View;
import android.widget.EditText;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

final class CharAnimator {
    private static final int HEAT_COLOR = -42465;
    private static final int IMPLODE_BUDGET = 120;
    private static final int INSERT_WAVE_CAP = 700;
    private static final int MAX_GHOSTS = 160;
    private final SparseArray<BlurMaskFilter> blurFilters = new SparseArray<>();
    private final GraphemeClusters clusters;
    private final ViewHelper helper;
    private final PowerMode power;
    private final Settings settings;
    private final ParticleSpawner spawner;

    CharAnimator(Settings settings, ViewHelper viewHelper, GraphemeClusters graphemeClusters, PowerMode powerMode, ParticleSpawner particleSpawner) {
        this.settings = settings;
        this.helper = viewHelper;
        this.clusters = graphemeClusters;
        this.power = powerMode;
        this.spawner = particleSpawner;
    }

    void shiftExistingAnimations(AnimationState animationState, String text, int oldLength, int prefix, int suffix, int delta) {
        this.clusters.setText(text);
        Iterator<Map.Entry<Integer, CharAnimData>> it = animationState.charStartTimes.entrySet().iterator();
        HashMap<Integer, CharAnimData> shifted = null;
        while (it.hasNext()) {
            Map.Entry<Integer, CharAnimData> entry = it.next();
            int start = entry.getKey();
            CharAnimData value = entry.getValue();
            int mapped = start;
            if (start < 0 || value.length <= 0 || start > oldLength - value.length) {
                it.remove();
                continue;
            }
            if (start >= oldLength - suffix) {
                mapped += delta;
            } else if (start + value.length > prefix) {
                it.remove();
                continue;
            }
            if (mapped < 0 || mapped > text.length() - value.length
                    || value.text.length() != value.length
                    || !text.regionMatches(mapped, value.text, 0, value.length)
                    || this.clusters.floor(text, mapped) != mapped
                    || this.clusters.next(mapped, text.length()) != mapped + value.length) {
                it.remove();
                continue;
            }
            if (mapped != start) {
                it.remove();
                if (shifted == null) {
                    shifted = new HashMap<>();
                }
                shifted.put(mapped, value);
            }
        }
        if (shifted != null) {
            animationState.charStartTimes.putAll(shifted);
        }
    }

    void addInsertedAnimations(EditText editText, AnimationState animationState, String str, int i, int i2, int i3, long j) {
        int iMax;
        Editable text = editText.getText();
        Editable editable = text instanceof Spannable ? text : null;
        int iMax2 = Math.max(1, i2 - i);
        boolean z = iMax2 > 1;
        boolean z2 = this.settings.insertWaveEnabled && this.settings.insertWaveStep > 0 && z;
        boolean z3 = this.settings.implodeEnabled && this.settings.implodeCount > 0 && z;
        if (!z3) {
            iMax = 1;
        } else {
            int iMax3 = Math.max(1, IMPLODE_BUDGET / Math.max(1, this.settings.implodeCount));
            iMax = Math.max(1, ((iMax2 + iMax3) - 1) / iMax3);
        }
        float fComboIntensity = this.power.comboIntensity(animationState, j);
        this.clusters.setText(str);
        int iFloor = this.clusters.floor(str, i);
        int iCeil = this.clusters.ceil(str, i2);
        int i4 = iFloor;
        int i5 = 0;
        while (i4 < iCeil) {
            int next = this.clusters.next(i4, iCeil);
            int i6 = next - i4;
            int iCodePointAt = str.codePointAt(i4);
            String strSubstring = str.substring(i4, next);
            boolean z4 = this.settings.animateAllLines || i4 >= i3;
            boolean z5 = this.settings.ignoreSpaces && strSubstring.trim().isEmpty();
            boolean zIsEmojiLike = this.clusters.isEmojiLike(editable, i4, next, strSubstring);
            if (z4 && !z5 && !zIsEmojiLike) {
                long jMin = z2 ? Math.min(700L, ((long) i5) * ((long) this.settings.insertWaveStep)) : 0L;
                long j2 = j + jMin;
                animationState.charStartTimes.put(Integer.valueOf(i4), new CharAnimData(j2, strSubstring, i6, (this.settings.charTriggersEnabled && iCodePointAt == 63) ? 1 : 0, fComboIntensity));
                if (this.settings.charTriggersEnabled && iCodePointAt == 33) {
                    this.power.triggerShake(editText, animationState, j2, 0.5f);
                }
                if (z3 && i5 % iMax == 0) {
                    this.spawner.spawnImplodeParticles(editText, animationState, i4, strSubstring, jMin);
                }
                if (this.settings.powerModeEnabled && this.settings.powerSparks && !z && fComboIntensity > 0.25f) {
                    this.spawner.spawnStyledParticles(editText, animationState, i4, strSubstring, Math.round(3.0f * fComboIntensity) + 1, 1, 0.7f);
                }
                i5++;
            } else {
                int i7 = i5;
                int i8 = i4;
                iCeil = iCeil;
                if (zIsEmojiLike && this.settings.charTriggersEnabled && z4) {
                    this.spawner.spawnStyledParticles(editText, animationState, i8, strSubstring, 3, 1, 0.8f);
                }
                i5 = i7;
            }
            i4 = next;
            iCeil = iCeil;
        }
    }

    void updateHiddenSpans(EditText editText, AnimationState animationState) {
        try {
            Editable text = editText.getText();
            if (!(text instanceof Spannable)) {
                return;
            }
            Editable editable = text;
            removeHiddenSpans(editText, animationState);
            if (animationState.hiddenSpans == null) {
                animationState.hiddenSpans = new HashMap();
            }
            int length = text.length();
            for (Map.Entry<Integer, CharAnimData> entry : animationState.charStartTimes.entrySet()) {
                int iIntValue = entry.getKey().intValue();
                CharAnimData value = entry.getValue();
                if (iIntValue >= 0 && iIntValue < length) {
                    int iMin = Math.min(length, value.length + iIntValue);
                    ForegroundColorSpan foregroundColorSpan = new ForegroundColorSpan(0);
                    editable.setSpan(foregroundColorSpan, iIntValue, iMin, 33);
                    animationState.hiddenSpans.put(Integer.valueOf(iIntValue), foregroundColorSpan);
                }
            }
        } catch (Throwable th) {
            AnimLog.report("updateHiddenSpans", th);
        }
    }

    void removeHiddenSpan(EditText editText, AnimationState animationState, int i) {
        if (animationState.hiddenSpans == null) {
            return;
        }
        Object objRemove = animationState.hiddenSpans.remove(Integer.valueOf(i));
        Editable text = editText.getText();
        if (objRemove != null && (text instanceof Spannable)) {
            text.removeSpan(objRemove);
        }
    }

    void removeHiddenSpans(View view, AnimationState animationState) {
        try {
            if ((view instanceof EditText) && animationState.hiddenSpans != null && !animationState.hiddenSpans.isEmpty()) {
                Editable text = ((EditText) view).getText();
                if (text instanceof Spannable) {
                    Editable editable = text;
                    Iterator<Object> it = animationState.hiddenSpans.values().iterator();
                    while (it.hasNext()) {
                        editable.removeSpan(it.next());
                    }
                }
                animationState.hiddenSpans.clear();
            }
        } catch (Throwable th) {
            AnimLog.report("removeHiddenSpans", th);
        }
    }

    void drawAnimatedChars(EditText editText, Canvas canvas, AnimationState animationState) {
        int i;
        int i2;
        CharAnimData charAnimData;
        int i3;
        float fMeasureText;
        float fAbs;
        int i4;
        Paint paint;
        Paint paint2;
        int i5;
        float f;
        int i6;
        CharAnimator charAnimator = this;
        EditText editText2 = editText;
        try {
            TextPaint paint3 = editText.getPaint();
            Layout layout = editText.getLayout();
            Editable text = editText.getText();
            if (paint3 != null && layout != null && text != null) {
                long jCurrentTimeMillis = System.currentTimeMillis();
                int length = text.length();
                int lastLineStart = charAnimator.helper.getLastLineStart(editText2);
                int paddingLeft = editText.getPaddingLeft();
                float fTextTop = charAnimator.helper.textTop(editText2);
                int alpha = paint3.getAlpha();
                float textSize = paint3.getTextSize();
                float fMin = Math.min(0.99f, charAnimator.settings.blurTextDelay / 100.0f);
                boolean z = Build.VERSION.SDK_INT >= 23;
                if (animationState.sharedPaint == null) {
                    animationState.sharedPaint = new Paint(paint3);
                } else {
                    animationState.sharedPaint.set(paint3);
                }
                Paint paint4 = animationState.sharedPaint;
                int color = paint3.getColor();
                boolean z2 = charAnimator.settings.colorFlashEnabled && charAnimator.settings.colorFlashStrength > 0;
                int iAccentColor = z2 ? charAnimator.helper.accentColor(editText2, color) : color;
                float f2 = charAnimator.settings.colorFlashStrength / 100.0f;
                for (Map.Entry<Integer, CharAnimData> entry : animationState.charStartTimes.entrySet()) {
                    int iIntValue = entry.getKey().intValue();
                    CharAnimData value = entry.getValue();
                    int i7 = iIntValue + value.length;
                    if (iIntValue < 0 || i7 > length) {
                        charAnimator = this;
                        editText2 = editText;
                    } else if (charAnimator.settings.animateAllLines || iIntValue >= lastLineStart) {
                        int lineForOffset = layout.getLineForOffset(iIntValue);
                        boolean zIsRtlGlyph = charAnimator.helper.isRtlGlyph(layout, iIntValue);
                        int lineStart = layout.getLineStart(lineForOffset);
                        int iMin = Math.min(length, layout.getLineEnd(lineForOffset));
                        boolean z3 = z && lineStart <= iIntValue && i7 <= iMin;
                        float primaryHorizontal = paddingLeft + layout.getPrimaryHorizontal(iIntValue);
                        if (!zIsRtlGlyph && !charAnimator.settings.scaleEnabled && !charAnimator.settings.rotateEnabled) {
                            i = iMin;
                            fMeasureText = 0.0f;
                            i2 = 1;
                            charAnimData = value;
                            i3 = color;
                        } else if (z3) {
                            i = iMin;
                            charAnimData = value;
                            i3 = color;
                            i2 = 1;
                            fMeasureText = paint3.getRunAdvance(text, iIntValue, i7, lineStart, i, zIsRtlGlyph, i7);
                        } else {
                            i = iMin;
                            i2 = 1;
                            charAnimData = value;
                            i3 = color;
                            fMeasureText = paint3.measureText(charAnimData.text);
                        }
                        if (zIsRtlGlyph) {
                            primaryHorizontal -= fMeasureText;
                        }
                        float lineBaseline = fTextTop + layout.getLineBaseline(lineForOffset);
                        float f3 = jCurrentTimeMillis - charAnimData.startTime;
                        float fMax = Math.max(0.0f, Math.min(1.0f, f3 / Math.max(i2, charAnimator.settings.duration)));
                        float fMax2 = Math.max(0.0f, Math.min(1.0f, f3 / Math.max(i2, charAnimator.settings.blurDuration)));
                        float fApplyEasing = Easing.applyEasing(charAnimator.settings.easingCurve, fMax);
                        float fMax3 = Math.max(0.0f, Math.min(1.0f, Easing.applyEasing(charAnimator.settings.easingCurve, fMax2)));
                        float f4 = lineBaseline + (charAnimator.settings.slideEnabled ? (-charAnimator.helper.dp(editText2, charAnimator.settings.slideDist)) * (1.0f - fApplyEasing) : 0.0f);
                        if (charAnimData.trigger == i2 && fMax < 1.0f) {
                            double d = fMax;
                            Double.isNaN(d);
                            fAbs = f4 - (((((float) Math.abs(Math.sin((d * 3.141592653589793d) * 2.0d))) * textSize) * 0.3f) * (1.0f - fMax));
                        } else {
                            fAbs = f4;
                        }
                        if (!z2) {
                            i4 = i3;
                            paint = paint4;
                        } else {
                            i4 = i3;
                            paint = paint4;
                            paint.setColor(ViewHelper.mixRgb(i4, charAnimData.heat > 0.0f ? ViewHelper.mixRgb(iAccentColor, HEAT_COLOR, charAnimData.heat) : iAccentColor, Math.min(1.0f, ((charAnimData.heat * 0.5f) + 1.0f) * f2) * (1.0f - fMax)));
                        }
                        canvas.save();
                        charAnimator.applyGlyphTransform(canvas, primaryHorizontal + (fMeasureText / 2.0f), fAbs - (textSize / 3.0f), fApplyEasing);
                        if (!charAnimator.settings.blurEnabled || charAnimator.settings.blurRadius <= 0 || fMax3 >= 1.0f) {
                            paint2 = paint;
                            i5 = alpha;
                            f = 1.0f;
                            i6 = i4;
                        } else {
                            float f5 = 1.0f - fMax3;
                            int i8 = alpha;
                            int i9 = (int) (i8 * f5);
                            if (i9 <= 4) {
                                i5 = i8;
                                paint2 = paint;
                                i6 = i4;
                                f = 1.0f;
                            } else {
                                paint.setAlpha(i9);
                                paint.setMaskFilter(charAnimator.blurFilter(charAnimator.settings.blurRadius * f5));
                                paint2 = paint;
                                i5 = i8;
                                i6 = i4;
                                f = 1.0f;
                                drawGlyph(canvas, paint, text, charAnimData, iIntValue, lineStart, i, zIsRtlGlyph, z3, primaryHorizontal, fAbs);
                                paint2.setMaskFilter(null);
                            }
                        }
                        int i10 = (int) ((fMax3 <= fMin ? 0.0f : (fMax3 - fMin) / (f - fMin)) * i5);
                        if (i10 > 0) {
                            paint2.setAlpha(i10);
                            drawGlyph(canvas, paint2, text, charAnimData, iIntValue, lineStart, i, zIsRtlGlyph, z3, primaryHorizontal, fAbs);
                        }
                        canvas.restore();
                        paint4 = paint2;
                        alpha = i5;
                        length = length;
                        lastLineStart = lastLineStart;
                        paddingLeft = paddingLeft;
                        color = i6;
                        iAccentColor = iAccentColor;
                        charAnimator = this;
                        editText2 = editText;
                    }
                }
            }
        } catch (Throwable th) {
            AnimLog.report("draw chars", th);
        }
    }

    private void applyGlyphTransform(Canvas canvas, float f, float f2, float f3) {
        if (!this.settings.scaleEnabled && !this.settings.rotateEnabled) {
            return;
        }
        canvas.translate(f, f2);
        if (this.settings.scaleEnabled) {
            float f4 = this.settings.scaleStart + ((1.0f - this.settings.scaleStart) * f3);
            canvas.scale(f4, f4);
        }
        if (this.settings.rotateEnabled) {
            canvas.rotate(this.settings.rotateAngle * (1.0f - f3));
        }
        canvas.translate(-f, -f2);
    }

    void addDeletedGhosts(EditText editText, AnimationState animationState, Layout layout, int i, String str, long j) {
        float f;
        try {
            TextPaint paint = editText.getPaint();
            if (layout != null && paint != null && str != null) {
                CharSequence text = layout.getText();
                int length = text == null ? 0 : text.length();
                int paddingLeft = editText.getPaddingLeft();
                float fTextTop = this.helper.textTop(editText);
                int length2 = str.length();
                this.clusters.setText(str);
                int i2 = 0;
                while (i2 < length2 && animationState.ghosts.size() < MAX_GHOSTS) {
                    int next = this.clusters.next(i2, length2);
                    String strSubstring = str.substring(i2, next);
                    if (!strSubstring.trim().isEmpty() && !this.clusters.isEmojiLike(null, 0, 0, strSubstring)) {
                        int iMax = Math.max(0, Math.min(i + i2, length));
                        float fMeasureText = paint.measureText(strSubstring);
                        float primaryHorizontal = paddingLeft + layout.getPrimaryHorizontal(iMax);
                        if (!this.helper.isRtlGlyph(layout, iMax)) {
                            f = primaryHorizontal;
                        } else {
                            f = primaryHorizontal - fMeasureText;
                        }
                        animationState.ghosts.add(new GhostGlyph(strSubstring, f, fTextTop + layout.getLineBaseline(layout.getLineForOffset(iMax)), fMeasureText, j));
                    }
                    i2 = next;
                }
            }
        } catch (Throwable th) {
            AnimLog.report("addDeletedGhosts", th);
        }
    }

    int ghostDuration() {
        return Math.max(80, this.settings.duration);
    }

    void drawGhosts(EditText editText, Canvas canvas, AnimationState animationState) {
        AnimationState animationState2 = animationState;
        try {
            TextPaint paint = editText.getPaint();
            if (paint != null && !animationState2.ghosts.isEmpty()) {
                if (animationState2.sharedPaint == null) {
                    animationState2.sharedPaint = new Paint(paint);
                } else {
                    animationState2.sharedPaint.set(paint);
                }
                Paint paint2 = animationState2.sharedPaint;
                long jCurrentTimeMillis = System.currentTimeMillis();
                int alpha = paint.getAlpha();
                float textSize = paint.getTextSize();
                float fGhostDuration = ghostDuration();
                float f = 0.0f;
                float fDp = this.settings.slideEnabled ? this.helper.dp(editText, this.settings.slideDist) : 0.0f;
                int i = 0;
                while (i < animationState2.ghosts.size()) {
                    GhostGlyph ghostGlyph = animationState2.ghosts.get(i);
                    float f2 = (jCurrentTimeMillis - ghostGlyph.startTime) / fGhostDuration;
                    if (f2 < 1.0f) {
                        float fMax = 1.0f - Math.max(f, f2);
                        float fApplyEasing = Easing.applyEasing(this.settings.easingCurve, fMax);
                        float fMax2 = Math.max(0.0f, Math.min(1.0f, fApplyEasing));
                        float f3 = ghostGlyph.baseline - ((1.0f - fApplyEasing) * fDp);
                        canvas.save();
                        applyGlyphTransform(canvas, ghostGlyph.x + (ghostGlyph.width / 2.0f), f3 - (textSize / 3.0f), fApplyEasing);
                        float f4 = this.settings.blurEnabled ? this.settings.blurRadius * (1.0f - fMax2) : 0.0f;
                        if (f4 >= 0.5f) {
                            int iMin = (int) (Math.min(1.0f, (1.0f - fMax2) * 2.0f) * fMax * alpha);
                            if (iMin > 4) {
                                paint2.setAlpha(iMin);
                                paint2.setMaskFilter(blurFilter(f4));
                                canvas.drawText(ghostGlyph.text, ghostGlyph.x, f3, paint2);
                                paint2.setMaskFilter(null);
                            }
                            fMax *= fMax2;
                        }
                        int i2 = (int) (fMax * alpha);
                        if (i2 > 0) {
                            paint2.setAlpha(i2);
                            canvas.drawText(ghostGlyph.text, ghostGlyph.x, f3, paint2);
                        }
                        canvas.restore();
                    }
                    i++;
                    animationState2 = animationState;
                    jCurrentTimeMillis = jCurrentTimeMillis;
                    f = 0.0f;
                }
            }
        } catch (Throwable th) {
            AnimLog.report("draw ghosts", th);
        }
    }

    private void drawGlyph(Canvas canvas, Paint paint, CharSequence charSequence, CharAnimData charAnimData, int i, int i2, int i3, boolean z, boolean z2, float f, float f2) {
        if (z2) {
            canvas.drawTextRun(charSequence, i, i + charAnimData.length, i2, i3, f, f2, z, paint);
        } else {
            canvas.drawText(charAnimData.text, f, f2, paint);
        }
    }

    void clearBlurCache() {
        this.blurFilters.clear();
    }

    private BlurMaskFilter blurFilter(float f) {
        int iMax = Math.max(1, Math.round(f * 2.0f));
        BlurMaskFilter blurMaskFilter = this.blurFilters.get(iMax);
        if (blurMaskFilter == null) {
            BlurMaskFilter blurMaskFilter2 = new BlurMaskFilter(iMax / 2.0f, BlurMaskFilter.Blur.NORMAL);
            this.blurFilters.put(iMax, blurMaskFilter2);
            return blurMaskFilter2;
        }
        return blurMaskFilter;
    }
}
