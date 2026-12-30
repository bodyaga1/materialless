package app.exteraless.badges;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ExpressiveActionSheet;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.LayoutHelper;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Objects;

/** Full-bleed Materialless supporter detail, with a pinned action and scrollable details. */
public final class SupporterSheet extends BottomSheet {
    private final LinearLayout root;
    private final ExpressiveStyle style;

    public static void showSelf(BaseFragment fragment) {
        if (fragment == null) return;
        TLRPC.User self = UserConfig.getInstance(fragment.getCurrentAccount()).getCurrentUser();
        SupporterBadge badge = self == null || self.scam || self.fake || self.verified
                ? null : BadgesRepository.INSTANCE.supporterOf(self.id);
        show(fragment, self, badge);
    }

    public static void showOwned(BaseFragment fragment, long displayId) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()) return;
        TLRPC.User self = UserConfig.getInstance(fragment.getCurrentAccount()).getCurrentUser();
        if (self == null || self.scam || self.fake || self.verified) return;
        SupporterBadge badge = BadgesRepository.INSTANCE.collectibleOf(self.id, displayId);
        if (badge != null) show(fragment, self, badge);
    }

    public static String kindName(SupporterBadge.Kind kind) {
        return switch (kind) {
            case TREE -> tr("Новогоднее печенье 2027", "New Year Cookie 2027");
            case ORBIT -> tr("Орбита", "Orbit");
            case GUITAR_YUI -> tr("Гитара Юи", "Yui's guitar");
            case GUITAR_MIO -> tr("Бас Мио", "Mio's bass");
            case GUITAR_AZUSA -> tr("Гитара Адзусы", "Azusa's guitar");
            case PIONEER -> tr("Первопроходец", "Pioneer");
            case CLAUDE_ORANGE -> tr("Claude Orange", "Claude Orange");
            case SUPPORTER_SILVER -> tr("Серебряная печать поддержки", "Silver supporter seal");
            case SUPPORTER_GOLD -> tr("Золотая печать поддержки", "Gold supporter seal");
            case SUPPORTER_DIAMOND -> tr("Алмазная печать поддержки", "Diamond supporter seal");
            default -> tr("Печать materialless", "materialless seal");
        };
    }

    /** Preview the collection without falsely claiming ownership. */
    public static void showCollection(BaseFragment fragment) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()
                || fragment.getParentActivity() == null) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(fragment.getParentActivity(),
                fragment.getResourceProvider(), tr("Коллекционные печати", "Collectible seals"));
        sheet.addSubtitle(tr("Фирменные коллекционные печати materialless", "Signature materialless collectible seals"));
        Context context = fragment.getParentActivity();
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        final int account = fragment.getCurrentAccount();
        for (SupporterBadge.Kind kind : SupporterBadge.Kind.values()) {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(
                    ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 24, 24), colors.text));
            ImageView image = new ImageView(context);
            image.setImageBitmap(SupporterSealDrawable.artwork(context, kind));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(image, LayoutHelper.createLinear(66, 66));
            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setPaddingRelative(dp(14), 0, 0, 0);
            labels.addView(ExpressiveStyle.label(context, kindName(kind), 17, colors.text, true));
            labels.addView(ExpressiveStyle.label(context, kind == SupporterBadge.Kind.TREE
                    ? tr("Новогодняя серия", "New Year collection")
                    : kind == SupporterBadge.Kind.PIONEER ? tr("За раннее участие", "Early participation")
                    : kind.isGuitar() ? tr("Коллекция K-ON!", "K-ON! collection")
                    : kind == SupporterBadge.Kind.CLAUDE_ORANGE ? tr("Коллекционная печать", "Collectible seal")
                    : kind == SupporterBadge.Kind.ORBIT ? tr("Печать сообщества", "Community collectible")
                    : tr("Печать поддержки", "Supporter seal"), 14, colors.secondary, false));
            row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                sheet.dismiss();
                if (fragment.getCurrentAccount() == account) showKind(fragment, kind);
            });
            sheet.addContentView(row);
        }
        fragment.showDialog(sheet);
    }

    private static void showKind(BaseFragment fragment, SupporterBadge.Kind kind) {
        if (fragment.isFinished || fragment.isRemovingFromStack() || fragment.getParentActivity() == null) return;
        TLRPC.User self = UserConfig.getInstance(fragment.getCurrentAccount()).getCurrentUser();
        SupporterBadge badge = self == null || self.scam || self.fake || self.verified ? null
                : BadgesRepository.INSTANCE.collectibleOf(self.id, kind.displayId);
        show(fragment, self, badge, kind);
    }

    public static void show(BaseFragment fragment, TLRPC.User user, SupporterBadge badge) {
        show(fragment, user, badge, badge == null ? SupporterBadge.Kind.SUPPORTER : badge.kind);
    }

    private static void show(BaseFragment fragment, TLRPC.User user, SupporterBadge badge, SupporterBadge.Kind kind) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()
                || fragment.getParentActivity() == null) return;
        if (badge != null && (user == null || user.scam || user.fake || user.verified
                || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(user.id, kind.displayId)))) return;
        fragment.showDialog(new SupporterSheet(fragment, user, badge, kind, false));
    }

    static void showClaimed(BaseFragment fragment, TLRPC.User user, SupporterBadge badge) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack() || fragment.getParentActivity() == null
                || user == null || user.scam || user.fake || user.verified || badge == null
                || UserConfig.getInstance(fragment.getCurrentAccount()).getClientUserId() != user.id
                || badge.kind != SupporterBadge.Kind.TREE
                || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(user.id, badge.kind.displayId))) return;
        fragment.showDialog(new SupporterSheet(fragment, user, badge, badge.kind, true));
    }

    private SupporterSheet(BaseFragment fragment, TLRPC.User user, SupporterBadge badge, SupporterBadge.Kind kind, boolean claimed) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());
        Context context = getContext();
        style = new ExpressiveStyle(fragment.getResourceProvider());
        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        setCanDismissWithSwipe(false);
        fullWidth = true;
        occupyNavigationBar = true;
        drawNavigationBar = false;
        backgroundPaddingLeft = backgroundPaddingTop = 0;
        setDimBehindAlpha(0x99);
        setBackgroundColor(style.surface);
        setOverlayNavBarColor(style.surface);
        containerView = new FrameLayout(context);
        containerView.setBackground(ExpressiveStyle.shape(style.surface, 32, 0));

        root = new LinearLayout(context) {
            private final BadgesRepository.Listener listener = () -> {
                if (badge != null && user != null && !Objects.equals(badge, BadgesRepository.INSTANCE.collectibleOf(user.id, kind.displayId))) dismiss();
            };
            @Override protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                if (badge != null) BadgesRepository.INSTANCE.addListener(listener);
            }
            @Override protected void onDetachedFromWindow() {
                BadgesRepository.INSTANCE.removeListener(listener);
                super.onDetachedFromWindow();
            }
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? dp(690) : MeasureSpec.getSize(heightSpec);
                int height = Math.min(dp(690), Math.round(limit * .89f));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        View grip = new View(context);
        grip.setBackground(ExpressiveStyle.shape(style.outline, 4, 4));
        LinearLayout.LayoutParams gripParams = new LinearLayout.LayoutParams(dp(32), dp(4));
        gripParams.gravity = Gravity.CENTER_HORIZONTAL;
        gripParams.bottomMargin = dp(8);
        root.addView(grip, gripParams);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        SupporterSealView seal = new SupporterSealView(context, badge, kind, fragment.getResourceProvider());
        if (claimed) seal.setCelebration();
        int height = Math.min(244, Math.max(164, (int) (org.telegram.messenger.AndroidUtilities.displaySize.y /
                org.telegram.messenger.AndroidUtilities.density * .29f)));
        content.addView(seal, LayoutHelper.createLinear(-1, height));
        TextView hint = centered(context, tr("Проведи пальцем, чтобы вращать", "Drag to rotate"), 12, style.secondary, false);
        content.addView(hint, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 12));

        boolean supporter = kind == SupporterBadge.Kind.SUPPORTER || kind.isSupporterTier();
        TextView serial = centered(context, badge == null ? kindName(kind)
                : (kind == SupporterBadge.Kind.SUPPORTER ? tr("Печать ", "Seal ") : kindName(kind) + " ") + badge.label(),
                16, ExpressiveStyle.ink(style.primary), true);
        serial.setBackground(ExpressiveStyle.shape(style.primary, 40, 40));
        serial.setPadding(dp(18), dp(8), dp(18), dp(8));
        LinearLayout.LayoutParams pill = LayoutHelper.createLinear(-2, -2, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14);
        content.addView(serial, pill);

        String title = claimed ? tr("С Новым годом! Ёлочка твоя", "Happy New Year! The tree is yours")
                : supporter
                ? (badge == null ? tr("Поддержи materialless", "Support materialless")
                : tr(UserObject.getUserName(user) + " поддерживает materialless", UserObject.getUserName(user) + " supports materialless"))
                : badge == null ? tr("Предпросмотр коллекции", "Collection preview")
                : tr("В коллекции у " + UserObject.getUserName(user), UserObject.getUserName(user) + " owns this seal");
        TextView heading = centered(context, title, 26, style.text, true);
        content.addView(heading, LayoutHelper.createLinear(-1, -2, 4, 0, 4, 8));

        if (badge != null) {
            String date = badge.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
            content.addView(centered(context, (supporter ? tr("Поддерживает с ", "Supporting since ") :
                    tr("Получена ", "Received ")) + date, 14, style.secondary, false),
                    LayoutHelper.createLinear(-1, -2, 0, 0, 0, 14));
        }
        TextView subtitle = centered(context, supporter ? tr("Значок поддержки проекта", "A badge of support") :
                kind == SupporterBadge.Kind.TREE ? tr("Новогодняя серия 2027", "New Year 2027 collection") :
                        kind == SupporterBadge.Kind.PIONEER ? tr("За раннее участие", "Early participation") :
                        kind.isGuitar() ? tr("Коллекция K-ON!", "K-ON! collection") : kind == SupporterBadge.Kind.CLAUDE_ORANGE ? tr("Коллекционная печать", "Collectible seal") : tr("Печать сообщества", "Community collectible"), 17, style.text, true);
        content.addView(subtitle, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 12));
        perk(content, R.drawable.msg_emoji_gem, tr("Номерная печать", "Numbered seal"),
                tr("Персональный значок рядом с именем, видимый в materialless.", "A personal badge beside your name, visible in materialless."), true, false);
        perk(content, R.drawable.msg_palette, tr("Объёмный дизайн", "Three-dimensional design"),
                tr("Вращай фирменную печать и рассматривай её с любой стороны.", "Rotate the signature seal to see it from every side."), false, false);
        if (supporter) {
            perk(content, R.drawable.msg_info, tr("Поддержка разработки", "Support development"),
                    tr("Печать отмечает твой вклад в развитие клиента.", "The seal recognizes your contribution to the client."), false, true);
        } else {
            perk(content, R.drawable.msg_info, tr("Коллекционная серия", "Collectible series"),
                    kind == SupporterBadge.Kind.TREE
                            ? (NewYearClaims.configured()
                                ? tr("Бесплатная памятная печать. Выдача с 31 декабря по 14 января (UTC), владение навсегда.",
                                    "A free commemorative seal. Claim from December 31 to January 14 (UTC), keep it forever.")
                                : tr("Памятная печать к Новому году. Выдаётся командой проекта.", "A New Year commemorative seal, issued by the project team."))
                            : kind == SupporterBadge.Kind.PIONEER
                                ? tr("Персональная непередаваемая печать. Команда выдаёт её вручную после проверки датированного доказательства участия именно этого аккаунта в ранних версиях materialless по условиям проекта. Анонимная статистика и самоотчёт не подтверждают право на печать.", "A personal nontransferable seal. The team grants it manually after reviewing dated evidence of this account's participation in early materialless versions under the project's eligibility rules. Anonymous statistics and self-reports do not establish eligibility.")
                            : kind.isGuitar()
                                ? tr("Музыкальная коллекция, вдохновлённая K-ON! Выдаётся командой проекта.", "A musical collection inspired by K-ON!, issued by the project team.")
                                : kind == SupporterBadge.Kind.CLAUDE_ORANGE ? tr("Коллекционная печать Claude Orange. Выдаётся командой проекта.", "Claude Orange collectible, issued by the project team.")
                                : tr("Печать для тестировщиков и участников сообщества, выдаётся командой проекта.", "A seal for testers and community contributors, issued by the project team."), false, true);
        }

        TextView action = centered(context, supporter ? tr("Поддержать проект", "Support the project") : tr("Закрыть", "Close"), 16, ExpressiveStyle.ink(style.primary), true);
        action.setMinimumHeight(dp(54));
        action.setPadding(dp(12), dp(12), dp(12), dp(12));
        action.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(style.primary, 40, 40), ExpressiveStyle.ink(style.primary)));
        final int account = fragment.getCurrentAccount();
        action.setOnClickListener(v -> {
            if (isDismissed() || fragment.isFinished || fragment.isRemovingFromStack() || fragment.getCurrentAccount() != account) return;
            dismiss();
            if (!supporter) return;
            // The project already has this channel; never imply that an unconfigured payment is available.
            new AlertDialog.Builder(context, fragment.getResourceProvider())
                    .setTitle(tr("Поддержать materialless", "Support materialless"))
                    .setMessage(tr("Автоматическая покупка печати пока не подключена. Информация о запуске поддержки будет в канале проекта.",
                            "Automatic seal purchases are not available yet. Support launch information will be in the project channel."))
                    .setPositiveButton(tr("Открыть канал", "Open channel"), (d, w) -> {
                        if (!fragment.isFinished && !fragment.isRemovingFromStack() && fragment.getCurrentAccount() == account) {
                            MessagesController.getInstance(account).openByUserName("oppochatt", fragment, 1);
                        }
                    })
                    .setNegativeButton(org.telegram.messenger.LocaleController.getString(R.string.Cancel), null).show();
        });
        root.addView(action, LayoutHelper.createLinear(-1, -2, 0, 12, 0, 0));
        setCustomView(root);
    }

    @Override public int getLeftInset() { return 0; }
    @Override public int getRightInset() { return 0; }
    @Override protected void onInsetsChanged() {
        super.onInsetsChanged();
        if (root != null) root.setPadding(dp(16) + super.getLeftInset(), dp(12),
                dp(16) + super.getRightInset(), dp(12) + getSystemBottomInset());
    }

    private static TextView centered(Context context, CharSequence text, int sp, int color, boolean bold) {
        TextView label = ExpressiveStyle.label(context, text, sp, color, bold);
        label.setGravity(Gravity.CENTER);
        return label;
    }

    private void perk(LinearLayout content, int res, String title, String subtitle, boolean first, boolean last) {
        Context context = content.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(14), dp(14), dp(14), dp(14));
        row.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(style.surface, style.primary, .09f),
                first ? 24 : 5, last ? 24 : 5));
        ImageView icon = new ImageView(context);
        icon.setImageResource(res);
        int fill = style.pastel(0);
        icon.setColorFilter(ExpressiveStyle.ink(fill));
        icon.setBackground(ExpressiveStyle.shape(fill, 22, 22));
        icon.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.addView(icon, LayoutHelper.createLinear(44, 44));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(12), 0, 0, 0);
        labels.addView(ExpressiveStyle.label(context, title, 16, style.text, true));
        labels.addView(ExpressiveStyle.label(context, subtitle, 14, style.secondary, false),
                LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(row, LayoutHelper.createLinear(-1, -2, 0, first ? 0 : 3, 0, last ? 4 : 0));
    }
}
