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
        BadgesRepository.Entry e = BadgesRepository.INSTANCE.get(id);
        if (e == null || e.badges.isEmpty()) {
            addBadge(f, id);
        } else {
            showEntryMenu(f, e);
        }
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
        if (existing != null && existing.badges.size() >= BadgesRepository.MAX_BADGES) {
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
        final boolean canAdd = e.badges.size() < BadgesRepository.MAX_BADGES;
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
