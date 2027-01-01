package app.exteraless.badges;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import static org.telegram.messenger.AndroidUtilities.dp;

/** Explicitly confirm an ordered batch of independent, unique seal numbers. */
final class BulkSealGrant {
    private final BaseFragment fragment;
    private final Context context;
    private final int account;
    private final long operator, target;
    private final BadgesRepository repo = BadgesRepository.INSTANCE;
    private final ExpressiveActionSheet sheet;
    private final ExpressiveStyle colors;
    private final ArrayList<NumberRow> rows = new ArrayList<>();
    private final CheckBoxCell approval;
    private CheckBoxCell evidence;
    private final TextView message, confirm;
    private final boolean explicitSelection;
    private final boolean blockedSelection;
    private List<SupporterBadge> staged;
    private boolean publishing;

    private record NumberRow(SupporterBadge.Kind kind, EditTextBoldCursor field, TextView error) {}

    static void show(BaseFragment f, Context context, int account, long operator, long id) {
        show(f, context, account, operator, id, null);
    }

    static void showSelected(BaseFragment f, Context context, int account, long operator, long id,
                             List<SupporterBadge.Kind> selected) {
        if (selected == null || selected.isEmpty()) return;
        show(f, context, account, operator, id, List.copyOf(selected));
    }

    private static void show(BaseFragment f, Context context, int account, long operator, long id,
                             List<SupporterBadge.Kind> selected) {
        if (!BadgeGrant.sameGrantContext(f, context, account, operator, id)) return;
        BulkSealGrant dialog = new BulkSealGrant(f, context, account, operator, id, selected);
        BadgesRepository.Listener listener = dialog::update;
        if (f.showDialog(dialog.sheet, d -> dialog.repo.removeListener(listener)) != null) {
            dialog.repo.addListener(listener);
            dialog.update();
        }
    }

    private static String tr(String ru, String en) { return FloatingDockConfig.tr(ru, en); }

    private BulkSealGrant(BaseFragment f, Context context, int account, long operator, long id,
                          List<SupporterBadge.Kind> selected) {
        fragment = f;
        this.context = context;
        this.account = account;
        this.operator = operator;
        target = id;
        explicitSelection = selected != null;
        colors = new ExpressiveStyle(f.getResourceProvider());
        sheet = new ExpressiveActionSheet(context, f.getResourceProvider(), explicitSelection
                ? tr("Выдать выбранные печати", "Issue selected seals") : tr("Выдать все печати", "Issue all seals"), true);
        sheet.prioritizeContentScrolling();
        sheet.addSubtitle(BadgeGrant.title(f, id) + " · Telegram ID " + id);
        sheet.addContentView(ExpressiveStyle.label(context, tr(
                "У каждого вида свой свободный номер. Можно изменить номера перед выдачей. Уже имеющиеся печати не заменяются.",
                "Each kind has its own available serial. Edit the numbers before issuing. Existing seals are not replaced."),
                14, colors.secondary, false));

        int free = BadgesRepository.MAX_BADGES - BadgesRepository.legacyBadgeCount(repo.get(id));
        ArrayList<String> skipped = new ArrayList<>();
        for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds()) {
            if (explicitSelection && !selected.contains(kind)) continue;
            int number = kind == SupporterBadge.Kind.TREE && NewYearClaims.configured()
                    ? 0 : repo.nextFreeSealNumber(kind);
            BadgesRepository.SealGrantStatus status = kind == SupporterBadge.Kind.TREE && NewYearClaims.configured() && id != operator
                    ? BadgesRepository.SealGrantStatus.CAMPAIGN_RESERVED : repo.checkBulkSealGrant(id, kind, number, account);
            if (status == BadgesRepository.SealGrantStatus.AVAILABLE && BadgesRepository.usesLegacySealSlot(kind)) {
                if (free <= 0) status = BadgesRepository.SealGrantStatus.NO_SLOT;
                else free--;
            }
            if (status != BadgesRepository.SealGrantStatus.AVAILABLE) {
                skipped.add(SupporterSheet.kindName(kind) + " — " + BadgeGrant.grantStatusMessage(status,
                        tr("Нет доступного номера.", "No available serial.")));
                continue;
            }
            NumberRow row = addNumberRow(kind, number);
            rows.add(row);
            if (kind == SupporterBadge.Kind.PIONEER) {
                evidence = checkbox(tr("Я лично проверил датированное доказательство раннего участия этого аккаунта.",
                        "I personally reviewed dated evidence of this account’s early participation."));
                row.field.setEnabled(false);
                evidence.setOnClickListener(v -> {
                    evidence.setChecked(!evidence.isChecked(), true);
                    row.field.setEnabled(evidence.isChecked());
                    invalidateConfirmation();
                });
            }
        }
        blockedSelection = explicitSelection && rows.size() != selected.size();
        if (target == operator && !rows.isEmpty()) {
            TextView useZero = ExpressiveStyle.label(context, tr("Поставить доступные номера #0000", "Use available #0000 serials"),
                    15, colors.primary, true);
            useZero.setGravity(Gravity.CENTER);
            useZero.setMinHeight(dp(48));
            useZero.setBackground(app.exteraless.appearance.PressMorph.Surface.flat(useZero,
                    ExpressiveStyle.mix(colors.surface, colors.primary, .09f), colors.primary, 13, 24));
            useZero.setOnClickListener(v -> {
                if (staged != null || publishing) return;
                for (NumberRow row : rows) {
                    if (repo.checkBulkSealGrant(target, row.kind, 0, account) == BadgesRepository.SealGrantStatus.AVAILABLE) {
                        row.field.setText("0");
                    }
                }
                invalidateConfirmation();
            });
            sheet.addContentView(useZero);
        }
        if (!skipped.isEmpty()) {
            sheet.addContentView(ExpressiveStyle.label(context,
                    tr("Не будут выданы:", "Will not be issued:") + "\n" + android.text.TextUtils.join("\n", skipped),
                    13, colors.secondary, false));
        }
        approval = checkbox(tr("Подтверждаю выдачу перечисленных печатей этому аккаунту.",
                "I confirm issuing the listed seals to this account."));
        message = ExpressiveStyle.label(context, "", 14, colors.secondary, false);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sheet.addContentView(message);
        confirm = sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Выдать", "Issue"), false, null);
        approval.setOnClickListener(v -> {
            approval.setChecked(!approval.isChecked(), true);
            update();
        });
        confirm.setOnClickListener(v -> submit());
        for (NumberRow row : rows) row.field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { invalidateConfirmation(); }
        });
        update();
    }

    private NumberRow addNumberRow(SupporterBadge.Kind kind, int number) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(56));
        row.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 20, 20));
        ImageView art = new ImageView(context);
        art.setImageBitmap(SupporterSealDrawable.thumbnail(context, kind));
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(art, LayoutHelper.createLinear(40, 40));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(8), 0, dp(8), 0);
        labels.addView(ExpressiveStyle.label(context, SupporterSheet.kindName(kind), 14, colors.text, true));
        TextView error = ExpressiveStyle.label(context, "", 12, colors.secondary, false);
        error.setVisibility(View.GONE);
        labels.addView(error);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        EditTextBoldCursor field = new EditTextBoldCursor(context);
        field.setTextColor(colors.text);
        field.setTextSize(15);
        field.setSingleLine(true);
        field.setTextDirection(View.TEXT_DIRECTION_LTR);
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        field.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        field.setGravity(Gravity.CENTER);
        field.setContentDescription(SupporterSheet.kindName(kind) + " · " + tr("Номер", "Serial"));
        field.setPadding(dp(6), dp(6), dp(6), dp(6));
        field.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .04f), 14, 14));
        field.setText(String.valueOf(number));
        row.addView(field, LayoutHelper.createLinear(92, 48));
        sheet.addContentView(row);
        return new NumberRow(kind, field, error);
    }

    private CheckBoxCell checkbox(String title) {
        CheckBoxCell cell = new CheckBoxCell(context, 1, fragment.getResourceProvider());
        cell.setMultiline(true);
        cell.setText(title, "", false, false);
        cell.setTextColor(colors.text);
        cell.setMinimumHeight(dp(56));
        cell.setBackground(app.exteraless.appearance.PressMorph.Surface.flat(cell,
                ExpressiveStyle.mix(colors.surface, colors.primary, .09f), colors.text, 13, 20));
        sheet.addContentView(cell);
        return cell;
    }

    private void invalidateConfirmation() {
        approval.setChecked(false, true);
        update();
    }

    private boolean pioneerConfirmed() {
        return evidence != null && evidence.isChecked();
    }

    /** Validate every visible selection before showing or executing the confirmation. */
    private List<SupporterBadge> plan() {
        ArrayList<SupporterBadge> result = new ArrayList<>();
        boolean valid = !blockedSelection;
        int free = BadgesRepository.MAX_BADGES - BadgesRepository.legacyBadgeCount(repo.get(target));
        for (NumberRow row : rows) {
            if (row.kind == SupporterBadge.Kind.PIONEER && !pioneerConfirmed()) {
                if (explicitSelection) valid = false;
                continue;
            }
            int number;
            try { number = BadgeGrant.sealNumber(row.field.getText().toString()); }
            catch (IllegalArgumentException ex) { number = -1; }
            BadgesRepository.SealGrantStatus status = repo.checkBulkSealGrant(target, row.kind, number, account);
            if (status == BadgesRepository.SealGrantStatus.AVAILABLE && BadgesRepository.usesLegacySealSlot(row.kind)) {
                if (free <= 0) status = BadgesRepository.SealGrantStatus.NO_SLOT;
                else free--;
            }
            boolean rowValid = status == BadgesRepository.SealGrantStatus.AVAILABLE;
            row.error.setVisibility(rowValid ? View.GONE : View.VISIBLE);
            if (!rowValid) {
                String error = BadgeGrant.grantStatusMessage(status, tr("Некорректный номер", "Invalid serial"));
                if (status == BadgesRepository.SealGrantStatus.SERIAL_IN_USE) {
                    int suggested = repo.nextFreeSealNumber(row.kind);
                    if (suggested > 0) error += " " + tr("Свободный: ", "Available: ")
                            + String.format(java.util.Locale.ROOT, "#%04d", suggested);
                }
                row.error.setText(error);
                valid = false;
            } else {
                result.add(new SupporterBadge(row.kind, number, LocalDate.now(ZoneOffset.UTC)));
            }
        }
        return valid ? List.copyOf(result) : null;
    }

    private void update() {
        if (staged != null || publishing) return;
        List<SupporterBadge> selected = plan();
        int count = selected == null ? 0 : selected.size();
        message.setText(blockedSelection ? tr("Не все выбранные печати доступны. Вернись к выбору.", "Not all selected seals are eligible. Return to selection.")
                : selected == null ? tr("Проверь номера, доступность печатей и подтверждение раннего участия, если выбран «Первопроходец».", "Check serial numbers, eligibility and early participation evidence if Pioneer is selected.")
                : count == 0 ? tr("Нет доступных печатей для выдачи.", "No eligible seals to issue.")
                : tr("Будет выдано: ", "Will issue: ") + count);
        confirm.setText(tr("Выдать", "Issue") + (count > 0 ? " · " + count : ""));
        boolean enabled = count > 0 && approval.isChecked();
        confirm.setEnabled(enabled);
        confirm.setAlpha(enabled ? 1f : .45f);
    }

    private void submit() {
        if (sheet.isDismissed() || publishing || !BadgeGrant.sameGrantContext(fragment, context, account, operator, target)) return;
        if (staged == null) {
            List<SupporterBadge> selected = plan();
            if (!approval.isChecked() || selected == null || selected.isEmpty()
                    || !repo.grantAllSeals(target, selected, account, pioneerConfirmed())) {
                invalidateConfirmation();
                return;
            }
            staged = selected;
            approval.setEnabled(false);
            if (evidence != null) evidence.setEnabled(false);
            for (NumberRow row : rows) {
                AndroidUtilities.hideKeyboard(row.field);
                row.field.setEnabled(false);
            }
        } else {
            // The failed publication can be retried, but the issuance itself is not repeated.
            BadgesRepository.Entry entry = repo.get(target);
            if (entry == null || repo.pendingRevision() < 0 || !staged.stream().allMatch(seal ->
                    entry.badges.stream().anyMatch(badge -> seal.equals(SupporterBadge.parse(badge.documentId, badge.text))))) {
                message.setText(tr("Список изменился. Открой выдачу заново.", "The catalogue changed. Open the grant again."));
                confirm.setEnabled(false);
                return;
            }
        }
        publishing = true;
        confirm.setEnabled(false);
        confirm.setAlpha(.45f);
        message.setText(tr("Публикуем подписанную коллекцию…", "Publishing signed collection…"));
        repo.publish((ok, error) -> {
            publishing = false;
            String result = ok ? tr("Печатей выдано: ", "Seals issued: ") + staged.size()
                    : tr("Не удалось опубликовать: ", "Publish failed: ") + error;
            if (ok || sheet.isDismissed()) {
                if (!sheet.isDismissed()) sheet.dismiss();
                AndroidUtilities.runOnUIThread(() -> BadgeGrant.toast(fragment, ok, result), 250);
            } else {
                message.setText(result + "\n" + tr("Черновик сохранён. При изменении удалённого каталога обнови список в разделе «Бейджи».",
                        "The draft is retained. If the remote catalogue changed, reload it in Badges."));
                confirm.setText(tr("Повторить публикацию", "Retry publishing"));
                confirm.setEnabled(true);
                confirm.setAlpha(1f);
            }
        });
    }
}
