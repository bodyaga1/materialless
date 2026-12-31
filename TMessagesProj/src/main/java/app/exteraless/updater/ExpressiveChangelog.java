package app.exteraless.updater;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;
import static app.exteraless.settingslist.ExpressiveStyle.label;
import static app.exteraless.settingslist.ExpressiveStyle.row;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.messenger.R;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;

import java.util.List;
import java.util.ArrayList;

import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.MorphingBadgeView;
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
    private final TextView subtitle, versionTitle, channelBadge;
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
        header.setBaselineAligned(false);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        header.setBackground(ExpressiveStyle.shape(colors.hero, 28, 28));
        MorphingBadgeView stamp = new MorphingBadgeView(context);
        stamp.setColor(colors.primary);
        ImageView check = new ImageView(context);
        check.setImageResource(R.drawable.ic_ab_done);
        check.setColorFilter(ExpressiveStyle.ink(colors.primary));
        check.setScaleType(ImageView.ScaleType.FIT_CENTER);
        check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Only the shape morphs; the check remains a regular stationary child.
        stamp.addView(check, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        header.addView(stamp, row(dp(56), dp(56), 0, 0));
        LinearLayout titles = column(context);
        titles.setPaddingRelative(dp(14), 0, 0, 0);
        LinearLayout versionRow = new LinearLayout(context);
        boolean stacked = context.getResources().getConfiguration().screenWidthDp < 350
                || context.getResources().getConfiguration().fontScale > 1.25f;
        versionRow.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        versionRow.setGravity(stacked ? Gravity.START : Gravity.CENTER_VERTICAL);
        versionRow.setBaselineAligned(false);
        versionTitle = label(context, "", 26, colors.text, true);
        versionTitle.setTextDirection(TEXT_DIRECTION_LTR);
        if (Build.VERSION.SDK_INT >= 28) versionTitle.setAccessibilityHeading(true);
        versionRow.addView(versionTitle, stacked ? row(MATCH_PARENT, WRAP_CONTENT, 0, 0) : row(0, WRAP_CONTENT, 1, 0));
        channelBadge = label(context, "", 11, ExpressiveStyle.ink(colors.primary), true);
        channelBadge.setGravity(Gravity.CENTER);
        channelBadge.setPadding(dp(9), dp(4), dp(9), dp(4));
        channelBadge.setBackground(ExpressiveStyle.shape(colors.primary, 14, 14));
        LinearLayout.LayoutParams badgeParams = row(WRAP_CONTENT, WRAP_CONTENT, 0, stacked ? 5 : 0);
        if (!stacked) badgeParams.setMarginStart(dp(6));
        versionRow.addView(channelBadge, badgeParams);
        titles.addView(versionRow);
        subtitle = label(context, "", 13, colors.secondary, false);
        subtitle.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        titles.addView(subtitle, row(MATCH_PARENT, WRAP_CONTENT, 0, 5));
        header.addView(titles, row(0, WRAP_CONTENT, 1, 0));
        LinearLayout.LayoutParams heroParams = row(MATCH_PARENT, WRAP_CONTENT, 0, 16);
        heroParams.bottomMargin = dp(6);
        content.addView(header, heroParams);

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
        String notes = showAll ? allNotes(versions, bodies, base) : bodies.get(page);
        final boolean beta = ReleaseChangelog.isBeta(version);
        String title = showAll ? base : org.telegram.messenger.BuildVars.displayVersion(version);
        versionTitle.setText(title.isEmpty() ? tr("Что нового", "What’s new") : title);
        versionTitle.setTextSize(beta && !showAll ? 21 : 26);
        channelBadge.setText(showAll ? tr("Всё", "All") : beta ? "Beta" : "Stable");
        channelBadge.setVisibility(title.isEmpty() ? GONE : VISIBLE);
        String date = ChangelogEntries.date(showAll ? base : version, russian);
        String count = ChangelogEntries.changeCount(notes, russian);
        subtitle.setText(date.isEmpty() ? count : date + " · " + count);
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
        sections.bind(notes,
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

}
