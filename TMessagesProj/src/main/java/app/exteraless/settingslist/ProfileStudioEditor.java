package app.exteraless.settingslist;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import app.exteraless.appearance.ChatHeaderUiHelper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;

import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.function.IntPredicate;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.premium.ProfileDesignSync;
import app.exteraless.premium.SharedLocalPremium;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

/** The studio owns just one draft. Preview, presets and code import never write preferences. */
public final class ProfileStudioEditor extends BaseFragment {
    private static final int AVATAR = 0, COVER = 1, COLORS = 2, LAYOUT = 3;
    private static final int GUTTER = 16;
    // The preview's real profile card and representative tiles already inset their sides by 14dp.
    private static final int PREVIEW_GUTTER = GUTTER - 14;
    private final TLObject peer;
    private final boolean self;
    private final MessagesController.PeerColor nativeColor;
    private final int inheritedAccent, inheritedPosition, inheritedShape, inheritedFrame, actionMask;
    private final CharSequence subtitle;
    private final String displayedName;
    private final Consumer<ProfileStudioDraft> apply;

    private ProfileStudioDraft draft;
    private boolean committed;
    private int tab = AVATAR;
    private Context context;
    private ExpressiveStyle colors;
    private LinearLayout screen, panel;
    private ScrollView controls;
    private HorizontalScrollView tabBar;
    private ProfileStudioPreview preview;
    private int previewLimit;
    private final TextView[] tabs = new TextView[4];
    private final ArrayList<Choice> choices = new ArrayList<>();

    public static String title() {
        return tr("Студия профиля", "Profile studio");
    }

    /** Same own-profile status used by the real header, including Ghost and fallback-photo rules. */
    public static String ownProfileSubtitle(int account, TLRPC.User user, TLRPC.UserFull full) {
        if (org.telegram.messenger.UserObject.hasFallbackPhoto(full)) return "";
        if (full != null && full.stars_rating != null && full.stars_rating.stars < 0) {
            return LocaleController.getString(R.string.StarRatingLevelNegative).toLowerCase(java.util.Locale.ROOT);
        }
        if (!tw.nekomimi.nekogram.NekoConfig.sendOnlinePackets.Bool()
                || tw.nekomimi.nekogram.NekoConfig.sendOfflinePacketAfterOnline.Bool()) {
            int lastSeen = app.exteraless.ghost.OwnLastSeen.seconds(account, user);
            return lastSeen > 0 ? app.exteraless.ghost.OwnLastSeen.format(lastSeen)
                    : LocaleController.getString(R.string.VoipOfflineTitle);
        }
        return LocaleController.getString(R.string.Online);
    }

    public static ProfileStudioEditor create(Theme.ResourcesProvider provider, int account, TLObject peer,
                                             boolean self, MessagesController.PeerColor nativeColor,
                                             int inheritedAccent, CharSequence subtitle, int actionMask,
                                             ProfileStudioDraft initial, Consumer<ProfileStudioDraft> apply) {
        return create(provider, account, peer, self, nativeColor, inheritedAccent, subtitle,
                actionMask, null, initial, apply);
    }

    public static ProfileStudioEditor create(Theme.ResourcesProvider provider, int account, TLObject peer,
                                             boolean self, MessagesController.PeerColor nativeColor,
                                             int inheritedAccent, CharSequence subtitle, int actionMask,
                                             CharSequence displayedName, ProfileStudioDraft initial, Consumer<ProfileStudioDraft> apply) {
        return new ProfileStudioEditor(provider, account, peer, self, nativeColor, inheritedAccent,
                subtitle, actionMask, displayedName, initial, apply);
    }

    private ProfileStudioEditor(Theme.ResourcesProvider provider, int account, TLObject peer,
                                boolean self, MessagesController.PeerColor nativeColor, int inheritedAccent,
                                CharSequence subtitle, int actionMask, CharSequence displayedName, ProfileStudioDraft initial,
                                Consumer<ProfileStudioDraft> apply) {
        setCurrentAccount(account);
        setResourceProvider(provider);
        this.peer = peer;
        this.self = self;
        this.nativeColor = nativeColor;
        this.inheritedAccent = inheritedAccent;
        this.subtitle = subtitle;
        this.displayedName = displayedName == null ? null : displayedName.toString();
        this.actionMask = actionMask;
        this.draft = initial;
        this.apply = apply;
        PublicProfileDesign design = self && peer instanceof TLRPC.User
                ? app.exteraless.premium.ProfileDesignSync.ownSnapshot(((TLRPC.User) peer).id)
                : peer instanceof TLRPC.User ? ProfileStudioSettings.foreignDesign(account, ((TLRPC.User) peer).id) : null;
        inheritedPosition = design == null ? BuiltInFeatures.profileAvatarPosition()
                : ProfileStudioStyle.effectivePosition(design.style(), BuiltInFeatures.profileAvatarPosition());
        inheritedShape = design == null ? BuiltInFeatures.profileAvatarShape() : design.shape();
        inheritedFrame = design == null ? AvatarFrameStyle.current() : design.frame();
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override public boolean isLightStatusBar() { return !new ExpressiveStyle(getResourceProvider()).dark; }
    @Override public int getNavigationBarColor() { return new ExpressiveStyle(getResourceProvider()).canvas; }

    @Override
    public boolean isSwipeBackEnabled(MotionEvent event) {
        // The layout's in-app horizontal back swipe competes with the avatar handle and carousels.
        // Android system back, the top Cancel button, and accessibility back still dismiss us.
        return false;
    }

    @Override
    public View createView(Context context) {
        this.context = context;
        this.colors = new ExpressiveStyle(getResourceProvider());
        // The content header uses relative gravity and wraps instead of truncating at large font scales.
        actionBar.setAddToContainer(false);
        FrameLayout root = new FrameLayout(context);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(colors.canvas);
        screen = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = Math.min(MeasureSpec.getSize(widthSpec), dp(620));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
            }
        };
        screen.setOrientation(LinearLayout.VERTICAL);
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        createHeader();

        preview = new ProfileStudioPreview(context, getResourceProvider(), getCurrentAccount(), peer, self,
                nativeColor, inheritedAccent, subtitle, actionMask,
                ProfileStudioIdentity.resolve(getCurrentAccount(), peer, displayedName),
                position -> update(draft.withStyle(ProfileStudioStyle.withPosition(draft.style(), position + 1))));
        FrameLayout previewSlot = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int allowed = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                        ? previewLimit : Math.min(previewLimit, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(allowed, MeasureSpec.AT_MOST));
            }
        };
        previewSlot.addView(preview, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout editor = new LinearLayout(context);
        editor.setOrientation(LinearLayout.VERTICAL);
        LinearLayout stage = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int height = MeasureSpec.getSize(heightSpec);
                boolean split = height < dp(396) && MeasureSpec.getSize(widthSpec) >= dp(510);
                setOrientation(split ? HORIZONTAL : VERTICAL);
                previewLimit = Math.min(dp(310), Math.max(1,
                        split ? height - dp(8) : (int) (height * (height < dp(360) ? .34f : .52f))));
                // In a short landscape window, give the list the entire height alongside the preview.
                LinearLayout.LayoutParams portrait = (LinearLayout.LayoutParams) previewSlot.getLayoutParams();
                portrait.width = split ? 0 : -1;
                portrait.weight = split ? .86f : 0f;
                // This is a physical, centered preview. Do not change only a relative end
                // margin during onMeasure: the framework may already have resolved it.
                portrait.setMargins(dp(PREVIEW_GUTTER), dp(4), dp(PREVIEW_GUTTER), dp(split ? 4 : 0));
                portrait.gravity = split ? Gravity.CENTER_VERTICAL : Gravity.TOP;
                LinearLayout.LayoutParams body = (LinearLayout.LayoutParams) editor.getLayoutParams();
                body.width = split ? 0 : -1;
                body.height = split ? -1 : 0;
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        stage.setBaselineAligned(false);
        LinearLayout.LayoutParams previewParams = ExpressiveStyle.row(-1, -2, 0, 4);
        previewParams.leftMargin = previewParams.rightMargin = dp(PREVIEW_GUTTER);
        stage.addView(previewSlot, previewParams);
        stage.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
        screen.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        createTabs(editor);

        controls = new ScrollView(context);
        controls.setClipToPadding(false);
        controls.setVerticalScrollBarEnabled(false);
        controls.setPadding(dp(GUTTER), 0, dp(GUTTER), dp(24));
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        controls.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        editor.addView(controls, ExpressiveStyle.row(-1, 0, 1, 6));

        showTab(tab);
        refreshPreview();
        onInsets(mSystemInsets.left,
                mSystemInsets.top == 0 && !AndroidUtilities.isTablet() ? AndroidUtilities.statusBarHeight : mSystemInsets.top,
                mSystemInsets.right, mSystemInsets.bottom);
        fragmentView = root;
        return root;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        // ActionBarLayout's vertical edge-to-edge mode consumes the display's side insets first.
        if (screen != null) screen.setPadding(left, top, right, bottom);
    }

    private void createHeader() {
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        final int edge = ChatHeaderUiHelper.getEdgeMargin();
        final int gap = ChatHeaderUiHelper.getLeftGap();
        final int surface = ChatHeaderUiHelper.getHeaderButtonFillColor(getResourceProvider());
        final int ink = ChatHeaderUiHelper.getHeaderButtonIconColor(getResourceProvider());
        final int outline = ChatHeaderUiHelper.getHeaderOutlineColor(getResourceProvider());
        final int positive = ChatHeaderUiHelper.getHeaderPositiveFillColor(getResourceProvider());
        final int positiveInk = ChatHeaderUiHelper.getHeaderPositiveIconColor(getResourceProvider());
        final int titleInk = androidx.core.graphics.ColorUtils.calculateContrast(colors.text | 0xff000000, surface | 0xff000000) >= 4.5
                ? colors.text : ExpressiveStyle.ink(surface | 0xff000000);
        header.setPaddingRelative(edge, dp(5), edge, dp(7));
        screen.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ImageView cancel = icon(R.drawable.msg_close, ink, 12);
        cancel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        cancel.setContentDescription(LocaleController.getString(R.string.Cancel));
        cancel.setBackground(studioHeaderPlate(surface, ink, outline, true));
        cancel.setFocusable(true);
        cancel.setOnClickListener(v -> finishFragment());
        header.addView(cancel, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView heading = ExpressiveStyle.label(context, title(), 18, titleInk, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(dp(6), dp(8), dp(6), dp(8));
        heading.setMinHeight(dp(48));
        heading.setBackground(studioHeaderPlate(surface, titleInk, outline, false));
        ViewCompat.setAccessibilityHeading(heading, true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(0, -2, 1f);
        headingParams.setMarginStart(gap);
        headingParams.setMarginEnd(ChatHeaderUiHelper.getRightGap());
        header.addView(heading, headingParams);

        ImageView done = icon(R.drawable.ic_ab_done, positiveInk, 12);
        done.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        done.setContentDescription(LocaleController.getString(R.string.Done));
        done.setBackground(studioHeaderPlate(positive, positiveInk, outline, true));
        done.setFocusable(true);
        done.setOnClickListener(v -> {
            if (!committed) {
                preview.finishPlacementForApply();
                committed = true;
                long owner = self && peer instanceof TLRPC.User ? ((TLRPC.User) peer).id : 0;
                long revision = owner > 0 ? ProfileDesignSync.revision(owner) : 0;
                apply.accept(draft);
                // The disclosed Save action authorizes one service-bot link if needed.
                // The exact saved revision and account still guard publication.
                if (owner > 0 && UserConfig.getInstance(getCurrentAccount()).getClientUserId() == owner
                        && ProfileDesignSync.revision(owner) != revision
                        && ProfileDesignSync.ownSnapshot(owner) != null
                        && !ProfileDesignSync.pendingRemoval(owner)
                        && !SharedLocalPremium.hasGiftSession(getCurrentAccount())) {
                    linkSavedDesign(ProfileDesignSync.review(getCurrentAccount()));
                } else finishFragment();
            }
        });
        header.addView(done, new LinearLayout.LayoutParams(dp(48), dp(48)));
        if (self && peer instanceof TLRPC.User user) {
            String disclosure = ProfileDesignSync.pendingRemoval(user.id)
                    ? tr("Дизайн сохранится на устройстве до подтверждения прежнего удаления.",
                         "The design is saved locally until the previous removal is confirmed.")
                    : tr("Сохранение делает дизайн публичным по Telegram ID: обложка, палитра, форма, рамка, кадрирование и звезда. Фото и чаты не передаются.",
                         "Saving publishes your cover, palette, shape, frame, crop and star visibility by Telegram ID. Photos and chats are not shared.");
            if (!ProfileDesignSync.pendingRemoval(user.id)) {
                // Place the possible bot message first so it is visible even on short screens.
                disclosure = tr("При необходимости ✓ отправит одну команду служебному боту. ",
                        "If needed, Save sends one command to the service bot. ") + disclosure;
                done.setContentDescription(tr("Сохранить и при необходимости привязать аккаунт",
                        "Save and link account if needed"));
            }
            TextView note = ExpressiveStyle.label(context, disclosure, 12, colors.text, false);
            note.setPaddingRelative(dp(GUTTER), 0, dp(GUTTER), dp(7));
            note.setMaxLines(3);
            note.setEllipsize(android.text.TextUtils.TruncateAt.END);
            note.setContentDescription(disclosure);
            final String details = disclosure;
            // Keep the stage usable in short landscape/large font configurations.
            // Full disclosure is always available without making it a Save confirmation.
            note.setOnClickListener(v -> showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(tr("Публикация оформления", "Profile design publication"))
                    .setMessage(details)
                    .setPositiveButton(LocaleController.getString(R.string.OK), null).create()));
            screen.addView(note, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void linkSavedDesign(ProfileDesignSync.Review review) {
        if (isFinished || getParentActivity() == null
                || UserConfig.getInstance(review.account()).getClientUserId() != review.owner()) {
            finishFragment();
            return;
        }
        // The Save tap is the disclosure confirmation. Do not send a second prompt.
        ProfileDesignSync.confirm(review, ok -> {
            if (!isFinished && getParentActivity() != null) {
                if (!ok && UserConfig.getInstance(review.account()).getClientUserId() == review.owner()) {
                    Toast.makeText(getParentActivity(), tr("Дизайн сохранён. Публикация пока не подтверждена.",
                            "Design saved. Publication is not yet confirmed."), Toast.LENGTH_LONG).show();
                }
                finishFragment();
            }
        });
    }

    private static Drawable studioHeaderPlate(int surface, int ink, int outline, boolean clickable) {
        GradientDrawable plate = ExpressiveStyle.shape(surface, 24, 24);
        if (outline != 0) plate.setStroke(dp(1), outline);
        return clickable ? ExpressiveStyle.ripple(plate, ink) : plate;
    }

    private void createTabs(LinearLayout editor) {
        String[] labels = {tr("Аватар", "Avatar"), tr("Обложка", "Cover"), tr("Цвета", "Colors"), tr("Компоновка", "Layout")};
        HorizontalScrollView bar = carousel();
        tabBar = bar;
        bar.setFillViewport(true);
        bar.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        row.setPadding(dp(4), dp(4), dp(4), dp(4));
        // A uniform-corner GradientDrawable has a real round-rect outline, unlike an
        // arbitrary corner path whose outline cannot clip on older Android versions.
        GradientDrawable viewport = new GradientDrawable();
        viewport.setColor(colors.surface);
        viewport.setCornerRadius(dp(28));
        bar.setBackground(viewport);
        bar.setClipToOutline(true);
        bar.addView(row, new FrameLayout.LayoutParams(-2, -2));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView label = button(labels[i], colors.surface);
            label.setPadding(dp(6), dp(8), dp(6), dp(8));
            label.setMinWidth(dp(48));
            label.setSingleLine(true); // Horizontal scrolling is the fallback for large fonts.
            label.setEllipsize(null);
            label.setOnClickListener(v -> {
                if (tab != index) showTab(index);
                else revealSelectedTab(!app.exteraless.appearance.MaterialMotion.enabled());
            });
            tabs[i] = label;
            // Natural text widths are measured before fillViewport distributes spare space.
            // Never force equal widths that would truncate the longest translated label.
            LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(-2, -2, 1f);
            if (i > 0) item.setMarginStart(dp(3));
            row.addView(label, item);
        }
        LinearLayout.LayoutParams params = ExpressiveStyle.row(-1, -2, 0, 9);
        params.setMarginStart(dp(GUTTER));
        params.setMarginEnd(dp(GUTTER));
        editor.addView(bar, params);
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v == tabBar && (r - l != or - ol || b - t != ob - ot)) {
                bar.post(() -> {
                    if (tabBar == bar) revealSelectedTab(true);
                });
            }
        });
    }

    private void revealSelectedTab(boolean immediate) {
        if (tabBar == null || !ViewCompat.isLaidOut(tabBar)) return;
        TextView selected = tabs[tab];
        if (!(selected.getParent() instanceof LinearLayout row) || row.getParent() != tabBar) return;
        int inset = dp(4);
        Rect bounds = new Rect(selected.getLeft() - inset, 0, selected.getRight() + inset, row.getHeight());
        // Let the native scroll container reveal the physical child bounds on either layout
        // direction. The inset keeps the focused/selected pill off the rounded clipping edge.
        tabBar.requestChildRectangleOnScreen(row, bounds, immediate);
    }

    private void showTab(int target) {
        tab = target;
        panel.removeAllViews();
        choices.clear();
        for (int i = 0; i < tabs.length; i++) {
            boolean selected = i == tab;
            tabs[i].setSelected(selected);
            int background = selected ? colors.primary : colors.surface;
            tabs[i].setTextColor(selected ? ExpressiveStyle.ink(background) : colors.text);
            tabs[i].setBackground(ExpressiveStyle.button(background, 22, 0));
        }
        revealSelectedTab(!app.exteraless.appearance.MaterialMotion.enabled());
        switch (tab) {
            case AVATAR -> {
                description(self
                        ? tr("Зажмите и перетащите аватар в предпросмотре. Форма и рамка применятся к вашему профилю.",
                             "Hold and drag the avatar in the preview. Shape and frame apply to your profile.")
                        : tr("Зажмите и перетащите аватар в предпросмотре. Изменения видны только вам.",
                             "Hold and drag the avatar in the preview. Changes are visible only to you."));
                panel.addView(ProfileStudioAvatarPanel.create(context, getResourceProvider(), self, inheritedShape,
                        inheritedFrame, draft.shape(), draft.frame(), draft.crop(),
                        value -> update(draft.withShape(value)),
                        value -> update(draft.withFrame(value)),
                        value -> update(draft.withCrop(value))), ExpressiveStyle.row(-1, -2, 0, 8));
            }
            case COVER -> showCover();
            case COLORS -> showColors();
            case LAYOUT -> showLayout();
        }
        for (Choice choice : choices) choice.refresh();
        controls.scrollTo(0, 0);
    }

    private void showCover() {
        section(tr("Готовые стили", "Presets"));
        String[] presetLabels = {tr("Оригинал", "Original"), tr("Минимализм", "Minimal"), "Bloom",
                tr("Орбиты", "Orbit"), tr("Тёплый свет", "Warm light")};
        HorizontalScrollView strip = carousel();
        strip.setFillViewport(true);
        LinearLayout row = new LinearLayout(context);
        row.setBaselineAligned(false);
        strip.addView(row, new FrameLayout.LayoutParams(-2, -2));
        for (int i = 0; i < presetLabels.length; i++) {
            int value = ProfileStudioStyle.PRESETS[i];
            Choice choice = new Choice(presetLabels[i], value, ProfileStudioStyle::presetAppearance,
                    style -> ProfileStudioStyle.withPreset(style, value),
                    new CoverSwatch(style -> ProfileStudioStyle.withPreset(style, value), true));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(126), -1);
            if (i > 0) params.setMarginStart(dp(8));
            row.addView(choice, params);
        }
        panel.addView(strip, ExpressiveStyle.row(-1, -2, 0, 8));

        section(tr("Обложка", "Cover"));
        if (nativeColor != null) {
            description(tr("Цвет профиля имеет приоритет. Орнаменты и живые обложки могут дополнять его.",
                    "Your profile color takes priority. Ornaments and live covers can complement it."));
        }
        grid(new String[]{"Material", tr("Однотонная", "Solid"), tr("Аврора", "Aurora"), tr("Орбиты", "Orbit"),
                tr("Северное сияние", "Northern lights"), tr("Звёздное небо", "Starry sky"),
                tr("Снегопад", "Snowfall"), tr("Переливы", "Iridescent")},
                ProfileStudioStyle::hasCover, ProfileStudioStyle::toggleCover,
                i -> new CoverSwatch(style -> ProfileStudioStyle.withCover(style, i), false));

        description(tr("Сочетайте любые из восьми фонов и узоров. Нажмите на выбранный ещё раз, чтобы снять его. При отключённых анимациях узоры остаются статичными.",
                "Combine any of the eight backgrounds and patterns. Tap a selected cover again to remove it. Patterns stay static when animations are disabled."));
        section(tr("Орнаменты на фоне Premium", "Ornaments on Premium covers"));
        description(tr("Выберите, будут ли узоры и живые обложки видны вместе с цветом и фоновыми эмодзи профиля. Сам цвет и эмодзи не меняются.",
                "Choose whether ornaments and live covers appear alongside the profile color and background emoji. The color and emoji stay unchanged."));
        grid(new String[]{tr("Показывать вместе", "Show together"), tr("Скрывать орнаменты", "Hide ornaments")},
                style -> ProfileStudioStyle.showWithProfileCustomization(style) ? 0 : 1,
                (style, i) -> ProfileStudioStyle.withProfileCustomization(style, i == 0), null);
    }

    private void showColors() {
        if (self) {
            ExpressivePreference avatarColors = new ExpressivePreference(context, getResourceProvider(), true, false);
            avatarColors.setSettingKey("profileAvatarPalette");
            avatarColors.bind(R.drawable.msg_theme,
                    LocaleController.getString(R.string.ProfileAvatarColorsTitle),
                    LocaleController.getString(R.string.ProfileAvatarColorsSummary),
                    true, true, draft.palette());
            avatarColors.setOnClickListener(v -> {
                update(draft.withPalette(!draft.palette()));
                avatarColors.setChecked(draft.palette());
            });
            panel.addView(avatarColors, ExpressiveStyle.row(-1, -2, 0, 9));
        }
        section(tr("Палитра", "Palette"));
        description(nativeColor == null
                ? tr("Цвета обложки и карточек. Авто использует палитру аватара или темы.",
                      "Cover and card colors. Auto follows the avatar palette or the theme.")
                : tr("Палитра меняет кнопки и карточки. Цвет и фоновые эмодзи профиля Telegram остаются прежними.",
                      "The palette styles buttons and cards without changing your Telegram profile color or background emoji."));
        grid(new String[]{tr("Авто", "Auto"), tr("Лаванда", "Lavender"), tr("Лёд", "Ice"), tr("Мята", "Mint"),
                tr("Роза", "Rose"), tr("Персик", "Peach"), tr("Лайм", "Lime")},
                ProfileStudioStyle::accent, ProfileStudioStyle::withAccent,
                i -> new PaletteSwatch(AvatarPalette.style(getResourceProvider(),
                        i == 0 ? preview.avatarPaletteSeed()
                                : ProfileStudioStyle.accentSeed(ProfileStudioStyle.withAccent(0, i))), context));
    }

    private void showLayout() {
        section(tr("Расположение аватара", "Avatar placement"));
        if (self) {
            description(tr("Положение своего аватара синхронизируется с общими настройками.",
                    "Your avatar position stays synced with Settings."));
        }
        grid(new String[]{tr("Общее", "Default"), tr("Слева", "Left"), tr("По центру", "Center"), tr("Справа", "Right")},
                ProfileStudioStyle::position, ProfileStudioStyle::withPosition, null);

        section(tr("Карточки действий", "Action cards"));
        grid(new String[]{tr("Адаптивная сетка", "Adaptive grid"), tr("Список", "List")},
                value -> ProfileStudioStyle.list(value) ? 1 : 0,
                (value, i) -> ProfileStudioStyle.withList(value, i == 1), null);

        section(tr("Перенос оформления", "Transfer style"));
        description(tr("Код переносит только оформление. В нём нет фото или данных аккаунта.",
                "The code transfers appearance only. It contains no photo or account data."));
        TextView copy = button(tr("Копировать код", "Copy style code"), colors.surface);
        copy.setOnClickListener(v -> {
            if (AndroidUtilities.addToClipboard(draft.exportCode())) {
                Toast.makeText(context, tr("Код скопирован", "Style code copied"), Toast.LENGTH_SHORT).show();
            }
        });
        panel.addView(copy, ExpressiveStyle.row(-1, -2, 0, 9));
        TextView paste = button(tr("Ввести код", "Enter style code"), colors.surface);
        paste.setOnClickListener(v -> importStyle());
        panel.addView(paste, ExpressiveStyle.row(-1, -2, 0, 6));
    }

    private void importStyle() {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(24), dp(8), dp(24), dp(10));
        EditText code = new EditText(context);
        code.setSingleLine(true);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        code.setTextColor(colors.text);
        code.setHintTextColor(colors.secondary);
        code.setTextSize(16);
        code.setTextDirection(View.TEXT_DIRECTION_LTR);
        code.setHint("MLP3-… / MLP4-… / MLP5-…");
        code.setContentDescription(tr("Код оформления", "Style code"));
        container.addView(code, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(tr("Код оформления", "Style code"))
                .setView(container)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, which) -> d.dismiss())
                .setPositiveButton(tr("Предпросмотр", "Preview"), (d, which) -> {
                    ProfileStudioDraft value = ProfileStudioDraft.importCode(code.getText().toString(), draft, self);
                    if (value == null) {
                        code.setError(tr("Неверный код оформления", "Invalid style code"));
                        return;
                    }
                    update(value);
                    AndroidUtilities.hideKeyboard(code);
                    d.dismiss();
                }).create();
        dialog.setDismissDialogByButtons(false);
        showDialog(dialog);
    }

    private interface StyleChange { int apply(int style, int index); }
    private interface StyleSelection { boolean selected(int style, int index); }

    private void grid(String[] labels, IntUnaryOperator selection, StyleChange change, IntFunction<View> swatch) {
        grid(labels, (style, index) -> selection.applyAsInt(style) == index, change, swatch);
    }

    private void grid(String[] labels, StyleSelection selection, StyleChange change, IntFunction<View> swatch) {
        int columns = context.getResources().getConfiguration().fontScale > 1.35f ? 1 : 2;
        for (int i = 0; i < labels.length; ) {
            LinearLayout row = new LinearLayout(context);
            row.setBaselineAligned(false);
            panel.addView(row, ExpressiveStyle.row(-1, -2, 0, 7));
            for (int column = 0; column < columns; column++) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
                if (column > 0) params.setMarginStart(dp(8));
                if (i == labels.length) {
                    row.addView(new View(context), params);
                    continue;
                }
                final int index = i++;
                row.addView(new Choice(labels[index], style -> selection.selected(style, index), style -> change.apply(style, index),
                        swatch == null ? null : swatch.apply(index)), params);
            }
        }
    }

    private final class Choice extends LinearLayout {
        private final TextView text;
        private final IntPredicate selection;
        private final View sample;

        Choice(String label, int key, IntUnaryOperator selection, IntUnaryOperator change, View sample) {
            this(label, style -> selection.applyAsInt(style) == key, change, sample);
        }

        Choice(String label, IntPredicate selection, IntUnaryOperator change, View sample) {
            super(ProfileStudioEditor.this.context);
            this.selection = selection;
            this.sample = sample;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setPadding(dp(8), dp(8), dp(8), dp(8));
            setMinimumHeight(dp(48));
            setFocusable(true);
            setContentDescription(label);
            if (sample != null) {
                sample.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                addView(sample, new LinearLayout.LayoutParams(-1, dp(sample instanceof PaletteSwatch ? 31 : 64)));
            }
            text = ExpressiveStyle.label(context, label, 14, colors.text, true);
            text.setGravity(Gravity.CENTER);
            text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(text, ExpressiveStyle.row(-1, -2, 0, sample == null ? 0 : 7));
            setOnClickListener(v -> update(draft.withStyle(change.applyAsInt(draft.style()))));
            choices.add(this);
        }

        void refresh() {
            boolean selected = selection.test(draft.style());
            setSelected(selected);
            int surface = selected ? colors.hero : colors.surface;
            setBackground(ExpressiveStyle.button(surface, 19, selected ? colors.primary : 0));
            text.setTextColor(selected ? ExpressiveStyle.ink(surface) : colors.text);
            if (sample != null) sample.invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() { return android.widget.Button.class.getName(); }
    }

    /** Preset thumbnails use the existing cover renderer, not separately approximated gradients. */
    private final class CoverSwatch extends View {
        private final ExpressiveProfile renderer;
        private final IntUnaryOperator style;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean portrait;

        CoverSwatch(IntUnaryOperator style, boolean portrait) {
            super(ProfileStudioEditor.this.context);
            this.style = style;
            this.portrait = portrait;
            renderer = new ExpressiveProfile(context, getResourceProvider(), false, (key, anchor) -> {});
            renderer.setAvatarPaletteSeed(nativeColor == null ? inheritedAccent : 0);
            setBackground(ExpressiveStyle.shape(colors.hero, 13, 13));
            setClipToOutline(true);
        }

        @Override protected void onDraw(Canvas canvas) {
            int value = style.applyAsInt(draft.style());
            renderer.setStudioStyle(value);
            int width = dp(282), height = dp(168);
            int save = canvas.save();
            canvas.scale(getWidth() / (float) dp(254), getHeight() / (float) dp(144));
            canvas.translate(-dp(14), -dp(12));
            canvas.drawColor(renderer.heroColor());
            renderer.drawHeader(canvas, width, 0, height);
            canvas.restoreToCount(save);
            if (!portrait) return;

            float w = getWidth(), h = getHeight(), size = Math.min(dp(22), h * .38f);
            int position = ProfileStudioStyle.effectivePosition(value, inheritedPosition);
            float x = position == BuiltInFeatures.AVATAR_CENTER ? w / 2f
                    : position == BuiltInFeatures.AVATAR_RIGHT ? w - size * .85f : size * .85f;
            boolean center = position == BuiltInFeatures.AVATAR_CENTER;
            paint.setColor(renderer.colors.primary);
            canvas.drawCircle(x, center ? h * .29f : h * .4f, size / 2f, paint);
            boolean right = position == BuiltInFeatures.AVATAR_RIGHT;
            float lineW = w * (center ? .34f : .40f);
            float lineX = center ? (w - lineW) / 2f : right ? x - size * .7f - lineW : x + size * .7f;
            float lineY = h * (center ? .55f : .34f);
            paint.setColor(ExpressiveStyle.ink(renderer.heroColor()));
            paint.setAlpha(133);
            canvas.drawRoundRect(lineX, lineY, lineX + lineW, lineY + dp(3), dp(2), dp(2), paint);
            paint.setAlpha(80);
            if (right) lineX += lineW * .34f;
            canvas.drawRoundRect(lineX, lineY + dp(6), lineX + lineW * .66f, lineY + dp(8), dp(2), dp(2), paint);
            paint.setColor(renderer.colors.surface);
            float edge = dp(9);
            float split = ProfileStudioStyle.list(value) ? w - edge : w * .5f - dp(2);
            canvas.drawRoundRect(edge, h * .79f, split, h - dp(5), dp(4), dp(4), paint);
            if (!ProfileStudioStyle.list(value)) {
                canvas.drawRoundRect(w * .5f + dp(2), h * .79f, w - edge, h - dp(5), dp(4), dp(4), paint);
            }
        }
    }

    private static final class PaletteSwatch extends View {
        private final ExpressiveStyle palette;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PaletteSwatch(ExpressiveStyle palette, Context context) {
            super(context);
            this.palette = palette;
            setBackground(ExpressiveStyle.shape(palette.canvas, 13, 13));
            setClipToOutline(true);
        }

        @Override protected void onDraw(Canvas canvas) {
            float r = dp(9), cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setColor(palette.pastel(-24));
            canvas.drawCircle(cx - r * 1.55f, cy, r, paint);
            paint.setColor(palette.primary);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setColor(palette.pastel(35));
            canvas.drawCircle(cx + r * 1.55f, cy, r, paint);
        }
    }

    private void update(ProfileStudioDraft value) {
        if (committed || value.equals(draft)) return;
        draft = value;
        for (Choice choice : choices) choice.refresh();
        refreshPreview();
    }

    private void refreshPreview() {
        preview.render(draft, inheritedPosition, inheritedShape, inheritedFrame);
    }

    private TextView button(CharSequence label, int background) {
        TextView button = ExpressiveStyle.label(context, label, 14, ExpressiveStyle.ink(background), true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(13), dp(8), dp(13), dp(8));
        button.setFocusable(true);
        button.setBackground(ExpressiveStyle.button(background, 24, 0));
        return button;
    }

    private ImageView icon(int resource, int color, int inset) {
        ImageView icon = new ImageView(context);
        icon.setImageResource(resource);
        icon.setColorFilter(color);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(dp(inset), dp(inset), dp(inset), dp(inset));
        return icon;
    }

    private HorizontalScrollView carousel() {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        return scroll;
    }

    private void section(String title) {
        TextView heading = ExpressiveStyle.label(context, title, 16, colors.primary, true);
        ViewCompat.setAccessibilityHeading(heading, true);
        panel.addView(heading, ExpressiveStyle.row(-1, -2, 0, panel.getChildCount() == 0 ? 9 : 17));
    }

    private void description(String description) {
        TextView text = ExpressiveStyle.label(context, description, 13, colors.secondary, false);
        panel.addView(text, ExpressiveStyle.row(-1, -2, 0, 7));
    }
}
