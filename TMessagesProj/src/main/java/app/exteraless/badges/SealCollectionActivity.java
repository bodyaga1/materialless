package app.exteraless.badges;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.SectionsScrollView;

import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.appearance.MaterialMotion;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

/** Only verified, actually owned seals enter the public collection. */
public final class SealCollectionActivity extends BaseFragment {
    private final long owner;
    private LinearLayout content;
    private ExpressiveStyle colors;
    private boolean busy;
    private List<SupporterBadge> shown = java.util.Collections.emptyList();
    private SupporterBadge shownMain;
    private List<SupporterBadge> shownProfile = java.util.Collections.emptyList();
    private final BadgesRepository.Listener listener = () -> render(false);

    public SealCollectionActivity(long owner) { this.owner = owner; }

    public static String title() { return tr("Коллекция печатей", "Seal collection"); }

    private boolean own() { return getUserConfig().getClientUserId() == owner; }

    private TLRPC.User peer() {
        TLRPC.User user = getMessagesController().getUser(owner);
        if (user == null && own()) user = getUserConfig().getCurrentUser();
        return user == null || user.scam || user.fake || user.verified ? null : user;
    }

    @Override public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        BadgesRepository.INSTANCE.addListener(listener);
        SealPreferences.refresh();
        return true;
    }

    @Override public void onFragmentDestroy() {
        BadgesRepository.INSTANCE.removeListener(listener);
        content = null;
        super.onFragmentDestroy();
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override public View createView(Context context) {
        colors = new ExpressiveStyle(getResourceProvider());
        actionBar.setTitle(tr("Коллекция", "Collection"));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        // Match the native materialless settings host: the root owns the
        // edge-to-edge surface and the glass helper applies the header inset once.
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(colors.canvas);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        SectionsScrollView scroll = new SectionsScrollView(context, content, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionSurfaces(false);
        scroll.setDrawSectionCorners(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        content.setPadding(dp(16), dp(8), dp(16), dp(16));
        scroll.addView(content);
        root.addView(scroll, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        applyStandaloneSettingsHeader(scroll);
        fragmentView = root;
        render(true);
        return fragmentView;
    }

    @Override public void onResume() {
        super.onResume();
        render(false);
    }

    private void render(boolean force) {
        if (content == null || isFinished) return;
        TLRPC.User peer = peer();
        List<SupporterBadge> collection = peer == null ? java.util.Collections.emptyList() : BadgesRepository.INSTANCE.collectionOf(owner);
        SupporterBadge main = peer == null ? null : BadgesRepository.INSTANCE.firstCollectible(owner);
        List<SupporterBadge> profile = peer == null ? java.util.Collections.emptyList() : BadgesRepository.INSTANCE.profileCollectionOf(owner);
        if (!force && collection.equals(shown) && Objects.equals(main, shownMain) && profile.equals(shownProfile)) return;
        shown = collection;
        shownMain = main;
        shownProfile = profile;
        content.removeAllViews();
        Context context = content.getContext();
        TextView heading = ExpressiveStyle.label(context, own() ? tr("Моя коллекция", "My collection")
                : peer == null ? title() : UserObject.getUserName(peer), 26, colors.text, true);
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        TextView count = ExpressiveStyle.label(context, collection.size() + " / " + SupporterBadge.Kind.values().length
                + " · " + tr("Полученные печати", "Collected seals"), 15, colors.secondary, false);
        content.addView(count, ExpressiveStyle.row(-1, -2, 0, 6));
        if (own()) {
            TextView info = ExpressiveStyle.label(context, tr("В чатах видна главная печать. В профиле можно носить до трёх одновременно. Выбор сохраняется для аккаунта.",
                    "Your main seal appears in chats. Wear up to three in your profile. Choices are saved for your account."), 14, colors.secondary, false);
            content.addView(info, ExpressiveStyle.row(-1, -2, 0, 10));
        }
        if (collection.isEmpty()) {
            content.addView(ExpressiveStyle.label(context, tr("Пока нет полученных печатей", "No seals collected yet"), 18, colors.text, true),
                    ExpressiveStyle.row(-1, -2, 0, 20));
        } else {
            // Hero first, remaining seals in a compact two-column grid.
            addHero(context, main);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            content.addView(row, ExpressiveStyle.row(-1, -2, 0, 10));
            for (SupporterBadge badge : collection) {
                if (badge.equals(main)) continue;
                LinearLayout tile = makeTile(context, badge, false);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
                if (row.getChildCount() != 0) p.setMarginStart(dp(8));
                row.addView(tile, p);
            }
            if (row.getChildCount() == 0) content.removeView(row);
        }
        if (own()) {
            TextView catalog = button(context, tr("Все печати materialless", "Browse all materialless seals"), false);
            catalog.setOnClickListener(v -> SupporterSheet.showCollection(this));
            content.addView(catalog, ExpressiveStyle.row(-1, -2, 0, 16));
        }
    }

    private void addHero(Context context, SupporterBadge badge) {
        if (badge != null) content.addView(makeTile(context, badge, true), ExpressiveStyle.row(-1, -2, 0, 16));
    }

    private LinearLayout makeTile(Context context, SupporterBadge badge, boolean main) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(12), dp(12), dp(12), dp(12));
        tile.setBackground(ExpressiveStyle.shape(main ? colors.hero : colors.surface, 28, 28));
        if (main) {
            TextView chip = ExpressiveStyle.label(context, tr("Главная печать", "Main seal"), 13,
                    ExpressiveStyle.ink(colors.primary), true);
            chip.setPadding(dp(12), dp(6), dp(12), dp(6));
            chip.setBackground(ExpressiveStyle.shape(colors.primary, 20, 20));
            tile.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        }
        SupporterSealView seal = new SupporterSealView(context, badge, getResourceProvider());
        seal.setContinuousShowcase(true);
        Runnable open = () -> {
            TLRPC.User user = peer();
            if (user != null && badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) {
                app.exteraless.appearance.TapFeedback.perform(seal);
                SupporterSheet.show(this, user, badge);
            }
        };
        seal.setOnClickListener(v -> open.run());
        seal.setContentDescription(SupporterSheet.kindName(badge.kind) + " " + badge.label()
                + " · " + tr("Нажми для просмотра, проведи для вращения", "Tap to view, drag to rotate"));
        tile.addView(seal, new LinearLayout.LayoutParams(-1, dp(main ? 196 : 130)));
        TextView name = ExpressiveStyle.label(context, SupporterSheet.kindName(badge.kind), main ? 20 : 16, colors.text, true);
        name.setGravity(Gravity.CENTER);
        if (!main) name.setMinLines(2);
        tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView serial = ExpressiveStyle.label(context, badge.label(), 15, colors.primary, true);
        serial.setGravity(Gravity.CENTER);
        tile.addView(serial, ExpressiveStyle.row(-1, -2, 0, 4));
        TextView date = ExpressiveStyle.label(context, badge.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), 12, colors.secondary, false);
        date.setGravity(Gravity.CENTER);
        tile.addView(date, ExpressiveStyle.row(-1, -2, 0, 4));
        // Two tiles share the row height; keep the actions bottom-aligned even
        // when a translated title or date needs an additional line.
        if (!main) tile.addView(new View(context), new LinearLayout.LayoutParams(0, 0, 1f));
        TextView details = button(context, tr("Рассмотреть", "View seal"), false);
        details.setOnClickListener(v -> open.run());
        tile.addView(details, ExpressiveStyle.row(-1, -2, 0, 10));
        if (own()) {
            if (!main) {
                TextView wear = button(context, tr("Сделать главной", "Set as main"), true);
                wear.setOnClickListener(v -> choose(badge));
                tile.addView(wear, ExpressiveStyle.row(-1, -2, 0, 6));
            }
            boolean inProfile = shownProfile.contains(badge);
            TextView profile = button(context, inProfile ? tr("В профиле", "In profile") :
                    tr("В профиль", "Wear in profile"), inProfile);
            profile.setSelected(inProfile);
            profile.setContentDescription(inProfile ? tr("Убрать из профиля", "Remove from profile") :
                    tr("Добавить в профиль", "Add to profile"));
            profile.setOnClickListener(v -> toggleProfile(badge));
            tile.addView(profile, ExpressiveStyle.row(-1, -2, 0, 6));
        } else if (shownProfile.contains(badge)) {
            TextView worn = ExpressiveStyle.label(context, tr("В профиле", "In profile"), 13, colors.primary, true);
            worn.setGravity(Gravity.CENTER);
            tile.addView(worn, ExpressiveStyle.row(-1, -2, 0, 6));
        }
        return tile;
    }

    private TextView button(Context context, String label, boolean primary) {
        int color = primary ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .12f);
        TextView text = ExpressiveStyle.label(context, label, 14, ExpressiveStyle.ink(color), true);
        text.setGravity(Gravity.CENTER);
        text.setMinHeight(dp(48));
        text.setPadding(dp(8), dp(8), dp(8), dp(8));
        text.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(color, 24, 24), ExpressiveStyle.ink(color)));
        MaterialMotion.pressCard(text, false);
        return text;
    }

    private void choose(SupporterBadge badge) {
        if (busy || !own() || peer() == null || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) return;
        withSession(() -> publish(badge));
    }

    private void toggleProfile(SupporterBadge badge) {
        if (busy || !own() || peer() == null || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) return;
        withSession(() -> {
            if (busy || !own() || peer() == null || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) return;
            ArrayList<SupporterBadge> selected = new ArrayList<>(BadgesRepository.INSTANCE.profileCollectionOf(owner));
            if (!selected.remove(badge)) {
                if (selected.size() >= 3) return;
                selected.add(badge);
            }
            busy = true;
            SealPreferences.selectProfile(currentAccount, owner, selected, (data, error) -> {
                busy = false;
                if (isFinished || !own()) return;
                if (data == null) showError();
                else render(false);
            });
        });
    }

    private void withSession(Runnable action) {
        if (busy || !own() || peer() == null) return;
        if (SharedLocalPremium.hasGiftSession(currentAccount)) {
            action.run();
            return;
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Подключить коллекцию", "Connect collection"))
                .setMessage(tr("Чтобы выбор был виден всем, materialless отправит одну команду служебному боту с этого аккаунта. Будет опубликован только выбор печатей для чатов и профиля.",
                        "To share your seals, materialless sends one command to its service bot from this account. Only the choice of seals for chats and profile is published."))
                .setPositiveButton(tr("Подключить", "Connect"), (dialog, which) -> {
                    if (busy || !own() || peer() == null) return;
                    busy = true;
                    SharedLocalPremium.linkForGifts(currentAccount, ok -> {
                        busy = false;
                        if (isFinished || !own()) return;
                        if (ok) action.run(); else showError();
                    });
                })
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .create());
    }

    private void publish(SupporterBadge badge) {
        if (busy || !own() || peer() == null) return;
        busy = true;
        SealPreferences.select(currentAccount, owner, badge, (data, error) -> {
            busy = false;
            if (isFinished || !own()) return;
            if (data == null) showError();
            else render(false);
        });
    }

    private void showError() {
        if (getParentActivity() == null) return;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Не удалось выбрать печать", "Could not select seal"))
                .setMessage(tr("Проверь подключение и повтори попытку. Текущая печать не изменена.",
                        "Check your connection and try again. Your current seal has not changed."))
                .setPositiveButton("OK", null).create());
    }
}
