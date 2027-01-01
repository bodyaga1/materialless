package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.badges.BadgeGrant;
import app.exteraless.badges.BulkSealRevoke;
import app.exteraless.badges.BadgesConfig;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.badges.BadgesCrypto;
import app.exteraless.badges.BadgePicker;
import app.exteraless.badges.BadgesRepository;
import app.exteraless.badges.SupporterBadge;
import app.exteraless.badges.SupporterSheet;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

/**
 * Меню владельца: ключ подписи, доступ к GitHub и выдача бейджей пользователям.
 * Всё хранится только на этом устройстве; без приватного ключа изменить список бейджей нельзя.
 */
public class BadgesAdminActivity extends BaseFragment {

    @Override public boolean isSupportEdgeToEdge() { return true; }

    private static final int ID_COPY_PUBLIC = -402;
    private static final int ID_IMPORT = -403;
    private static final int ID_REPO = -404;
    private static final int ID_PATH = -405;
    private static final int ID_BRANCH = -406;
    private static final int ID_TOKEN = -407;
    private static final int ID_GIVE = -408;
    private static final int ID_REFRESH = -409;
    private static final int ID_AUTO = -410;
    private static final int ID_PUSH = -411;
    private static final int ID_CLIENT_ACCESS = -412;
    private static final int ID_RESTRICTED_USER = -413;
    private static final int TAB_BADGES = 0, TAB_ACCESS = 1, TAB_CONFIG = 2;
    /** Варианты автообновления для всех пользователей, минуты (0 = только при запуске приложения). */
    private static final int[] AUTO_MINUTES = {1, 5, 15, 30, 60, 360, 1440, 0};
    private static final int ID_USER = 1_000_000;

    private UniversalRecyclerView listView;
    private boolean materialDashboard;
    private int selectedTab = TAB_BADGES;
    private int dashboardCanvas, dashboardSurface, dashboardAccent, dashboardText, dashboardSecondary, dashboardHero, dashboardWarning;
    private final BadgesRepository.Listener repositoryListener = this::update;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    public static boolean canOpen(int account) {
        return BadgesConfig.hasOfficialSigningKey() || SharedLocalPremium.canAdministerBadges(account);
    }

    @Override
    public boolean onFragmentCreate() {
        if (!canOpen(currentAccount) || !super.onFragmentCreate()) return false;
        BadgesRepository.INSTANCE.addListener(repositoryListener);
        return true;
    }

    @Override public void onFragmentDestroy() {
        BadgesRepository.INSTANCE.removeListener(repositoryListener);
        super.onFragmentDestroy();
    }

    @Override
    public View createView(Context context) {
        materialDashboard = BuiltInFeatures.expressiveSettings();
        updateDashboardColors();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(tr("Бейджи", "Badges"));
        if (materialDashboard) {
            actionBar.createMenu().addItem(ID_REFRESH, R.drawable.msg_retry)
                    .setContentDescription(tr("Обновить список", "Refresh list"));
        }
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == ID_REFRESH) {
                    runAction(id);
                }
            }
        });
        final FrameLayout content = new FrameLayout(context);
        content.setBackgroundColor(materialDashboard ? dashboardCanvas : Theme.getColor(Theme.key_windowBackgroundGray));
        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, (item, view, position, x, y) -> false);
        if (materialDashboard) {
            listView.adapter.setApplyBackground(false);
        } else {
            listView.setSettingsSections();
        }
        content.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (!applyStandaloneSettingsHeader(listView)) {
            actionBar.setAdaptiveBackground(listView);
        }
        fragmentView = content;
        // подтянуть свежий список, чтобы не затереть чужие правки
        BadgesRepository.INSTANCE.ensureStarted();
        BadgesRepository.INSTANCE.refreshCampaignClaims();
        BadgesRepository.INSTANCE.refresh((ok, message) -> update());
        return fragmentView;
    }

    private boolean updateDashboardColors() {
        ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
        int canvas = colors.canvas;
        boolean changed = dashboardCanvas != canvas || dashboardSurface != colors.surface || dashboardAccent != colors.primary
                || dashboardText != colors.text || dashboardSecondary != colors.secondary || dashboardHero != colors.hero
                || dashboardWarning != getThemedColor(Theme.key_text_RedRegular);
        dashboardCanvas = canvas;
        dashboardSurface = colors.surface;
        dashboardAccent = colors.primary;
        dashboardText = colors.text;
        dashboardSecondary = colors.secondary;
        dashboardHero = colors.hero;
        dashboardWarning = getThemedColor(Theme.key_text_RedRegular);
        return changed;
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        if (materialDashboard && updateDashboardColors() && fragmentView != null && listView != null) {
            fragmentView.setBackgroundColor(dashboardCanvas);
            listView.adapter.update(false);
        }
    }

    private void update() {
        if (!isFinished && !isFinishing() && listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    private static String mask(String s) {
        return s.isEmpty() ? tr("не задан", "not set") : "••••" + (s.length() > 4 ? s.substring(s.length() - 4) : "");
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (!canOpen(currentAccount)) return;
        if (materialDashboard) {
            fillDashboard(items);
            return;
        }
        final boolean owner = BadgesConfig.hasOfficialSigningKey();

        items.add(UItem.asHeader(tr("Ключ подписи", "Signing key")));
        if (owner) {
            items.add(UItem.asButton(ID_COPY_PUBLIC, tr("Скопировать публичный ключ", "Copy public key")));
        }
        items.add(UItem.asButton(ID_IMPORT, tr("Импортировать ключи", "Import keys")));
        items.add(UItem.asShadow(tr("Для публикации нужен ключ каталога.",
                "Publishing requires the catalogue signing key.")));

        items.add(UItem.asHeader(tr("GitHub", "GitHub")));
        items.add(UItem.asButton(ID_REPO, tr("Репозиторий", "Repository"),
                BadgesConfig.repo().isEmpty() ? tr("не задан", "not set") : BadgesConfig.repo()));
        items.add(UItem.asButton(ID_PATH, tr("Файл", "File"), BadgesConfig.path()));
        items.add(UItem.asButton(ID_BRANCH, tr("Ветка", "Branch"), BadgesConfig.branch()));
        items.add(UItem.asButton(ID_TOKEN, tr("Токен доступа", "Access token"), mask(BadgesConfig.token())));
        items.add(UItem.asShadow(tr(
                "Репозиторий в формате владелец/название. Токен: fine-grained, доступ только к этому репозиторию и только Contents: Read and write. Хранится на устройстве, в клиент не вшивается.",
                "Repository as owner/name. Token: fine-grained, access to this repository only with Contents: Read and write. Stored on the device, never built into the client.")));

        items.add(UItem.asHeader(tr("Обновление у пользователей", "Updates for users")));
        items.add(UItem.asButton(ID_AUTO, tr("Автообновление", "Auto-update"), autoLabel(BadgesConfig.autoMinutes())));
        items.add(UItem.asButton(ID_PUSH, tr("Обновить у всех сейчас", "Update everyone now")));
        items.add(UItem.asShadow(tr(
                "Интервал уходит в опубликованный список, и все клиенты проверяют его с этим периодом. «Обновить у всех сейчас» публикует список заново: пользователи получат его при ближайшей проверке, то есть не позже выбранного интервала.",
                "The interval is stored in the published list and every client checks it at that period. “Update everyone now” republishes the list: users get it on their next check, no later than the chosen interval.")));

        if (owner) {
            List<BadgesRepository.AccessRestriction> restrictions = BadgesRepository.INSTANCE.clientAccessRestrictions();
            items.add(UItem.asHeader(tr("Ограничения доступа", "Access restrictions")));
            items.add(UItem.asButton(ID_CLIENT_ACCESS, tr("Управление доступом по ID", "Manage access by ID")));
            for (BadgesRepository.AccessRestriction restriction : restrictions) {
                UItem row = UItem.asButton(ID_RESTRICTED_USER, userTitle(restriction.userId), restrictionLabel(restriction));
                row.dialogId = restriction.userId;
                items.add(row);
            }
            if (restrictions.isEmpty()) items.add(UItem.asShadow(tr("Нет заблокированных пользователей", "No blocked users")));
        }
        items.add(UItem.asHeader(tr("Выданные бейджи", "Issued badges")));
        items.add(UItem.asButton(ID_GIVE, R.drawable.msg_add, tr("Выдать бейдж", "Give a badge")));
        for (BadgesRepository.Entry e : BadgesRepository.INSTANCE.adminRecipients()) {
            UItem row = UItem.asButton(ID_USER, userTitle(e.id), entrySubtitle(e));
            row.dialogId = e.id;
            items.add(row);
        }
        items.add(UItem.asButton(ID_REFRESH, tr("Обновить список с сервера", "Reload list from the server")));
        items.add(UItem.asShadow(tr(
                "Любое изменение сразу подписывается и публикуется. Бейдж появляется у пользователя при его следующей проверке списка (период задан выше).",
                "Every change is signed and published right away. The badge appears for the user on their next list check (period is set above).")));
    }

    private static String autoLabel(int minutes) {
        if (minutes <= 0) {
            return tr("только при запуске", "on app start only");
        }
        if (minutes % 60 == 0) {
            return tr("каждые ", "every ") + (minutes / 60) + tr(" ч", " h");
        }
        return tr("каждые ", "every ") + minutes + tr(" мин", " min");
    }

    private void fillDashboard(ArrayList<UItem> items) {
        Context context = actionBar.getContext();
        boolean owner = BadgesConfig.hasOfficialSigningKey();
        var entries = BadgesRepository.INSTANCE.adminRecipients();
        List<BadgesRepository.AccessRestriction> restrictions = owner
                ? BadgesRepository.INSTANCE.clientAccessRestrictions() : java.util.Collections.emptyList();
        if (selectedTab == TAB_ACCESS && !owner) selectedTab = TAB_BADGES;

        LinearLayout overview = dashboardColumn(context);
        overview.setPadding(dp(18), dp(18), dp(18), dp(16));
        overview.setBackground(ExpressiveStyle.shape(dashboardHero, 30, 30));
        int ink = ExpressiveStyle.ink(dashboardHero);
        overview.addView(ExpressiveStyle.label(context, tr("Управление бейджами", "Badge administration"), 24, ink, true));
        overview.addView(ExpressiveStyle.label(context, BadgesRepository.INSTANCE.pendingRevision() >= 0
                ? tr("Есть неопубликованные изменения", "Unpublished changes")
                : tr("Подписанный каталог materialless", "Signed materialless catalogue"), 14, ink, false),
                ExpressiveStyle.row(-1, -2, 0, 5));
        LinearLayout stats = new LinearLayout(context);
        stats.setBaselineAligned(false);
        addSideTile(stats, overviewMetric(context, R.drawable.msg_emoji_gem, entries.size(),
                tr("Получатели", "Recipients"), false, TAB_BADGES), 0);
        if (owner) {
            int blocked = 0;
            for (BadgesRepository.AccessRestriction restriction : restrictions) if (restriction.published) blocked++;
            addSideTile(stats, overviewMetric(context, R.drawable.msg_block, blocked,
                    tr("Заблокированы", "Blocked"), true, TAB_ACCESS), 7);
        }
        overview.addView(stats, ExpressiveStyle.row(-1, -2, 0, 14));
        addDashboardRow(items, -420, overview, 8, 8);

        LinearLayout tabs = new LinearLayout(context);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabs.setBackground(ExpressiveStyle.shape(dashboardSurface, 28, 28));
        addDashboardTab(tabs, TAB_BADGES, tr("Бейджи", "Badges"), 0);
        if (owner) addDashboardTab(tabs, TAB_ACCESS, tr("Доступ", "Access"), 4);
        addDashboardTab(tabs, TAB_CONFIG, tr("Настройки", "Settings"), 4);
        addDashboardRow(items, -425, tabs, 0, 14);

        if (selectedTab == TAB_BADGES) {
            addDashboardRow(items, ID_GIVE, dashboardAction(context, tr("Выдать бейдж", "Give a badge"), ID_GIVE, true), 0, 14);
            addDashboardSection(items, context, -423, tr("Выданные бейджи", "Issued badges"), Integer.toString(entries.size()));
            if (entries.isEmpty()) addDashboardRow(items, -424, emptyCard(context,
                    tr("Пока нет получателей", "No recipients yet"), tr("Выдай первый бейдж по ID или имени пользователя.", "Give the first badge by ID or username.")), 0, 8);
            for (BadgesRepository.Entry entry : entries) {
                LinearLayout row = recipientTile(context, entry.id, badgeCaptions(entry), String.valueOf(entry.badges.size()), dashboardAccent, () -> {
                    showRecipientMenu(entry.id);
                });
                UItem item = addDashboardRow(items, ID_USER, row, 0, 5);
                item.dialogId = entry.id;
            }
            addDashboardRow(items, -426, ExpressiveStyle.label(context, tr("Изменения вступят в силу при следующей проверке каталога. Для управления гитарами используй актуальную версию клиента.",
                    "Changes take effect on the next catalogue check. Use the current client to manage guitar seals."), 14, dashboardSecondary, false), 7, 16);
        } else if (selectedTab == TAB_ACCESS) {
            addDashboardRow(items, ID_CLIENT_ACCESS, dashboardAction(context, tr("Управление доступом по ID", "Manage access by ID"), ID_CLIENT_ACCESS, true), 0, 12);
            addDashboardSection(items, context, -428, tr("Ограничения доступа к materialless", "materialless access restrictions"), Integer.toString(restrictions.size()));
            if (restrictions.isEmpty()) addDashboardRow(items, -429, emptyCard(context,
                    tr("Никто не заблокирован", "No blocked users"), tr("Ограничения клиента появятся здесь после выдачи.", "Client restrictions appear here once issued.")), 0, 8);
            for (BadgesRepository.AccessRestriction restriction : restrictions) {
                String subtitle = restrictionLabel(restriction);
                LinearLayout row = recipientTile(context, restriction.userId, subtitle,
                        restriction.pending() ? tr("Ожидает", "Pending") : tr("Блок", "Blocked"),
                        dashboardWarning, () -> openAccessRestriction(restriction.userId));
                UItem item = addDashboardRow(items, ID_RESTRICTED_USER, row, 0, 5);
                item.dialogId = restriction.userId;
            }
            addDashboardRow(items, -430, ExpressiveStyle.label(context, tr("Ограничение действует только в materialless, не в Telegram. Нажми на пользователя для управления доступом.", "Restrictions affect materialless only, not Telegram. Tap a user to manage access."), 14, dashboardSecondary, false), 7, 16);
        } else {
            addDashboardSection(items, context, -421, tr("Подключение и подпись", "Connection and signing"), null);
            LinearLayout keyCard = dashboardColumn(context);
            keyCard.setPadding(dp(12), dp(10), dp(12), dp(12));
            keyCard.setBackground(ExpressiveStyle.shape(dashboardSurface, 26, 26));
            keyCard.addView(dashboardTile(context, R.drawable.baseline_vpn_key_24, tr("Ключ подписи", "Signing key"),
                    owner ? tr("Ключ владельца подтверждён", "Owner key verified") : tr("Ключ не добавлен", "No key configured"), false, null));
            LinearLayout controls = new LinearLayout(context);
            controls.setBaselineAligned(false);
            keyControl(controls, R.drawable.msg_copy, tr("Копировать", "Copy"), ID_COPY_PUBLIC, false, owner);
            keyControl(controls, R.drawable.msg_download, tr("Импорт", "Import"), ID_IMPORT, true, true);
            keyCard.addView(controls, ExpressiveStyle.row(-1, -2, 0, 7));
            addDashboardRow(items, ID_IMPORT, keyCard, 0, 10);
            addDashboardSection(items, context, -431, "GitHub", null);
            addDashboardRow(items, ID_REPO, dashboardTile(context, R.drawable.github_logo_white, tr("Репозиторий", "Repository"),
                    BadgesConfig.repo().isEmpty() ? tr("не задан", "not set") : BadgesConfig.repo(), false, () -> runAction(ID_REPO)), 0, 4);
            addDashboardRow(items, ID_PATH, dashboardTile(context, 0, tr("Файл", "File"), BadgesConfig.path(), false, () -> runAction(ID_PATH)), 0, 4);
            addDashboardRow(items, ID_BRANCH, dashboardTile(context, 0, tr("Ветка", "Branch"), BadgesConfig.branch(), false, () -> runAction(ID_BRANCH)), 0, 4);
            addDashboardRow(items, ID_TOKEN, dashboardTile(context, R.drawable.baseline_lock_24, tr("Токен доступа", "Access token"), mask(BadgesConfig.token()), false, () -> runAction(ID_TOKEN)), 0, 10);
            addDashboardSection(items, context, -422, tr("Синхронизация", "Synchronization"), null);
            addDashboardRow(items, ID_AUTO, dashboardTile(context, R.drawable.msg_retry, tr("Автообновление", "Auto-update"), autoLabel(BadgesConfig.autoMinutes()), false, () -> runAction(ID_AUTO)), 0, 4);
            addDashboardRow(items, ID_PUSH, dashboardAction(context, tr("Обновить у всех сейчас", "Update everyone now"), ID_PUSH, true), 0, 4);
            addDashboardRow(items, ID_REFRESH, dashboardAction(context, tr("Обновить список с сервера", "Reload from server"), ID_REFRESH, false), 0, 10);
            addDashboardRow(items, -432, ExpressiveStyle.label(context, tr("Ключ и токен хранятся на устройстве. Токену нужен доступ Contents: Read and write только к каталогу.", "The key and token stay on the device. The token needs Contents: Read and write for the catalogue only."), 14, dashboardSecondary, false), 0, 16);
        }
    }

    private void selectDashboardTab(int tab) {
        if (selectedTab == tab || !canOpen(currentAccount) || tab == TAB_ACCESS && !BadgesConfig.hasOfficialSigningKey()) return;
        selectedTab = tab;
        if (listView != null) {
            listView.adapter.update(false);
            listView.scrollToPosition(0);
        }
    }

    private View overviewMetric(Context context, int icon, int count, String title, boolean warning, int tab) {
        LinearLayout card = dashboardColumn(context);
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.setBackground(ExpressiveStyle.button(dashboardSurface, 22, 0));
        card.addView(ExpressiveStyle.badge(context, icon, warning ? dashboardWarning : dashboardAccent, warning ? 6 : 8, 8),
                LayoutHelper.createLinear(38, 38));
        card.addView(ExpressiveStyle.label(context, Integer.toString(count), 27, dashboardText, true), ExpressiveStyle.row(-1, -2, 0, 7));
        card.addView(ExpressiveStyle.label(context, title, 13, dashboardSecondary, false));
        card.setOnClickListener(v -> selectDashboardTab(tab));
        MaterialMotion.pressCard(card, false);
        return card;
    }

    private void addDashboardTab(LinearLayout tabs, int tab, CharSequence label, int gap) {
        boolean selected = selectedTab == tab;
        TextView chip = ExpressiveStyle.label(tabs.getContext(), label, 14, selected ? ExpressiveStyle.ink(dashboardAccent) : dashboardText, true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(46));
        chip.setPadding(dp(4), dp(8), dp(4), dp(8));
        chip.setBackground(ExpressiveStyle.button(selected ? dashboardAccent : dashboardSurface, 24, 0));
        chip.setSelected(selected);
        chip.setOnClickListener(v -> selectDashboardTab(tab));
        MaterialMotion.pressCard(chip, false);
        addSideTile(tabs, chip, gap);
    }

    private TextView dashboardAction(Context context, CharSequence text, int id, boolean accent) {
        TextView button = dashboardButton(context, text, accent ? dashboardAccent : dashboardSurface);
        button.setPadding(dp(16), dp(12), dp(16), dp(12));
        button.setMinHeight(dp(52));
        button.setOnClickListener(v -> runAction(id));
        MaterialMotion.pressCard(button, false);
        return button;
    }

    private LinearLayout emptyCard(Context context, String title, String subtitle) {
        LinearLayout card = dashboardColumn(context);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(ExpressiveStyle.shape(dashboardSurface, 24, 24));
        card.addView(ExpressiveStyle.label(context, title, 17, dashboardText, true));
        card.addView(ExpressiveStyle.label(context, subtitle, 14, dashboardSecondary, false), ExpressiveStyle.row(-1, -2, 0, 5));
        return card;
    }

    private LinearLayout recipientTile(Context context, long id, String subtitle, String status, int accent, Runnable action) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setBackground(ExpressiveStyle.button(dashboardSurface, 23, 0));
        BackupImageView avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(23));
        AvatarDrawable placeholder = new AvatarDrawable(getResourceProvider());
        TLObject peer = MessagesController.getInstance(currentAccount).getUserOrChat(id);
        if (peer instanceof TLRPC.User || peer instanceof TLRPC.Chat) {
            placeholder.setInfo(currentAccount, peer);
            avatar.setForUserOrChat(peer, placeholder);
        } else {
            placeholder.setInfo(id, Long.toString(id), "");
            avatar.setImageDrawable(placeholder);
        }
        row.addView(avatar, LayoutHelper.createLinear(46, 46));
        LinearLayout texts = dashboardColumn(context);
        texts.setPaddingRelative(dp(12), 0, dp(8), 0);
        TextView title = ExpressiveStyle.label(context, dashboardRecipient(id), 16, dashboardText, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);
        TextView idLabel = ExpressiveStyle.label(context, "ID " + id, 12, dashboardSecondary, false);
        texts.addView(idLabel, ExpressiveStyle.row(-1, -2, 0, 3));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView detail = ExpressiveStyle.label(context, subtitle, 13, dashboardSecondary, false);
            detail.setMaxLines(3);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(detail, ExpressiveStyle.row(-1, -2, 0, 4));
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        TextView pill = ExpressiveStyle.label(context, status, 12, ExpressiveStyle.ink(accent), true);
        pill.setGravity(Gravity.CENTER);
        pill.setMaxWidth(dp(86));
        pill.setPadding(dp(9), dp(6), dp(9), dp(6));
        pill.setBackground(ExpressiveStyle.shape(accent, 20, 20));
        row.addView(pill, LayoutHelper.createLinear(-2, -2));
        row.setOnClickListener(v -> action.run());
        MaterialMotion.pressCard(row, false);
        return row;
    }

    private static String restrictionLabel(BadgesRepository.AccessRestriction r) {
        if (!r.pending()) return tr("Доступ ограничен", "Access restricted");
        return r.denied ? tr("Блокировка ожидает публикации", "Block awaiting publication")
                : tr("Разблокировка ожидает публикации", "Restore awaiting publication");
    }

    private void openAccessRestriction(long userId) {
        if (!BadgesConfig.hasOfficialSigningKey() || !ready() || !BadgesConfig.canPublishClientAccess()) return;
        if (!BadgesRepository.validClientUserId(userId) || userId == getUserConfig().getClientUserId()) return;
        for (BadgesRepository.AccessRestriction restriction : BadgesRepository.INSTANCE.clientAccessRestrictions()) {
            if (restriction.userId == userId) {
                confirmClientAccess(userId);
                return;
            }
        }
        update();
    }

    private LinearLayout dashboardColumn(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private UItem addDashboardRow(ArrayList<UItem> items, int id, View view, int top, int bottom) {
        FrameLayout wrapper = new FrameLayout(view.getContext());
        wrapper.addView(view, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP, 14, top, 14, bottom));
        UItem item = UItem.asCustom(id, wrapper).setEnabled(false);
        item.intValue = LayoutHelper.WRAP_CONTENT;
        items.add(item);
        return item;
    }

    private void addDashboardSection(ArrayList<UItem> items, Context context, int id, CharSequence label, String count) {
        LinearLayout row = new LinearLayout(context);
        row.addView(ExpressiveStyle.label(context, label, 14, dashboardAccent, true),
                new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        if (count != null) row.addView(ExpressiveStyle.label(context, count, 14, dashboardSecondary, false));
        addDashboardRow(items, id, row, 5, 7);
    }

    private LinearLayout dashboardTile(Context context, int icon, CharSequence title, CharSequence subtitle,
                                       boolean labelFirst, Runnable action) {
        LinearLayout tile = new LinearLayout(context);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(13), dp(9), dp(13), dp(9));
        tile.setMinimumHeight(dp(58));
        if (action != null) {
            tile.setBackground(ExpressiveStyle.button(dashboardSurface, 22, 0));
            tile.setOnClickListener(v -> action.run());
            MaterialMotion.pressCard(tile, false);
        }
        if (icon != 0) {
            ImageView image = new ImageView(context);
            image.setImageResource(icon);
            image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            image.setColorFilter(dashboardAccent);
            image.setPadding(dp(9), dp(9), dp(9), dp(9));
            image.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(dashboardSurface, dashboardAccent, .14f), 14, 14));
            tile.addView(image, LayoutHelper.createLinear(39, 39));
        }
        LinearLayout labels = dashboardColumn(context);
        labels.setPaddingRelative(dp(icon != 0 || !labelFirst && action != null ? 11 : 0), 0, 0, 0);
        TextView main = ExpressiveStyle.label(context, title, 16, dashboardText, true);
        TextView detail = ExpressiveStyle.label(context, subtitle, 13, dashboardSecondary, false);
        main.setMaxLines(2);
        main.setEllipsize(TextUtils.TruncateAt.END);
        detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(labelFirst ? detail : main);
        labels.addView(labelFirst ? main : detail);
        tile.addView(labels, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        return tile;
    }

    private void addSideTile(LinearLayout row, View tile, int spacing) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1);
        params.setMarginStart(dp(spacing));
        row.addView(tile, params);
    }

    private void keyControl(LinearLayout row, int icon, CharSequence label, int id, boolean primary, boolean enabled) {
        LinearLayout control = dashboardColumn(row.getContext());
        control.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView image = new ImageView(row.getContext());
        int fill = primary ? dashboardAccent : dashboardSurface;
        image.setImageResource(icon);
        image.setContentDescription(label);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setColorFilter(ExpressiveStyle.ink(fill));
        image.setBackground(ExpressiveStyle.button(fill, 16, 0));
        image.setOnClickListener(v -> runAction(id));
        image.setEnabled(enabled);
        MaterialMotion.pressCard(image, false);
        control.addView(image, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
        TextView caption = ExpressiveStyle.label(row.getContext(), label, 12, dashboardText, false);
        caption.setGravity(Gravity.CENTER);
        control.addView(caption, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));
        control.setAlpha(enabled ? 1f : .45f);
        addSideTile(row, control, row.getChildCount() == 0 ? 0 : 7);
    }

    private TextView dashboardButton(Context context, CharSequence label, int fill) {
        TextView button = ExpressiveStyle.label(context, label, 15, ExpressiveStyle.ink(fill), true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(ExpressiveStyle.button(fill, 20, 0));
        return button;
    }

    private void chooseAuto() {
        final CharSequence[] labels = new CharSequence[AUTO_MINUTES.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = autoLabel(AUTO_MINUTES[i]);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle(tr("Как часто проверять", "Check frequency"));
        b.setItems(labels, (d, which) -> saveAutoInterval(AUTO_MINUTES[which]));
        showDialog(b.create());
    }

    private void saveAutoInterval(int minutes) {
        BadgesConfig.setAutoMinutes(minutes);
        update();
        if (ready()) {
            publish(tr("Интервал сохранён и опубликован", "Interval saved and published"));
        }
    }

    private String entrySubtitle(BadgesRepository.Entry e) {
        return e.badges.size() + ": " + badgeCaptions(e);
    }

    private String badgeCaptions(BadgesRepository.Entry e) {
        StringBuilder sb = new StringBuilder();
        for (BadgesRepository.Badge b : e.badges) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            SupporterBadge seal = SupporterBadge.parse(b.documentId, b.text);
            sb.append(seal == null ? (b.text.isEmpty() ? "—" : b.text)
                    : SupporterSheet.kindName(seal.kind) + " " + seal.label());
        }
        return sb.toString();
    }

    private CharSequence dashboardRecipient(long id) {
        if (id < 0) {
            TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-id);
            return chat != null ? chat.title : String.valueOf(id);
        }
        TLObject peer = MessagesController.getInstance(currentAccount).getUserOrChat(id);
        return peer instanceof TLRPC.User user ? UserObject.getUserName(user) : String.valueOf(id);
    }

    private CharSequence userTitle(long id) {
        if (id < 0) {
            TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-id);
            return (chat != null ? chat.title + " " : "") + "(" + tr("канал", "channel") + " " + (-id) + ")";
        }
        TLObject obj = MessagesController.getInstance(currentAccount).getUserOrChat(id);
        if (obj instanceof TLRPC.User) {
            return UserObject.getUserName((TLRPC.User) obj) + " (" + id + ")";
        }
        return String.valueOf(id);
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (getParentActivity() == null || !canOpen(currentAccount)) {
            return;
        }
        if (item.id == ID_RESTRICTED_USER) {
            openAccessRestriction(item.dialogId);
            return;
        }
        if (item.id == ID_USER) {
            showRecipientMenu(item.dialogId);
            return;
        }
        runAction(item.id);
    }

    private void runAction(int id) {
        if (getParentActivity() == null || !canOpen(currentAccount)) return;
        switch (id) {
            case ID_CLIENT_ACCESS:
                editClientAccess();
                break;
            case ID_COPY_PUBLIC:
                AndroidUtilities.addToClipboard(BadgesConfig.localPublicKey());
                toast(true, tr("Публичный ключ скопирован", "Public key copied"));
                break;
            case ID_IMPORT:
                importKeys();
                break;
            case ID_REPO:
                prompt(tr("Репозиторий (владелец/название)", "Repository (owner/name)"), BadgesConfig.repo(), false, v -> {
                    BadgesConfig.setRepo(v.trim());
                    update();
                });
                break;
            case ID_PATH:
                prompt(tr("Путь к файлу", "File path"), BadgesConfig.path(), false, v -> {
                    BadgesConfig.setPath(v.trim());
                    update();
                });
                break;
            case ID_BRANCH:
                prompt(tr("Ветка", "Branch"), BadgesConfig.branch(), false, v -> {
                    BadgesConfig.setBranch(v.trim());
                    update();
                });
                break;
            case ID_TOKEN:
                prompt(tr("Токен GitHub", "GitHub token"), "", true, v -> {
                    BadgesConfig.setToken(v.trim());
                    update();
                });
                break;
            case ID_GIVE:
                giveBadge();
                break;
            case ID_AUTO:
                chooseAuto();
                break;
            case ID_PUSH:
                if (ready()) {
                    publish(tr("Список опубликован", "List published"));
                }
                break;
            case ID_REFRESH:
                long revision = BadgesRepository.INSTANCE.pendingRevision();
                if (revision < 0) {
                    reload(revision);
                } else {
                    AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
                    b.setTitle(tr("Есть неопубликованные изменения", "Unpublished changes"));
                    b.setMessage(tr("Повторить публикацию или заменить свои правки списком с сервера?",
                            "Retry publishing or replace your edits with the list from the server?"));
                    b.setPositiveButton(tr("Опубликовать", "Publish"), (d, w) -> {
                        if (ready() && revision == BadgesRepository.INSTANCE.pendingRevision()) {
                            publish(tr("Список опубликован", "List published"));
                        }
                    });
                    b.setNegativeButton(tr("Загрузить с сервера", "Reload from server"), (d, w) -> reload(revision));
                    showDialog(b.create());
                }
                break;
        }
    }

    private void reload(long revision) {
        if (isFinished || isFinishing() || getParentActivity() == null) return;
        BadgesRepository.INSTANCE.refreshCampaignClaims();
        BadgesRepository.INSTANCE.refresh(revision, (ok, message) -> {
            toast(ok, ok ? tr("Список обновлён", "List reloaded")
                    : tr("Не удалось обновить: ", "Reload failed: ") + message);
            update();
        });
    }

    // ------------------------------------------------------------------ ключи

    private void importKeys() {
        prompt(tr("Публичный ключ (Base64)", "Public key (Base64)"), "", false, pub ->
                prompt(tr("Приватный ключ (Base64)", "Private key (Base64)"), "", true, priv -> {
                    try {
                        if (!canOpen(currentAccount)) return;
                        String probe = "materialless:badge-owner-device";
                        if (!BadgesConfig.OWNER_PUBLIC_KEY.equals(pub.trim()) ||
                                !BadgesCrypto.verify(BadgesConfig.OWNER_PUBLIC_KEY, probe, BadgesCrypto.sign(priv, probe))) {
                            toast(false, tr("Это не ключ каталога бейджей", "This is not the badge catalogue key"));
                            return;
                        }
                        BadgesConfig.setKeys(pub.trim(), priv.trim());
                        toast(true, tr("Ключи импортированы", "Keys imported"));
                    } catch (Throwable t) {
                        toast(false, tr("Неверный формат ключей", "Invalid key format"));
                    }
                    update();
                }));
    }

    // ------------------------------------------------------------------ выдача

    private boolean ready() {
        if (isFinished || isFinishing() || getParentActivity() == null) return false;
        if (!BadgesConfig.hasOfficialSigningKey()) {
            toast(false, tr("Импортируй ключ каталога бейджей", "Import the badge catalogue key"));
            return false;
        }
        if (BadgesConfig.repo().isEmpty() || BadgesConfig.token().isEmpty()) {
            toast(false, tr("Укажи репозиторий и токен GitHub", "Set the repository and the GitHub token"));
            return false;
        }
        return true;
    }

    private void editClientAccess() {
        if (!ready()) return;
        if (!BadgesConfig.canPublishClientAccess()) {
            toast(false, tr("Нужны ключ владельца и настройки общего каталога",
                    "The owner's key and shared catalog settings are required"));
            return;
        }
        final Context context = getParentActivity();
        final int account = currentAccount;
        final long operator = getUserConfig().getClientUserId();
        String title = tr("Telegram ID пользователя", "Telegram user ID");
        if (!materialDashboard) {
            prompt(title, "", false, input -> {
                if (context != getParentActivity() || account != currentAccount
                        || operator != getUserConfig().getClientUserId()) return;
                long userId = parseClientAccessId(input);
                if (!BadgesRepository.validClientUserId(userId)) {
                    toast(false, tr("Введи числовой Telegram ID", "Enter a numeric Telegram ID"));
                } else if (userId == operator) {
                    toast(false, tr("Выбери другой аккаунт", "Select another account"));
                } else {
                    confirmClientAccess(userId);
                }
            });
            return;
        }
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, getResourceProvider(), title, true);
        ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
        EditTextBoldCursor input = new EditTextBoldCursor(sheet.getContext());
        input.setTextColor(colors.text);
        input.setHintTextColor(colors.secondary);
        input.setCursorColor(colors.primary);
        input.setTextSize(17);
        input.setHint(tr("Числовой Telegram ID", "Numeric Telegram ID"));
        input.setContentDescription(title);
        input.setSingleLine(true);
        // A numeric keyboard must not strip/truncate a pasted ID into another valid account.
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        input.setMinHeight(dp(56));
        input.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable field = ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .05f), 20, 20);
        field.setStroke(dp(1), colors.outline);
        input.setBackground(field);
        input.setOnFocusChangeListener((v, focused) -> field.setStroke(dp(focused ? 2 : 1), focused ? colors.primary : colors.outline));
        sheet.addContentView(input);
        String guidance = tr("Введи ID аккаунта, чтобы управлять его доступом к materialless.",
                "Enter the account ID to manage its access to materialless.");
        TextView hint = ExpressiveStyle.label(sheet.getContext(), guidance, 14, colors.secondary, false);
        hint.setPaddingRelative(dp(4), 0, dp(4), dp(4));
        sheet.addContentView(hint);
        final long[] selected = {0};
        TextView next = sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Далее", "Next"), false, () -> {
            if (context != getParentActivity() || account != currentAccount || operator != getUserConfig().getClientUserId()
                    || !ready() || !BadgesConfig.canPublishClientAccess()) return;
            long userId = parseClientAccessId(input.getText().toString());
            if (!BadgesRepository.validClientUserId(userId) || userId == operator) return;
            selected[0] = userId;
            AndroidUtilities.hideKeyboard(input);
        });
        Runnable updateInput = () -> {
            String value = input.getText().toString().trim();
            long userId = parseClientAccessId(value);
            boolean valid = BadgesRepository.validClientUserId(userId) && userId != operator;
            String message = value.isEmpty() || valid ? guidance : userId == operator
                    ? tr("Выбери другой аккаунт", "Select another account")
                    : tr("Введи числовой Telegram ID", "Enter a numeric Telegram ID");
            hint.setText(message);
            hint.setTextColor(value.isEmpty() || valid ? colors.secondary : getThemedColor(Theme.key_text_RedRegular));
            next.setEnabled(valid);
            next.setAlpha(valid ? 1f : .45f);
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { updateInput.run(); }
        });
        input.setOnEditorActionListener((v, id, event) -> {
            if (id != EditorInfo.IME_ACTION_NEXT) return false;
            if (next.isEnabled()) next.performClick();
            return true;
        });
        updateInput.run();
        // Wait until the keyboard and first sheet are dismissed; cancellation never advances.
        showDialog(sheet, d -> {
            AndroidUtilities.hideKeyboard(input);
            if (selected[0] == 0) return;
            AndroidUtilities.runOnUIThread(() -> {
                if (context == getParentActivity() && account == currentAccount && operator == getUserConfig().getClientUserId()
                        && ready() && BadgesConfig.canPublishClientAccess()) confirmClientAccess(selected[0]);
            });
        });
    }

    private static long parseClientAccessId(String input) {
        try {
            return Long.parseLong(input.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private void confirmClientAccess(long userId) {
        if (!ready() || !BadgesConfig.canPublishClientAccess()
                || !BadgesRepository.validClientUserId(userId) || userId == getUserConfig().getClientUserId()) return;
        final Context context = getParentActivity();
        final int account = currentAccount;
        final long operator = getUserConfig().getClientUserId();
        BadgesRepository repository = BadgesRepository.INSTANCE;
        boolean deny = !repository.hasClientAccessRestriction(userId);
        String action = deny ? tr("Ограничить доступ", "Restrict access") : tr("Вернуть доступ", "Restore access");
        String description = deny
                ? tr("ID будет записан в публичный каталог ограничений materialless.",
                        "This ID will be recorded in the public materialless access catalog.")
                : tr("ID будет удалён из публичного каталога ограничений materialless.",
                        "This ID will be removed from the public materialless access catalog.");
        Runnable confirm = () -> {
            if (context != getParentActivity() || account != currentAccount || operator != getUserConfig().getClientUserId()
                    || !ready() || !BadgesConfig.canPublishClientAccess() || userId == getUserConfig().getClientUserId()) return;
            if (repository.hasClientAccessRestriction(userId) == deny) {
                toast(false, tr("Список изменился. Выбери пользователя ещё раз.", "The list changed. Select the user again."));
                update();
                return;
            }
            repository.setClientAccessDenied(userId, deny);
            publish(tr("Доступ обновлён", "Access updated"));
        };
        if (materialDashboard) {
            ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, getResourceProvider(), action);
            ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
            TextView target = ExpressiveStyle.label(sheet.getContext(), userTitle(userId), 17, colors.text, true);
            target.setPaddingRelative(dp(16), dp(16), dp(16), dp(16));
            target.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 24, 24));
            sheet.addContentView(target);
            TextView message = ExpressiveStyle.label(sheet.getContext(), description + "\n\n" +
                    tr("Изменение действует только в materialless, не в Telegram.",
                            "This change applies only to materialless, not Telegram."), 14, colors.secondary, false);
            message.setPaddingRelative(dp(4), dp(4), dp(4), dp(4));
            sheet.addContentView(message);
            sheet.addConfirmationButtons(tr("Отмена", "Cancel"), action, deny, confirm);
            showDialog(sheet);
            return;
        }
        showDialog(new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(action)
                .setMessage(deny ? description + "\n\n" + userTitle(userId) : userTitle(userId))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(action, (dialog, which) -> confirm.run()).create());
    }

    private void giveBadge() {
        if (!ready()) {
            return;
        }
        prompt(tr("ID или @username пользователя, канала, группы", "ID or @username of a user, channel or group"), "", false, input -> {
            long id = resolveUser(input.trim());
            if (id == 0) {
                toast(false, tr("Не нашёл. Введи числовой ID (для канала с минусом, можно -100…) или @username, который клиент уже видел.",
                        "Not found. Enter a numeric ID (with a minus for a channel, -100… works too) or a @username the client has already seen."));
                return;
            }
            if (BadgesRepository.validClientUserId(id) && BadgesConfig.canPublishClientAccess()) {
                BadgeGrant.show(this, id);
                return;
            }
            BadgesRepository.Entry existing = BadgesRepository.INSTANCE.get(id);
            if (existing != null && BadgesRepository.legacyBadgeCount(existing) >= BadgesRepository.MAX_BADGES) {
                toast(false, tr("У пользователя уже 3 бейджа. Забери один или замени.",
                        "The user already has 3 badges. Revoke or replace one."));
                return;
            }
            addBadgeTo(id);
        });
    }

    /** Выбор эмодзи и подписи, затем добавление ещё одного бейджа (максимум три на человека). */
    private void addBadgeTo(long id) {
        BadgePicker.show(this, userTitle(id), 0, "", (documentId, text) -> {
            if (!ready()) return;
            if (!BadgesRepository.INSTANCE.addBadge(id, documentId, text)) {
                toast(false, tr("У пользователя уже 3 бейджа", "The user already has 3 badges"));
                return;
            }
            publish(tr("Бейдж выдан", "Badge issued"));
        });
    }

    private long resolveUser(String input) {
        if (input.isEmpty()) {
            return 0;
        }
        try {
            if (input.startsWith("@")) {
                TLObject obj = MessagesController.getInstance(currentAccount).getUserOrChat(input.substring(1));
                if (obj instanceof TLRPC.User) {
                    return ((TLRPC.User) obj).id;
                }
                // канал или группа хранятся с минусом
                return obj instanceof TLRPC.Chat ? -((TLRPC.Chat) obj).id : 0;
            }
            long id = Long.parseLong(input);
            if (id < 0) {
                long chatId = -id;
                if (chatId > 1000000000000L) {
                    chatId -= 1000000000000L; // формат -100XXXXXXXXXX
                }
                return chatId > 0 ? -chatId : 0;
            }
            return id;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void showRecipientMenu(long id) {
        if (isFinished || getParentActivity() == null || !canOpen(currentAccount)) return;
        BadgesRepository.Entry manual = BadgesRepository.INSTANCE.get(id);
        if (manual != null) showEntryMenu(manual);
        else if (BadgesRepository.INSTANCE.adminCampaignTree(id) != null) showCampaignTree(id, true);
        else update();
    }

    private void showCampaignTree(long id, boolean canAdd) {
        if (isFinished || getParentActivity() == null) return;
        SupporterBadge tree = BadgesRepository.INSTANCE.adminCampaignTree(id);
        if (tree == null) { update(); return; }
        Context context = getParentActivity();
        String title = SupporterSheet.kindName(tree.kind) + " " + tree.label();
        String message = tr("Получено в новогодней акции. Подтверждено подписью акции; печать не редактируется и не отзывается из каталога бейджей.",
                "Claimed in the New Year event. Verified by the event signature; this seal cannot be edited or revoked from the badge catalogue.");
        String close = tr("Закрыть", "Close");
        String add = tr("Добавить бейдж", "Add a badge");
        boolean allowAdd = canAdd && BadgesConfig.hasOfficialSigningKey();
        if (materialDashboard) {
            ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, getResourceProvider(), null);
            ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            header.setPaddingRelative(dp(12), dp(12), dp(16), dp(12));
            header.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 24, 24));
            ImageView art = new ImageView(context);
            art.setImageResource(R.drawable.materialless_badge_tree);
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(dp(72), dp(72));
            artParams.setMarginEnd(dp(12));
            header.addView(art, artParams);
            TextView heading = ExpressiveStyle.label(context, title, 22, colors.text, true);
            header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));
            sheet.addContentView(header);
            TextView body = ExpressiveStyle.label(context, message, 16, colors.text, false);
            body.setPaddingRelative(dp(4), dp(8), dp(4), dp(12));
            sheet.addContentView(body);
            sheet.prioritizeContentScrolling();

            if (!allowAdd) {
                sheet.addCenteredChoice(close, true, false, null);
                showDialog(sheet);
                return;
            }
            int account = currentAccount;
            long operator = getUserConfig().getClientUserId();
            boolean[] selected = {false};
            sheet.addConfirmationButtons(close, add, false, () -> selected[0] = true);
            // The new badge picker belongs to the same recipient and operator, after this sheet closes.
            showDialog(sheet, d -> {
                if (!selected[0]) return;
                AndroidUtilities.runOnUIThread(() -> {
                    if (context == getParentActivity() && account == currentAccount
                            && operator == getUserConfig().getClientUserId() && ready()
                            && tree.equals(BadgesRepository.INSTANCE.adminCampaignTree(id))) addBadgeTo(id);
                });
            });
            return;
        }
        AlertDialog.Builder info = new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(close, null);
        if (allowAdd) info.setNeutralButton(add, (d, w) -> addBadgeTo(id));
        showDialog(info.create());
    }

    private void showEntryMenu(BadgesRepository.Entry e) {
        final ArrayList<CharSequence> labels = new ArrayList<>();
        final boolean canAdd = BadgesRepository.legacyBadgeCount(e) < BadgesRepository.MAX_BADGES;
        if (canAdd) {
            labels.add(tr("Добавить бейдж", "Add a badge"));
        }
        final ArrayList<Integer> badgeIndexes = new ArrayList<>();
        for (int i = 0; i < e.badges.size(); i++) {
            BadgesRepository.Badge badge = e.badges.get(i);
            if (!BadgesRepository.isAvailableBadge(badge)) continue;
            badgeIndexes.add(i);
            labels.add(BadgePicker.entryLabel(badge, i));
        }
        final SupporterBadge campaign = BadgesRepository.INSTANCE.adminCampaignTree(e.id);
        final int campaignIndex = campaign == null ? -1 : labels.size();
        if (campaign != null) labels.add(SupporterSheet.kindName(campaign.kind) + " " + campaign.label() + "\n" + tr("Акция · не отзывается", "Event · not revocable"));
        final int revokeSealsIndex = BadgesRepository.INSTANCE.revocableSeals(e).isEmpty() ? -1 : labels.size();
        if (revokeSealsIndex >= 0) labels.add(tr("Забрать все печати", "Revoke all seals"));
        final int revokeBadgesIndex = e.badges.stream().anyMatch(badge -> !SupporterBadge.reserved(badge.documentId, badge.text)) ? labels.size() : -1;
        if (revokeBadgesIndex >= 0) labels.add(tr("Забрать все обычные бейджи", "Revoke all ordinary badges"));
        BadgePicker.showBadgeListActions(this, userTitle(e.id), labels.toArray(new CharSequence[0]), canAdd, e, campaign, which -> {
            if (which == campaignIndex) {
                showCampaignTree(e.id, false);
                return;
            }
            if (!ready()) {
                return;
            }
            int index = which - (canAdd ? 1 : 0);
            if (canAdd && which == 0) {
                addBadgeTo(e.id);
            } else if (which == revokeSealsIndex) {
                BulkSealRevoke.show(this, e);
            } else if (which == revokeBadgesIndex) {
                if (changed(BadgesRepository.INSTANCE.removeAllOrdinaryBadges(e))) publish(tr("Бейджи забраны", "Badges revoked"));
            } else {
                showBadgeMenu(e, badgeIndexes.get(index));
            }
        });
    }

    private boolean changed(boolean applied) {
        if (!applied) {
            toast(false, tr("Список изменился. Выбери бейдж ещё раз.", "The list changed. Select the badge again."));
            update();
        }
        return applied;
    }

    private void showBadgeMenu(BadgesRepository.Entry e, int index) {
        if (e == null || index < 0 || index >= e.badges.size()) {
            return;
        }
        final BadgesRepository.Badge badge = e.badges.get(index);
        if (app.exteraless.badges.SupporterBadge.reserved(badge.documentId, badge.text)) {
            BadgePicker.showActions(this, BadgePicker.entryLabel(badge, index), new CharSequence[]{tr("Забрать печать", "Revoke seal")}, which -> {
                if (ready()) BulkSealRevoke.showSingle(this, e, index);
            });
            return;
        }
        BadgePicker.showActions(this, tr("Бейдж ", "Badge ") + (index + 1), new CharSequence[]{
                tr("Сменить эмодзи", "Change emoji"),
                tr("Изменить подпись", "Edit text"),
                tr("Забрать этот бейдж", "Revoke this badge")
        }, which -> {
            if (!ready()) {
                return;
            }
            if (which == 0) {
                BadgePicker.show(this, userTitle(e.id), badge.documentId, badge.text, (doc, text) -> {
                    if (ready() && changed(BadgesRepository.INSTANCE.setBadge(e, index, doc, text))) {
                        publish(tr("Бейдж обновлён", "Badge updated"));
                    }
                });
            } else if (which == 1) {
                prompt(tr("Подпись бейджа", "Badge text"), badge.text, false, text -> {
                    if (ready() && changed(BadgesRepository.INSTANCE.setBadge(e, index, badge.documentId, text))) {
                        publish(tr("Бейдж обновлён", "Badge updated"));
                    }
                });
            } else {
                if (changed(BadgesRepository.INSTANCE.removeBadge(e, index))) publish(tr("Бейдж забран", "Badge revoked"));
            }
        });
    }

    private void publish(String successText) {
        BadgesRepository.INSTANCE.publish((ok, message) -> {
            toast(ok, ok ? successText : tr("Не удалось опубликовать: ", "Publish failed: ") + message);
            update();
        });
        update();
    }

    // ------------------------------------------------------------------ ввод и выбор эмодзи

    private void prompt(String title, String initial, boolean secret, Utilities.Callback<String> onDone) {
        final Context context = getParentActivity();
        if (context == null || isFinished || isFinishing()) return;
        EditText edit = new EditText(context);
        edit.setText(initial);
        edit.setSingleLine(true);
        edit.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        edit.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT);
        FrameLayout frame = new FrameLayout(context);
        frame.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER, 24, 0, 24, 0));
        AlertDialog.Builder b = new AlertDialog.Builder(context);
        b.setTitle(title);
        b.setView(frame);
        b.setPositiveButton("OK", (d, w) -> {
            if (!isFinished && !isFinishing() && context == getParentActivity()) onDone.run(edit.getText().toString());
        });
        b.setNegativeButton(context.getString(R.string.Cancel), null);
        showDialog(b.create());
    }

    private void toast(boolean ok, String text) {
        if (isFinished || isFinishing() || getParentActivity() == null) return;
        BulletinFactory factory = BulletinFactory.of(this);
        if (factory != null) {
            factory.createSimpleBulletin(ok ? R.raw.done : R.raw.error, text).show();
        }
    }
}
