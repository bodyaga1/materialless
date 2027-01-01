package app.exteraless.badges;

import android.content.Context;
import android.content.res.Resources;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.text.TextUtils;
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
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.SectionsScrollView;

import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.appearance.MaterialMotion;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

import tw.nekomimi.nekogram.ui.icons.IconsResources;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

/** Only verified, actually owned seals enter the public collection. */
public final class SealCollectionActivity extends BaseFragment {
    private static final int MENU_REFRESH = 104;
    private final long owner;
    private LinearLayout content;
    private ExpressiveStyle colors;
    private boolean busy;
    private boolean shownTransferReady;
    private boolean shownShowcaseReady;
    private boolean shownShowcaseEditable;
    private SealShowcases.Choice shownShowcase;
    private ActionBarMenuItem refreshButton;
    private boolean shownNameHidden, shownNameVisibilitySupported, shownNamesReady;
    private TextView refreshStatus, countLabel, slotLabel, emptyLabel;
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
        refreshButton = null;
        refreshStatus = countLabel = slotLabel = emptyLabel = null;
        super.onFragmentDestroy();
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override public View createView(Context context) {
        colors = new ExpressiveStyle(getResourceProvider());
        actionBar.setTitle(tr("Коллекция", "Collection"));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        refreshButton = actionBar.createMenu().addItem(MENU_REFRESH, R.drawable.msg_retry, getResourceProvider());
        refreshButton.setContentDescription(tr("Обновить витрину", "Refresh showcase"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == MENU_REFRESH && SealShowcases.state() != SealShowcases.State.LOADING) refreshCollection();
            }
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
        SupporterBadge main = peer == null || !own() ? null : BadgesRepository.INSTANCE.preferredCollectible(owner);
        boolean nameHidden = SealPreferences.nameHidden(owner);
        boolean nameVisibilitySupported = SealPreferences.nameVisibilitySupported();
        boolean namesReady = SealPreferences.namesReady();
        SealShowcases.Choice showcaseChoice = SealShowcases.choice(owner);
        boolean showcaseReady = SealShowcases.ready();
        boolean showcaseEditable = SealShowcases.editable();
        List<SupporterBadge> profile = peer == null ? java.util.Collections.emptyList() : BadgesRepository.INSTANCE.profileCollectionOf(owner);
        NewYearClaims.State campaignState = NewYearClaims.state();
        boolean transferReady = BadgesRepository.INSTANCE.transferOwnershipReady();
        if (!force && collection.equals(shown) && Objects.equals(main, shownMain) && profile.equals(shownProfile)
                && campaignState == shownCampaignState && transferReady == shownTransferReady
                && shownShowcaseReady == showcaseReady && shownShowcaseEditable == showcaseEditable
                && shownNameHidden == nameHidden && shownNameVisibilitySupported == nameVisibilitySupported && shownNamesReady == namesReady
                && Objects.equals(shownShowcase, showcaseChoice)) {
            updateRefreshUi();
            return;
        }
        shownNameHidden = nameHidden;
        shownNameVisibilitySupported = nameVisibilitySupported;
        shownNamesReady = namesReady;
        shownShowcase = showcaseChoice;
        shownShowcaseReady = showcaseReady;
        shownShowcaseEditable = showcaseEditable;
        shownCampaignState = campaignState;
        shownTransferReady = transferReady;
        shown = collection;
        shownMain = main;
        shownProfile = profile;
        content.removeAllViews();
        refreshStatus = countLabel = slotLabel = emptyLabel = null;
        Context context = content.getContext();
        TextView heading = ExpressiveStyle.label(context, own() ? tr("Моя коллекция", "My collection")
                : peer == null ? title() : UserObject.getUserName(peer), 26, colors.text, true);
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        countLabel = ExpressiveStyle.label(context, peer != null && (!transferReady || !own() && !showcaseReady)
                ? tr("Проверяем коллекцию…", "Checking collection…")
                : own() ? collection.size() + " / " + SupporterBadge.Kind.availableKinds().length
                    + " · " + tr("Полученные печати", "Collected seals")
                    : collection.size() + " · " + tr("Печати на витрине", "Seals on showcase"), 15, colors.secondary, false);
        content.addView(countLabel, ExpressiveStyle.row(-1, -2, 0, 6));
        addRefreshRow(context);
        if (own()) {
            TextView info = ExpressiveStyle.label(context, tr("Главную печать и ещё до трёх печатей можно показывать рядом с именем. Скрытие из ника не меняет витрину и орбиту.",
                    "Wear your main seal and up to three more beside your name. Hiding them does not affect the showcase or orbit."), 14, colors.secondary, false);
            content.addView(info, ExpressiveStyle.row(-1, -2, 0, 10));
            slotLabel = ExpressiveStyle.label(context, tr("В профиле: ", "In profile: ")
                    + (nameHidden ? tr("скрыты из ника", "hidden from name") : transferReady && namesReady ? profile.size() + " / " + BadgesRepository.MAX_PROFILE_SEALS
                    : tr("проверяем…", "checking…")), 15, colors.text, true);
            content.addView(slotLabel, ExpressiveStyle.row(-1, -2, 0, 8));
            TextView visibility = button(context, nameHidden
                    ? tr("Показывать печати в нике", "Show seals beside name")
                    : tr("Скрыть печати из ника", "Hide seals beside name"), nameHidden);
            visibility.setEnabled(nameVisibilitySupported && peer != null);
            visibility.setAlpha(visibility.isEnabled() ? 1f : .45f);
            visibility.setOnClickListener(v -> toggleNameVisibility(!SealPreferences.nameHidden(owner)));
            content.addView(visibility, ExpressiveStyle.row(-1, -2, 0, 8));
            if (!nameVisibilitySupported) {
                TextView unavailable = ExpressiveStyle.label(context, tr("Скрытие доступно после обновления сервиса.", "Hiding requires the updated service."),
                        12, colors.secondary, false);
                content.addView(unavailable, ExpressiveStyle.row(-1, -2, 0, 4));
            }
            int rows = showcaseChoice == null ? 2 : showcaseChoice.rows();
            TextView showcase = button(context, tr("Настроить витрину", "Edit showcase") + " · "
                    + (showcaseChoice != null && showcaseChoice.hidden() ? tr("Скрыта", "Hidden")
                        : rows == 1 ? tr("1 ряд", "1 row") : tr("2 ряда", "2 rows")), false);
            showcase.setOnClickListener(v -> editShowcase());
            content.addView(showcase, ExpressiveStyle.row(-1, -2, 0, 8));
            TextView orbitAnimation = button(context, tr("Анимация печатей", "Seal animation") + " · "
                    + (BuiltInFeatures.exteraSealOrbit() ? "exteraGram" : "materialless"), false);
            orbitAnimation.setOnClickListener(v -> chooseOrbitAnimation());
            content.addView(orbitAnimation, ExpressiveStyle.row(-1, -2, 0, 8));
        }
        if (SealTransferProof.configured() && peer != null) {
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
                    row = new SealGridRow(context);
                    content.addView(row, ExpressiveStyle.row(-1, -2, 0, 10));
                }
                LinearLayout tile = makeTile(context, badge, false);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                if (row.getChildCount() != 0) p.setMarginStart(dp(8));
                row.addView(tile, p);
            }
            if (row != null && row.getChildCount() == 1) {
                // Reserve the other column's width without contributing any height.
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

    /** A stable, compact status and retry affordance, without a second full-width pill. */
    private void addRefreshRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12), dp(4), dp(12), dp(4));
        row.setBackground(ExpressiveStyle.shape(colors.surface, 20, 20));
        refreshStatus = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        // Reserve the same two lines in every state, including idle, so status
        // changes never move the tiles. The full message is available to TalkBack.
        int statusLines = context.getResources().getConfiguration().fontScale > 1.3f ? 3 : 2;
        refreshStatus.setMinLines(statusLines);
        refreshStatus.setMaxLines(statusLines);
        refreshStatus.setEllipsize(TextUtils.TruncateAt.END);
        refreshStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(refreshStatus, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(row, ExpressiveStyle.row(-1, -2, 0, 10));
    }

    /** Grid rows grow to the tallest natural tile, never to the remaining scroll viewport. */
    private static final class SealGridRow extends LinearLayout {
        SealGridRow(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setBaselineAligned(false);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            // ScrollView.fillViewport can measure the list twice. Recompute
            // every text slot from its natural height at the actual column width.
            // Never retain an aligned height after rotation or font-scale changes.
            LinearLayout first = getChildCount() == 2 && getChildAt(0) instanceof LinearLayout
                    ? (LinearLayout) getChildAt(0) : null;
            LinearLayout second = getChildCount() == 2 && getChildAt(1) instanceof LinearLayout
                    ? (LinearLayout) getChildAt(1) : null;
            if (first != null && second != null) {
                resetSlots(first);
                resetSlots(second);
            }
            int natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            super.onMeasure(widthSpec, natural);
            if (first != null && second != null) {
                boolean changed = false;
                // Grid tiles share these ordered slots: art (fixed height), name,
                // serial, date, detail and other actions. Optional actions are last.
                for (int i = 1; i < Math.min(first.getChildCount(), second.getChildCount()); i++) {
                    View a = first.getChildAt(i);
                    View b = second.getChildAt(i);
                    int height = Math.max(a.getMeasuredHeight(), b.getMeasuredHeight());
                    if (a.getMeasuredHeight() != height) {
                        a.getLayoutParams().height = height;
                        a.forceLayout();
                        first.forceLayout();
                        changed = true;
                    }
                    if (b.getMeasuredHeight() != height) {
                        b.getLayoutParams().height = height;
                        b.forceLayout();
                        second.forceLayout();
                        changed = true;
                    }
                }
                if (changed) super.onMeasure(widthSpec, natural);
            }
            int rowHeight = getMeasuredHeight();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == View.GONE || child.getLayoutParams().height == 0) continue;
                if (child.getMeasuredHeight() != rowHeight) {
                    child.measure(MeasureSpec.makeMeasureSpec(child.getMeasuredWidth(), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                }
            }
        }

        private void resetSlots(LinearLayout tile) {
            for (int i = 1; i < tile.getChildCount(); i++) {
                View slot = tile.getChildAt(i);
                if (slot.getLayoutParams().height != LinearLayout.LayoutParams.WRAP_CONTENT) {
                    slot.getLayoutParams().height = LinearLayout.LayoutParams.WRAP_CONTENT;
                    slot.forceLayout();
                    tile.forceLayout();
                }
            }
        }
    }

    private void refreshCollection() {
        if (isFinished || content == null) return;
        // The old retry button only refreshed transfer proofs and left the
        // actual public showcase and preference caches throttled.
        SealShowcases.refresh(true);
        SealPreferences.refresh(true);
        BadgesRepository.INSTANCE.refresh((ok, message) -> {
            // The server may have completed its catalogue sync between reads.
            if (ok && !isFinished && !BadgesRepository.INSTANCE.transferOwnershipReady()) {
                SealTransferLedger.refresh(true);
            }
        });
        SealTransferLedger.refresh(true);
        NewYearClaims.retry();
    }

    /** Only fixed categories from the proof reader; never display server text or credentials. */
    private static String ownershipErrorLabel() {
        return switch (SealTransferLedger.readError()) {
            case "network" -> tr("Печати: ошибка сети", "Seals: connection failed");
            case "timeout" -> tr("Печати: истекло время проверки", "Seals: verification timed out");
            case "http_403" -> tr("Печати: доступ к серверу отклонён", "Seals: server access denied");
            case "transfer_unavailable" -> tr("Печати: сервис владения недоступен", "Seals: ownership service unavailable");
            case "catalogue_unavailable" -> tr("Печати: каталог недоступен", "Seals: catalogue unavailable");
            case "catalogue_mismatch" -> tr("Печати: версии каталога не совпали", "Seals: catalogue versions differ");
            case "server" -> tr("Печати: ошибка сервера", "Seals: server error");
            default -> tr("Передаваемые печати не подтверждены", "Transferable seals not verified");
        };
    }

    /** Status-only changes must not rebuild the 3D tiles or restart their animations. */
    private void updateRefreshUi() {
        if (content == null || refreshButton == null || refreshStatus == null || isFinished) return;
        SealShowcases.State state = SealShowcases.state();
        boolean refreshing = state == SealShowcases.State.LOADING;
        boolean failed = state == SealShowcases.State.FAILED;
        boolean hasShowcase = SealShowcases.ready();
        boolean ownershipFailed = SealTransferLedger.readFailed();
        refreshButton.setEnabled(!refreshing);
        refreshButton.setAlpha(refreshing ? .45f : 1f);
        refreshButton.setContentDescription(refreshing ? tr("Обновляем витрину…", "Refreshing showcase…")
                : tr("Обновить витрину", "Refresh showcase"));
        String status = failed ? hasShowcase
                ? tr("Ошибка обновления · последние подтверждённые данные", "Refresh failed · last confirmed data")
                : tr("Витрина недоступна", "Showcase unavailable")
                : refreshing ? tr("Обновляем витрину…", "Refreshing showcase…")
                : hasShowcase ? tr("Витрина загружена", "Showcase loaded") : tr("Витрина", "Showcase");
        if (SealTransferProof.configured() && peer() != null && !shownTransferReady) {
            status += "\n" + (ownershipFailed ? ownershipErrorLabel()
                    : tr("Проверяем владение…", "Checking ownership…"));
        }
        refreshStatus.setTextColor(failed || ownershipFailed && !shownTransferReady
                ? getThemedColor(Theme.key_text_RedRegular) : colors.secondary);
        if (!status.contentEquals(refreshStatus.getText())) {
            refreshStatus.setText(status);
            refreshStatus.setContentDescription(status);
        }
        if (peer() != null && countLabel != null && (!shownTransferReady || !own() && !hasShowcase))
            countLabel.setText(!shownTransferReady && ownershipFailed ? tr("Владение не подтверждено", "Ownership not verified")
                    : !own() && !hasShowcase && failed ? tr("Витрина недоступна", "Showcase unavailable")
                    : tr("Проверяем коллекцию…", "Checking collection…"));
        if (slotLabel != null && !shownTransferReady && !shownNameHidden)
            slotLabel.setText(tr("В профиле: ", "In profile: ") + (ownershipFailed ? tr("не подтверждено", "not verified") : tr("проверяем…", "checking…")));
        if (emptyLabel != null)
            emptyLabel.setText(!own() && !hasShowcase ? failed ? tr("Витрина недоступна", "Showcase unavailable")
                    : tr("Загружаем витрину…", "Loading showcase…")
                    : !shownTransferReady ? ownershipFailed ? tr("Не удалось проверить печати", "Could not verify seals")
                        : tr("Проверяем печати…", "Checking seals…")
                    : own() ? tr("Пока нет полученных печатей", "No seals collected yet")
                    : tr("Витрина пуста", "Showcase is empty"));
    }

    private void chooseOrbitAnimation() {
        if (isFinished || getParentActivity() == null) return;
        String[] names = {"materialless", "exteraGram"};
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(getParentActivity(), getResourceProvider(),
                tr("Анимация печатей вокруг аватара", "Seal animation around avatar"));
        sheet.addSubtitle(tr("Стиль меняется только на этом устройстве. Витрина и выбранные печати сохраняются.",
                "Only the animation on this device changes. Your showcase and selected seals stay the same."));
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            boolean selected = BuiltInFeatures.exteraSealOrbit() == (i == 1);
            sheet.addCenteredChoice(names[i] + (selected ? " · " + tr("Выбрано", "Selected") : ""), selected, false, () -> {
                    if (BuiltInFeatures.exteraSealOrbit() == (index == 1)) return;
                    BuiltInFeatures.setBool(BuiltInFeatures.EXTERA_SEAL_ORBIT, index == 1);
                    // Presentation only; works even while the showcase server is unavailable.
                    BadgesRepository.INSTANCE.presentationChanged();
                    render(true);
                });
        }
        sheet.addCenteredChoice(tr("Отмена", "Cancel"), false, true, null);
        showDialog(sheet);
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
        ArrayList<SupporterBadge> orbitSelection = new ArrayList<>(SealShowcases.orbitSelectedOwned(owned, choice));
        boolean[] explicitOrbit = {choice != null && choice.orbitCaptions() != null};
        boolean[] editingOrbit = {false};
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(getParentActivity(), getResourceProvider(),
                tr("Мои печати", "My seals"));
        sheet.prioritizeContentScrolling();
        sheet.addSubtitle(tr("Настрой витрину и печати вокруг аватара отдельно. Выбранные печати увидят другие пользователи materialless.",
                "Choose showcase and avatar orbit seals separately. Other materialless users will see your selections."));
        Context context = sheet.getContext();
        LinearLayout editor = new LinearLayout(context);
        editor.setOrientation(LinearLayout.VERTICAL);
        sheet.addContentView(editor);
        Runnable[] redraw = new Runnable[1];
        LinearLayout modes = new LinearLayout(context);
        TextView[] modeButtons = new TextView[2];
        for (int i = 0; i < 2; i++) {
            final boolean orbitMode = i == 1;
            TextView mode = modeButtons[i] = button(context, orbitMode ? tr("Вокруг аватара", "Around avatar")
                    : tr("Витрина", "Showcase"), false);
            mode.setOnClickListener(v -> { editingOrbit[0] = orbitMode; redraw[0].run(); });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) params.setMarginStart(dp(6));
            modes.addView(mode, params);
        }
        editor.addView(modes, ExpressiveStyle.row(-1, -2, 0, 10));
        TextView orbitChoice = button(context, "", false);
        orbitChoice.setOnClickListener(v -> { orbit[0] = !orbit[0]; redraw[0].run(); });
        editor.addView(orbitChoice, ExpressiveStyle.row(-1, -2, 0, 8));
        TextView orbitHint = ExpressiveStyle.label(context, tr("До восьми печатей будут летать вокруг аватара. Этот список не зависит от числа рядов и видимости витрины.",
                "Up to eight seals fly around your avatar. This list is independent of showcase rows and visibility."), 14, colors.secondary, false);
        editor.addView(orbitHint, ExpressiveStyle.row(-1, -2, 4, 8));
        TextView separate = button(context, tr("Использовать отдельный выбор", "Use separate selection"), false);
        separate.setOnClickListener(v -> { explicitOrbit[0] = true; redraw[0].run(); });
        editor.addView(separate, ExpressiveStyle.row(-1, -2, 0, 8));

        TextView visibility = button(context, "", false);
        visibility.setOnClickListener(v -> { hidden[0] = !hidden[0]; redraw[0].run(); });
        editor.addView(visibility, ExpressiveStyle.row(-1, -2, 0, 8));
        // Visibility is independent from the staged selection, so hiding
        // and restoring never clears an ordered showcase.
        TextView visibilityHint = ExpressiveStyle.label(context, tr("Витрина не будет видна ни тебе, ни другим. Здесь её можно включить обратно.",
                "The showcase is hidden for you and others. You can show it again here."), 14, colors.secondary, false);
        editor.addView(visibilityHint, ExpressiveStyle.row(-1, -2, 4, 8));
        LinearLayout rowOptions = new LinearLayout(context);
        TextView[] rowButtons = new TextView[2];
        for (int i = 1; i <= 2; i++) {
            final int count = i;
            TextView option = rowButtons[i - 1] = button(context, i == 1 ? tr("1 ряд · 4", "1 row · 4") : tr("2 ряда · 8", "2 rows · 8"), false);
            option.setOnClickListener(v -> {
                if (selection.size() > count * SealShowcases.COLUMNS) return;
                rows[0] = count;
                redraw[0].run();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 1) params.setMarginStart(dp(6));
            rowOptions.addView(option, params);
        }
        editor.addView(rowOptions, ExpressiveStyle.row(-1, -2, 0, 10));
        TextView selectedCount = ExpressiveStyle.label(context, "", 14, colors.secondary, true);
        editor.addView(selectedCount, ExpressiveStyle.row(-1, -2, 4, 8));

        LinearLayout sealRows = new LinearLayout(context);
        sealRows.setOrientation(LinearLayout.VERTICAL);
        editor.addView(sealRows, ExpressiveStyle.row(-1, -2, 0, 0));
        Resources resources = getParentActivity().getResources();
        IconsResources icons = resources instanceof IconsResources ? (IconsResources) resources : new IconsResources(resources);
        HashMap<SupporterBadge, ShowcaseRow> keyedRows = new HashMap<>();
        for (SupporterBadge badge : owned) {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            ImageView art = new ImageView(context);
            art.setImageBitmap(SupporterSealDrawable.artwork(context, badge.kind));
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(art, new LinearLayout.LayoutParams(dp(42), dp(42)));
            String name = SupporterSheet.kindName(badge.kind);
            TextView toggle = button(context, name, false);
            toggle.setOnClickListener(v -> {
                boolean orbitMode = editingOrbit[0];
                ArrayList<SupporterBadge> activeSelection = orbitMode ? orbitSelection : selection;
                int limit = (orbitMode ? 2 : rows[0]) * SealShowcases.COLUMNS;
                if (!activeSelection.contains(badge) && activeSelection.size() >= limit) return;
                if (orbitMode) explicitOrbit[0] = true;
                if (!activeSelection.remove(badge) && activeSelection.size() < limit) activeSelection.add(badge);
                redraw[0].run();
            });
            row.addView(toggle, new LinearLayout.LayoutParams(0, -2, 1));
            ImageView up = reorderArrow(context, icons, name, -1);
            ImageView down = reorderArrow(context, icons, name, 1);
            for (ImageView move : new ImageView[]{up, down}) {
                final int dir = move == up ? -1 : 1;
                move.setOnClickListener(v -> {
                    boolean orbitMode = editingOrbit[0];
                    ArrayList<SupporterBadge> activeSelection = orbitMode ? orbitSelection : selection;
                    int index = activeSelection.indexOf(badge);
                    int target = index + dir;
                    if (index < 0 || target < 0 || target >= activeSelection.size()) return;
                    if (orbitMode) explicitOrbit[0] = true;
                    java.util.Collections.swap(activeSelection, activeSelection.indexOf(badge), target);
                    redraw[0].run();
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(48), dp(48));
                params.setMarginStart(dp(4));
                row.addView(move, params);
            }
            sealRows.addView(row, ExpressiveStyle.row(-1, -2, 0, 4));
            keyedRows.put(badge, new ShowcaseRow(row, toggle, up, down));
        }
        redraw[0] = () -> {
            if (editor.isLaidOut()) {
                if (MaterialMotion.enabled()) {
                    TransitionSet transition = new TransitionSet()
                            .setOrdering(TransitionSet.ORDERING_TOGETHER)
                            .addTransition(new ChangeBounds()).addTransition(new Fade());
                    transition.setDuration(MaterialMotion.duration(220));
                    transition.setInterpolator(MaterialMotion.easing(MaterialMotion.ROUTE_EASING));
                    TransitionManager.beginDelayedTransition(editor, transition);
                } else {
                    TransitionManager.endTransitions(editor);
                }
            }
            if (!explicitOrbit[0]) {
                orbitSelection.clear();
                orbitSelection.addAll(selection);
            }
            boolean orbitMode = editingOrbit[0];
            updateSelectionButton(modeButtons[0], modeButtons[0].getText(), !orbitMode, true);
            updateSelectionButton(modeButtons[1], modeButtons[1].getText(), orbitMode, true);
            orbitChoice.setVisibility(orbitMode ? View.VISIBLE : View.GONE);
            orbitHint.setVisibility(orbitMode ? View.VISIBLE : View.GONE);
            separate.setVisibility(orbitMode && !explicitOrbit[0] ? View.VISIBLE : View.GONE);
            visibility.setVisibility(orbitMode ? View.GONE : View.VISIBLE);
            visibilityHint.setVisibility(!orbitMode && hidden[0] ? View.VISIBLE : View.GONE);
            rowOptions.setVisibility(orbitMode ? View.GONE : View.VISIBLE);
            updateSelectionButton(orbitChoice, orbit[0] ? tr("Печати вокруг аватара · Вкл.", "Seals around avatar · On")
                    : tr("Печати вокруг аватара · Выкл.", "Seals around avatar · Off"), orbit[0], true);
            updateSelectionButton(visibility, hidden[0] ? tr("Витрина скрыта · Показать", "Showcase hidden · Show")
                    : tr("Витрина видна · Скрыть", "Showcase visible · Hide"), !hidden[0], true);
            for (int i = 1; i <= 2; i++) {
                TextView option = rowButtons[i - 1];
                updateSelectionButton(option, option.getText(), rows[0] == i, selection.size() <= i * SealShowcases.COLUMNS);
            }

            ArrayList<SupporterBadge> activeSelection = orbitMode ? orbitSelection : selection;
            int limit = (orbitMode ? 2 : rows[0]) * SealShowcases.COLUMNS;
            selectedCount.setText((orbitMode ? tr("Вокруг аватара: ", "Around avatar: ") : tr("На витрине: ", "On showcase: "))
                    + activeSelection.size() + " / " + limit);
            // Keep the same keyed rows attached; changing sibling order lets
            // ChangeBounds move them instead of rebuilding artwork/focus or resetting scroll.
            ArrayList<SupporterBadge> order = new ArrayList<>(activeSelection);
            for (SupporterBadge badge : owned) if (!order.contains(badge)) order.add(badge);
            for (int i = 0; i < order.size(); i++) {
                if (sealRows.getChildAt(i) != keyedRows.get(order.get(i)).view()) {
                    for (int j = i; j < order.size(); j++) sealRows.bringChildToFront(keyedRows.get(order.get(j)).view());
                    break;
                }
            }
            for (SupporterBadge badge : order) {
                ShowcaseRow row = keyedRows.get(badge);
                int index = activeSelection.indexOf(badge);
                String name = SupporterSheet.kindName(badge.kind);
                updateSelectionButton(row.toggle(), (index >= 0 ? (index + 1) + ". " : "+ ") + name,
                        index >= 0, index >= 0 || activeSelection.size() < limit);
                row.toggle().setContentDescription((index >= 0 ? tr("Скрыть ", "Hide ") : tr("Показать ", "Show ")) + name);
                row.toggle().setAlpha(row.toggle().isEnabled() ? 1f : .55f);
                row.up().setVisibility(index >= 0 ? View.VISIBLE : View.GONE);
                row.down().setVisibility(index >= 0 ? View.VISIBLE : View.GONE);
                row.up().setEnabled(index > 0);
                row.down().setEnabled(index >= 0 && index + 1 < activeSelection.size());
                row.up().setAlpha(row.up().isEnabled() ? 1f : .45f);
                row.down().setAlpha(row.down().isEnabled() ? 1f : .45f);
            }
        };
        redraw[0].run();
        boolean[] save = {false};
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Сохранить", "Save"), false, () -> save[0] = true);
        final int account = currentAccount;
        showDialog(sheet, d -> {
            if (!save[0]) return;
            final List<SupporterBadge> selected = List.copyOf(selection);
            final List<SupporterBadge> selectedOrbit = explicitOrbit[0] ? List.copyOf(orbitSelection) : null;
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinished || isRemovingFromStack() || currentAccount != account || !own()) return;
                withSession(() -> {
                    if (isFinished || busy || currentAccount != account || !own() || peer() == null || !transferReadyForChoice()) return;
                    busy = true;
                    SealShowcases.select(account, owner, rows[0], selected, hidden[0], orbit[0], selectedOrbit, (data, error) -> {
                        busy = false;
                        if (isFinished || currentAccount != account || !own()) return;
                        if (data == null) showError();
                        else render(false);
                    });
                });
            });
        });
    }

    private record ShowcaseRow(LinearLayout view, TextView toggle, ImageView up, ImageView down) {}

    private ImageView reorderArrow(Context context, IconsResources icons, String name, int direction) {
        ImageView arrow = new ImageView(context);
        arrow.setImageDrawable(icons.getDrawable(R.drawable.ic_upward).mutate());
        arrow.setRotation(direction < 0 ? 0f : 180f);
        int color = ExpressiveStyle.mix(colors.surface, colors.primary, .12f);
        int ink = ExpressiveStyle.ink(color);
        arrow.setColorFilter(ink);
        arrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        arrow.setPadding(dp(12), dp(12), dp(12), dp(12));
        arrow.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(color, 24, 24), ink));
        arrow.setContentDescription((direction < 0 ? tr("Выше: ", "Move up: ") : tr("Ниже: ", "Move down: ")) + name);
        arrow.setFocusable(true);
        MaterialMotion.pressCard(arrow, false);
        return arrow;
    }

    private void updateSelectionButton(TextView button, CharSequence label, boolean selected, boolean enabled) {
        if (!TextUtils.equals(button.getText(), label)) button.setText(label);
        if (button.isSelected() != selected) {
            button.setSelected(selected);
            styleButton(button, selected);
        }
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .45f);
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
            case OPEN -> tr("Бесплатно, один номер на аккаунт. Успей забрать до конца 14 января (UTC). Ёлочка останется у тебя навсегда. Номер печати и ID владельца будут видны в materialless.",
                    "Free, one numbered seal per account. Claim by the end of January 14 (UTC). Keep your tree forever. The seal number and owner ID will be visible in materialless.");
            case CLOSED -> tr("Выдача завершилась 14 января. Уже полученные ёлочки остаются в коллекции. Если подарок не отобразился после получения, восстанови его здесь.",
                    "The event ended January 14. Previously claimed trees stay in your collection. Recover your tree here if it did not appear after claiming.");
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
        tile.addView(seal, new LinearLayout.LayoutParams(-1, dp(main ? 196 : badge.kind.isModelCollectible() ? 144 : 130)));
        TextView name = ExpressiveStyle.label(context, SupporterSheet.kindName(badge.kind), main ? 20 : 16, colors.text, true);
        name.setGravity(main ? Gravity.CENTER : Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView serial = ExpressiveStyle.label(context, badge.label(), 15, colors.primary, true);
        serial.setGravity(main ? Gravity.CENTER : Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tile.addView(serial, ExpressiveStyle.row(-1, -2, 0, 4));
        TextView date = ExpressiveStyle.label(context, badge.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), 12, colors.secondary, false);
        date.setGravity(main ? Gravity.CENTER : Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tile.addView(date, ExpressiveStyle.row(-1, -2, 0, 4));
        // The row aligns corresponding fields and actions, keeping buttons
        // directly after the date rather than pushing them to the viewport bottom.
        TextView details = button(context, tr("Рассмотреть", "View seal"), false);
        details.setOnClickListener(v -> open.run());
        tile.addView(details, ExpressiveStyle.row(-1, -2, 0, 10));
        if (own()) {
            if (!main) {
                TextView wear = button(context, tr("Сделать главной", "Set as main"), true);
                wear.setOnClickListener(v -> choose(badge));
                tile.addView(wear, ExpressiveStyle.row(-1, -2, 0, 6));
            }
            if (!shownNameHidden && shownNamesReady) {
                boolean inProfile = shownProfile.contains(badge);
                TextView profile = button(context, main ? tr("Главная · в профиле", "Main · in profile") : inProfile ? tr("В профиле", "In profile") :
                        tr("В профиль", "Wear in profile"), inProfile);
                profile.setSelected(inProfile);
                profile.setContentDescription(main ? tr("Главная печать всегда в профиле", "Main seal stays in profile") : inProfile ? tr("Убрать из профиля", "Remove from profile") :
                        tr("Добавить в профиль", "Add to profile"));
                if (!main) profile.setOnClickListener(v -> toggleProfile(badge));
                else profile.setClickable(false);
                tile.addView(profile, ExpressiveStyle.row(-1, -2, 0, 6));
            }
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
        styleButton(text, primary);
        MaterialMotion.pressCard(text, false);
        return text;
    }

    private void styleButton(TextView text, boolean primary) {
        int color = primary ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .12f);
        int ink = ExpressiveStyle.ink(color);
        text.setTextColor(ink);
        text.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(color, 24, 24), ink));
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
            if (!SealPreferences.namesReady() || SealPreferences.nameHidden(owner) || badge.equals(BadgesRepository.INSTANCE.preferredCollectible(owner))) return;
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

    private void toggleNameVisibility(boolean hidden) {
        if (busy || !own() || peer() == null || !SealPreferences.nameVisibilitySupported()) return;
        withSession(() -> {
            if (busy || !own() || peer() == null || !SealPreferences.nameVisibilitySupported()) return;
            if (SealPreferences.nameHidden(owner) == hidden) return;
            busy = true;
            SealPreferences.selectNameHidden(currentAccount, owner, hidden, (data, error) -> {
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
