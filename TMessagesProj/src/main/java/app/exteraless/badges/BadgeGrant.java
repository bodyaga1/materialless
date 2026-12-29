package app.exteraless.badges;

import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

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
            app.exteraless.settingslist.ExpressiveActionSheet sheet =
                    new app.exteraless.settingslist.ExpressiveActionSheet(f.getParentActivity(), f.getResourceProvider(), title(f, id));
            sheet.addAction(tr("Обычные бейджи", "Manage badges"), R.drawable.msg_emoji_gem, false, () -> openBadges(f, id));
            sheet.addAction(tr("Выдать печать поддержки", "Issue supporter seal"), R.drawable.msg_gift_premium, false,
                    () -> promptSupporter(f, id, SupporterBadge.Kind.SUPPORTER));
            if (!NewYearClaims.configured()) sheet.addAction(tr("Выдать ёлочку 2027", "Issue New Year tree 2027"), R.drawable.msg_gift_premium, false,
                    () -> promptSupporter(f, id, SupporterBadge.Kind.TREE));
            sheet.addAction(tr("Выдать «Орбиту»", "Issue Orbit"), R.drawable.msg_emoji_gem, false,
                    () -> promptSupporter(f, id, SupporterBadge.Kind.ORBIT));
            sheet.addAction(tr("Выдать гитару Юи", "Issue Yui's guitar"), R.drawable.msg_gift_premium, false,
                    () -> promptSupporter(f, id, SupporterBadge.Kind.GUITAR_YUI));
            sheet.addAction(tr("Выдать бас Мио", "Issue Mio's bass"), R.drawable.msg_gift_premium, false,
                    () -> promptSupporter(f, id, SupporterBadge.Kind.GUITAR_MIO));
            sheet.addAction(tr("Выдать гитару Адзусы", "Issue Azusa's guitar"), R.drawable.msg_gift_premium, false,
                    () -> promptSupporter(f, id, SupporterBadge.Kind.GUITAR_AZUSA));
            sheet.addAction(tr("Выдать «Первопроходца»", "Issue Pioneer seal"), R.drawable.msg_emoji_gem, false,
                    () -> confirmPioneer(f, id));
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

    private static void confirmPioneer(BaseFragment f, long id) {
        if (!ready(f) || !BadgesConfig.canPublishClientAccess() || !BadgesRepository.validClientUserId(id)) return;
        final int account = f.getCurrentAccount();
        f.showDialog(new AlertDialog.Builder(f.getParentActivity(), f.getResourceProvider())
                .setTitle(tr("Подтвердить раннее участие", "Verify early participation"))
                .setMessage(tr("Получатель: " + title(f, id) + " (ID " + id + "). Выдавай печать только после личной проверки датированного доказательства участия именно этого аккаунта в ранних версиях materialless по условиям проекта. Например, старое сообщение о тестировании ранней сборки с этого аккаунта. Одиночный скрин, самоотчёт, текущая версия приложения и анонимный счётчик установок сами по себе не являются доказательством. Печать персональная, её нельзя передать.",
                        "Recipient: " + title(f, id) + " (ID " + id + "). Only issue this seal after personally reviewing dated evidence that this account participated in early materialless versions under the project's eligibility rules. For example, an old test report about an early build from this account. A single screenshot, self-report, current app version and anonymous installation count alone are not evidence. The seal is personal and nontransferable."))
                .setPositiveButton(tr("Доказательство проверено", "Evidence verified"), (dialog, which) -> {
                    if (f.getCurrentAccount() == account && ready(f) && BadgesConfig.canPublishClientAccess()) {
                        promptSupporter(f, id, SupporterBadge.Kind.PIONEER, true);
                    }
                })
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .create());
    }

    private static void promptSupporter(BaseFragment f, long id, SupporterBadge.Kind kind) {
        promptSupporter(f, id, kind, false);
    }

    private static void promptSupporter(BaseFragment f, long id, SupporterBadge.Kind kind, boolean evidenceVerified) {
        if (!ready(f) || !BadgesConfig.canPublishClientAccess() || kind == SupporterBadge.Kind.PIONEER && !evidenceVerified) return;
        final int account = f.getCurrentAccount();
        String heading = switch (kind) {
            case TREE -> tr("Номер ёлочки 2027", "New Year tree 2027 number");
            case ORBIT -> tr("Номер «Орбиты»", "Orbit number");
            case GUITAR_YUI -> tr("Номер гитары Юи", "Yui's guitar number");
            case GUITAR_MIO -> tr("Номер баса Мио", "Mio's bass number");
            case GUITAR_AZUSA -> tr("Номер гитары Адзусы", "Azusa's guitar number");
            case PIONEER -> tr("Номер «Первопроходца»", "Pioneer seal number");
            default -> tr("Номер печати поддержки", "Supporter seal number");
        };
        prompt(f, heading, "", input -> {
            if (f.getCurrentAccount() != account || !ready(f) || !BadgesConfig.canPublishClientAccess()) return;
            try {
                String digits = input.trim();
                if (digits.startsWith("#")) digits = digits.substring(1);
                if (!digits.matches("[0-9]{1,9}")) throw new IllegalArgumentException();
                SupporterBadge supporter = new SupporterBadge(kind, Integer.parseInt(digits),
                        java.time.LocalDate.now(java.time.ZoneOffset.UTC));
                boolean granted = kind == SupporterBadge.Kind.PIONEER
                        ? evidenceVerified && BadgesRepository.INSTANCE.grantPioneerAfterVerification(id, supporter)
                        : BadgesRepository.INSTANCE.grantSupporter(id, supporter);
                if (!granted) {
                    toast(f, false, tr("Номер занят, печать уже выдана или нет свободного места.", "Number in use, seal already issued, or no free badge slot."));
                    return;
                }
                publish(f, tr("Печать выдана: ", "Seal issued: ") + supporter.label());
            } catch (IllegalArgumentException ex) {
                toast(f, false, tr("Введи номер от 1 до 999999999", "Enter a number from 1 to 999999999"));
            }
        });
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

    private static CharSequence title(BaseFragment f, long id) {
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
        for (int i = 0; i < e.badges.size(); i++) {
            BadgesRepository.Badge badge = e.badges.get(i);
            labels.add(tr("Бейдж ", "Badge ") + (i + 1) + ": " + (badge.text.isEmpty() ? "—" : badge.text));
        }
        labels.add(tr("Забрать все бейджи", "Revoke all badges"));
        BadgePicker.showBadgeListActions(f, title(f, e.id), labels.toArray(new CharSequence[0]), canAdd, which -> {
            if (!ready(f)) {
                return;
            }
            if (canAdd && which == 0) {
                addBadge(f, e.id);
            } else if (which == labels.size() - 1) {
                if (changed(f, BadgesRepository.INSTANCE.remove(e))) publish(f, tr("Бейджи забраны", "Badges revoked"));
            } else {
                showBadgeMenu(f, e, which - (canAdd ? 1 : 0));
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
            BadgePicker.showActions(f, badge.text, new CharSequence[]{tr("Забрать печать", "Revoke seal")}, which -> {
                if (ready(f) && changed(f, BadgesRepository.INSTANCE.removeBadge(e, index))) {
                    publish(f, tr("Печать забрана", "Seal revoked"));
                }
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

    private static void publish(BaseFragment f, String successText) {
        BadgesRepository.INSTANCE.publish((ok, message) ->
                toast(f, ok, ok ? successText : tr("Не удалось опубликовать: ", "Publish failed: ") + message));
    }

    private static void prompt(BaseFragment f, String title, String initial, Utilities.Callback<String> onDone) {
        final Context context = f.getParentActivity();
        if (context == null || f.isFinished || f.isRemovingFromStack()) {
            return;
        }
        EditText edit = new EditText(context);
        edit.setText(initial);
        edit.setSingleLine(true);
        edit.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        FrameLayout frame = new FrameLayout(context);
        frame.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER, 24, 0, 24, 0));
        AlertDialog.Builder b = new AlertDialog.Builder(context);
        b.setTitle(title);
        b.setView(frame);
        b.setPositiveButton("OK", (d, w) -> {
            if (context == f.getParentActivity() && ready(f)) onDone.run(edit.getText().toString());
        });
        b.setNegativeButton(context.getString(R.string.Cancel), null);
        f.showDialog(b.create());
    }

    private static void toast(BaseFragment f, boolean ok, String text) {
        if (f.isFinished || f.isRemovingFromStack() || f.getParentActivity() == null) return;
        BulletinFactory factory = BulletinFactory.of(f);
        if (factory != null) {
            factory.createSimpleBulletin(ok ? R.raw.done : R.raw.error, text).show();
        }
    }
}
