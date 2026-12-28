package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.ProfileActionsView;

import java.util.function.IntConsumer;

import app.exteraless.features.BuiltInFeatures;

/** The real profile header and a representative row of its actions, bound only to the editor draft. */
public final class ProfileStudioPreview extends ViewGroup {
    private final ExpressiveProfile renderer;
    private final MessagesController.PeerColor nativeColor;
    private final ProfileShapeAvatarView avatar;
    private final TextView name, subtitle;
    private final Hero hero;
    private final LinearLayout details, tiles;
    private final int actionMask;
    private final boolean notifications, inCall;
    private final AvatarPositionDrag drag;
    private final IntConsumer onPositionChanged;

    private int position = BuiltInFeatures.AVATAR_CENTER;
    private int placementChoice = -1, pendingPosition = -1;
    private boolean ignoreDragCommit, sideBySide;
    private final Runnable deliverDrop = this::deliverPendingPosition;

    public ProfileStudioPreview(Context context, Theme.ResourcesProvider provider, int account, TLObject peer,
                                boolean self, MessagesController.PeerColor nativeColor, int inheritedAccent,
                                CharSequence subtitle, int actionMask, IntConsumer onPositionChanged) {
        super(context);
        this.nativeColor = nativeColor;
        this.actionMask = actionMask;
        this.onPositionChanged = onPositionChanged;

        TLRPC.Chat chat = peer instanceof TLRPC.Chat ? (TLRPC.Chat) peer : null;
        TLRPC.User user = peer instanceof TLRPC.User ? (TLRPC.User) peer : null;
        boolean channel = ChatObject.isChannelAndNotMegaGroup(chat);
        renderer = new ExpressiveProfile(context, provider, chat != null && !channel, channel, false, (key, anchor) -> {});
        renderer.setAvatarPaletteSeed(nativeColor == null ? inheritedAccent : 0);

        MessagesController controller = MessagesController.getInstance(account);
        long dialogId = chat != null ? -chat.id : user != null ? user.id : 0L;
        notifications = (actionMask & 1 << ProfileActionsView.KEY_NOTIFICATION) != 0
                && dialogId != 0 && !controller.isDialogMuted(dialogId, 0, chat);
        inCall = chat != null && (actionMask & ((1 << ProfileActionsView.KEY_VOICE_CHAT)
                | (1 << ProfileActionsView.KEY_STREAM))) != 0 && controller.getGroupCall(chat.id, false) != null;

        avatar = new ProfileShapeAvatarView(context, BuiltInFeatures.profileAvatarShape(),
                Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        avatar.setCropEnabled(self);
        avatar.getImageReceiver().setCurrentAccount(account);
        AvatarDrawable placeholder = new AvatarDrawable();
        placeholder.setBackgroundClippedByParent(true);
        CharSequence displayName = "";
        if (user != null) {
            placeholder.setInfo(account, user);
            displayName = UserObject.getUserName(user);
        } else if (chat != null) {
            placeholder.setInfo(account, chat);
            displayName = chat.title;
        }
        avatar.setImage(ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_BIG), "320_320",
                ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_SMALL), "50_50",
                placeholder, null, null, 0, peer);
        avatar.setClickable(onPositionChanged != null);
        // The Avatar tab provides accessible placement controls for users who cannot perform the gesture.
        avatar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        int ink = nativeColor == null ? Theme.getColor(Theme.key_profile_title, provider) : Color.WHITE;
        name = label(context, displayName, 23, ink, true);
        this.subtitle = label(context, subtitle, 14, ink, false);
        if (TextUtils.isEmpty(subtitle)) this.subtitle.setVisibility(GONE);
        details = new LinearLayout(context);
        details.setOrientation(LinearLayout.VERTICAL);
        details.addView(name, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 0));
        details.addView(this.subtitle, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 3));

        hero = new Hero(context);
        hero.addView(details);
        hero.addView(renderer.primary);
        hero.addView(avatar);
        addView(hero, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        tiles = new LinearLayout(context);
        addView(tiles, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        updateActions();
        drag = onPositionChanged == null ? null : AvatarPositionDrag.attach(avatar, hero,
                () -> isAttachedToWindow() && isShown() && avatar.getWidth() > 0,
                () -> position, target -> hero.avatarLeft(target) + avatar.getWidth() / 2f, this::onDrop);
        if (nativeColor == null && BuiltInFeatures.profileAvatarPalette()) {
            AvatarPalette palette = new AvatarPalette(seed -> {
                if (renderer.setAvatarPaletteSeed(seed)) updateActions();
            });
            avatar.observeImage(receiver -> palette.update(receiver, true), palette::clear);
        }
    }

    private static TextView label(Context context, CharSequence text, int size, int ink, boolean bold) {
        TextView view = ExpressiveStyle.label(context, text, size, ink, bold);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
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
        avatar.setDraftAppearance(draft.effectiveShape(inheritedShape), draft.effectiveFrame(inheritedFrame), draft.crop());
        if (renderer.setStudioStyle(draft.style())) updateActions();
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
        super.onDetachedFromWindow();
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
        private int gradientWidth, color1, color2;
        private int size, side, top, identityHeight, textWidth, primaryTop, primaryHeight;
        private int currentTitleSize = 23;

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
            subtitle.setGravity(center ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
            int titleSize = compact ? 19 : 23;
            if (currentTitleSize != titleSize) {
                name.setTextSize(currentTitleSize = titleSize);
            }
            // In a short viewport with large system text, keep the avatar usable for shape/drag.
            int minimumCaption = name.getLineHeight() + subtitle.getLineHeight() + dp(3);
            boolean showSubtitle = !TextUtils.isEmpty(subtitle.getText()) && (!center
                    ? minimumCaption <= available : minimumCaption + minPortrait + portraitGap <= available);
            subtitle.setVisibility(showSubtitle ? VISIBLE : GONE);
            textWidth = center ? backdropWidth : Math.max(0, contentWidth - preferred - sideGap);
            details.measure(exactly(textWidth), atMost(available));
            int detailsHeight = details.getMeasuredHeight();
            int minimum = center ? minPortrait + portraitGap + detailsHeight : Math.max(minPortrait, detailsHeight);
            primaryHeight = hasPrimary && available >= minimum + actionGap + actionHeight ? actionHeight : 0;
            int bodyHeight = Math.max(0, available - (primaryHeight > 0 ? primaryHeight + actionGap : 0));

            size = Math.max(0, Math.min(preferred, center
                    ? bodyHeight - portraitGap - detailsHeight : bodyHeight));
            if (!center) {
                textWidth = Math.max(0, contentWidth - size - sideGap);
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

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= dp(28) || h <= dp(12)) return;
            if (nativeColor == null) {
                renderer.drawHeader(canvas, w, 0, h);
                return;
            }
            boolean dark = Theme.isCurrentThemeDark();
            int darkColor = nativeColor.getBgColor1(dark), lightColor = nativeColor.getBgColor2(dark);
            if (gradientWidth != w || color1 != darkColor || color2 != lightColor) {
                gradientWidth = w;
                color1 = darkColor;
                color2 = lightColor;
                nativePaint.setShader(new RadialGradient(w / 2f, dp(91), dp(192),
                        lightColor, darkColor, Shader.TileMode.CLAMP));
            }
            int save = canvas.save();
            renderer.clipCard(canvas, w, 0, h);
            canvas.drawRect(0, 0, w, h, nativePaint);
            renderer.drawWash(canvas, w, 0, h, true);
            renderer.drawOrnament(canvas, w, h, true, 0);
            canvas.restoreToCount(save);
        }
    }
}
