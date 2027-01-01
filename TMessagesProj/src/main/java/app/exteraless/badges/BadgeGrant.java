package app.exteraless.badges;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import android.widget.CheckBox;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import static org.telegram.messenger.AndroidUtilities.dp;

/**
 * Выдача бейджей прямо из чата (меню сообщения) и из профиля. Только для владельца: нужны ключ подписи,
 * репозиторий и токен GitHub (те же, что в экране «Бейджи»). Любое изменение сразу подписывается и публикуется.
 */
public final class BadgeGrant {

    private BadgeGrant() {
    }

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    /** Показывать пункт «Выдать бейдж» только владельцу. */
    public static boolean available() {
        return BadgesConfig.hasOfficialSigningKey();
    }

    /** @param id id пользователя; для канала или группы — отрицательный id */
    public static void show(BaseFragment f, long id) {
        if (f == null || f.getParentActivity() == null || id == 0 || !ready(f)) {
            return;
        }
        if (BadgesRepository.validClientUserId(id) && BadgesConfig.canPublishClientAccess()) {
            final Context context = f.getParentActivity();
            final int account = f.getCurrentAccount();
            final long operator = UserConfig.getInstance(account).getClientUserId();
            ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, f.getResourceProvider(), title(f, id));
            sheet.addAction(tr("Выдать бейдж", "Issue badge"), R.drawable.msg_emoji_gem, false, () -> {
                if (sameGrantContext(f, context, account, operator, id)) openBadges(f, id);
            });
            sheet.addAction(tr("Выдать печать", "Issue seal"), R.drawable.msg_gift_premium, false,
                    () -> openSealPicker(f, context, account, operator, id));
            f.showDialog(sheet);
            return;
        }
        openBadges(f, id);
    }

    private static void openBadges(BaseFragment f, long id) {
        if (!ready(f)) return;
        BadgesRepository.Entry e = BadgesRepository.INSTANCE.get(id);
        if (e == null || e.badges.isEmpty()) addBadge(f, id);
        else showEntryMenu(f, e);
    }

    static boolean sameGrantContext(BaseFragment f, Context context, int account, long operator, long id) {
        return operator > 0 && context == f.getParentActivity() && f.getCurrentAccount() == account
                && UserConfig.getInstance(account).getClientUserId() == operator && ready(f)
                && BadgesConfig.canPublishClientAccess() && BadgesRepository.validClientUserId(id);
    }

    static boolean bulkContext(BaseFragment f, Context context, int account, long operator, long id) {
        return sameGrantContext(f, context, account, operator, id);
    }

    private static void openSealPicker(BaseFragment f, Context context, int account, long operator, long id) {
        if (!sameGrantContext(f, context, account, operator, id)) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, f.getResourceProvider(),
                tr("Выдать печать", "Issue seal"));
        sheet.prioritizeContentScrolling();
        sheet.addSubtitle(title(f, id));
        sheet.addPrimaryAction(tr("Выдать все печати", "Issue all seals"), R.drawable.msg_gift_premium,
                () -> BulkSealGrant.show(f, context, account, operator, id));
        EnumSet<SupporterBadge.Kind> selection = EnumSet.noneOf(SupporterBadge.Kind.class);
        ArrayList<CheckBox> checks = new ArrayList<>();
        ArrayList<SupporterBadge.Kind> kinds = new ArrayList<>();
        for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds()) {
            if (kind == SupporterBadge.Kind.TREE && NewYearClaims.configured() && operator != id) continue;
            BitmapDrawable preview = new BitmapDrawable(context.getResources(), SupporterSealDrawable.thumbnail(context, kind));
            preview.setFilterBitmap(true);
            checks.add(sheet.addSelectablePreviewAction(SupporterSheet.kindName(kind), preview,
                    () -> openSealPrompt(f, context, account, operator, id, kind)));
            kinds.add(kind);
        }
        TextView issueSelected = sheet.addSelectionAction(tr("Выдать выбранные", "Issue selected"), R.drawable.msg_gift_premium, () -> {
            if (!selection.isEmpty() && sameGrantContext(f, context, account, operator, id)) {
                BulkSealGrant.showSelected(f, context, account, operator, id, List.copyOf(selection));
            }
        });
        Runnable updateSelection = () -> {
            issueSelected.setText(tr("Выдать выбранные", "Issue selected") + " · " + selection.size());
            issueSelected.setEnabled(!selection.isEmpty());
            issueSelected.setAlpha(selection.isEmpty() ? .45f : 1f);
        };
        for (int i = 0; i < checks.size(); i++) {
            SupporterBadge.Kind kind = kinds.get(i);
            checks.get(i).setOnCheckedChangeListener((button, checked) -> {
                if (checked) selection.add(kind);
                else selection.remove(kind);
                updateSelection.run();
            });
        }
        updateSelection.run();
        BadgesRepository.Entry shown = BadgesRepository.INSTANCE.get(id);
        if (!BadgesRepository.INSTANCE.revocableSeals(shown).isEmpty()) {
            sheet.addAction(tr("Забрать все печати", "Revoke all seals"), R.drawable.msg_delete, true, () -> {
                if (sameGrantContext(f, context, account, operator, id)) BulkSealRevoke.show(f, shown);
            });
        }
        f.showDialog(sheet);
    }

    private static void openSealPrompt(BaseFragment f, Context context, int account, long operator, long id, SupporterBadge.Kind kind) {
        if (!sameGrantContext(f, context, account, operator, id)) return;
        if (kind == SupporterBadge.Kind.PIONEER) confirmPioneer(f, id);
        else promptSupporter(f, id, kind);
    }

    private static TextView sealPreview(ExpressiveActionSheet sheet, ExpressiveStyle colors, BaseFragment f,
                                        long id, SupporterBadge.Kind kind, boolean showSerial) {
        Context context = sheet.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12), dp(12), dp(12), dp(12));
        row.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 24, 24));
        ImageView art = new ImageView(context);
        art.setImageBitmap(SupporterSealDrawable.artwork(context, kind));
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(art, LayoutHelper.createLinear(88, 88));

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(12), 0, 0, 0);
        labels.addView(ExpressiveStyle.label(context, SupporterSheet.kindName(kind), 18, colors.text, true));
        TextView serial = ExpressiveStyle.label(context, "#—", 15, colors.primary, true);
        if (showSerial) labels.addView(serial, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
        labels.addView(ExpressiveStyle.label(context, tr("Получатель", "Recipient"), 13, colors.secondary, false),
                LayoutHelper.createLinear(-1, -2, 0, 8, 0, 0));
        labels.addView(ExpressiveStyle.label(context, title(f, id), 15, colors.text, true));
        TextView target = ExpressiveStyle.label(context, "Telegram ID " + id, 13, colors.secondary, false);
        target.setTextDirection(View.TEXT_DIRECTION_LTR);
        labels.addView(target, LayoutHelper.createLinear(-1, -2, 0, 3, 0, 0));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        sheet.addContentView(row);
        return serial;
    }

    private static void evidenceBlock(ExpressiveActionSheet sheet, ExpressiveStyle colors, String heading, String body) {
        Context context = sheet.getContext();
        LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(12), dp(10), dp(12), dp(10));
        block.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .06f), 20, 20));
        block.addView(ExpressiveStyle.label(context, heading, 15, colors.primary, true));
        block.addView(ExpressiveStyle.label(context, body, 14, colors.text, false),
                LayoutHelper.createLinear(-1, -2, 0, 6, 0, 0));
        sheet.addContentView(block);
    }

    private static void confirmPioneer(BaseFragment f, long id) {
        if (!ready(f) || !BadgesConfig.canPublishClientAccess() || !BadgesRepository.validClientUserId(id)) return;
        final Context context = f.getParentActivity();
        final int account = f.getCurrentAccount();
        final long operator = UserConfig.getInstance(account).getClientUserId();
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, f.getResourceProvider(),
                tr("Подтвердить раннее участие", "Verify early participation"));
        ExpressiveStyle colors = new ExpressiveStyle(f.getResourceProvider());
        sealPreview(sheet, colors, f, id, SupporterBadge.Kind.PIONEER, false);
        evidenceBlock(sheet, colors, tr("Что проверить", "What to verify"),
                tr("Лично проверь датированное доказательство участия именно этого аккаунта в ранних версиях materialless по условиям проекта. Например, старое сообщение о тестировании ранней сборки с этого аккаунта.",
                        "Personally review dated evidence that this account participated in early materialless versions under the project's eligibility rules. For example, an old test report about an early build from this account."));
        evidenceBlock(sheet, colors, tr("Что не считается доказательством", "What does not qualify as evidence"),
                tr("Одиночный скрин, самоотчёт, текущая версия приложения и анонимный счётчик установок сами по себе не являются доказательством.",
                        "A single screenshot, self-report, current app version and anonymous installation count alone are not evidence."));
        TextView note = ExpressiveStyle.label(context, tr("Печать персональная, её нельзя передать.",
                "The seal is personal and nontransferable."), 14, colors.secondary, false);
        note.setPadding(dp(4), dp(4), dp(4), dp(4));
        sheet.addContentView(note);
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Доказательство проверено", "Evidence verified"), false, () -> {
            if (sameGrantContext(f, context, account, operator, id)) {
                promptSupporter(f, id, SupporterBadge.Kind.PIONEER, true);
            }
        });
        f.showDialog(sheet);
    }

    private static void promptSupporter(BaseFragment f, long id, SupporterBadge.Kind kind) {
        promptSupporter(f, id, kind, false);
    }

    static int sealNumber(String input) {
        String digits = input.trim();
        if (digits.startsWith("#")) digits = digits.substring(1);
        if (!digits.matches("[0-9]{1,9}")) throw new IllegalArgumentException();
        int number = Integer.parseInt(digits);
        return number;
    }

    private static void promptSupporter(BaseFragment f, long id, SupporterBadge.Kind kind, boolean evidenceVerified) {
        if (!ready(f) || !BadgesConfig.canPublishClientAccess() || !BadgesRepository.validClientUserId(id)
                || kind == SupporterBadge.Kind.PIONEER && !evidenceVerified) return;
        final Context context = f.getParentActivity();
        final int account = f.getCurrentAccount();
        final long operator = UserConfig.getInstance(account).getClientUserId();
        String heading = switch (kind) {
            case TREE -> tr("Номер ёлочки 2027", "New Year tree 2027 number");
            case ORBIT -> tr("Номер «Орбиты»", "Orbit number");
            case GUITAR_YUI -> tr("Номер гитары Юи", "Yui's guitar number");
            case GUITAR_MIO -> tr("Номер баса Мио", "Mio's bass number");
            case GUITAR_AZUSA -> tr("Номер гитары Адзусы", "Azusa's guitar number");
            case PIONEER -> tr("Номер «Первопроходца»", "Pioneer seal number");
            case CLAUDE_ORANGE -> tr("Номер печати Claude Orange", "Claude Orange seal number");
            case END_CRYSTAL -> tr("Номер печати", "Seal number");
            case TOTEM -> tr("Номер печати", "Seal number");
            case SKIPPY -> tr("Номер печати", "Seal number");
            case GOLDEN_APPLE -> tr("Номер печати", "Seal number");

            case SUPPORTER_SILVER -> tr("Номер серебряной печати", "Silver supporter seal number");
            case SUPPORTER_GOLD -> tr("Номер золотой печати", "Gold supporter seal number");
            case SUPPORTER_DIAMOND -> tr("Номер алмазной печати", "Diamond supporter seal number");
            default -> tr("Номер печати поддержки", "Supporter seal number");
        };
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, f.getResourceProvider(), heading, true);
        ExpressiveStyle colors = new ExpressiveStyle(f.getResourceProvider());
        TextView serial = sealPreview(sheet, colors, f, id, kind, true);
        EditTextBoldCursor edit = grantField(sheet, colors, tr("Номер печати", "Seal number"), "", true);
        boolean campaignTree = kind == SupporterBadge.Kind.TREE && NewYearClaims.configured();
        boolean ownGrant = operator == id;
        String numberHint = campaignTree
                ? tr("Вручную доступен только номер #0000; остальные номера зарезервированы кампанией.", "Only #0000 can be issued manually; other numbers are reserved for the campaign.")
                : ownGrant ? tr("Введи номер от 0 до 999999999", "Enter a number from 0 to 999999999")
                : tr("Введи номер от 1 до 999999999", "Enter a number from 1 to 999999999");
        TextView hint = ExpressiveStyle.label(context, numberHint, 14, colors.secondary, false);
        hint.setPadding(dp(4), 0, dp(4), dp(4));
        sheet.addContentView(hint);
        BadgesRepository repo = BadgesRepository.INSTANCE;
        TextView confirm = sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Выдать печать", "Issue seal"), false, null);
        final SupporterBadge[] draft = {null};
        final boolean[] publishing = {false};
        Runnable update = () -> {
            if (draft[0] != null || publishing[0]) return;
            int number;
            try { number = sealNumber(edit.getText().toString()); }
            catch (IllegalArgumentException ignored) { number = -1; }
            BadgesRepository.SealGrantStatus status = repo.checkSealGrant(id, kind, number, account);
            boolean valid = status == BadgesRepository.SealGrantStatus.AVAILABLE;
            serial.setText(number >= 0 ? String.format(java.util.Locale.ROOT, "#%04d", number) : "#—");
            String message = grantStatusMessage(status, numberHint);
            if (status == BadgesRepository.SealGrantStatus.SERIAL_IN_USE && !campaignTree) {
                int next = repo.nextFreeSealNumber(kind);
                if (next > 0) message += " " + tr("Свободный номер: ", "Available number: ")
                        + String.format(java.util.Locale.ROOT, "#%04d", next);
            }
            hint.setText(message);
            hint.setTextColor(valid || status == BadgesRepository.SealGrantStatus.INVALID
                    ? colors.secondary : org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_text_RedRegular, f.getResourceProvider()));
            confirm.setEnabled(valid);
            confirm.setAlpha(valid ? 1f : .45f);
        };
        confirm.setOnClickListener(v -> {
            if (sheet.isDismissed() || publishing[0] || !sameGrantContext(f, context, account, operator, id)
                    || kind == SupporterBadge.Kind.PIONEER && !evidenceVerified) return;
            try {
                if (draft[0] == null) {
                    SupporterBadge supporter = new SupporterBadge(kind, sealNumber(edit.getText().toString()),
                            java.time.LocalDate.now(java.time.ZoneOffset.UTC));
                    if (repo.checkSealGrant(id, kind, supporter.number, account) != BadgesRepository.SealGrantStatus.AVAILABLE) {
                        update.run();
                        return;
                    }
                    boolean granted = kind == SupporterBadge.Kind.PIONEER
                            ? evidenceVerified && BadgesRepository.INSTANCE.grantPioneerAfterVerification(id, supporter, account)
                            : BadgesRepository.INSTANCE.grantSupporter(id, supporter, account);
                    if (!granted) {
                        update.run();
                        return;
                    }
                    draft[0] = supporter;
                } else {
                    // Retry publication of the exact pending grant, not a second issuance.
                    BadgesRepository.Entry entry = repo.get(id);
                    if (repo.pendingRevision() < 0 || entry == null || entry.badges.stream().noneMatch(
                            badge -> draft[0].equals(SupporterBadge.parse(badge.documentId, badge.text)))) {
                        hint.setText(tr("Список изменился. Открой выдачу заново.", "The catalogue changed. Open the grant again."));
                        confirm.setEnabled(false);
                        return;
                    }
                }
                AndroidUtilities.hideKeyboard(edit);
                edit.setEnabled(false);
                publishing[0] = true;
                confirm.setEnabled(false);
                confirm.setAlpha(.45f);
                hint.setTextColor(colors.secondary);
                hint.setText(tr("Публикуем подписанную печать…", "Publishing signed seal…"));
                SupporterBadge issued = draft[0];
                repo.publish((ok, message) -> {
                    publishing[0] = false;
                    if (ok) {
                        if (!sheet.isDismissed()) sheet.dismiss();
                        AndroidUtilities.runOnUIThread(() -> toast(f, true, tr("Печать выдана: ", "Seal issued: ") + issued.label()), 250);
                    } else {
                        String failure = tr("Не удалось опубликовать: ", "Publish failed: ") + message;
                        if (sheet.isDismissed()) {
                            toast(f, false, failure);
                        } else {
                            hint.setText(failure + "\n" + tr("Изменения остались черновиком. При изменении удалённого каталога обнови список в разделе «Бейджи».",
                                    "Changes remain a draft. If the remote catalogue changed, reload it in Badges."));
                            confirm.setText(tr("Повторить публикацию", "Retry publishing"));
                            confirm.setEnabled(true);
                            confirm.setAlpha(1f);
                        }
                    }
                });
            } catch (IllegalArgumentException ex) {
                update.run();
            }
        });
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { update.run(); }
        });
        int proposed = campaignTree ? 0 : repo.nextFreeSealNumber(kind);
        if (proposed >= 0) edit.setText(String.valueOf(proposed));
        update.run();
        BadgesRepository.Listener listener = update::run;
        if (f.showDialog(sheet, d -> repo.removeListener(listener)) != null) {
            repo.addListener(listener);
            update.run();
        }
    }

    static String grantStatusMessage(BadgesRepository.SealGrantStatus status, String numberHint) {
        return switch (status) {
            case AVAILABLE, INVALID -> numberHint;
            case NOT_AUTHORIZED -> tr("Для выдачи нужен официальный ключ и доступ к каталогу.", "The official key and catalogue access are required.");
            case ZERO_RESERVED -> tr("Номер #0000 зарезервирован для собственного аккаунта.", "#0000 is reserved for your own account.");
            case CAMPAIGN_RESERVED -> tr("Этот номер ёлочки зарезервирован кампанией.", "This tree serial is reserved for the campaign.");
            case NO_SLOT -> tr("Нет свободного места в базовых слотах бейджей.", "No free slot in the base badge record.");
            case ALREADY_ISSUED -> tr("Печать этого вида уже выдана. Для замены сначала опубликуй отзыв.", "This kind is already issued. Publish its revocation before replacing it.");
            case DRAFT_PENDING -> tr("Выдача этого вида ещё не опубликована. Сначала опубликуй черновик в разделе «Бейджи».", "A grant of this kind is still unpublished. Publish its draft in Badges first.");
            case SERIAL_IN_USE -> tr("Этот номер уже занят.", "This serial is already in use.");
            case OWNERSHIP_PENDING -> tr("Владение передаваемыми печатями ещё не подтверждено.", "Transferable seal ownership has not been verified yet.");
        };
    }

    private static boolean ready(BaseFragment f) {
        if (f.isFinished || f.isRemovingFromStack() || f.getParentActivity() == null) return false;
        if (!BadgesConfig.hasOfficialSigningKey()) {
            toast(f, false, tr("Импортируй ключ каталога в экране «Бейджи»", "Import the catalogue key in the Badges screen"));
            return false;
        }
        if (BadgesConfig.repo().isEmpty() || BadgesConfig.token().isEmpty()) {
            toast(f, false, tr("Укажи репозиторий и токен GitHub в экране «Бейджи»", "Set the repository and the GitHub token in the Badges screen"));
            return false;
        }
        return true;
    }

    static CharSequence title(BaseFragment f, long id) {
        if (id < 0) {
            TLRPC.Chat chat = MessagesController.getInstance(f.getCurrentAccount()).getChat(-id);
            return chat != null ? chat.title : String.valueOf(id);
        }
        TLObject obj = MessagesController.getInstance(f.getCurrentAccount()).getUserOrChat(id);
        if (obj instanceof TLRPC.User) {
            return UserObject.getUserName((TLRPC.User) obj);
        }
        return String.valueOf(id);
    }

    private static void addBadge(BaseFragment f, long id) {
        BadgesRepository.Entry existing = BadgesRepository.INSTANCE.get(id);
        if (existing != null && BadgesRepository.legacyBadgeCount(existing) >= BadgesRepository.MAX_BADGES) {
            toast(f, false, tr("Уже три бейджа. Забери один или замени.", "Already three badges. Revoke or replace one."));
            return;
        }
        BadgePicker.show(f, title(f, id), 0, "", (documentId, text) -> {
            if (!ready(f)) return;
            if (!BadgesRepository.INSTANCE.addBadge(id, documentId, text)) {
                toast(f, false, tr("Уже три бейджа", "Already three badges"));
                return;
            }
            publish(f, tr("Бейдж выдан", "Badge issued"));
        });
    }

    private static void showEntryMenu(BaseFragment f, BadgesRepository.Entry e) {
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
        final int revokeSealsIndex = BadgesRepository.INSTANCE.revocableSeals(e).isEmpty() ? -1 : labels.size();
        if (revokeSealsIndex >= 0) labels.add(tr("Забрать все печати", "Revoke all seals"));
        final int revokeBadgesIndex = e.badges.stream().anyMatch(badge -> !SupporterBadge.reserved(badge.documentId, badge.text)) ? labels.size() : -1;
        if (revokeBadgesIndex >= 0) labels.add(tr("Забрать все обычные бейджи", "Revoke all ordinary badges"));
        BadgePicker.showBadgeListActions(f, title(f, e.id), labels.toArray(new CharSequence[0]), canAdd, e, null, which -> {
            if (!ready(f)) {
                return;
            }
            if (canAdd && which == 0) {
                addBadge(f, e.id);
            } else if (which == revokeSealsIndex) {
                BulkSealRevoke.show(f, e);
            } else if (which == revokeBadgesIndex) {
                if (changed(f, BadgesRepository.INSTANCE.removeAllOrdinaryBadges(e))) publish(f, tr("Бейджи забраны", "Badges revoked"));
            } else {
                showBadgeMenu(f, e, badgeIndexes.get(which - (canAdd ? 1 : 0)));
            }
        });
    }

    private static boolean changed(BaseFragment f, boolean applied) {
        if (!applied) {
            toast(f, false, tr("Список изменился. Выбери бейдж ещё раз.", "The list changed. Select the badge again."));
        }
        return applied;
    }

    private static void showBadgeMenu(BaseFragment f, BadgesRepository.Entry e, int index) {
        if (e == null || index < 0 || index >= e.badges.size()) {
            return;
        }
        final BadgesRepository.Badge badge = e.badges.get(index);
        if (SupporterBadge.reserved(badge.documentId, badge.text)) {
            BadgePicker.showActions(f, BadgePicker.entryLabel(badge, index), new CharSequence[]{tr("Забрать печать", "Revoke seal")}, which -> {
                if (ready(f)) BulkSealRevoke.showSingle(f, e, index);
            });
            return;
        }
        BadgePicker.showActions(f, tr("Бейдж ", "Badge ") + (index + 1), new CharSequence[]{
                tr("Сменить эмодзи", "Change emoji"),
                tr("Изменить подпись", "Edit text"),
                tr("Забрать этот бейдж", "Revoke this badge")
        }, which -> {
            if (!ready(f)) {
                return;
            }
            if (which == 0) {
                BadgePicker.show(f, title(f, e.id), badge.documentId, badge.text, (doc, text) -> {
                    if (ready(f) && changed(f, BadgesRepository.INSTANCE.setBadge(e, index, doc, text))) {
                        publish(f, tr("Бейдж обновлён", "Badge updated"));
                    }
                });
            } else if (which == 1) {
                prompt(f, tr("Подпись бейджа", "Badge text"), badge.text, text -> {
                    if (ready(f) && changed(f, BadgesRepository.INSTANCE.setBadge(e, index, badge.documentId, text))) {
                        publish(f, tr("Бейдж обновлён", "Badge updated"));
                    }
                });
            } else {
                if (changed(f, BadgesRepository.INSTANCE.removeBadge(e, index))) publish(f, tr("Бейдж забран", "Badge revoked"));
            }
        });
    }

    static void publish(BaseFragment f, String successText) {
        BadgesRepository.INSTANCE.publish((ok, message) ->
                toast(f, ok, ok ? successText : tr("Не удалось опубликовать: ", "Publish failed: ") + message));
    }

    private static EditTextBoldCursor grantField(ExpressiveActionSheet sheet, ExpressiveStyle colors,
                                                 String hint, String initial, boolean numeric) {
        EditTextBoldCursor edit = new EditTextBoldCursor(sheet.getContext());
        edit.setTextColor(colors.text);
        edit.setHintTextColor(colors.secondary);
        edit.setCursorColor(colors.primary);
        edit.setTextSize(17);
        edit.setSingleLine(true);
        edit.setHint(hint);
        edit.setContentDescription(hint);
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        // Request a number keyboard without stripping pasted characters. The
        // validator must reject malformed or overlong serials, not issue a
        // different number after Android silently filters/truncates the paste.
        if (numeric) {
            edit.setRawInputType(InputType.TYPE_CLASS_NUMBER);
            edit.setTextDirection(View.TEXT_DIRECTION_LTR);
        }
        edit.setText(initial);
        edit.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        edit.setMinHeight(dp(56));
        edit.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable field = ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .05f), 20, 20);
        field.setStroke(dp(1), colors.outline);
        edit.setBackground(field);
        edit.setOnFocusChangeListener((v, focused) -> field.setStroke(dp(focused ? 2 : 1), focused ? colors.primary : colors.outline));
        sheet.addContentView(edit);
        return edit;
    }

    private static void prompt(BaseFragment f, String title, String initial, Utilities.Callback<String> onDone) {
        final Context context = f.getParentActivity();
        if (context == null || f.isFinished || f.isRemovingFromStack()) return;
        final int account = f.getCurrentAccount();
        final long operator = UserConfig.getInstance(account).getClientUserId();
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, f.getResourceProvider(), title, true);
        ExpressiveStyle colors = new ExpressiveStyle(f.getResourceProvider());
        EditTextBoldCursor edit = grantField(sheet, colors, title, initial, false);
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Сохранить", "Save"), false, () -> {
            if (context == f.getParentActivity() && f.getCurrentAccount() == account
                    && UserConfig.getInstance(account).getClientUserId() == operator && ready(f)) {
                AndroidUtilities.hideKeyboard(edit);
                onDone.run(edit.getText().toString());
            }
        });
        f.showDialog(sheet);
    }

    static void toast(BaseFragment f, boolean ok, String text) {
        if (f.isFinished || f.isRemovingFromStack() || f.getParentActivity() == null) return;
        BulletinFactory factory = BulletinFactory.of(f);
        if (factory != null) {
            factory.createSimpleBulletin(ok ? R.raw.done : R.raw.error, text).show();
        }
    }
}
