package app.exteraless.badges;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.LayoutHelper;

import static org.telegram.messenger.AndroidUtilities.dp;

public final class BulkSealRevoke {
    private BulkSealRevoke() {}

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    public static void show(BaseFragment f, BadgesRepository.Entry shown) {
        show(f, shown, -1);
    }

    public static void showSingle(BaseFragment f, BadgesRepository.Entry shown, int index) {
        show(f, shown, index);
    }

    private static void show(BaseFragment f, BadgesRepository.Entry shown, int index) {
        if (f == null || shown == null || f.getParentActivity() == null) return;
        Context context = f.getParentActivity();
        int account = f.getCurrentAccount();
        long operator = UserConfig.getInstance(account).getClientUserId();
        if (!BadgeGrant.bulkContext(f, context, account, operator, shown.id)) return;
        BadgesRepository repo = BadgesRepository.INSTANCE;
        boolean single = index >= 0;
        SupporterBadge selected = single ? repo.revocableSeal(shown, index) : null;
        if (single && selected == null) {
            BadgeGrant.toast(f, false, tr("Печать не принадлежит исходному получателю, не опубликована или владение ещё не подтверждено.",
                    "This seal is no longer held by its original recipient, unpublished, or its ownership has not been verified."));
            return;
        }
        List<SupporterBadge> seals = single ? List.of(selected) : repo.revocableSeals(shown);
        if (seals.isEmpty()) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, f.getResourceProvider(),
                single ? tr("Забрать печать", "Revoke seal") : tr("Забрать все печати", "Revoke all seals"));
        ExpressiveStyle colors = new ExpressiveStyle(f.getResourceProvider());
        sheet.addSubtitle(BadgeGrant.title(f, shown.id) + " · Telegram ID " + shown.id);
        for (SupporterBadge seal : seals) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
            row.setBackground(ExpressiveStyle.shape(colors.surface, 20, 20));
            ImageView image = new ImageView(context);
            image.setImageBitmap(SupporterSealDrawable.thumbnail(context, seal.kind));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(image, LayoutHelper.createLinear(48, 48));
            TextView label = ExpressiveStyle.label(context, SupporterSheet.kindName(seal.kind) + " · " + seal.label(), 16, colors.text, true);
            label.setPaddingRelative(dp(12), 0, 0, 0);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            sheet.addContentView(row);
        }
        sheet.addContentView(ExpressiveStyle.label(context,
                tr("Будут отозваны только перечисленные печати из подписанного каталога. Обычные бейджи, подарки кампании, переданные печати и неопубликованные выдачи не затрагиваются.",
                   "Only the listed signed catalogue seals will be revoked. Ordinary badges, campaign gifts, transferred seals and unpublished grants are unaffected."),
                14, colors.secondary, false));
        CheckBox check = new CheckBox(context);
        check.setText(single ? tr("Подтверждаю отзыв этой печати", "I confirm revocation of this seal")
                : tr("Подтверждаю отзыв всех перечисленных печатей", "I confirm revocation of all listed seals"));
        check.setTextColor(colors.text);
        check.setTextSize(15);
        check.setButtonTintList(ColorStateList.valueOf(colors.primary));
        check.setMinHeight(dp(48));
        sheet.addContentView(check);
        TextView confirm = sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Забрать", "Revoke"), true, () -> {
            if (!check.isChecked() || !BadgeGrant.bulkContext(f, context, account, operator, shown.id)) return;
            if (single ? repo.removeSingleSeal(shown, index, selected) : repo.removeAllSeals(shown, seals)) {
                BadgeGrant.publish(f, single ? tr("Печать забрана", "Seal revoked") : tr("Печати забраны", "Seals revoked"));
            } else {
                BadgeGrant.toast(f, false, tr("Список печатей изменился. Открой меню ещё раз.", "Seals changed. Open the menu again."));
            }
        });
        confirm.setEnabled(false);
        confirm.setAlpha(.45f);
        check.setOnCheckedChangeListener((button, checked) -> {
            confirm.setEnabled(checked);
            confirm.setAlpha(checked ? 1f : .45f);
        });
        f.showDialog(sheet);
    }
}
