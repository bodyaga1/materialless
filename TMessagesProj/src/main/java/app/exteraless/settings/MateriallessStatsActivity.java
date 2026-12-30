package app.exteraless.settings;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Date;

import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.stats.ActiveInstallStats;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.SectionsScrollView;

/** Optional anonymous-to-Telegram installation statistics, separate from account settings. */
public final class MateriallessStatsActivity extends BaseFragment {
    private final TextView[] counts = new TextView[3];
    private TextView status, freshness, toggle, refresh;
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
        TextView source = ExpressiveStyle.label(context, tr("Сервер: ", "Server: ") + BuildConfig.ACTIVE_INSTALLS_URL,
                12, palette.secondary, false);
        sheet.addContentView(source);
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
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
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

        LinearLayout hero = panel(context, colors.hero, 32);
        hero.addView(ExpressiveStyle.label(context, tr("Активные за 30 дней", "Active in 30 days"), 17, colors.text, true));
        counts[2] = ExpressiveStyle.label(context, "—", 48, colors.text, true);
        hero.addView(counts[2], ExpressiveStyle.row(-1, -2, 0, 8));
        hero.addView(ExpressiveStyle.label(context, tr("Уникальные установки, участвующие в статистике", "Unique installations participating in statistics"), 14, colors.secondary, false),
                ExpressiveStyle.row(-1, -2, 0, 6));
        form.addView(hero, ExpressiveStyle.row(-1, -2, 0, 0));

        LinearLayout pair = new LinearLayout(context);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        String[] period = {tr("За 24 часа", "In 24 hours"), tr("За 7 дней", "In 7 days")};
        for (int i = 0; i < 2; i++) {
            LinearLayout tile = panel(context, colors.surface, 24);
            tile.addView(ExpressiveStyle.label(context, period[i], 14, colors.secondary, true));
            counts[i] = ExpressiveStyle.label(context, "—", 25, colors.text, true);
            tile.addView(counts[i], ExpressiveStyle.row(-1, -2, 0, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i == 0) lp.setMarginEnd(dp(6));
            pair.addView(tile, lp);
        }
        form.addView(pair, ExpressiveStyle.row(-1, -2, 0, 6));
        freshness = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        freshness.setMinLines(2);
        form.addView(freshness, ExpressiveStyle.row(-1, -2, 0, 8));
        refresh = button(context, tr("Обновить статистику", "Refresh statistics"), colors.surface, colors.primary, () -> refreshCounts(true));
        form.addView(refresh, ExpressiveStyle.row(-1, -2, 0, 6));

        form.addView(ExpressiveStyle.label(context, tr("Конфиденциальность", "Privacy"), 16, colors.primary, true),
                ExpressiveStyle.row(-1, -2, 0, 22));
        LinearLayout controls = panel(context, colors.surface, 28);
        status = ExpressiveStyle.label(context, "", 18, colors.text, true);
        controls.addView(status);
        controls.addView(ExpressiveStyle.label(context, tr(
                "Участие добровольное. Случайный код создаётся только после согласия, не связан с Telegram-аккаунтом и не переносится в резервную копию. Счётчик приблизительный: второй телефон или переустановка могут учитываться отдельно.",
                "Participation is optional. A random code is created only after consent, is not tied to your Telegram account and is not included in backups. Counts are approximate: another phone or reinstall may count separately."),
                14, colors.secondary, false), ExpressiveStyle.row(-1, -2, 0, 10));
        toggle = button(context, "", colors.primary, ExpressiveStyle.ink(colors.primary), this::changeConsent);
        controls.addView(toggle, ExpressiveStyle.row(-1, -2, 0, 14));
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
        toggle.setEnabled(available || enabled);
        toggle.setAlpha(toggle.isEnabled() ? 1f : .45f);
        refresh.setEnabled(available && !loading);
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
