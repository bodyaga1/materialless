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
        SupporterBadge badge = self == null || self.scam || self.fake
                ? null : BadgesRepository.INSTANCE.supporterOf(self.id);
        show(fragment, self, badge);
    }

    public static void show(BaseFragment fragment, TLRPC.User user, SupporterBadge badge) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()
                || fragment.getParentActivity() == null) return;
        if (badge != null && (user == null || !badge.equals(BadgesRepository.INSTANCE.supporterOf(user.id)))) return;
        fragment.showDialog(new SupporterSheet(fragment, user, badge));
    }

    private SupporterSheet(BaseFragment fragment, TLRPC.User user, SupporterBadge badge) {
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
                if (badge != null && user != null && !Objects.equals(badge, BadgesRepository.INSTANCE.supporterOf(user.id))) dismiss();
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

        SupporterSealView seal = new SupporterSealView(context, badge, fragment.getResourceProvider());
        int height = Math.min(244, Math.max(164, (int) (org.telegram.messenger.AndroidUtilities.displaySize.y /
                org.telegram.messenger.AndroidUtilities.density * .29f)));
        content.addView(seal, LayoutHelper.createLinear(-1, height));
        TextView hint = centered(context, tr("Проведи пальцем, чтобы вращать", "Drag to rotate"), 12, style.secondary, false);
        content.addView(hint, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 12));

        TextView serial = centered(context, badge == null ? tr("Печать materialless", "materialless seal")
                : tr("Печать ", "Seal ") + badge.label(), 16, ExpressiveStyle.ink(style.primary), true);
        serial.setBackground(ExpressiveStyle.shape(style.primary, 40, 40));
        serial.setPadding(dp(18), dp(8), dp(18), dp(8));
        LinearLayout.LayoutParams pill = LayoutHelper.createLinear(-2, -2, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14);
        content.addView(serial, pill);

        String title = badge == null ? tr("Поддержи materialless", "Support materialless")
                : tr(UserObject.getUserName(user) + " поддерживает materialless",
                     UserObject.getUserName(user) + " supports materialless");
        TextView heading = centered(context, title, 26, style.text, true);
        content.addView(heading, LayoutHelper.createLinear(-1, -2, 4, 0, 4, 8));

        if (badge != null) {
            String date = badge.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
            content.addView(centered(context, tr("Поддерживает с ", "Supporting since ") + date, 14, style.secondary, false),
                    LayoutHelper.createLinear(-1, -2, 0, 0, 0, 14));
        }
        TextView subtitle = centered(context, tr("Значок поддержки проекта", "A badge of support"), 17, style.text, true);
        content.addView(subtitle, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 12));
        perk(content, R.drawable.msg_emoji_gem, tr("Номерная печать", "Numbered seal"),
                tr("Персональный значок рядом с именем, видимый в materialless.", "A personal badge beside your name, visible in materialless."), true, false);
        perk(content, R.drawable.msg_palette, tr("Объёмный дизайн", "Three-dimensional design"),
                tr("Вращай фирменную печать и рассматривай её с любой стороны.", "Rotate the signature seal to see it from every side."), false, false);
        perk(content, R.drawable.msg_info, tr("Поддержка разработки", "Support development"),
                tr("Печать отмечает твой вклад в развитие клиента.", "The seal recognizes your contribution to the client."), false, true);

        TextView action = centered(context, tr("Поддержать проект", "Support the project"), 16, ExpressiveStyle.ink(style.primary), true);
        action.setMinimumHeight(dp(54));
        action.setPadding(dp(12), dp(12), dp(12), dp(12));
        action.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(style.primary, 40, 40), ExpressiveStyle.ink(style.primary)));
        final int account = fragment.getCurrentAccount();
        action.setOnClickListener(v -> {
            if (isDismissed() || fragment.isFinished || fragment.isRemovingFromStack() || fragment.getCurrentAccount() != account) return;
            dismiss();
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
