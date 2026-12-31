package app.exteraless.settings;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Date;

import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.stats.ActiveInstallStats;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.SectionsScrollView;

/** Optional anonymous-to-Telegram installation statistics, separate from account settings. */
public final class MateriallessStatsActivity extends BaseFragment {
    private final TextView[] counts = new TextView[3];
    private static final int MENU_REFRESH = 1;
    private TextView status, freshness, toggle, ratioLabel, ratioDetail;
    private ActionBarMenuItem refresh;
    private RatioGraphic ring;
    private final RatioGraphic[] bars = new RatioGraphic[2];
    private boolean privacyExpanded;
    private ExpressiveStyle colors;
    private boolean loading;
    private ActiveInstallStats.Counts displayedCounts;

    public static void showConsent(BaseFragment owner, Runnable changed) {
        if (owner == null || owner.isFinished || owner.isRemovingFromStack()
                || owner.getParentActivity() == null || owner.getVisibleDialog() != null
                || !ActiveInstallStats.isAvailable() || ActiveInstallStats.isDeletionPending()) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(owner.getParentActivity(),
                owner.getResourceProvider(), tr("Статистика materialless", "materialless statistics"), true);
        sheet.setCanDismissWithSwipe(false);
        sheet.setAllowNestedScroll(false);
        sheet.setCanDismissWithTouchOutside(false);
        sheet.setCancelable(false);
        sheet.addSubtitle(tr("Эта статистика помогает понять, сколько установок materialless активно и какие версии используются. Участие добровольное.",
                "These statistics show how many materialless installations are active and which versions are in use. Participation is optional."));
        Context context = owner.getParentActivity();
        ExpressiveStyle palette = new ExpressiveStyle(owner.getResourceProvider());
        LinearLayout privacy = new LinearLayout(context);
        privacy.setOrientation(LinearLayout.VERTICAL);
        privacy.setPadding(dp(16), dp(14), dp(16), dp(14));
        privacy.setBackground(ExpressiveStyle.shape(palette.canvas, 24, 24));
        privacy.addView(ExpressiveStyle.label(context, tr("Что отправляется", "What is shared"), 17, palette.text, true));
        privacy.addView(ExpressiveStyle.label(context, tr(
                "Только случайный код установки и версия клиента при его открытии, не чаще раза в сутки после успешной отправки. Сервер хранит хэш кода, версию и время активности около 35 дней.",
                "Only a random installation code and app version on opening the app, at most once per day after a successful report. The server keeps the code hash, version and activity time for about 35 days."),
                14, palette.text, false), ExpressiveStyle.row(-1, -2, 0, 6));
        privacy.addView(ExpressiveStyle.label(context, tr(
                "Без Telegram ID, номера телефона, контактов и переписок. Cloudflare обрабатывает сетевой адрес при соединении; счётчик его не хранит.",
                "No Telegram ID, phone number, contacts or messages. Cloudflare handles the network address for the connection; the counter does not store it."),
                14, palette.text, false), ExpressiveStyle.row(-1, -2, 0, 10));
        sheet.addContentView(privacy);
        boolean previouslyAllowed = ActiveInstallStats.consentState() == 1;
        TextView choiceNote = ExpressiveStyle.label(context, previouslyAllowed ? tr(
                "Участие уже было включено. Если выберешь «Отключить», отправка остановится и сохранённые данные будут удалены. Все функции останутся доступны.",
                "You previously enabled participation. If you choose Turn off, reporting will stop and stored data will be deleted. All features remain available.") : tr(
                "Любой выбор оставляет все функции доступными. В разделе «Статистика» можно изменить решение и запросить удаление своих данных.",
                "All features remain available either way. You can change your choice and request data deletion in Statistics."), 14, palette.secondary, false);
        choiceNote.setPadding(0, dp(8), 0, dp(4));
        sheet.addContentView(choiceNote);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        int fill = ExpressiveStyle.mix(palette.surface, palette.primary, .12f);
        boolean[] handled = {false};
        for (boolean grant : new boolean[]{false, true}) {
            TextView button = ExpressiveStyle.label(context, grant ? tr("Разрешить", "Allow") : previouslyAllowed ? tr("Отключить", "Turn off") : tr("Не сейчас", "Not now"),
                    16, palette.text, true);
            button.setGravity(Gravity.CENTER);
            button.setMinHeight(dp(56));
            button.setPadding(dp(10), dp(10), dp(10), dp(10));
            button.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 28, 28), palette.text));
            button.setOnClickListener(v -> {
                if (handled[0] || sheet.isDismissed()) return;
                boolean saved = ActiveInstallStats.setConsent(grant);
                if (!saved) {
                    BulletinFactory factory = BulletinFactory.of(owner);
                    if (factory != null) factory.createSimpleBulletin(R.raw.error, grant ?
                            tr("Не удалось сохранить согласие", "Could not save your consent") :
                            tr("Отправка остановлена. Не удалось сохранить отказ, повтори попытку.",
                                    "Sending stopped. Could not persist your choice; try again.")).show();
                    if (grant) return;
                }
                handled[0] = true;
                sheet.dismiss();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (!grant) lp.setMarginEnd(dp(8));
            actions.addView(button, lp);
        }
        sheet.addContentView(actions);
        // Lifecycle dismissal makes no decision and never changes existing consent.
        if (owner.showDialog(sheet, d -> {
            if (changed != null) changed.run();
        }) != null) {
            // BaseFragment.showDialog sets the platform outside-touch flag itself.
            sheet.setCanceledOnTouchOutside(false);
            sheet.setCancelable(false);
        }
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override protected int getSettingsHeaderGap() { return dp(8); }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("Статистика", "Statistics"));
        actionBar.setOccupyStatusBar(!org.telegram.messenger.AndroidUtilities.isTablet());
        refresh = actionBar.createMenu().addItem(MENU_REFRESH, R.drawable.msg_retry, getResourceProvider());
        refresh.setContentDescription(tr("Обновить статистику", "Refresh statistics"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == MENU_REFRESH) refreshCounts(true);
            }
        });
        colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(colors.canvas);
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(12), dp(16), dp(16));
        SectionsScrollView scroll = new SectionsScrollView(context, form, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionSurfaces(false);
        scroll.setDrawSectionCorners(false);
        scroll.setClipToPadding(false);
        scroll.addView(form, -1, -2);
        root.addView(scroll, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        applyStandaloneSettingsHeader(scroll);

        // A single expressive hero combines all three periods; never invent a time series.
        boolean stacked = context.getResources().getConfiguration().screenWidthDp < 350
                || context.getResources().getConfiguration().fontScale > 1.25f;
        LinearLayout hero = panel(context, colors.hero, 32);
        addHeading(hero, R.drawable.settings_devices, colors.primary,
                tr("Активные установки", "Active installations"));
        LinearLayout metrics = new LinearLayout(context);
        metrics.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        metrics.setGravity(Gravity.CENTER_VERTICAL);
        metrics.setBaselineAligned(false);
        LinearLayout total = new LinearLayout(context);
        total.setOrientation(LinearLayout.VERTICAL);
        counts[2] = ExpressiveStyle.label(context, "—", 48, colors.text, true);
        total.addView(counts[2]);
        total.addView(ExpressiveStyle.label(context, tr("За 30 дней", "In 30 days"), 15, colors.secondary, true));
        metrics.addView(total, stacked ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout ringHost = new FrameLayout(context);
        ring = new RatioGraphic(context, true);
        ringHost.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout ringText = new LinearLayout(context);
        ringText.setOrientation(LinearLayout.VERTICAL);
        ringText.setGravity(Gravity.CENTER);
        ringText.setPadding(dp(18), 0, dp(18), 0);
        ratioLabel = ExpressiveStyle.label(context, "—", 26, colors.text, true);
        ratioLabel.setGravity(Gravity.CENTER);
        ratioDetail = ExpressiveStyle.label(context, tr("За сутки", "In 24 hours"), 12, colors.secondary, true);
        ratioDetail.setGravity(Gravity.CENTER);
        ringText.addView(ratioLabel, new LinearLayout.LayoutParams(-1, -2));
        ringText.addView(ratioDetail, ExpressiveStyle.row(-1, -2, 0, 3));
        ringHost.addView(ringText, new FrameLayout.LayoutParams(-1, -1));
        // At large font sizes the ring has its own row rather than squeezing the total.
        int ringHeight = stacked ? Math.round(160 * Math.max(1f, context.getResources().getConfiguration().fontScale)) : 144;
        LinearLayout.LayoutParams ringParams = stacked
                ? new LinearLayout.LayoutParams(-1, dp(ringHeight))
                : new LinearLayout.LayoutParams(0, dp(ringHeight), 1.1f);
        ringParams.gravity = Gravity.CENTER;
        if (stacked) ringParams.topMargin = dp(8);
        metrics.addView(ringHost, ringParams);
        hero.addView(metrics, ExpressiveStyle.row(-1, -2, 0, 10));

        LinearLayout pair = new LinearLayout(context);
        pair.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        pair.setBaselineAligned(false);
        String[] period = {tr("За 24 часа", "In 24 hours"), tr("За 7 дней", "In 7 days")};
        int[] icons = {R.drawable.msg_recent, R.drawable.msg_calendar};
        for (int i = 0; i < 2; i++) {
            LinearLayout tile = panel(context, colors.surface, 24);
            tile.setPadding(dp(12), dp(12), dp(12), dp(12));
            if (stacked) {
                tile.setBackground(ExpressiveStyle.shape(colors.surface, i == 0 ? 24 : 6, i == 0 ? 6 : 24));
            } else {
                float outer = dp(24), inner = dp(8);
                boolean left = (i == 0) != org.telegram.messenger.LocaleController.isRTL;
                float l = left ? outer : inner, r = left ? inner : outer;
                GradientDrawable shape = ExpressiveStyle.shape(colors.surface, 24, 24);
                shape.setCornerRadii(new float[]{l,l,r,r,r,r,l,l});
                tile.setBackground(shape);
            }
            TextView label = ExpressiveStyle.label(context, period[i], 13, colors.secondary, true);
            setStartIcon(label, icons[i], colors.primary, 20);
            tile.addView(label);
            counts[i] = ExpressiveStyle.label(context, "—", 28, colors.text, true);
            tile.addView(counts[i], ExpressiveStyle.row(-1, -2, 0, 6));
            bars[i] = new RatioGraphic(context, false);
            tile.addView(bars[i], ExpressiveStyle.row(-1, dp(7), 0, 8));
            LinearLayout.LayoutParams lp = stacked ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -1, 1);
            if (i == 0) {
                if (stacked) lp.bottomMargin = dp(4);
                else lp.setMarginEnd(dp(4));
            }
            pair.addView(tile, lp);
        }
        hero.addView(pair, ExpressiveStyle.row(-1, -2, 0, 12));
        form.addView(hero, ExpressiveStyle.row(-1, -2, 0, 0));
        form.addView(ExpressiveStyle.label(context, tr("Уникальные установки, участвующие в статистике",
                "Unique installations participating in statistics"), 13, colors.secondary, false),
                ExpressiveStyle.row(-1, -2, 0, 10));
        freshness = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        freshness.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(freshness, ExpressiveStyle.row(-1, -2, 0, 5));

        form.addView(ExpressiveStyle.label(context, tr("Конфиденциальность", "Privacy"), 16, colors.primary, true),
                ExpressiveStyle.row(-1, -2, 0, 22));
        LinearLayout controls = panel(context, colors.surface, 28);
        LinearLayout privacyHeader = new LinearLayout(context);
        privacyHeader.setGravity(Gravity.CENTER_VERTICAL);
        int badgeColor = ExpressiveStyle.mix(colors.surface, colors.accent(105), .35f);
        ImageView shield = ExpressiveStyle.badge(context, R.drawable.outline_shield_plain_24, badgeColor, 8, 10);
        privacyHeader.addView(shield, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout description = new LinearLayout(context);
        description.setOrientation(LinearLayout.VERTICAL);
        description.addView(ExpressiveStyle.label(context, tr("Участие в статистике", "Statistics participation"), 17, colors.text, true));
        status = ExpressiveStyle.label(context, "", 13, colors.text, true);
        status.setPadding(dp(12), dp(5), dp(12), dp(5));
        description.addView(status, ExpressiveStyle.row(-2, -2, 0, 5));
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(0, -2, 1);
        descriptionParams.setMarginStart(dp(10));
        privacyHeader.addView(description, descriptionParams);
        controls.addView(privacyHeader);
        controls.addView(ExpressiveStyle.label(context, tr(
                "Участие добровольное. Случайный код не связан с Telegram-аккаунтом.",
                "Participation is optional. The random code is not tied to your Telegram account."),
                14, colors.secondary, false), ExpressiveStyle.row(-1, -2, 0, 12));

        TextView details = ExpressiveStyle.label(context, tr(
                "Случайный код создаётся только после согласия, не связан с Telegram-аккаунтом и не переносится в резервную копию. Счётчик приблизительный: второй телефон или переустановка могут учитываться отдельно. Можно отключить участие и удалить сохранённые данные.",
                "A random code is created only after consent, is not tied to your Telegram account and is not included in backups. Counts are approximate: another phone or reinstall may count separately. You can turn off participation and delete stored data."),
                14, colors.secondary, false);
        details.setPadding(dp(10), 0, dp(10), dp(6));
        details.setVisibility(privacyExpanded ? View.VISIBLE : View.GONE);
        TextView expand = ExpressiveStyle.label(context, tr("Как собираются данные", "How data is collected"), 14, colors.text, true);
        expand.setMinHeight(dp(48));
        expand.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        expand.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(
                ExpressiveStyle.mix(colors.surface, colors.primary, .12f), 18, 18), colors.text));
        updateExpand(expand);
        expand.setOnClickListener(v -> {
            privacyExpanded = !privacyExpanded;
            details.setVisibility(privacyExpanded ? View.VISIBLE : View.GONE);
            updateExpand(expand);
        });
        controls.addView(expand, ExpressiveStyle.row(-1, -2, 0, 12));
        controls.addView(details, ExpressiveStyle.row(-1, -2, 0, 8));
        toggle = button(context, "", colors.primary, ExpressiveStyle.ink(colors.primary), this::changeConsent);
        controls.addView(toggle, ExpressiveStyle.row(-1, -2, 0, 10));
        form.addView(controls, ExpressiveStyle.row(-1, -2, 0, 8));
        fragmentView = root;
        updateState();
        displayedCounts = null;
        if (ActiveInstallStats.isAvailable()) {
            showCounts(ActiveInstallStats.cachedCounts());
            if (displayedCounts == null) freshness.setText(tr("Загрузка…", "Loading…"));
        } else {
            freshness.setText(tr("Сервер пока не подключён.", "Server is not connected yet."));
        }
        return root;
    }

    private void addHeading(LinearLayout parent, int icon, int badgeColor, String title) {
        Context context = parent.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ExpressiveStyle.badge(context, icon, badgeColor, 8, 10),
                new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView text = ExpressiveStyle.label(context, title, 18, colors.text, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(dp(10));
        row.addView(text, lp);
        parent.addView(row);
    }

    private Drawable icon(TextView view, int resource, int color, int size) {
        Drawable drawable = Theme.getThemedDrawable(view.getContext(), resource, color);
        drawable.setBounds(0, 0, dp(size), dp(size));
        return drawable;
    }

    private void setStartIcon(TextView view, int resource, int color, int size) {
        view.setCompoundDrawablesRelative(icon(view, resource, color, size), null, null, null);
        view.setCompoundDrawablePadding(dp(6));
    }

    private void updateExpand(TextView view) {
        view.setCompoundDrawablesRelative(icon(view, R.drawable.msg_info, colors.primary, 22), null,
                icon(view, privacyExpanded ? R.drawable.baseline_keyboard_arrow_up_24
                        : R.drawable.baseline_keyboard_arrow_down_24, colors.primary, 24), null);
        view.setCompoundDrawablePadding(dp(9));
        view.setContentDescription(view.getText() + ", " + (privacyExpanded
                ? tr("Развернуто", "Expanded") : tr("Свернуто", "Collapsed")));
    }

    // Only the server's actual nested-window counts are compared; zero denominator has no ratio.
    static float activeRatio(long part, long total) {
        return total > 0 && part >= 0 && part <= total ? (float) ((double) part / total) : -1f;
    }

    private final class RatioGraphic extends View {
        private final boolean circular;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float ratio = -1f;

        RatioGraphic(Context context, boolean circular) {
            super(context);
            this.circular = circular;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setRatio(float value) {
            ratio = value;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int track = ExpressiveStyle.mix(circular ? colors.hero : colors.surface, colors.secondary, .25f);
            paint.setColor(track);
            if (circular) {
                float stroke = dp(14);
                float radius = Math.max(0, (Math.min(getWidth(), getHeight()) - stroke) / 2f - dp(2));
                float cx = getWidth() / 2f, cy = getHeight() / 2f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawCircle(cx, cy, radius, paint);
                if (ratio > 0f) {
                    paint.setColor(colors.primary);
                    rect.set(cx - radius, cy - radius, cx + radius, cy + radius);
                    if (ratio >= 1f) canvas.drawCircle(cx, cy, radius, paint);
                    else canvas.drawArc(rect, -90, ratio * 360f, false, paint);
                }
            } else {
                paint.setStyle(Paint.Style.FILL);
                float height = getHeight(), width = getWidth();
                canvas.drawRoundRect(0, 0, width, height, height / 2, height / 2, paint);
                if (ratio > 0f) {
                    paint.setColor(colors.primary);
                    boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                    float filled = width * ratio;
                    canvas.drawRoundRect(rtl ? width - filled : 0, 0, rtl ? width : filled,
                            height, height / 2, height / 2, paint);
                }
            }
        }
    }

    private LinearLayout panel(Context context, int color, int radius) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(18), dp(16), dp(18), dp(16));
        group.setBackground(ExpressiveStyle.shape(color, radius, radius));
        return group;
    }

    private TextView button(Context context, CharSequence label, int fill, int ink, Runnable run) {
        TextView view = ExpressiveStyle.label(context, label, 16, ink, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(52));
        view.setPadding(dp(12), dp(10), dp(12), dp(10));
        view.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 28, 28), ink));
        view.setOnClickListener(v -> run.run());
        return view;
    }

    private void updateState() {
        if (status == null) return;
        boolean available = ActiveInstallStats.isAvailable();
        boolean pending = ActiveInstallStats.isDeletionPending();
        boolean enabled = ActiveInstallStats.consentState() == 1;
        status.setText(pending ? tr("Ожидается удаление данных", "Data deletion pending") :
                !available ? tr("Сервер не подключён", "Server not configured") :
                enabled ? tr("Участие включено", "Participation enabled") : tr("Участие выключено", "Participation disabled"));
        toggle.setText(pending ? tr("Повторить удаление", "Retry deletion") :
                enabled ? tr("Отключить и удалить данные", "Disable and delete data") : tr("Разрешить статистику", "Allow statistics"));
        status.setContentDescription(status.getText());
        if (available && !pending) {
            status.setText(enabled ? tr("Включено", "Enabled") : tr("Выключено", "Disabled"));
        }
        int statusColor = enabled && !pending ? colors.accent(105) : colors.secondary;
        status.setTextColor(statusColor);
        status.setBackground(ExpressiveStyle.shape(ExpressiveStyle.actionSurface(colors.surface, statusColor, statusColor), 16, 16));
        if (available && enabled && !pending) setStartIcon(status, R.drawable.msg_check, statusColor, 16);
        else status.setCompoundDrawablesRelative(null, null, null, null);
        int actionInk = enabled || pending ? getThemedColor(Theme.key_text_RedRegular) : ExpressiveStyle.ink(colors.primary);
        int actionFill = enabled || pending
                ? ExpressiveStyle.actionSurface(colors.surface, actionInk, actionInk) : colors.primary;
        toggle.setTextColor(actionInk);
        toggle.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(actionFill, 24, 24), actionInk));
        if (enabled || pending) setStartIcon(toggle, pending ? R.drawable.msg_retry : R.drawable.msg_delete, actionInk, 22);
        else toggle.setCompoundDrawablesRelative(null, null, null, null);
        toggle.setEnabled(available || enabled);
        toggle.setAlpha(toggle.isEnabled() ? 1f : .45f);
        refresh.setEnabled(available && !loading);
        refresh.setAlpha(refresh.isEnabled() ? 1f : .45f);
    }

    private void changeConsent() {
        if (ActiveInstallStats.isDeletionPending()) {
            ActiveInstallStats.retryDeletion();
            updateState();
            // The UI can retry later; it never falsely announces deletion.
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                if (!isFinished) updateState();
            }, 1200);
            return;
        }
        if (ActiveInstallStats.consentState() == 1) {
            boolean saved = ActiveInstallStats.setConsent(false);
            updateState();
            if (!saved) {
                BulletinFactory factory = BulletinFactory.of(this);
                if (factory != null) factory.createSimpleBulletin(R.raw.error,
                        tr("Отправка остановлена. Не удалось сохранить отказ, повтори попытку.",
                                "Sending stopped. Could not persist your choice; try again.")).show();
            }
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                if (!isFinished) updateState();
            }, 1200);
        } else {
            showConsent(this, this::updateState);
        }
    }

    private void showCounts(ActiveInstallStats.Counts value) {
        if (value == null) return;
        displayedCounts = value;
        NumberFormat format = NumberFormat.getIntegerInstance();
        counts[0].setText(format.format(value.active24h));
        counts[1].setText(format.format(value.active7d));
        counts[2].setText(format.format(value.active30d));
        float dayRatio = activeRatio(value.active24h, value.active30d);
        ring.setRatio(dayRatio);
        bars[0].setRatio(dayRatio);
        bars[1].setRatio(activeRatio(value.active7d, value.active30d));
        ratioLabel.setText(dayRatio < 0f ? "—" : NumberFormat.getPercentInstance().format(dayRatio));
        ratioDetail.setText(dayRatio < 0f ? tr("Нет данных", "No data")
                : format.format(value.active24h) + tr(" из ", " of ") + format.format(value.active30d)
                + "\n" + tr("за сутки", "in 24h"));
        freshness.setText(tr("Обновлено: ", "Updated: ") + DateFormat.getDateTimeInstance().format(new Date(value.asOf)));
    }

    private void refreshCounts(boolean force) {
        if (loading || freshness == null || !ActiveInstallStats.isAvailable()) return;
        loading = true;
        if (displayedCounts == null) freshness.setText(tr("Загрузка…", "Loading…"));
        updateState();
        ActiveInstallStats.fetchCounts(force, value -> {
            loading = false;
            if (isFinished || fragmentView == null || freshness == null) return;
            if (value == null) {
                if (displayedCounts == null) {
                    freshness.setText(tr("Данные недоступны. Повтори попытку позже.", "Statistics unavailable. Try again later."));
                } else {
                    freshness.setText(tr("Не удалось обновить · данные от ", "Could not refresh · data from ")
                            + DateFormat.getDateTimeInstance().format(new Date(displayedCounts.asOf)));
                }
            } else {
                showCounts(value);
            }
            updateState();
        });
    }

    @Override public void onResume() {
        super.onResume();
        updateState();
        refreshCounts(false);
    }
}
