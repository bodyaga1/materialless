package app.exteraless.badges;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.SectionsScrollView;

import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.features.BuiltInFeatures;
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
    private boolean shownTransferReady;
    private boolean shownShowcaseReady;
    private boolean shownShowcaseEditable;
    private SealShowcases.Choice shownShowcase;
    private TextView refreshButton, refreshStatus, countLabel, slotLabel, ownershipStatus, emptyLabel;
    private final Runnable refreshListener = this::updateRefreshUi;
    private SealTransferUi transferUi;
    private NewYearClaims.State shownCampaignState;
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
        SealShowcases.addListener(refreshListener);
        SealTransferLedger.addListener(refreshListener);
        SealPreferences.refresh();
        SealShowcases.refresh();
        NewYearClaims.refresh();
        SealTransferLedger.refresh();
        transferUi = new SealTransferUi(this, owner);
        return true;
    }

    @Override public void onFragmentDestroy() {
        BadgesRepository.INSTANCE.removeListener(listener);
        SealShowcases.removeListener(refreshListener);
        SealTransferLedger.removeListener(refreshListener);
        content = null;
        refreshButton = refreshStatus = countLabel = slotLabel = ownershipStatus = emptyLabel = null;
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
        SealShowcases.refresh();
        NewYearClaims.refresh();
        SealTransferLedger.refresh();
        render(false);
    }

    private void render(boolean force) {
        if (content == null || isFinished) return;
        TLRPC.User peer = peer();
        List<SupporterBadge> collection = peer == null ? java.util.Collections.emptyList()
                : own() ? BadgesRepository.INSTANCE.collectionOf(owner) : BadgesRepository.INSTANCE.showcaseOf(owner);
        SupporterBadge main = peer == null || !own() ? null : BadgesRepository.INSTANCE.firstCollectible(owner);
        SealShowcases.Choice showcaseChoice = SealShowcases.choice(owner);
        boolean showcaseReady = SealShowcases.ready();
        boolean showcaseEditable = SealShowcases.editable();
        List<SupporterBadge> profile = peer == null ? java.util.Collections.emptyList() : BadgesRepository.INSTANCE.profileCollectionOf(owner);
        NewYearClaims.State campaignState = NewYearClaims.state();
        boolean transferReady = BadgesRepository.INSTANCE.transferOwnershipReady();
        if (!force && collection.equals(shown) && Objects.equals(main, shownMain) && profile.equals(shownProfile)
                && campaignState == shownCampaignState && transferReady == shownTransferReady
                && shownShowcaseReady == showcaseReady && shownShowcaseEditable == showcaseEditable
                && Objects.equals(shownShowcase, showcaseChoice)) {
            updateRefreshUi();
            return;
        }
        shownShowcase = showcaseChoice;
        shownShowcaseReady = showcaseReady;
        shownShowcaseEditable = showcaseEditable;
        shownCampaignState = campaignState;
        shownTransferReady = transferReady;
        shown = collection;
        shownMain = main;
        shownProfile = profile;
        content.removeAllViews();
        refreshButton = refreshStatus = countLabel = slotLabel = ownershipStatus = emptyLabel = null;
        Context context = content.getContext();
        TextView heading = ExpressiveStyle.label(context, own() ? tr("Моя коллекция", "My collection")
                : peer == null ? title() : UserObject.getUserName(peer), 26, colors.text, true);
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        countLabel = ExpressiveStyle.label(context, peer != null && (!transferReady || !own() && !showcaseReady)
                ? tr("Проверяем коллекцию…", "Checking collection…")
                : own() ? collection.size() + " / " + SupporterBadge.Kind.values().length
                    + " · " + tr("Полученные печати", "Collected seals")
                    : collection.size() + " · " + tr("Печати на витрине", "Seals on showcase"), 15, colors.secondary, false);
        content.addView(countLabel, ExpressiveStyle.row(-1, -2, 0, 6));
        refreshButton = button(context, tr("Обновить витрину", "Refresh showcase"), false);
        refreshButton.setOnClickListener(v -> refreshCollection());
        content.addView(refreshButton, ExpressiveStyle.row(-1, -2, 0, 6));
        refreshStatus = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        content.addView(refreshStatus, ExpressiveStyle.row(-1, -2, 0, 8));
        if (own()) {
            TextView info = ExpressiveStyle.label(context, tr("В чатах видна главная печать. В профиле можно носить до четырёх одновременно. Выбирай кнопкой «В профиле». Выбор сохраняется для аккаунта.",
                    "Your main seal appears in chats. Wear up to four using the In profile button. Choices are saved for your account."), 14, colors.secondary, false);
            content.addView(info, ExpressiveStyle.row(-1, -2, 0, 10));
            slotLabel = ExpressiveStyle.label(context, tr("В профиле: ", "In profile: ")
                    + (transferReady ? profile.size() + " / " + BadgesRepository.MAX_PROFILE_SEALS
                    : tr("проверяем…", "checking…")), 15, colors.text, true);
            content.addView(slotLabel, ExpressiveStyle.row(-1, -2, 0, 8));
            int rows = showcaseChoice == null ? 2 : showcaseChoice.rows();
            TextView showcase = button(context, tr("Настроить витрину", "Edit showcase") + " · "
                    + (showcaseChoice != null && showcaseChoice.hidden() ? tr("Скрыта", "Hidden")
                        : rows == 1 ? tr("1 ряд", "1 row") : tr("2 ряда", "2 rows")), false);
            showcase.setOnClickListener(v -> editShowcase());
            content.addView(showcase, ExpressiveStyle.row(-1, -2, 0, 8));
        }
        if (SealTransferProof.configured() && peer != null) {
            if (!transferReady) {
                ownershipStatus = ExpressiveStyle.label(context, "", 14, colors.secondary, false);
                content.addView(ownershipStatus, ExpressiveStyle.row(-1, -2, 0, 10));
            }
            if (own() && transferUi != null) {
                TextView gifts = button(context, tr("Подарки печатей", "Seal gifts"), false);
                gifts.setOnClickListener(v -> transferUi.openInbox());
                content.addView(gifts, ExpressiveStyle.row(-1, -2, 0, 12));
            }
        }
        if (own() && peer != null && NewYearClaims.configured()
                && collection.stream().noneMatch(badge -> badge.kind == SupporterBadge.Kind.TREE)) {
            addNewYearGift(context, campaignState);
        }
        if (collection.isEmpty()) {
            emptyLabel = ExpressiveStyle.label(context, "", 18, colors.text, true);
            content.addView(emptyLabel, ExpressiveStyle.row(-1, -2, 0, 20));
        } else {
            // Hero first, remaining seals in a compact two-column grid.
            addHero(context, main);
            LinearLayout row = null;
            for (SupporterBadge badge : collection) {
                if (badge.equals(main)) continue;
                if (row == null || row.getChildCount() == 2) {
                    row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    content.addView(row, ExpressiveStyle.row(-1, -2, 0, 10));
                }
                LinearLayout tile = makeTile(context, badge, false);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
                if (row.getChildCount() != 0) p.setMarginStart(dp(8));
                row.addView(tile, p);
            }
            if (row != null && row.getChildCount() == 1) {
                // A sole MATCH_PARENT tile next to a zero-height spacer makes a
                // horizontal WRAP_CONTENT row collapse under ScrollView measurement.
                // Let the real tile contribute its intrinsic height; retain the half width.
                View tile = row.getChildAt(0);
                LinearLayout.LayoutParams tileParams = (LinearLayout.LayoutParams) tile.getLayoutParams();
                tileParams.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                tile.setLayoutParams(tileParams);
                LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(0, 0, 1);
                spacer.setMarginStart(dp(8));
                row.addView(new View(context), spacer);
            }
        }
        if (own()) {
            TextView catalog = button(context, tr("Все печати materialless", "Browse all materialless seals"), false);
            catalog.setOnClickListener(v -> SupporterSheet.showCollection(this));
            content.addView(catalog, ExpressiveStyle.row(-1, -2, 0, 16));
        }
        updateRefreshUi();
    }

    private void refreshCollection() {
        if (isFinished || content == null) return;
        // The old retry button only refreshed transfer proofs and left the
        // actual public showcase and preference caches throttled.
        SealShowcases.refresh(true);
        SealPreferences.refresh(true);
        BadgesRepository.INSTANCE.refresh(null);
        SealTransferLedger.refresh(true);
        if (own()) NewYearClaims.retry();
    }

    /** Status-only changes must not rebuild the 3D tiles or restart their animations. */
    private void updateRefreshUi() {
        if (content == null || refreshButton == null || isFinished) return;
        SealShowcases.State state = SealShowcases.state();
        boolean refreshing = state == SealShowcases.State.LOADING;
        boolean failed = state == SealShowcases.State.FAILED;
        boolean hasShowcase = SealShowcases.ready();
        boolean ownershipFailed = SealTransferLedger.readFailed();
        refreshButton.setEnabled(!refreshing);
        refreshButton.setText(refreshing ? tr("Обновляем витрину…", "Refreshing showcase…")
                : tr("Обновить витрину", "Refresh showcase"));
        refreshStatus.setVisibility(refreshing || failed ? View.VISIBLE : View.GONE);
        refreshStatus.setText(failed ? hasShowcase
                ? tr("Не удалось обновить. Показаны последние подтверждённые настройки.",
                    "Refresh failed. Showing the last confirmed settings.")
                : tr("Не удалось загрузить витрину. Проверь подключение и повтори.",
                    "Could not load the showcase. Check your connection and retry.")
                : tr("Получаем актуальные настройки витрины…", "Getting current showcase settings…"));
        if (ownershipStatus != null) ownershipStatus.setText(ownershipFailed
                ? tr("Не удалось подтвердить владение передаваемыми печатями. Они временно скрыты. Повтори проверку кнопкой выше.",
                    "Could not verify ownership of transferable seals. They remain hidden. Retry using the button above.")
                : tr("Проверяем актуальное владение передаваемыми печатями. Они временно скрыты; сохранённый выбор не изменён.",
                    "Verifying current ownership of transferable seals. They are temporarily hidden; saved choices have not changed."));
        if (peer() != null && countLabel != null && (!shownTransferReady || !own() && !hasShowcase))
            countLabel.setText(!shownTransferReady && ownershipFailed ? tr("Владение не подтверждено", "Ownership not verified")
                    : !own() && !hasShowcase && failed ? tr("Витрина недоступна", "Showcase unavailable")
                    : tr("Проверяем коллекцию…", "Checking collection…"));
        if (slotLabel != null && !shownTransferReady)
            slotLabel.setText(tr("В профиле: ", "In profile: ") + (ownershipFailed ? tr("не подтверждено", "not verified") : tr("проверяем…", "checking…")));
        if (emptyLabel != null)
            emptyLabel.setText(!own() && !hasShowcase ? failed ? tr("Витрина недоступна", "Showcase unavailable")
                    : tr("Загружаем витрину…", "Loading showcase…")
                    : !shownTransferReady ? ownershipFailed ? tr("Не удалось проверить печати", "Could not verify seals")
                        : tr("Проверяем печати…", "Checking seals…")
                    : own() ? tr("Пока нет полученных печатей", "No seals collected yet")
                    : tr("Витрина пуста", "Showcase is empty"));
    }

    private void editShowcase() {
        if (isFinished || busy || !own() || peer() == null || getParentActivity() == null || !transferReadyForChoice()) return;
        if (!SealShowcases.editable()) {
            refreshCollection();
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(tr("Витрина пока недоступна", "Showcase is not available yet"))
                    .setMessage(tr("Проверь подключение и повтори попытку. Твой выбор не изменён.",
                            "Check your connection and try again. Your choices are unchanged."))
                    .setPositiveButton("OK", null).create());
            return;
        }
        List<SupporterBadge> owned = BadgesRepository.INSTANCE.collectionOf(owner);
        SealShowcases.Choice choice = SealShowcases.choice(owner);
        int[] rows = {choice != null ? choice.rows() : BuiltInFeatures.compactSealShowcase() ? 1 : 2};
        boolean[] hidden = {choice != null && choice.hidden()};
        boolean[] orbit = {choice != null && choice.orbit()};
        ArrayList<SupporterBadge> selection = new ArrayList<>(SealShowcases.selectedOwned(owned, choice));
        if (selection.size() > rows[0] * SealShowcases.COLUMNS)
            selection.subList(rows[0] * SealShowcases.COLUMNS, selection.size()).clear();
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(getParentActivity(), getResourceProvider(),
                tr("Моя витрина", "My showcase"));
        sheet.addSubtitle(tr("Выбери печати и их порядок. Это увидят другие пользователи materialless. Печати вне витрины останутся в твоей коллекции.",
                "Choose the seals and their order. Other materialless users will see this showcase. Hidden seals remain in your collection."));
        Context context = sheet.getContext();
        LinearLayout editor = new LinearLayout(context);
        editor.setOrientation(LinearLayout.VERTICAL);
        sheet.addContentView(editor);
        Runnable[] redraw = new Runnable[1];
        redraw[0] = () -> {
            editor.removeAllViews();
            TextView visibility = button(context, hidden[0] ? tr("Витрина скрыта · Показать", "Showcase hidden · Show")
                    : tr("Витрина видна · Скрыть", "Showcase visible · Hide"), !hidden[0]);
            visibility.setSelected(!hidden[0]);
            visibility.setOnClickListener(v -> {
                hidden[0] = !hidden[0];
                redraw[0].run();
            });
            editor.addView(visibility, ExpressiveStyle.row(-1, -2, 0, 8));
            // Visibility is independent from the staged selection, so hiding
            // and restoring never clears an ordered showcase.
            if (hidden[0]) {
                editor.addView(ExpressiveStyle.label(context, tr("Витрина не будет видна ни тебе, ни другим. Здесь её можно включить обратно.",
                        "The showcase is hidden for you and others. You can show it again here."), 14, colors.secondary, false),
                        ExpressiveStyle.row(-1, -2, 4, 8));
            }
            TextView orbitChoice = button(context, orbit[0] ? tr("Печати вокруг аватара · Вкл.", "Seals around avatar · On")
                    : tr("Печати вокруг аватара · Выкл.", "Seals around avatar · Off"), orbit[0]);
            orbitChoice.setSelected(orbit[0]);
            orbitChoice.setOnClickListener(v -> {
                orbit[0] = !orbit[0];
                redraw[0].run();
            });
            editor.addView(orbitChoice, ExpressiveStyle.row(-1, -2, 0, 8));
            editor.addView(ExpressiveStyle.label(context, tr("До восьми выбранных печатей будут летать вокруг аватара. Их можно перетягивать. Эта настройка не зависит от видимости витрины.",
                    "Up to eight selected seals will fly around your avatar. You can drag them. This setting is independent of showcase visibility."), 14, colors.secondary, false),
                    ExpressiveStyle.row(-1, -2, 4, 8));
            LinearLayout rowOptions = new LinearLayout(context);
            for (int i = 1; i <= 2; i++) {
                final int count = i;
                TextView option = button(context, i == 1 ? tr("1 ряд · 4", "1 row · 4") : tr("2 ряда · 8", "2 rows · 8"), rows[0] == i);
                option.setSelected(rows[0] == i);
                option.setEnabled(selection.size() <= i * SealShowcases.COLUMNS);
                option.setAlpha(option.isEnabled() ? 1f : .45f);
                option.setOnClickListener(v -> { rows[0] = count; redraw[0].run(); });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
                if (i > 1) params.setMarginStart(dp(6));
                rowOptions.addView(option, params);
            }
            editor.addView(rowOptions, ExpressiveStyle.row(-1, -2, 0, 10));
            TextView selectedCount = ExpressiveStyle.label(context,
                    tr("На витрине: ", "On showcase: ") + selection.size() + " / " + rows[0] * SealShowcases.COLUMNS,
                    14, colors.secondary, true);
            editor.addView(selectedCount, ExpressiveStyle.row(-1, -2, 4, 8));
            // Selected seals are rendered first in *exactly* the public order;
            // controls are explicit and accessible, not dependent on drag precision.
            ArrayList<SupporterBadge> order = new ArrayList<>(selection);
            for (SupporterBadge badge : owned) if (!order.contains(badge)) order.add(badge);
            for (SupporterBadge badge : order) {
                int index = selection.indexOf(badge);
                LinearLayout row = new LinearLayout(context);
                row.setGravity(Gravity.CENTER_VERTICAL);
                ImageView art = new ImageView(context);
                art.setImageBitmap(SupporterSealDrawable.artwork(context, badge.kind));
                art.setScaleType(ImageView.ScaleType.FIT_CENTER);
                art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(art, new LinearLayout.LayoutParams(dp(42), dp(42)));
                String name = SupporterSheet.kindName(badge.kind);
                TextView toggle = button(context, (index >= 0 ? (index + 1) + ". " : "+ ") + name, index >= 0);
                toggle.setSelected(index >= 0);
                toggle.setContentDescription((index >= 0 ? tr("Скрыть ", "Hide ") : tr("Показать ", "Show ")) + name);
                toggle.setEnabled(index >= 0 || selection.size() < rows[0] * SealShowcases.COLUMNS);
                toggle.setAlpha(toggle.isEnabled() ? 1f : .55f);
                toggle.setOnClickListener(v -> {
                    if (!selection.remove(badge) && selection.size() < rows[0] * SealShowcases.COLUMNS) selection.add(badge);
                    redraw[0].run();
                });
                row.addView(toggle, new LinearLayout.LayoutParams(0, -2, 1));
                if (index >= 0) {
                    for (int dir : new int[]{-1, 1}) {
                        TextView move = button(context, dir < 0 ? "↑" : "↓", false);
                        move.setContentDescription((dir < 0 ? tr("Выше: ", "Move up: ") : tr("Ниже: ", "Move down: ")) + name);
                        int target = index + dir;
                        move.setEnabled(target >= 0 && target < selection.size());
                        move.setAlpha(move.isEnabled() ? 1f : .45f);
                        move.setOnClickListener(v -> {
                            java.util.Collections.swap(selection, selection.indexOf(badge), target);
                            redraw[0].run();
                        });
                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(48), -2);
                        params.setMarginStart(dp(4));
                        row.addView(move, params);
                    }
                }
                editor.addView(row, ExpressiveStyle.row(-1, -2, 0, 4));
            }
        };
        redraw[0].run();
        boolean[] save = {false};
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Сохранить", "Save"), false, () -> save[0] = true);
        final int account = currentAccount;
        showDialog(sheet, d -> {
            if (!save[0]) return;
            final List<SupporterBadge> selected = List.copyOf(selection);
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinished || isRemovingFromStack() || currentAccount != account || !own()) return;
                withSession(() -> {
                    if (isFinished || busy || currentAccount != account || !own() || peer() == null || !transferReadyForChoice()) return;
                    busy = true;
                    SealShowcases.select(account, owner, rows[0], selected, hidden[0], orbit[0], (data, error) -> {
                        busy = false;
                        if (isFinished || currentAccount != account || !own()) return;
                        if (data == null) showError();
                        else render(false);
                    });
                });
            });
        });
    }

    private void addNewYearGift(Context context, NewYearClaims.State state) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(16), dp(12), dp(16), dp(16));
        tile.setBackground(ExpressiveStyle.shape(colors.hero, 28, 28));
        TextView chip = ExpressiveStyle.label(context, tr("Лимитированный подарок", "Limited-time gift"), 13,
                ExpressiveStyle.ink(colors.primary), true);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setBackground(ExpressiveStyle.shape(colors.primary, 20, 20));
        tile.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        SupporterSealView preview = new SupporterSealView(context, null, SupporterBadge.Kind.TREE, getResourceProvider());
        preview.setContinuousShowcase(true);
        tile.addView(preview, new LinearLayout.LayoutParams(-1, dp(178)));
        TextView title = ExpressiveStyle.label(context, tr("Новогоднее печенье 2027", "New Year Cookie 2027"), 20, colors.text, true);
        title.setGravity(Gravity.CENTER);
        tile.addView(title, new LinearLayout.LayoutParams(-1, -2));
        String description = switch (state) {
            case UPCOMING -> tr("Подарок откроется 31 декабря в 00:00 UTC.", "The gift opens December 31 at 00:00 UTC.");
            case OPEN -> tr("Бесплатно, один номер на аккаунт. Успей забрать до конца 7 января (UTC). Ёлочка останется у тебя навсегда. Номер печати и ID владельца будут видны в materialless.",
                    "Free, one numbered seal per account. Claim by the end of January 7 (UTC). Keep your tree forever. The seal number and owner ID will be visible in materialless.");
            case CLOSED -> tr("Выдача завершилась 7 января. Уже полученные ёлочки остаются в коллекции. Если подарок не отобразился после получения, восстанови его здесь.",
                    "The event ended January 7. Previously claimed trees stay in your collection. Recover your tree here if it did not appear after claiming.");
            case UNAVAILABLE -> tr("Подарок пока недоступен. Проверь подключение и повтори проверку.", "The gift is not available right now. Check your connection and try again.");
            default -> tr("Проверяем доступность новогоднего подарка.", "Checking New Year gift availability.");
        };
        TextView info = ExpressiveStyle.label(context, description, 14, colors.secondary, false);
        info.setGravity(Gravity.CENTER);
        tile.addView(info, ExpressiveStyle.row(-1, -2, 0, 6));
        String label = busy ? tr("Подожди…", "Please wait…") : switch (state) {
            case OPEN -> tr("Забрать подарок", "Claim gift");
            case UPCOMING -> tr("Скоро", "Coming soon");
            case CLOSED -> tr("Восстановить полученный подарок", "Recover claimed gift");
            default -> tr("Проверить доступность", "Check availability");
        };
        TextView action = button(context, label, state == NewYearClaims.State.OPEN && !busy);
        action.setEnabled(!busy && state != NewYearClaims.State.UPCOMING);
        action.setOnClickListener(v -> {
            if (state == NewYearClaims.State.OPEN || state == NewYearClaims.State.CLOSED) {
                withSession(true, this::claimNewYear);
            } else {
                NewYearClaims.retry();
            }
        });
        tile.addView(action, ExpressiveStyle.row(-1, -2, 0, 12));
        content.addView(tile, ExpressiveStyle.row(-1, -2, 0, 16));
    }

    private void claimNewYear() {
        if (busy || !own() || peer() == null || !NewYearClaims.configured()
                || BadgesRepository.INSTANCE.collectibleOf(owner, SupporterBadge.Kind.TREE.displayId) != null) return;
        busy = true;
        render(true);
        NewYearClaims.claim(currentAccount, owner, (data, error) -> {
            busy = false;
            if (isFinished || isRemovingFromStack() || !own() || content == null) return;
            render(true);
            SupporterBadge badge = BadgesRepository.INSTANCE.collectibleOf(owner, SupporterBadge.Kind.TREE.displayId);
            if (data != null && badge != null && peer() != null) {
                SupporterSheet.showClaimed(this, peer(), badge);
            } else {
                NewYearClaims.retry();
                if (getParentActivity() == null) return;
                String explanation = "campaign_closed".equals(error)
                        ? tr("Выдача ещё не началась или уже закончилась. Новый подарок получить нельзя.",
                            "The event has not started or has ended. A new gift cannot be claimed now.")
                        : "already_owned".equals(error)
                        ? tr("Ёлочка уже была выдана этому аккаунту. Обнови коллекцию.",
                            "A tree has already been issued to this account. Refresh your collection.")
                        : tr("Не удалось подтвердить подарок. Проверь подключение и повтори попытку.",
                            "The gift could not be verified. Check your connection and try again.");
                showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                        .setTitle(tr("Новогодний подарок", "New Year gift"))
                        .setMessage(explanation).setPositiveButton("OK", null).create());
            }
        });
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
            if (SealTransferProof.configured() && SealTransferProof.transferable(badge) && transferUi != null) {
                TextView gift = button(context, tr("Подарить", "Gift"), false);
                gift.setOnClickListener(v -> transferUi.beginOffer(badge));
                tile.addView(gift, ExpressiveStyle.row(-1, -2, 0, 6));
            }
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

    private boolean transferReadyForChoice() {
        if (BadgesRepository.INSTANCE.transferOwnershipReady()) return true;
        SealTransferLedger.refresh(true);
        if (getParentActivity() != null) showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Проверка владения", "Checking ownership"))
                .setMessage(SealTransferLedger.readFailed()
                        ? tr("Не удалось подтвердить владение. Проверь подключение и повтори. Твой выбор сохранён.",
                            "Ownership verification failed. Check your connection and retry. Your choices are preserved.")
                        : tr("Подожди подтверждения владения печатями. Твой выбор сохранён.", "Wait for seal ownership verification. Your choices are preserved."))
                .setPositiveButton("OK", null).create());
        return false;
    }

    private void choose(SupporterBadge badge) {
        if (!transferReadyForChoice()) return;
        if (busy || !own() || peer() == null || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) return;
        withSession(() -> publish(badge));
    }

    private void toggleProfile(SupporterBadge badge) {
        if (!transferReadyForChoice()) return;
        if (busy || !own() || peer() == null || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) return;
        withSession(() -> {
            if (!transferReadyForChoice() || busy || !own() || peer() == null || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) return;
            ArrayList<SupporterBadge> selected = new ArrayList<>(BadgesRepository.INSTANCE.profileCollectionOf(owner));
            if (!selected.remove(badge)) {
                if (selected.size() >= BadgesRepository.MAX_PROFILE_SEALS) {
                    if (getParentActivity() == null) return;
                    ExpressiveActionSheet sheet = new ExpressiveActionSheet(getParentActivity(), getResourceProvider(),
                            tr("В профиле уже четыре печати", "Four seals in your profile"));
                    sheet.addSubtitle(tr("Сними одну печать, чтобы добавить другую.", "Remove one seal to add another."));
                    sheet.addCenteredChoice(tr("Понятно", "Got it"), true, false, null);
                    showDialog(sheet);
                    return;
                }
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

    private void withSession(Runnable action) { withSession(false, action); }

    private void withSession(boolean claiming, Runnable action) {
        if (busy || !own() || peer() == null || getParentActivity() == null) return;
        if (SharedLocalPremium.hasGiftSession(currentAccount)) {
            action.run();
            return;
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Подключить коллекцию", "Connect collection"))
                .setMessage(claiming ? tr("Чтобы выдать один подарок на аккаунт, materialless подтвердит этот аккаунт через служебного бота. Номер печати и ID владельца будут видны в materialless.",
                        "To issue one gift per account, materialless verifies this account through its service bot. The seal number and owner ID will be visible in materialless.")
                        : tr("Чтобы выбор был виден всем, materialless отправит одну команду служебному боту с этого аккаунта. Будет опубликован только выбор печатей для чатов, профиля или витрины.",
                        "To share your seals, materialless sends one command to its service bot from this account. Only the choice of seals for chats, profile or showcase is published."))
                .setPositiveButton(tr("Подключить", "Connect"), (dialog, which) -> {
                    if (busy || !own() || peer() == null) return;
                    busy = true;
                    if (claiming) render(true);
                    SharedLocalPremium.linkForGifts(currentAccount, ok -> {
                        busy = false;
                        if (isFinished || !own()) return;
                        if (claiming) render(true);
                        if (ok) action.run(); else showError();
                    });
                })
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .create());
    }

    private void publish(SupporterBadge badge) {
        if (!transferReadyForChoice()) return;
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
