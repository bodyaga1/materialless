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
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.messenger.R;
import org.telegram.messenger.BuildVars;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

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
    private final LinearLayout content, tabs;
    private final List<String> bases = new ArrayList<>();
    private final ChangelogSections sections;
    private final ScrollView scroll;
    private final HorizontalScrollView strip;
    private final TextView archiveToggle;
    private final FrameLayout footer;
    private PlateStyle footerPlate;
    private int headerInset, navigationInset;
    private final TextView subtitle, versionTitle, channelBadge;
    private int page;
    private boolean restorePage, animateTab, showArchive;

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

        // A regular ScrollView and HorizontalScrollView own their native gestures;
        // never turn a user's fling into an adjacent revision selection.
        scroll = new ScrollView(context);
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
        archiveToggle = label(context, "", 13, colors.secondary, true);
        archiveToggle.setGravity(Gravity.CENTER);
        archiveToggle.setMinHeight(dp(48));
        archiveToggle.setPadding(dp(12), dp(10), dp(12), dp(10));
        archiveToggle.setBackground(ExpressiveStyle.button(colors.surface, 24, 0));
        MaterialMotion.pressCard(archiveToggle, false);
        archiveToggle.setOnClickListener(v -> {
            if (!showArchive) offsets[page] = scroll.getScrollY();
            showArchive = !showArchive;
            bind(motion());
        });
        content.addView(archiveToggle, row(MATCH_PARENT, WRAP_CONTENT, 0, 5));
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
        if (page == target && !showArchive) {
            if (motion()) scroll.smoothScrollTo(0, 0); else scroll.scrollTo(0, 0);
            return;
        }
        if (!showArchive) offsets[page] = scroll.getScrollY();
        showArchive = false;
        page = target;
        bind(motion());
    }

    /** The archive is a document, not a series of pages or duplicated v/beta aliases. */
    static String allNotes(List<String> versions, List<String> bodies, String base) {
        StringBuilder text = new StringBuilder();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < versions.size(); i++) {
            String version = versions.get(i);
            if (version.equals(base)) seen.add(bodies.get(i).trim());
        }
        for (int i = 0; i < versions.size(); i++) {
            String version = versions.get(i);
            String body = bodies.get(i).trim();
            if (!ReleaseChangelog.base(version).equals(base) || version.equals(base)
                    || body.isEmpty() || !seen.add(body)) continue;
            if (text.length() > 0) text.append("\n\n");
            text.append("## ").append(version).append('\n').append(body);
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

    private void bind(boolean animate) {
        String version = versions.get(page);
        String base = ReleaseChangelog.base(version);
        boolean russian = tr("ru", "en").equals("ru");
        String archive = allNotes(versions, bodies, base);
        String notes = showArchive ? archive : bodies.get(page);
        String title = base;
        versionTitle.setText(title.isEmpty() ? tr("Что нового", "What’s new") : title);
        versionTitle.setTextSize(26);
        String installed = BuildVars.BUILD_VERSION_STRING;
        String channel = base.equals(ReleaseChangelog.base(installed))
                ? ReleaseChangelog.isBeta(installed) ? "Beta" : "Stable"
                : tr("Обзор", "Overview");
        channelBadge.setText(showArchive ? tr("Архив", "Archive") : channel);
        channelBadge.setVisibility(title.isEmpty() ? GONE : VISIBLE);
        String date = ChangelogEntries.date(version, russian);
        String count = ChangelogEntries.changeCount(notes, russian);
        subtitle.setText(date.isEmpty() ? count : date + " · " + count);
        styleChips(tabs, bases.indexOf(base));
        archiveToggle.setVisibility(archive.isEmpty() ? GONE : VISIBLE);
        archiveToggle.setText(showArchive ? tr("Полный список изменений", "Full changelog") : tr("История сборок", "Build history"));
        archiveToggle.setSelected(showArchive);
        sections.bind(notes, base + (showArchive ? "/archive" : "/summary"), colors, animate, !showArchive);
        restorePage = true;
        animateTab = animate;
        requestLayout();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!restorePage) return;
        restorePage = false;
        scroll.scrollTo(0, showArchive ? 0 : offsets[page]);
        centerChip(strip, tabs.getChildAt(bases.indexOf(ReleaseChangelog.base(versions.get(page)))));
    }

    private void centerChip(HorizontalScrollView strip, View chip) {
        if (chip == null) return;
        int x = chip.getLeft() - (strip.getWidth() - chip.getWidth()) / 2;
        if (animateTab) strip.smoothScrollTo(x, 0); else strip.scrollTo(x, 0);
    }

}
