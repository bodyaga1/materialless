package app.exteraless.updater;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.exteraless.appearance.FloatingDockConfig.tr;
import static app.exteraless.settingslist.ExpressiveStyle.label;
import static app.exteraless.settingslist.ExpressiveStyle.row;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.Emoji;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;

/** Shared release notes for the updater and the version history. */
public final class ChangelogSections extends LinearLayout {
    private final Set<String> expanded = new HashSet<>();
    private final Set<String> collapsed = new HashSet<>();
    private final ScrollView scroll;
    private String release, notes, revisionNotes;
    private ReleaseChangelog.Revision selectedRevision;
    private int background, accentColor;
    private boolean fullDocument;
    private ExpressiveStyle colors;

    public ChangelogSections(Context context) {
        this(context, null);
    }

    ChangelogSections(Context context, ScrollView scroll) {
        super(context);
        this.scroll = scroll;
        setOrientation(VERTICAL);
    }

    public void update(String version, String text, Theme.ResourcesProvider provider) {
        update(version, text, null, provider);
    }

    public void update(String version, String text, String archive, Theme.ResourcesProvider provider) {
        final int bg = Theme.getColor(Theme.key_windowBackgroundGray, provider);
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton, provider);
        // Download progress can change several times a second. Keep the same views and scroll anchor.
        final boolean changed = !TextUtils.equals(version, release) || !TextUtils.equals(text, notes) || !TextUtils.equals(archive, revisionNotes);
        if (!changed && colors != null && bg == background && accent == accentColor) return;
        if (changed) {
            expanded.clear();
            collapsed.clear();
            selectedRevision = null;
        }
        background = bg;
        accentColor = accent;
        release = version;
        notes = text;
        revisionNotes = archive;
        colors = new ExpressiveStyle(provider);
        bindUpdate();
    }

    private void bindUpdate() {
        bind(selectedRevision == null ? notes : selectedRevision.body,
                selectedRevision == null ? "update" : selectedRevision.label, colors, false);
        List<ReleaseChangelog.Revision> entries = ReleaseChangelog.revisionsForRelease(revisionNotes, release);
        if (entries.isEmpty()) return;
        HorizontalScrollView strip = new HorizontalScrollView(getContext());
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout choices = new LinearLayout(getContext());
        strip.addView(choices);
        addView(strip, 0, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        TextView selected = revisionChip(tr("Все", "All"), null, selectedRevision == null);
        choices.addView(selected);
        for (int i = entries.size() - 1; i >= 0; i--) {
            ReleaseChangelog.Revision revision = entries.get(i);
            boolean active = selectedRevision != null && revision.label.equals(selectedRevision.label);
            TextView chip = revisionChip((ReleaseChangelog.isBeta(revision.label) ? "Beta " : "v") + revision.number, revision, active);
            choices.addView(chip);
            if (active) selected = chip;
        }
        TextView current = selected;
        strip.post(() -> strip.scrollTo(current.getLeft() - (strip.getWidth() - current.getWidth()) / 2, 0));
    }

    private TextView revisionChip(String title, ReleaseChangelog.Revision revision, boolean selected) {
        TextView chip = label(getContext(), title, 13, selected ? ExpressiveStyle.ink(colors.primary) : colors.text, true);
        chip.setPadding(dp(13), dp(12), dp(13), dp(12));
        chip.setMinHeight(dp(44));
        chip.setGravity(Gravity.CENTER);
        chip.setSelected(selected);
        chip.setBackground(ExpressiveStyle.button(selected ? colors.primary : colors.surface, 22, 0));
        LinearLayout.LayoutParams params = row(WRAP_CONTENT, WRAP_CONTENT, 0, 5);
        params.setMarginEnd(dp(3));
        chip.setLayoutParams(params);
        MaterialMotion.pressCard(chip, false);
        chip.setOnClickListener(v -> {
            selectedRevision = revision;
            bindUpdate();
        });
        return chip;
    }

    void bind(String text, String page, ExpressiveStyle style, boolean animate) {
        bind(text, page, style, animate, false);
    }

    void bind(String text, String page, ExpressiveStyle style, boolean animate, boolean fullDocument) {
        this.fullDocument = fullDocument;
        colors = style;
        removeAllViews();
        final boolean ru = tr("ru", "en").equals("ru");
        List<ChangelogEntries.Section> groups = ChangelogEntries.parse(text);
        for (int i = 0; i < groups.size(); i++) {
            ChangelogEntries.Section group = groups.get(i);
            if (!group.version.isEmpty()) {
                TextView version = label(getContext(), group.version, 18, colors.text, true);
                version.setTextDirection(TEXT_DIRECTION_LTR);
                if (ReleaseChangelog.isBeta(group.version)) {
                    LinearLayout headingRow = new LinearLayout(getContext());
                    headingRow.setOrientation(HORIZONTAL);
                    headingRow.setGravity(Gravity.CENTER_VERTICAL);
                    headingRow.addView(version, row(WRAP_CONTENT, WRAP_CONTENT, 0, 0));
                    TextView badge = label(getContext(), "Beta", 12, ExpressiveStyle.ink(colors.primary), true);
                    badge.setTextDirection(TEXT_DIRECTION_LTR);
                    badge.setPadding(dp(9), dp(4), dp(9), dp(4));
                    badge.setBackground(ExpressiveStyle.shape(colors.primary, 12, 12));
                    LinearLayout.LayoutParams badgeParams = row(WRAP_CONTENT, WRAP_CONTENT, 0, 0);
                    badgeParams.setMarginStart(dp(8));
                    headingRow.addView(badge, badgeParams);
                    addView(headingRow, row(WRAP_CONTENT, WRAP_CONTENT, 0, i == 0 ? 0 : 16));
                } else {
                    addView(version, row(WRAP_CONTENT, WRAP_CONTENT, 0, i == 0 ? 0 : 16));
                }
            }
            String key = page + "/" + i;
            int kind = group.kind();
            int accent = colors.accent(kind == 0 ? 0 : kind == 1 ? -52 : 66);
            LinearLayout rows = new LinearLayout(getContext());
            rows.setOrientation(VERTICAL);
            if (!group.title.isEmpty() || scroll == null) {
                String title = group.title.isEmpty() ? tr("Изменения", "Changes") : group.title;
                LinearLayout heading = new LinearLayout(getContext());
                heading.setGravity(Gravity.CENTER_VERTICAL);
                heading.setMinimumHeight(dp(48));
                heading.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(0, 18, 18), accent));
                ImageView icon = new ImageView(getContext());
                icon.setImageResource(kind == 0 ? R.drawable.msg_premium_liststar : kind == 1 ? R.drawable.msg_customize : R.drawable.msg_check);
                icon.setColorFilter(accent);
                icon.setPadding(dp(6), dp(6), dp(6), dp(6));
                icon.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.canvas, accent, .14f), 12, 12));
                icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                heading.addView(icon, row(dp(36), dp(36), 0, 0));
                TextView caption = label(getContext(), title, 16, accent, true);
                if (Build.VERSION.SDK_INT >= 28) caption.setAccessibilityHeading(true);
                caption.setPaddingRelative(dp(10), dp(6), dp(6), dp(6));
                heading.addView(caption, row(0, WRAP_CONTENT, 1, 0));
                heading.addView(label(getContext(), String.valueOf(group.entries.size()), 14, colors.secondary, false));
                ImageView arrow = arrow(accent);
                heading.addView(arrow, row(dp(36), dp(24), 0, 0));
                addView(heading, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
                setOpen(heading, arrow, rows, title, !collapsed.contains(key), false);
                MaterialMotion.pressCard(heading, false);
                heading.setOnClickListener(v -> {
                    boolean open = collapsed.remove(key);
                    if (!open) collapsed.add(key);
                    setOpen(heading, arrow, rows, title, open, true);
                });
            }
            addView(rows, row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
            bindGroup(rows, group, key, accent, ru);
            if (animate && i < 5 && rows.getVisibility() == VISIBLE) MaterialMotion.changed(rows, 10);
        }
        if (groups.isEmpty()) addView(label(getContext(), tr("Список изменений пуст.", "The changelog is empty."), 15, colors.secondary, false));
    }

    private ImageView arrow(int accent) {
        ImageView arrow = new ImageView(getContext());
        arrow.setImageResource(R.drawable.msg_arrowright);
        arrow.setColorFilter(accent);
        arrow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return arrow;
    }

    private void setOpen(View heading, ImageView arrow, View rows, String title, boolean open, boolean animate) {
        rows.setVisibility(open ? VISIBLE : GONE);
        heading.setContentDescription(title + ", " + (open ? tr("Свернуть", "Collapse") : tr("Развернуть", "Expand")));
        arrow.animate().cancel();
        float rotation = open ? -90 : 90;
        if (animate && isAttachedToWindow() && MaterialMotion.enabled()) {
            arrow.animate().rotation(rotation).setDuration(MaterialMotion.EXIT).start();
            if (open) MaterialMotion.changed(rows, 6);
        } else {
            arrow.setRotation(rotation);
        }
    }

    private void bindGroup(LinearLayout rows, ChangelogEntries.Section group, String key, int accent, boolean ru) {
        rows.removeAllViews();
        boolean open = fullDocument || expanded.contains(key);
        int count = group.entries.size();
        for (int i = 0; i < (open ? count : Math.min(count, 2)); i++) {
            ChangelogEntries.Entry item = group.entries.get(i);
            LinearLayout card = new LinearLayout(getContext());
            MaterialMotion.pressCard(card, true);
            card.setOrientation(VERTICAL);
            card.setPadding(dp(15), dp(13), dp(15), dp(13));
            card.setBackground(ExpressiveStyle.shape(colors.surface, i == 0 ? 22 : 5, i == count - 1 && (fullDocument || count <= 2) ? 22 : 5));
            if (!item.title.isEmpty()) card.addView(note(item.title, true));
            if (!item.body.isEmpty()) card.addView(note(item.body, false), row(MATCH_PARENT, WRAP_CONTENT, 0, item.title.isEmpty() ? 0 : 4));
            rows.addView(card, row(MATCH_PARENT, WRAP_CONTENT, 0, i == 0 ? 0 : 3));
        }
        if (fullDocument || count <= 2) return;
        LinearLayout more = new LinearLayout(getContext());
        more.setGravity(Gravity.CENTER_VERTICAL);
        more.setMinimumHeight(dp(48));
        more.setPadding(dp(15), dp(8), dp(14), dp(8));
        more.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.surface, 5, 22), accent));
        String action = open ? tr("Свернуть", "Collapse") : ChangelogEntries.more(count - 2, ru);
        TextView toggle = label(getContext(), action, 14, colors.secondary, false);
        toggle.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        toggle.setPaddingRelative(0, 0, dp(8), 0);
        more.addView(toggle, row(0, WRAP_CONTENT, 1, 0));
        ImageView arrow = arrow(accent);
        arrow.setRotation(open ? -90 : 90);
        more.addView(arrow, row(dp(20), dp(20), 0, 0));
        more.setContentDescription(group.title.isEmpty() ? action : group.title + ", " + action);
        MaterialMotion.pressCard(more, false);
        more.setOnClickListener(v -> {
            int top = getTop() + rows.getTop();
            if (open) expanded.remove(key); else expanded.add(key);
            bindGroup(rows, group, key, accent, ru);
            if (open && scroll != null && scroll.getScrollY() > top) scroll.scrollTo(0, Math.max(0, top - dp(44)));
            if (!open) MaterialMotion.changed(rows.getChildAt(2), 6);
        });
        rows.addView(more, row(MATCH_PARENT, WRAP_CONTENT, 0, 3));
    }

    private TextView note(String source, boolean title) {
        TextView text = label(getContext(), "", title ? 16 : 14, title ? colors.text : colors.secondary, title);
        text.setLineSpacing(dp(2), 1f);
        text.setLinkTextColor(colors.accent(0));
        text.setText(Emoji.replaceEmoji(UpdateSheet.format(source), text.getPaint().getFontMetricsInt(), false));
        if (source.contains("](")) text.setMovementMethod(LinkMovementMethod.getInstance());
        return text;
    }
}
