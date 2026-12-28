package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.badges.BadgesConfig;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.badges.BadgesCrypto;
import app.exteraless.badges.BadgePicker;
import app.exteraless.badges.BadgesRepository;
import app.exteraless.features.BuiltInFeatures;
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
    /** Варианты автообновления для всех пользователей, минуты (0 = только при запуске приложения). */
    private static final int[] AUTO_MINUTES = {1, 5, 15, 30, 60, 360, 1440, 0};
    private static final int ID_USER = 1_000_000;

    private UniversalRecyclerView listView;
    private boolean materialDashboard;
    private int dashboardCanvas, dashboardSurface, dashboardAccent, dashboardText, dashboardSecondary;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    public static boolean canOpen(int account) {
        return BadgesConfig.hasOfficialSigningKey() || SharedLocalPremium.canAdministerBadges(account);
    }

    @Override
    public boolean onFragmentCreate() {
        return canOpen(currentAccount) && super.onFragmentCreate();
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
        BadgesRepository.INSTANCE.refresh((ok, message) -> update());
        return fragmentView;
    }

    private boolean updateDashboardColors() {
        ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
        int canvas = getThemedColor(Theme.key_windowBackgroundGray);
        boolean changed = dashboardCanvas != canvas || dashboardSurface != colors.surface || dashboardAccent != colors.primary
                || dashboardText != colors.text || dashboardSecondary != colors.secondary;
        dashboardCanvas = canvas;
        dashboardSurface = colors.surface;
        dashboardAccent = colors.primary;
        dashboardText = colors.text;
        dashboardSecondary = colors.secondary;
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
            items.add(UItem.asButton(ID_CLIENT_ACCESS, tr("Доступ к materialless", "materialless access")));
        }
        items.add(UItem.asHeader(tr("Выданные бейджи", "Issued badges")));
        items.add(UItem.asButton(ID_GIVE, R.drawable.msg_add, tr("Выдать бейдж", "Give a badge")));
        for (BadgesRepository.Entry e : BadgesRepository.INSTANCE.list()) {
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
        final boolean owner = BadgesConfig.hasOfficialSigningKey();
        LinearLayout keyCard = dashboardColumn(context);
        final int keySurface = ExpressiveStyle.mix(dashboardSurface, dashboardAccent, .21f);
        keyCard.setBackground(ExpressiveStyle.shape(keySurface, 24, 24));
        keyCard.setPadding(dp(13), dp(14), dp(13), dp(12));
        keyCard.addView(dashboardTile(context, R.drawable.baseline_vpn_key_24, tr("Ключ подписи", "Signing key"),
                owner ? tr("Приватный ключ только на этом устройстве", "Private key stored on this device")
                        : tr("Ключ ещё не добавлен", "No key configured"), false, null));
        LinearLayout controls = new LinearLayout(context);
        keyControl(controls, R.drawable.msg_copy, tr("Копировать", "Copy"), ID_COPY_PUBLIC, false, owner);
        keyControl(controls, R.drawable.msg_download, tr("Импорт", "Import"), ID_IMPORT, true, true);
        keyCard.addView(controls, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        addDashboardRow(items, ID_IMPORT, keyCard, 10, 14);

        addDashboardSection(items, context, -421, "GitHub", null);
        addDashboardRow(items, ID_REPO, dashboardTile(context, R.drawable.github_logo_white, BadgesConfig.repo().isEmpty()
                        ? tr("не задан", "not set") : BadgesConfig.repo(), tr("Репозиторий", "Repository"), true,
                () -> runAction(ID_REPO)), 0, 7);
        LinearLayout fileBranch = new LinearLayout(context);
        addSideTile(fileBranch, dashboardTile(context, 0, BadgesConfig.path(), tr("Файл", "File"), true, () -> runAction(ID_PATH)), 0);
        addSideTile(fileBranch, dashboardTile(context, 0, BadgesConfig.branch(), tr("Ветка", "Branch"), true, () -> runAction(ID_BRANCH)), 7);
        addDashboardRow(items, ID_PATH, fileBranch, 0, 7);
        addDashboardRow(items, ID_TOKEN, dashboardTile(context, R.drawable.baseline_lock_24, mask(BadgesConfig.token()),
                tr("Токен · Contents: Read and write", "Token · Contents: Read and write"), true, () -> runAction(ID_TOKEN)), 0, 14);

        addDashboardSection(items, context, -422, tr("Обновление у пользователей", "Updates for users"), null);
        LinearLayout schedule = dashboardColumn(context);
        schedule.setPadding(dp(13), dp(10), dp(13), dp(12));
        schedule.setBackground(ExpressiveStyle.shape(dashboardSurface, 24, 24));
        final int minutes = BadgesConfig.autoMinutes();
        LinearLayout stepper = new LinearLayout(context);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        stepper.addView(intervalStep(context, "−", tr("Проверять чаще", "Check more often"), -1));
        LinearLayout interval = dashboardColumn(context);
        TextView value = ExpressiveStyle.label(context, minutes > 0 ? Integer.toString(minutes) : tr("Запуск", "Startup"), 34, dashboardText, true);
        value.setGravity(Gravity.CENTER);
        interval.addView(value);
        TextView unit = ExpressiveStyle.label(context, minutes > 0
                ? tr("минут между проверками", "minutes between checks") : tr("проверка при запуске", "check when the app starts"),
                13, dashboardSecondary, false);
        unit.setGravity(Gravity.CENTER);
        interval.addView(unit);
        interval.setContentDescription(autoLabel(minutes));
        interval.setOnClickListener(v -> chooseAuto());
        stepper.addView(interval, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        stepper.addView(intervalStep(context, "+", tr("Проверять реже", "Check less often"), 1));
        schedule.addView(stepper);
        TextView push = dashboardButton(context, tr("Обновить у всех сейчас", "Update everyone now"), dashboardAccent);
        push.setOnClickListener(v -> runAction(ID_PUSH));
        schedule.addView(push, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46, 0, 12, 0, 0));
        addDashboardRow(items, ID_AUTO, schedule, 0, 14);

        if (owner) {
            addDashboardRow(items, ID_CLIENT_ACCESS, dashboardTile(context, R.drawable.baseline_vpn_key_24,
                    tr("Доступ к materialless", "materialless access"), tr("По Telegram ID", "By Telegram ID"),
                    true, () -> runAction(ID_CLIENT_ACCESS)), 0, 14);
        }
        var entries = BadgesRepository.INSTANCE.list();
        addDashboardSection(items, context, -423, tr("Выданные бейджи", "Issued badges"), Integer.toString(entries.size()));
        for (BadgesRepository.Entry entry : entries) {
            LinearLayout row = dashboardTile(context, 0, dashboardRecipient(entry.id), badgeCaptions(entry), false, () -> {
                BadgesRepository.Entry current = BadgesRepository.INSTANCE.get(entry.id);
                if (current != null) showEntryMenu(current);
                else update();
            });
            row.addView(new BadgeCountView(context, entry.badges.size()), 0, LayoutHelper.createLinear(44, 44));
            UItem item = addDashboardRow(items, ID_USER, row, 0, 7);
            item.dialogId = entry.id;
        }
        TextView give = dashboardButton(context, tr("+  Выдать бейдж", "+  Give a badge"), dashboardAccent);
        give.setPadding(dp(18), 0, dp(18), 0);
        give.setOnClickListener(v -> runAction(ID_GIVE));
        FrameLayout giveRow = new FrameLayout(context);
        giveRow.addView(give, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 52, Gravity.END));
        addDashboardRow(items, ID_GIVE, giveRow, 5, 10);
        TextView note = ExpressiveStyle.label(context, tr(
                "Изменения публикуются сразу. Бейдж появится у пользователя при следующей проверке списка.",
                "Changes are published immediately. The badge appears for the recipient on their next check."),
                14, dashboardSecondary, false);
        addDashboardRow(items, -424, note, 2, 16);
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
        control.addView(image, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
        TextView caption = ExpressiveStyle.label(row.getContext(), label, 12, dashboardText, false);
        caption.setGravity(Gravity.CENTER);
        control.addView(caption, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));
        control.setAlpha(enabled ? 1f : .45f);
        addSideTile(row, control, primary ? 0 : 7);
    }

    private TextView dashboardButton(Context context, CharSequence label, int fill) {
        TextView button = ExpressiveStyle.label(context, label, 15, ExpressiveStyle.ink(fill), true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(ExpressiveStyle.button(fill, 20, 0));
        return button;
    }

    private TextView intervalStep(Context context, String glyph, String label, int direction) {
        TextView button = dashboardButton(context, glyph, ExpressiveStyle.mix(dashboardSurface, dashboardAccent, .12f));
        button.setLayoutParams(LayoutHelper.createLinear(40, 40));
        button.setContentDescription(label);
        button.setOnClickListener(v -> {
            final int minutes = BadgesConfig.autoMinutes();
            int current = 0;
            while (current < AUTO_MINUTES.length - 1 && AUTO_MINUTES[current] != minutes) current++;
            int next = Math.max(0, Math.min(AUTO_MINUTES.length - 1, current + direction));
            if (next != current) saveAutoInterval(AUTO_MINUTES[next]);
        });
        return button;
    }

    private final class BadgeCountView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ring = new RectF();
        private final int count;

        BadgeCountView(Context context, int count) {
            super(context);
            this.count = count;
            setContentDescription(count + "/" + BadgesRepository.MAX_BADGES);
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - dp(4);
            ring.set(cx - radius, cy - radius, cx + radius, cy + radius);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(ExpressiveStyle.mix(dashboardSurface, dashboardAccent, .20f));
            canvas.drawOval(ring, paint);
            paint.setColor(dashboardAccent);
            canvas.drawArc(ring, -90, 360f * count / BadgesRepository.MAX_BADGES, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(AndroidUtilities.bold());
            paint.setTextSize(dp(13));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(dashboardText);
            canvas.drawText(count + "/" + BadgesRepository.MAX_BADGES, cx, cy - (paint.ascent() + paint.descent()) / 2f, paint);
        }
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
        return e.badges.size() + "/" + BadgesRepository.MAX_BADGES + ": " + badgeCaptions(e);
    }

    private String badgeCaptions(BadgesRepository.Entry e) {
        StringBuilder sb = new StringBuilder();
        for (BadgesRepository.Badge b : e.badges) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(b.text.isEmpty() ? "—" : b.text);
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
        if (item.id == ID_USER) {
            BadgesRepository.Entry entry = BadgesRepository.INSTANCE.get(item.dialogId);
            if (entry != null) showEntryMenu(entry);
            else update();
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
        prompt(tr("Telegram ID пользователя", "Telegram user ID"), "", false, input -> {
            long userId;
            try {
                userId = Long.parseLong(input.trim());
            } catch (NumberFormatException e) {
                userId = 0;
            }
            if (!BadgesRepository.validClientUserId(userId)) {
                toast(false, tr("Введи числовой Telegram ID", "Enter a numeric Telegram ID"));
                return;
            }
            if (userId == getUserConfig().getClientUserId()) {
                toast(false, tr("Выбери другой аккаунт", "Select another account"));
                return;
            }
            confirmClientAccess(userId);
        });
    }

    private void confirmClientAccess(long userId) {
        BadgesRepository repository = BadgesRepository.INSTANCE;
        boolean deny = !repository.hasClientAccessRestriction(userId);
        String action = deny ? tr("Ограничить доступ", "Restrict access") : tr("Вернуть доступ", "Restore access");
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(action)
                .setMessage(deny
                        ? tr("ID будет записан в публичный каталог ограничений materialless.",
                                "This ID will be recorded in the public materialless access catalog.") + "\n\n" + userId
                        : Long.toString(userId))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(action, (dialog, which) -> {
                    if (!ready() || !BadgesConfig.canPublishClientAccess()) return;
                    repository.setClientAccessDenied(userId, deny);
                    publish(tr("Доступ обновлён", "Access updated"));
                }).create());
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
            BadgesRepository.Entry existing = BadgesRepository.INSTANCE.get(id);
            if (existing != null && existing.badges.size() >= BadgesRepository.MAX_BADGES) {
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

    private void showEntryMenu(BadgesRepository.Entry e) {
        final ArrayList<CharSequence> labels = new ArrayList<>();
        final boolean canAdd = e.badges.size() < BadgesRepository.MAX_BADGES;
        if (canAdd) {
            labels.add(tr("Добавить бейдж", "Add a badge"));
        }
        for (int i = 0; i < e.badges.size(); i++) {
            BadgesRepository.Badge badge = e.badges.get(i);
            labels.add(tr("Бейдж ", "Badge ") + (i + 1) + ": " + (badge.text.isEmpty() ? "—" : badge.text));
        }
        labels.add(tr("Забрать все бейджи", "Revoke all badges"));
        BadgePicker.showBadgeListActions(this, userTitle(e.id), labels.toArray(new CharSequence[0]), canAdd, which -> {
            if (!ready()) {
                return;
            }
            int index = which - (canAdd ? 1 : 0);
            if (canAdd && which == 0) {
                addBadgeTo(e.id);
            } else if (which == labels.size() - 1) {
                if (changed(BadgesRepository.INSTANCE.remove(e))) publish(tr("Бейджи забраны", "Badges revoked"));
            } else {
                showBadgeMenu(e, index);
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
            BadgePicker.showActions(this, badge.text, new CharSequence[]{tr("Забрать печать", "Revoke seal")}, which -> {
                if (ready() && changed(BadgesRepository.INSTANCE.removeBadge(e, index))) {
                    publish(tr("Печать забрана", "Seal revoked"));
                }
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
