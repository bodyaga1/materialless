package app.exteraless.updater;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;
import static app.exteraless.settingslist.ExpressiveStyle.label;
import static app.exteraless.settingslist.ExpressiveStyle.row;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;

import java.util.List;
import java.util.ArrayList;

import app.exteraless.settingslist.ExpressiveSettings;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.PlateStyle;
import app.exteraless.features.BuiltInFeatures;

/** A single scrolling document with a persistent acknowledgement button. */
final class ExpressiveChangelog extends FrameLayout {
    private final ExpressiveStyle colors;
    private final List<String> versions, bodies;
    private final int[] offsets;
    private final LinearLayout content, tabs, revisions;
    private final List<String> bases = new ArrayList<>();
    private final ChangelogSections sections;
    private final ScrollView scroll;
    private final HorizontalScrollView strip, revisionStrip;
    private final FrameLayout footer;
    private PlateStyle footerPlate;
    private int headerInset, navigationInset;
    private final TextView subtitle, number, betaBadge;
    private final Stamp stamp;
    private int page;
    private boolean restorePage, animateTab, showAll;

    ExpressiveChangelog(Context context, Theme.ResourcesProvider provider, List<String> versions,
                        List<String> bodies, int start, Runnable close) {
        super(context);
        this.versions = versions;
        this.bodies = bodies;
        colors = new ExpressiveStyle(provider);
        offsets = new int[versions.size()];
        page = start;
        setClickable(true);
        setBackgroundColor(colors.canvas);

        scroll = new ScrollView(context) {
            float downX, downY;
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX(); downY = event.getY();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    float dx = event.getX() - downX, dy = event.getY() - downY;
                    if (downY + getScrollY() >= sections.getTop() && Math.abs(dx) > dp(64) && Math.abs(dx) > 2 * Math.abs(dy)) {
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        selectRevision(dx < 0 ? 1 : -1);
                        return true;
                    }
                }
                return super.dispatchTouchEvent(event);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        content = column(context);
        scroll.addView(content, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        scroll.setClipToPadding(false);
        addView(scroll, MATCH_PARENT, MATCH_PARENT);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(16), 0, dp(6));
        stamp = new Stamp(context);
        number = label(context, "", 17, colors.text, true);
        number.setGravity(Gravity.CENTER);
        number.setMaxLines(1);
        number.setTextDirection(TEXT_DIRECTION_LTR);
        number.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (Build.VERSION.SDK_INT >= 26) number.setAutoSizeTextTypeUniformWithConfiguration(9, 17, 1, TypedValue.COMPLEX_UNIT_DIP);
        stamp.addView(number, new FrameLayout.LayoutParams(dp(56), dp(35), Gravity.CENTER));
        header.addView(stamp, row(dp(76), dp(76), 0, 0));
        LinearLayout titles = column(context);
        titles.setPaddingRelative(dp(14), 0, 0, 0);
        TextView title = label(context, tr("Что нового", "What’s new"), 24, colors.text, true);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        titles.addView(title);
        subtitle = label(context, "", 13, colors.secondary, false);
        subtitle.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout subtitleRow = new LinearLayout(context);
        subtitleRow.setOrientation(LinearLayout.HORIZONTAL);
        subtitleRow.setGravity(Gravity.CENTER_VERTICAL);
        subtitleRow.addView(subtitle, row(WRAP_CONTENT, WRAP_CONTENT, 0, 0));
        betaBadge = label(context, "Beta", 11, ExpressiveStyle.ink(colors.primary), true);
        betaBadge.setTextDirection(TEXT_DIRECTION_LTR);
        betaBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams betaParams = row(WRAP_CONTENT, WRAP_CONTENT, 0, 0);
        betaParams.setMarginStart(dp(7));
        subtitleRow.addView(betaBadge, betaParams);
        titles.addView(subtitleRow, row(MATCH_PARENT, WRAP_CONTENT, 0, 5));
        header.addView(titles, row(0, WRAP_CONTENT, 1, 0));
        content.addView(header);

        tabs = new LinearLayout(context);
        strip = new HorizontalScrollView(context);
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(tabs);
        for (String version : versions) {
            String base = ReleaseChangelog.base(version);
            if (!bases.contains(base)) bases.add(base);
        }
        if (bases.size() > 1) {
            content.addView(strip, row(MATCH_PARENT, WRAP_CONTENT, 0, 5));
            for (String base : bases) {
                tabs.addView(chip(context, base, () -> {
                    for (int i = 0; i < versions.size(); i++) {
                        if (ReleaseChangelog.base(versions.get(i)).equals(base)) { select(i); break; }
                    }
                }), chipLayout());
            }
        }
        revisions = new LinearLayout(context);
        revisionStrip = new HorizontalScrollView(context);
        revisionStrip.setHorizontalScrollBarEnabled(false);
        revisionStrip.addView(revisions);
        content.addView(revisionStrip, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        sections = new ChangelogSections(context, scroll);
        content.addView(sections);
        TextView done = label(context, tr("Понятно", "Got it"), 16, ExpressiveStyle.ink(colors.primary), true);
        done.setGravity(Gravity.CENTER);
        done.setMinHeight(dp(52));
        done.setPadding(dp(10), dp(10), dp(10), dp(10));
        done.setBackground(ExpressiveStyle.button(colors.primary, 48, 0));
        done.setOnClickListener(v -> {
            if (!done.isEnabled()) return;
            done.setEnabled(false);
            close.run();
        });
        footer = new FrameLayout(context) {
            @Override protected void onDraw(Canvas canvas) {
                if (BuiltInFeatures.bottomSurface()) footerPlate.draw(canvas, 0, 0, getWidth(), getHeight(), dp(32), 0, colors.surface, 199,
                        BuiltInFeatures.inputPlateBlur());
            }
        };
        footerPlate = new PlateStyle(footer, null);
        footer.setWillNotDraw(false);
        footer.addView(done, MATCH_PARENT, WRAP_CONTENT);
        addView(footer, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));
        bind(false);
    }

    void setHeaderInset(int inset) {
        if (headerInset == inset) return;
        headerInset = inset;
        requestLayout();
    }

    void setNavigationInset(int inset) {
        if (navigationInset == inset) return;
        navigationInset = inset;
        requestLayout();
    }

    void setupFooter(BlurredBackgroundDrawableViewFactory frosted, BlurredBackgroundDrawableViewFactory liquid, Runnable invalidateGlass) {
        footerPlate = new PlateStyle(footer, PlateStyle.factory(frosted, liquid));
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> invalidateGlass.run());
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> invalidateGlass.run());
    }

    void captureDocument(Canvas canvas) {
        int saved = canvas.save();
        canvas.translate(getLeft() + scroll.getLeft(), getTop() + scroll.getTop());
        canvas.drawColor(colors.canvas);
        scroll.draw(canvas);
        canvas.restoreToCount(saved);
    }

    private static LinearLayout column(Context c) {
        LinearLayout group = new LinearLayout(c);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    private boolean motion() { return isAttachedToWindow() && MaterialMotion.enabled(); }

    @Override protected void onMeasure(int w, int h) {
        int side = Math.max(dp(16), (MeasureSpec.getSize(w) - dp(640)) / 2);
        footer.setPadding(side, dp(12), side, dp(12) + navigationInset);
        measureChild(footer, w, h);
        scroll.setPadding(side, headerInset, side, footer.getMeasuredHeight() + dp(12));
        super.onMeasure(w, h);
    }

    private void select(int target) {
        if (target < 0 || target >= versions.size()) return;
        if (page == target && !showAll) {
            if (motion()) scroll.smoothScrollTo(0, 0); else scroll.scrollTo(0, 0);
            return;
        }
        if (!showAll) offsets[page] = scroll.getScrollY();
        showAll = false;
        page = target;
        bind(motion());
    }

    private void selectAll() {
        if (showAll) return;
        offsets[page] = scroll.getScrollY();
        showAll = true;
        bind(motion());
    }

    private void selectRevision(int direction) {
        String base = ReleaseChangelog.base(versions.get(page));
        if (showAll) { select(page); return; }
        int target = page + direction;
        if (target >= 0 && target < versions.size()
                && ReleaseChangelog.base(versions.get(target)).equals(base)) select(target);
    }

    static String allNotes(List<String> versions, List<String> bodies, String base) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < versions.size(); i++) {
            String version = versions.get(i);
            if (!ReleaseChangelog.base(version).equals(base)) continue;
            if (text.length() > 0) text.append("\n\n");
            text.append("## ").append(version).append('\n').append(bodies.get(i));
        }
        return text.toString();
    }

    private TextView chip(Context context, String text, Runnable click) {
        TextView chip = label(context, text, 13, colors.text, true);
        chip.setGravity(Gravity.CENTER);
        chip.setTextDirection(TEXT_DIRECTION_LTR);
        chip.setMaxLines(1);
        chip.setMinHeight(dp(48));
        chip.setMinWidth(dp(56));
        chip.setOnClickListener(v -> click.run());
        chip.setContentDescription(tr("Версия ", "Version ") + text);
        return chip;
    }

    private LinearLayout.LayoutParams chipLayout() {
        LinearLayout.LayoutParams params = row(WRAP_CONTENT, WRAP_CONTENT, 0, 0);
        params.setMarginEnd(dp(3));
        return params;
    }

    private void styleChips(LinearLayout group, int selection) {
        for (int i = 0; i < group.getChildCount(); i++) {
            TextView chip = (TextView) group.getChildAt(i);
            boolean selected = i == selection;
            chip.setSelected(selected);
            chip.setTextColor(selected ? ExpressiveStyle.ink(colors.primary) : colors.text);
            boolean rtl = getResources().getConfiguration().getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            boolean first = i == 0, last = i == group.getChildCount() - 1;
            float left = dp(selected || (rtl ? last : first) ? 24 : 5);
            float right = dp(selected || (rtl ? first : last) ? 24 : 5);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(selected ? colors.primary : colors.surface);
            shape.setCornerRadii(new float[]{left, left, right, right, right, right, left, left});
            chip.setBackground(new InsetDrawable(ExpressiveStyle.ripple(shape, chip.getCurrentTextColor()), 0, dp(6), 0, dp(6)));
            chip.setPadding(dp(10), dp(8), dp(10), dp(8));
        }
    }

    private int revisionSelection;

    private void bind(boolean animate) {
        String version = versions.get(page);
        String base = ReleaseChangelog.base(version);
        boolean russian = tr("ru", "en").equals("ru");
        subtitle.setText(tr("Версия ", "Version ") + (showAll ? base : org.telegram.messenger.BuildVars.displayVersion(version)) + ChangelogEntries.date(base, russian));
        final boolean beta = ReleaseChangelog.isBeta(version);
        betaBadge.setVisibility(beta ? VISIBLE : GONE);
        betaBadge.setTextColor(ExpressiveStyle.ink(colors.primary));
        betaBadge.setBackground(ExpressiveStyle.shape(colors.primary, 11, 11));
        number.setText(base);
        stamp.change(bases.indexOf(base), animate);
        styleChips(tabs, bases.indexOf(base));
        revisions.removeAllViews();
        revisionSelection = showAll ? 0 : -1;
        TextView allChip = chip(getContext(), tr("Всё", "All"), this::selectAll);
        allChip.setContentDescription(tr("Все обновления версии ", "All updates for version ") + base);
        revisions.addView(allChip, chipLayout());
        for (int i = versions.size() - 1; i >= 0; i--) {
            String choice = versions.get(i);
            if (!ReleaseChangelog.base(choice).equals(base) || choice.equals(base)) continue;
            int target = i;
            if (!showAll && page == i) revisionSelection = revisions.getChildCount();
            String chipTitle = ReleaseChangelog.isBeta(choice)
                    ? (ReleaseChangelog.betaNumber(choice) > 0
                        ? "Beta " + ReleaseChangelog.betaNumber(choice) : "Beta")
                    : choice.substring(base.length()).trim();
            revisions.addView(chip(getContext(), chipTitle, () -> select(target)), chipLayout());
        }
        revisionStrip.setVisibility(revisions.getChildCount() > 1 ? VISIBLE : GONE);
        styleChips(revisions, revisionSelection);
        sections.bind(showAll ? allNotes(versions, bodies, base) : bodies.get(page),
                showAll ? base + " all" : version, colors, animate);
        restorePage = true;
        animateTab = animate;
        requestLayout();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!restorePage) return;
        restorePage = false;
        scroll.scrollTo(0, showAll ? 0 : offsets[page]);
        centerChip(strip, tabs.getChildAt(bases.indexOf(ReleaseChangelog.base(versions.get(page)))));
        if (revisionSelection >= 0) centerChip(revisionStrip, revisions.getChildAt(revisionSelection));
    }

    private void centerChip(HorizontalScrollView strip, View chip) {
        if (chip == null) return;
        int x = chip.getLeft() - (strip.getWidth() - chip.getWidth()) / 2;
        if (animateTab) strip.smoothScrollTo(x, 0); else strip.scrollTo(x, 0);
    }

    private final class Stamp extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int petals = 8;
        private int version = -1;
        private float angle;
        private ValueAnimator turn;

        Stamp(Context context) { super(context); setWillNotDraw(false); }

        void change(int index, boolean animate) {
            int color = colors.pastel(new int[]{-22, 18, -42, 62, 185}[index % 5]);
            paint.setColor(color);
            number.setTextColor(ExpressiveStyle.ink(color));
            if (version == index) { invalidate(); return; }
            version = index;
            if (turn != null) turn.cancel();
            // Pick one of the other ten silhouettes even when paging backwards.
            petals = 4 + (petals - 4 + 1 + (int) (Math.random() * 10)) % 11;
            angle = 0;
            rebuild();
            if (animate) {
                turn = ValueAnimator.ofFloat(-38f, 0f);
                turn.setDuration(460);
                turn.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                turn.addUpdateListener(a -> { angle = (float) a.getAnimatedValue(); invalidate(); });
                turn.start();
            }
        }
        @Override protected void onDetachedFromWindow() {
            if (turn != null) turn.cancel();
            super.onDetachedFromWindow();
        }
        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { rebuild(); }
        private void rebuild() {
            ExpressiveSettings.cookie(path, getWidth() / 2f, getHeight() / 2f, getWidth() / 2f, petals, petals <= 6 ? .12f : .079f);
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            canvas.save();
            boolean spin = motion() && isShown() && getWindowVisibility() == VISIBLE && hasWindowFocus();
            float rotation = spin ? (android.os.SystemClock.uptimeMillis() % 24000L) * .015f : 0f;
            canvas.rotate(angle + rotation, getWidth() / 2f, getHeight() / 2f);
            canvas.drawPath(path, paint);
            canvas.restore();
            if (spin) postInvalidateDelayed(32);
        }
        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) invalidate();
        }
    }
}
