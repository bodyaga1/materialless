package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.PeerColorActivity;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.CombinedDrawable;
import org.telegram.ui.Components.ProfileActionsView;
import org.telegram.ui.Components.ScamDrawable;
import org.telegram.ui.Stars.StarGiftPatterns;

import java.util.ArrayList;
import java.util.function.IntConsumer;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.badges.MultiBadgeDrawable;
import app.exteraless.features.BuiltInFeatures;
import xyz.nextalone.nagram.NaConfig;

/** The real profile header and a representative row of its actions, bound only to the editor draft. */
public final class ProfileStudioPreview extends ViewGroup {
    private final ExpressiveProfile renderer;
    private final Theme.ResourcesProvider provider;
    private final ProfileStudioIdentity identity;
    private final MessagesController.PeerColor nativeColor;
    private final boolean ownPaletteEditor;
    private final AvatarPalette photoPalette;
    private boolean avatarColors;
    private final ProfileShapeAvatarView avatar;
    private final AvatarPhotoCropValues inheritedRemoteCrop;
    private final TextView name, subtitle;
    private final Hero hero;
    private final LinearLayout details, tiles, nameRow;
    private final int actionMask;
    private final boolean notifications, inCall;
    private final AvatarPositionDrag drag;
    private final IntConsumer onPositionChanged;
    private final ArrayList<NameDecoration> nameDecorations = new ArrayList<>();
    private AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable pattern, statusEmoji, botEmoji;
    private MultiBadgeDrawable badges;
    private Drawable verifiedBackground, verifiedCheck;
    private ScamDrawable warningDrawable;
    private boolean decorationsAttached;
    private final Rect visibleRect = new Rect();

    private int position = BuiltInFeatures.AVATAR_CENTER;
    private int placementChoice = -1, pendingPosition = -1;
    private boolean ignoreDragCommit, sideBySide;
    private final Runnable deliverDrop = this::deliverPendingPosition;

    public ProfileStudioPreview(Context context, Theme.ResourcesProvider provider, int account, TLObject peer,
                                boolean self, MessagesController.PeerColor nativeColor, int inheritedAccent,
                                CharSequence subtitle, int actionMask, ProfileStudioIdentity identity, IntConsumer onPositionChanged) {
        super(context);
        this.provider = provider;
        this.identity = identity;
        this.nativeColor = nativeColor;
        this.ownPaletteEditor = self;
        this.actionMask = actionMask;
        this.onPositionChanged = onPositionChanged;

        TLRPC.Chat chat = peer instanceof TLRPC.Chat ? (TLRPC.Chat) peer : null;
        TLRPC.User user = peer instanceof TLRPC.User ? (TLRPC.User) peer : null;
        boolean channel = ChatObject.isChannelAndNotMegaGroup(chat);
        renderer = new ExpressiveProfile(context, provider, chat != null && !channel, channel, false, (key, anchor) -> {});
        renderer.setAvatarPaletteSeed(inheritedAccent);

        MessagesController controller = MessagesController.getInstance(account);
        long dialogId = chat != null ? -chat.id : user != null ? user.id : 0L;
        notifications = (actionMask & 1 << ProfileActionsView.KEY_NOTIFICATION) != 0
                && dialogId != 0 && !controller.isDialogMuted(dialogId, 0, chat);
        inCall = chat != null && (actionMask & ((1 << ProfileActionsView.KEY_VOICE_CHAT)
                | (1 << ProfileActionsView.KEY_STREAM))) != 0 && controller.getGroupCall(chat.id, false) != null;

        avatar = new ProfileShapeAvatarView(context, BuiltInFeatures.profileAvatarShape(),
                Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        PublicProfileDesign design = !self && user != null && (user.photo == null || !user.photo.personal)
                ? ProfileStudioSettings.foreignDesign(account, user.id) : null;
        inheritedRemoteCrop = design == null ? null : AvatarPhotoCropValues.decode(design.crop());
        avatar.setCropEnabled(self || inheritedRemoteCrop != null);
        avatar.getImageReceiver().setCurrentAccount(account);
        AvatarDrawable placeholder = new AvatarDrawable();
        placeholder.setBackgroundClippedByParent(true);
        if (user != null) {
            placeholder.setInfo(account, user);
        } else if (chat != null) {
            placeholder.setInfo(account, chat);
        }
        avatar.setImage(ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_BIG), "320_320",
                ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_SMALL), "50_50",
                placeholder, null, null, 0, peer);
        avatar.setClickable(onPositionChanged != null);
        // The Avatar tab provides accessible placement controls for users who cannot perform the gesture.
        avatar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        int ink = nativeColor == null ? Theme.getColor(Theme.key_profile_title, provider) : Color.WHITE;
        name = label(context, identity.name(), 23, ink, true);
        updateNameText();
        this.subtitle = label(context, subtitle, 14, ink, false);
        if (TextUtils.isEmpty(subtitle)) this.subtitle.setVisibility(GONE);
        details = new LinearLayout(context);
        details.setOrientation(LinearLayout.VERTICAL);
        nameRow = new LinearLayout(context);
        // The verification mark is physically to the left of the name on the real profile.
        nameRow.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        nameRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        bindNameDecorations(context, account);
        details.addView(nameRow, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 0));
        details.addView(this.subtitle, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 3));

        hero = new Hero(context);
        hero.addView(details);
        hero.addView(renderer.primary);
        hero.addView(avatar);
        if (identity.hasPattern()) {
            pattern = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(hero, false, dp(20),
                    AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC);
            pattern.setCurrentAccount(account);
            pattern.set(identity.pattern(), false);
            pattern.setColor(patternColor());
        }
        addView(hero, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        tiles = new LinearLayout(context);
        addView(tiles, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        updateActions();
        drag = onPositionChanged == null ? null : AvatarPositionDrag.attach(avatar, hero,
                () -> isAttachedToWindow() && isShown() && avatar.getWidth() > 0,
                () -> position, target -> hero.avatarLeft(target) + avatar.getWidth() / 2f, this::onDrop);
        PublicProfileDesign ownDesign = self && user != null
                ? app.exteraless.premium.ProfileDesignSync.ownSnapshot(user.id) : null;
        avatarColors = self ? ownDesign != null ? ownDesign.palette() : BuiltInFeatures.profileAvatarPalette()
                : user != null ? design != null && design.palette() : BuiltInFeatures.profileAvatarPalette();
        if (!avatarColors && renderer.setAvatarPaletteSeed(0)) updateActions();
        photoPalette = self || avatarColors ? new AvatarPalette(seed -> {
            if (renderer.setAvatarPaletteSeed(seed)) updateActions();
        }) : null;
        if (photoPalette != null) {
            avatar.observeImage(receiver -> photoPalette.update(receiver, avatarColors), photoPalette::clear);
        }
    }

    int avatarPaletteSeed() {
        return avatarColors && photoPalette != null ? photoPalette.seed() : 0;
    }

    private static TextView label(Context context, CharSequence text, int size, int ink, boolean bold) {
        TextView view = ExpressiveStyle.label(context, text, size, ink, bold);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private void updateNameText() {
        name.setText(Emoji.replaceEmoji(identity.name(), name.getPaint().getFontMetricsInt(), false));
    }

    /** Independent drawable instances; the original profile may still be alive underneath us. */
    private void bindNameDecorations(Context context, int account) {
        int cache = MaterialMotion.expressive() ? AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD
                : AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC;
        if (identity.botVerification() != 0) {
            ImageView image = new ImageView(context);
            botEmoji = emoji(image, account, dp(17), cache);
            botEmoji.offset(0, dp(1));
            botEmoji.set(identity.botVerification(), false);
            addNameDecoration(image, botEmoji, LocaleController.getString(R.string.AccDescrVerified));
        }
        nameRow.addView(name, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        if (identity.status() != 0 || identity.premiumStar()) {
            ImageView image = new ImageView(context);
            statusEmoji = emoji(image, account, dp(24), cache);
            if (identity.status() != 0) {
                statusEmoji.set(identity.status(), false);
            } else {
                statusEmoji.set(ContextCompat.getDrawable(context, R.drawable.msg_premium_liststar).mutate(), false);
            }
            addNameDecoration(image, statusEmoji, LocaleController.getString(R.string.AccDescrPremium));
        }
        if (identity.warning() >= 0) {
            warningDrawable = new ScamDrawable(11, identity.warning());
            addNameDecoration(new ImageView(context), warningDrawable, LocaleController.getString(
                    identity.warning() == 0 ? R.string.ScamMessage : R.string.FakeMessage));
        } else if (identity.verified()) {
            Theme.createProfileResources(context);
            verifiedBackground = Theme.profile_verifiedDrawable.getConstantState().newDrawable().mutate();
            verifiedCheck = Theme.profile_verifiedCheckDrawable.getConstantState().newDrawable().mutate();
            addNameDecoration(new ImageView(context), new CombinedDrawable(verifiedBackground, verifiedCheck),
                    LocaleController.getString(R.string.AccDescrVerified));
        } else if (!identity.badges().isEmpty()) {
            ImageView image = new ImageView(context);
            badges = new MultiBadgeDrawable(image, dp(24), cache, true);
            badges.setCurrentAccount(account);
            long[] documents = new long[identity.badges().size()];
            StringBuilder description = new StringBuilder();
            for (int i = 0; i < documents.length; i++) {
                ProfileStudioIdentity.Badge badge = identity.badges().get(i);
                documents[i] = badge.documentId();
                if (!TextUtils.isEmpty(badge.label())) {
                    if (description.length() > 0) description.append(", ");
                    description.append(badge.label());
                }
            }
            badges.set(documents, false);
            addNameDecoration(image, badges, description.length() == 0
                    ? LocaleController.getString(R.string.OpenExteraBadges) : description);
        }
        refreshDecorationColors();
    }

    private static AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable emoji(ImageView view, int account, int size, int cache) {
        AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable drawable =
                new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(view, size, cache);
        drawable.setCurrentAccount(account);
        return drawable;
    }

    private record NameDecoration(ImageView image, int width, int height) {}

    private void addNameDecoration(ImageView image, Drawable drawable, CharSequence description) {
        image.setImageDrawable(drawable);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(description);
        image.setImportantForAccessibility(TextUtils.isEmpty(description) ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_YES);
        int width = Math.max(1, drawable.getIntrinsicWidth());
        int height = Math.max(1, drawable.getIntrinsicHeight());
        NameDecoration item = new NameDecoration(image, width, height);
        nameDecorations.add(item);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        if (name.getParent() == null) params.rightMargin = dp(4);
        else params.leftMargin = dp(4);
        nameRow.addView(image, params);
    }

    /** Keep the name and all of its badges on one centered line, even in narrow landscape/split-screen. */
    private void measureName(int width) {
        int decorations = 0;
        for (NameDecoration item : nameDecorations) decorations += item.width() + dp(4);
        float scale = decorations == 0 ? 1f : Math.min(1f, Math.max(0, width - dp(32)) / (float) decorations);
        int reserved = 0;
        boolean beforeName = true;
        for (int i = 0; i < nameRow.getChildCount(); i++) {
            if (nameRow.getChildAt(i) == name) {
                beforeName = false;
                continue;
            }
            for (NameDecoration item : nameDecorations) {
                if (item.image() != nameRow.getChildAt(i)) continue;
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) item.image().getLayoutParams();
                lp.width = Math.round(item.width() * scale);
                lp.height = Math.round(item.height() * scale);
                lp.leftMargin = beforeName ? 0 : Math.round(dp(4) * scale);
                lp.rightMargin = beforeName ? Math.round(dp(4) * scale) : 0;
                reserved += lp.width + lp.leftMargin + lp.rightMargin;
                break;
            }
        }
        int max = Math.max(1, width - reserved);
        if (name.getMaxWidth() != max) name.setMaxWidth(max);
    }

    private void refreshDecorationColors() {
        boolean dark = Theme.isCurrentThemeDark();
        int ink = nativeColor == null ? Theme.getColor(Theme.key_profile_verifiedBackground, provider)
                : ColorUtils.blendARGB(nativeColor.getStoryColor1(dark), Color.WHITE, .25f);
        if (statusEmoji != null) statusEmoji.setColor(ink);
        if (botEmoji != null) botEmoji.setColor(ink);
        if (badges != null) badges.setColor(ink);
        if (pattern != null) pattern.setColor(patternColor());
        if (warningDrawable != null) warningDrawable.setColor(Theme.getColor(Theme.key_avatar_subtitleInProfileBlue, provider));
        if (verifiedBackground != null && verifiedCheck != null) {
            int fill = nativeColor == null ? Theme.getColor(Theme.key_profile_verifiedBackground, provider)
                    : Theme.adaptHSV(nativeColor.hasColor6(dark) ? nativeColor.getColor5() : nativeColor.getColor3(), .1f, dark ? -.1f : -.08f);
            verifiedBackground.setColorFilter(fill, PorterDuff.Mode.MULTIPLY);
            verifiedCheck.setColorFilter(nativeColor == null ? Theme.getColor(Theme.key_profile_verifiedCheck, provider) : Color.WHITE,
                    PorterDuff.Mode.MULTIPLY);
        }
    }

    private int patternColor() {
        if (nativeColor != null) return nativeColor.patternColor != 0 ? nativeColor.patternColor
                : PeerColorActivity.adaptProfileEmojiColor(nativeColor.getBgColor1(Theme.isCurrentThemeDark()));
        int color = Theme.getColor(Theme.key_actionBarDefault, provider);
        double brightness = AndroidUtilities.computePerceivedBrightness(color);
        if (brightness > .8f) {
            if (!NaConfig.INSTANCE.getDisableAvatarBlur().Bool()) return Color.WHITE;
            return Theme.getColor(Theme.getActiveTheme().isMonet() ? Theme.key_chat_botKeyboardButtonBackground
                    : Theme.key_windowBackgroundWhiteBlueText, provider);
        }
        if (brightness < .2f) return Theme.multAlpha(Theme.adaptHSV(color, .02f, .25f), .5f);
        return PeerColorActivity.adaptProfileEmojiColor(color);
    }

    public void render(ProfileStudioDraft draft, int inheritedPosition, int inheritedShape, int inheritedFrame) {
        int nextPosition = Math.max(0, Math.min(2, ProfileStudioStyle.effectivePosition(draft.style(), inheritedPosition)));
        int nextChoice = ProfileStudioStyle.position(draft.style());
        if (position != nextPosition || placementChoice != nextChoice) {
            placementChoice = nextChoice;
            discardPendingPosition();
            ignoreDragCommit = true;
            if (drag != null) drag.cancel();
            ignoreDragCommit = false;
            position = nextPosition;
            hero.requestLayout();
        }
        if (ownPaletteEditor) {
            avatarColors = draft.palette();
            if (photoPalette != null) photoPalette.update(avatar.getImageReceiver(),
                    avatarColors && avatar.isAttachedToWindow());
            // Clear even an inherited seed while the image worker has not produced a result.
            if (!avatarColors && renderer.setAvatarPaletteSeed(0)) updateActions();
        }
        avatar.setDraftAppearance(draft.effectiveShape(inheritedShape), draft.effectiveFrame(inheritedFrame),
                inheritedRemoteCrop == null ? draft.crop() : inheritedRemoteCrop);
        if (renderer.setStudioStyle(draft.style())) updateActions();
        refreshDecorationColors();
        hero.invalidate();
    }

    private void onDrop(int selected) {
        if (ignoreDragCommit) return;
        Handler handler = getHandler();
        if (handler == null) return;
        pendingPosition = selected;
        // The helper finalizes a released spring on detach. Ignore that callback (and stale picks
        // after another control changed the placement), rather than changing a closing editor.
        handler.removeCallbacks(deliverDrop);
        handler.post(deliverDrop);
    }

    private void deliverPendingPosition() {
        int selected = pendingPosition;
        pendingPosition = -1;
        if (selected >= 0 && isAttachedToWindow() && isShown()) onPositionChanged.accept(selected);
    }

    private void discardPendingPosition() {
        pendingPosition = -1;
        removeCallbacks(deliverDrop);
    }

    /** Apply a released gesture before Done reads the draft, without saving an active drag. */
    public void finishPlacementForApply() {
        if (drag == null || !isAttachedToWindow()) return;
        drag.cancel();
        removeCallbacks(deliverDrop);
        deliverPendingPosition();
    }

    @Override
    protected void onDetachedFromWindow() {
        discardPendingPosition();
        attachDecorations(false);
        hero.stopCoverMotion();
        super.onDetachedFromWindow();
    }

    private boolean previewVisible() {
        return isAttachedToWindow() && isShown() && hasWindowFocus() && getAlpha() > 0f
                && getWindowVisibility() == VISIBLE && getGlobalVisibleRect(visibleRect);
    }

    private void attachDecorations(boolean value) {
        if (decorationsAttached == value) return;
        decorationsAttached = value;
        if (pattern != null) { if (value) pattern.attach(); else pattern.detach(); }
        if (statusEmoji != null) {
            statusEmoji.setParticles(value && identity.collectibleStatus() && MaterialMotion.expressive(), false);
            if (value) statusEmoji.attach(); else statusEmoji.detach();
        }
        if (botEmoji != null) { if (value) botEmoji.attach(); else botEmoji.detach(); }
        if (badges != null) { if (value) badges.attach(); else badges.detach(); }
    }

    private void updateDecorationVisibility() {
        if (hero == null) return;
        boolean visible = previewVisible();
        boolean justVisible = visible && !decorationsAttached;
        attachDecorations(visible);
        if (!visible) hero.stopCoverMotion();
        else if (justVisible && renderer.hasLiveCover()) hero.invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        updateDecorationVisibility();
        super.dispatchDraw(canvas);
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        updateDecorationVisibility();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateDecorationVisibility();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        updateDecorationVisibility();
        if (focused && hero != null) hero.invalidate();
    }

    private void updateActions() {
        if (!renderer.bind(actionMask, notifications, inCall)) return;
        renderer.primary.setPadding(0, 0, 0, 0);
        makePreviewOnly(renderer.primary);
        renderer.bindTiles(tiles);
        // Reuse the real group/list action composition. Only the first row is needed here;
        // the live editor controls keep the rest of the screen and their own scroll position.
        int count = tiles.getChildCount();
        if (count > 1) tiles.removeViews(1, count - 1);
        if (count > 0) {
            tiles.setPadding(dp(14), dp(6), dp(14), 0);
            LinearLayout row = (LinearLayout) tiles.getChildAt(0);
            for (int i = 0; i < row.getChildCount(); i++) compactTile((LinearLayout) row.getChildAt(i));
            makePreviewOnly(tiles);
        }
        requestLayout();
        hero.invalidate();
    }

    private static void compactTile(LinearLayout tile) {
        // Preserve the actual tile icon, title, tint and shape, fitting the preview in one line of cards.
        tile.removeViewAt(2);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));
        View badge = tile.getChildAt(0);
        badge.setPadding(dp(7), dp(7), dp(7), dp(7));
        badge.setLayoutParams(ExpressiveStyle.row(dp(32), dp(32), 0, 0));
        TextView title = (TextView) tile.getChildAt(1);
        title.setLayoutParams(ExpressiveStyle.row(0, LayoutParams.WRAP_CONTENT, 1, 0));
        title.setPaddingRelative(dp(8), 0, 0, 0);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
    }

    private static void makePreviewOnly(View view) {
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        removeLocalInteraction(view);
    }

    private static void removeLocalInteraction(View view) {
        view.setOnClickListener(null);
        view.setOnTouchListener(null);
        view.setClickable(false);
        view.setFocusable(false);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) removeLocalInteraction(group.getChildAt(i));
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = resolveSize(dp(380), widthSpec);
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : MeasureSpec.getSize(heightSpec);
        sideBySide = tiles.getChildCount() != 0 && width >= dp(500) && height < dp(220);
        int tilesWidth = sideBySide ? width * 2 / 5 : width;
        tiles.measure(exactly(tilesWidth), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int tileHeight = tiles.getChildCount() == 0 ? 0 : tiles.getMeasuredHeight();
        boolean showTiles = tileHeight > 0 && (sideBySide ? tileHeight <= height
                : height - tileHeight >= dp(173) && width >= dp(218));
        sideBySide &= showTiles;
        tiles.setVisibility(showTiles ? VISIBLE : GONE);
        int reserved = showTiles && !sideBySide ? tileHeight : 0;
        int heroSpec = height == Integer.MAX_VALUE ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                : atMost(height - reserved);
        hero.measure(exactly(sideBySide ? width - tilesWidth : width), heroSpec);
        int desired = sideBySide ? Math.max(hero.getMeasuredHeight(), tileHeight) : hero.getMeasuredHeight() + reserved;
        setMeasuredDimension(width, resolveSize(desired, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int heroWidth = hero.getMeasuredWidth();
        int bottom = hero.getMeasuredHeight();
        int heroLeft = sideBySide && rtl ? tiles.getMeasuredWidth() : 0;
        hero.layout(heroLeft, 0, heroLeft + heroWidth, bottom);
        if (tiles.getVisibility() == VISIBLE) {
            int tileHeight = tiles.getMeasuredHeight();
            int tilesTop = sideBySide ? Math.max(0, (bottom - tileHeight) / 2) : bottom;
            int tilesLeft = sideBySide && !rtl ? heroWidth : 0;
            tiles.layout(tilesLeft, tilesTop, tilesLeft + tiles.getMeasuredWidth(), tilesTop + tileHeight);
        }
    }

    private static int exactly(int px) { return MeasureSpec.makeMeasureSpec(Math.max(0, px), MeasureSpec.EXACTLY); }
    private static int atMost(int px) { return MeasureSpec.makeMeasureSpec(Math.max(0, px), MeasureSpec.AT_MOST); }

    private final class Hero extends ViewGroup {
        private final Paint nativePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int gradientWidth, gradientY, color1, color2;
        private int size, side, top, identityHeight, textWidth, primaryTop, primaryHeight;
        private int currentTitleSize = 23;
        private long elapsed, lastFrame;
        private final LiveProfileCover.Motion liveMotion = new LiveProfileCover.Motion(this);
        private boolean coverFramePending;
        private final Runnable coverFrame = () -> {
            coverFramePending = false;
            if (previewVisible() && renderer.isCoverAnimated(personalized())) invalidate();
            else {
                updateDecorationVisibility();
                stopCoverMotion();
            }
        };

        Hero(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                    ? dp(310) : MeasureSpec.getSize(heightSpec);
            boolean center = position == BuiltInFeatures.AVATAR_CENTER;
            boolean compact = h < dp(162) || w < dp(265);
            int portraitGap = dp(compact ? 6 : 8);
            int sideGap = dp(compact ? 10 : 16);
            int bottomPadding = dp(compact ? 9 : 13);
            top = dp(compact ? 20 : 27);
            side = Math.min(dp(30), Math.round(w * .095f));
            int contentWidth = Math.max(0, w - 2 * side);
            int available = Math.max(0, h - top - bottomPadding);
            boolean hasPrimary = renderer.primary.getChildCount() > 0;
            int actionGap = dp(10), actionHeight = dp(50);
            int minPortrait = dp(compact ? 36 : 57);
            int backdropWidth = Math.max(0, contentWidth - dp(6));
            int preferred = Math.min(center ? dp(compact ? 63 : 108) : ExpressiveProfile.avatarSize(w),
                    compact ? dp(66) : dp(110));
            preferred = Math.min(preferred, Math.max(0, Math.min(contentWidth,
                    center ? contentWidth : contentWidth - sideGap - dp(88))));

            name.setGravity(center ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
            nameRow.setGravity(Gravity.CENTER_VERTICAL | (center ? Gravity.CENTER_HORIZONTAL
                    : LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
            subtitle.setGravity(center ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
            int titleSize = compact ? 19 : 23;
            if (currentTitleSize != titleSize) {
                name.setTextSize(currentTitleSize = titleSize);
                updateNameText();
            }
            // In a short viewport with large system text, keep the avatar usable for shape/drag.
            int minimumCaption = Math.max(name.getLineHeight(), nameDecorations.isEmpty() ? 0 : dp(24))
                    + subtitle.getLineHeight() + dp(3);
            boolean showSubtitle = !TextUtils.isEmpty(subtitle.getText()) && (!center
                    ? minimumCaption <= available : minimumCaption + minPortrait + portraitGap <= available);
            subtitle.setVisibility(showSubtitle ? VISIBLE : GONE);
            textWidth = center ? backdropWidth : Math.max(0, contentWidth - preferred - sideGap);
            measureName(textWidth);
            details.measure(exactly(textWidth), atMost(available));
            int detailsHeight = details.getMeasuredHeight();
            int minimum = center ? minPortrait + portraitGap + detailsHeight : Math.max(minPortrait, detailsHeight);
            primaryHeight = hasPrimary && available >= minimum + actionGap + actionHeight ? actionHeight : 0;
            int bodyHeight = Math.max(0, available - (primaryHeight > 0 ? primaryHeight + actionGap : 0));

            size = Math.max(0, Math.min(preferred, center
                    ? bodyHeight - portraitGap - detailsHeight : bodyHeight));
            if (!center) {
                textWidth = Math.max(0, contentWidth - size - sideGap);
                measureName(textWidth);
                details.measure(exactly(textWidth), atMost(bodyHeight));
            }
            avatar.measure(exactly(size), exactly(size));
            identityHeight = center ? size + portraitGap + details.getMeasuredHeight()
                    : Math.max(size, details.getMeasuredHeight());
            primaryTop = top + identityHeight + actionGap;
            renderer.primary.setVisibility(primaryHeight > 0 ? VISIBLE : GONE);
            renderer.primary.measure(exactly(contentWidth), exactly(primaryHeight));
            setMeasuredDimension(w, resolveSize(top + identityHeight + bottomPadding
                    + (primaryHeight > 0 ? actionGap + primaryHeight : 0), heightSpec));
        }

        float avatarLeft(int target) {
            if (target == BuiltInFeatures.AVATAR_CENTER) return (getWidth() - size) / 2f;
            return target == BuiltInFeatures.AVATAR_RIGHT ? getWidth() - side - size : side;
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            boolean center = position == BuiltInFeatures.AVATAR_CENTER;
            int portraitTop = center ? top : top + (identityHeight - size) / 2;
            place(avatar, Math.round(avatarLeft(position)), portraitTop);
            int textX = center ? (w - textWidth) / 2
                    : position == BuiltInFeatures.AVATAR_RIGHT ? side : w - side - textWidth;
            int textY = center ? top + identityHeight - details.getMeasuredHeight()
                    : top + (identityHeight - details.getMeasuredHeight()) / 2;
            place(details, textX, textY);
            if (primaryHeight > 0) place(renderer.primary, side, primaryTop);
        }

        private void place(View child, int x, int y) {
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
        }

        private boolean personalized() { return nativeColor != null || identity.hasPattern(); }

        private long coverTime() {
            if (!previewVisible() || !renderer.isCoverAnimated(personalized())) {
                stopCoverMotion();
                return elapsed;
            }
            long now = SystemClock.uptimeMillis();
            if (lastFrame != 0) elapsed = (elapsed + Math.min(now - lastFrame, 100)) % 48_000L;
            lastFrame = now;
            if (!coverFramePending) {
                coverFramePending = true;
                postOnAnimationDelayed(coverFrame, 20);
            }
            return elapsed;
        }

        void stopCoverMotion() {
            liveMotion.stop();
            stopOrnamentMotion();
        }

        private void stopOrnamentMotion() {
            lastFrame = 0;
            if (coverFramePending) {
                coverFramePending = false;
                removeCallbacks(coverFrame);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= dp(28) || h <= dp(12)) {
                stopCoverMotion();
                return;
            }
            boolean live = renderer.hasLiveCover();
            if (live) {
                stopOrnamentMotion();
                liveMotion.setEnabled(renderer.coverArtVisible(personalized()));
            } else {
                liveMotion.stop();
            }
            long time = live ? liveMotion.time() : coverTime();
            if (!personalized()) {
                renderer.drawHeader(canvas, w, 0, h, time, liveMotion.x(), liveMotion.y());
                return;
            }
            int save = canvas.save();
            renderer.clipCard(canvas, w, 0, h);
            canvas.drawColor(renderer.heroColor());
            if (nativeColor != null) {
                boolean dark = Theme.isCurrentThemeDark();
                int darkColor = nativeColor.getBgColor1(dark), lightColor = nativeColor.getBgColor2(dark);
                // ProfileActivity translates the native radial gradient to the avatar top.
                int centerY = Math.round(ExpressiveProfile.nativeProfileGradientCenterY(avatar.getY()));
                if (gradientWidth != w || gradientY != centerY || color1 != darkColor || color2 != lightColor) {
                    gradientWidth = w;
                    gradientY = centerY;
                    color1 = darkColor;
                    color2 = lightColor;
                    nativePaint.setShader(new RadialGradient(w / 2f, centerY, ExpressiveProfile.nativeProfileGradientRadius(),
                            lightColor, darkColor, Shader.TileMode.CLAMP));
                }
                canvas.drawRect(0, 0, w, h, nativePaint);
            }
            renderer.drawWash(canvas, w, 0, h, nativeColor != null);
            if (pattern != null && pattern.getDrawable() instanceof AnimatedEmojiDrawable emoji
                    && emoji.getImageReceiver() != null && emoji.getImageReceiver().hasImageLoaded()
                    && avatar.getWidth() > 0) {
                StarGiftPatterns.drawProfileAnimatedPattern(canvas, pattern, w, top + identityHeight,
                        1f, avatar, 1f);
            }
            if (renderer.coverArtVisible(personalized())) {
                if (live) renderer.drawLiveCover(canvas, w, h, personalized(), time, liveMotion.x(), liveMotion.y());
                renderer.drawOrnament(canvas, w, h, nativeColor != null, time);
            }
            canvas.restoreToCount(save);
        }
    }
}
