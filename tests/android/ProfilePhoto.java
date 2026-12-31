import static app.materialless.expressivetest.AndroidUtilities.*;
import static app.materialless.expressivetest.ProfileActionsView.*;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Exercises the two header layouts and the hardware transition on an isolated, synthetic photo. */
class ProfilePhoto extends FrameLayout {
    final ActionBar actionBar = new ActionBar();
    final FrameLayout listView = this, avatarContainer2 = this, avatarContainer;
    final AvatarImageView avatarImage;
    final ProfileGalleryBlurView avatarsBlurView;
    final Gallery avatarsViewPager;
    final TextView nameTextView, onlineTextView, gram;
    final ExpressiveProfile expressiveProfile;
    final Theme.ResourcesProvider resourcesProvider = null;
    int profileAvatarPosition = LocaleController.isRTL ? BuiltInFeatures.AVATAR_RIGHT : BuiltInFeatures.AVATAR_LEFT;
    int previousProfileAvatarPosition = profileAvatarPosition;
    float profileAvatarLayoutProgress = 1f;
    android.animation.ValueAnimator profileAvatarLayoutAnimator;
    final int userId = 1, newTop = ActionBar.getCurrentActionBarHeight();
    final Object imageUpdater = null;
    final ProfilePhoto giftsView = this;
    final ArrayList<Integer> gifts = new ArrayList<>();
    boolean myProfile, hasMusic, hasBalance, hasSealPill, isPulledDown;
    float extraHeight, nameY, onlineY, nameX, onlineX, onlineTextRatingPadding;
    float avatarX, avatarY, avatarScale, currentExpandAnimatorValue, pullUpProgress;
    float photoTitleAlpha = 1, headerTitlesAlpha = 1;
    View animatedStatusView, collectibleHint, actionsView, musicView, sealPillView, balanceView, avatarsViewPagerIndicatorView;
    android.animation.ValueAnimator expandAnimator;
    ProfilePhoto simpleActionBar;
    ProfilePhoto createMenu() { return this; }
    int getTargetPillWidth() { return dp(46); }

    ProfilePhoto(Context c, boolean material) {
        super(c);
        expressiveProfile = material ? new ExpressiveProfile(c, null, false, (key, anchor) -> {}) : null;
        setWillNotDraw(false);
        avatarContainer = new FrameLayout(c);
        avatarContainer.setPivotX(0); avatarContainer.setPivotY(0);
        avatarImage = new AvatarImageView(c);
        avatarContainer.addView(avatarImage, -1, -1);
        addView(avatarContainer, new LayoutParams(dp(100), dp(100), Gravity.TOP | Gravity.LEFT));
        avatarImage.createBlurEffect(getActionsExtraHeight());
        avatarsBlurView = new ProfileGalleryBlurView(c);
        avatarsBlurView.setSize(NaConfig.INSTANCE.disabled ? 0 : getActionsExtraHeight());
        avatarsViewPager = new Gallery(c, avatarsBlurView);
        avatarsBlurView.view = avatarsViewPager;
        addView(avatarsViewPager, -1, -1); addView(avatarsBlurView, -1, -2);
        avatarsViewPager.setAlpha(0); avatarsBlurView.setAlpha(0);
        nameTextView = label("Александра", 21, 109, -6, 35);
        nameTextView.setTypeface(Typeface.DEFAULT_BOLD);
        onlineTextView = label("была недавно", 14, 105, -2, 21);
        onlineTextView.setPadding(dp(4), 0, dp(4), 0);
        gram = label("Gram  ◆  0  ›", 13, 0, 0, 34);
        gram.setGravity(Gravity.CENTER); gram.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setCornerRadius(dp(17)); pill.setColor(0xff20252c); gram.setBackground(pill);
        if (material) {
            expressiveProfile.bind(1 << KEY_MESSAGE | 1 << KEY_CALL, true, false);
            addView(expressiveProfile.primary, -1, dp(74));
        }
    }

    private TextView label(String text, int size, int x, int y, int h) {
        TextView v = new TextView(getContext()); v.setText(text); v.setSingleLine();
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(size)); v.setPivotX(0); v.setPivotY(0);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LayoutParams lp = new LayoutParams(dp(100), dp(h), Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = dp(x); lp.topMargin = dp(y); addView(v, lp);
        return v;
    }

    void rows(boolean balance, boolean music) {
        hasBalance = balance; hasMusic = music;
        // ROWS
    }

    // This synthetic profile has no verified seals. The real rail geometry and
    // both active/inactive avatar layouts are covered by the dedicated JDK probes.
    static final class SealSideLayout { float headerHeight, avatarSize, identityInset, titleWidth, identityCenter; }
    SealSideLayout profileSealSideLayout(int width) { return null; }
    int profileSealGiftShelf() { return 0; }

    // The synthetic probe has no pager count; exercise counter geometry separately.
    float photoCounterReservedWidth() { return 0f; }

    // PROFILE
    @Override protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        // TITLE_LAYER
        return super.drawChild(canvas, child, drawingTime);
    }
    float getOnlineTextViewTranslationXWithOffsets(float x, float padding) { return x; }
    float getOnlineTextViewTranslationYWithOffsets(float y) { return y; }
    void fixAvatarImageInCenter() {}
    boolean storyAvatar;
    boolean needInsetForStories() { return storyAvatar; }
    int getSmallAvatarRoundRadius() { return 0; }

    void frame(float value, boolean opening, float height) {
        currentExpandAnimatorValue = value; isPulledDown = opening; extraHeight = height;
        int width = getMeasuredWidth();
        float diff = calculateHeaderExtraDiff();
        avatarScale = lerp(.24f, profileAvatarSize(width) / dp(100), diff);
        avatarY = lerp(profileSidePortraitTop(width, newTop, height - getActionsExtraHeight(), diff),
                lerp(-dp(29), ExpressiveProfile.centeredPortraitTop(newTop), diff), profileCenteredAmount());
        layoutPhotoFrame(value, newTop);
        refreshNameAndOnlineYBasedOnExpand(diff, newTop);
        int column = profileColumnWidth(width, dp(64), diff, profileTextPosition());
        nameX = profileColumnLeft(width, column, diff, profileTextPosition()) - dp(109);
        onlineX = profileColumnLeft(width, column, diff, profileTextPosition()) - dp(105) - dp(4);
        positionPhotoTitles(value, diff, newTop);
        AndroidUtilities.displaySize.x = width;
        needLayoutText(diff, 0, true);
        if (expressiveProfile == null) return;
        nameTextView.setTextColor(value > .5f ? Color.WHITE : expressiveProfile.colors.text);
        onlineTextView.setTextColor(value > .5f ? 0xdfffffff : expressiveProfile.colors.secondary);
        float bottom = height + newTop;
        expressiveProfile.position(newTop, bottom - getActionsExtraHeight() + dp(74), value > 0, 1);
        gram.setVisibility(hasBalance ? VISIBLE : GONE); gram.setTranslationX((width - dp(100)) / 2f);
        gram.setTranslationY(bottom - dp(41)); invalidate();
    }

    void gallery(boolean show) {
        avatarContainer.setVisibility(show ? INVISIBLE : VISIBLE);
        avatarsViewPager.setAlpha(show ? 1 : 0);
        avatarsBlurView.setAlpha(show ? 1 : 0);
        avatarsBlurView.setTranslationY(getHeight()-avatarsBlurView.getMeasuredHeight());
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(Theme.getColor(1));
        if (expressiveProfile != null) {
            expressiveProfile.drawBar(canvas, getWidth(), newTop, dp(28));
            canvas.save();
            expressiveProfile.clipCard(canvas, getWidth(), newTop, (int)(newTop + extraHeight));
            expressiveProfile.drawWash(canvas, getWidth(), newTop, (int)(newTop + extraHeight), false);
            canvas.restore();
        }
    }

    class Gallery extends FrameLayout {
        Gallery(Context c, ProfileGalleryBlurView blurView) {
            super(c);
            // PADDING
            addView(new View(c) {
                final ImageReceiver receiver = new ImageReceiver();
                @Override protected void onDraw(Canvas canvas) {
                    receiver.setImageCoords(0,0,getWidth(),getHeight()); receiver.draw(canvas);
                }
            }, -1, -1);
        }
        View getItemViewAt(int index) { return getChildAt(index); }
        ProfileGalleryBlurView getBlurDrawer() { return avatarsBlurView; }
        int getRealPosition() { return 0; }
    }

    static class ImageReceiver {
        final RectF bounds = new RectF();
        float alpha = 1;
        ImageReceiver getImageReceiver() { return this; }
        Object getDrawable() { return this; }
        float getImageX() { return bounds.left; } float getImageY() { return bounds.top; }
        float getImageWidth() { return bounds.width(); } float getImageHeight() { return bounds.height(); }
        void setImageCoords(float x, float y, float w, float h) { bounds.set(x, y, x+w, y+h); }
        void setRoundRadius(int r) {} int[] getRoundRadius() { return new int[1]; }
        void setAlpha(float a) { alpha = a; } float getAlpha() { return alpha; }
        void draw(Canvas canvas) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, 0, bounds.height(), new int[]{0xff473a78,0xffef796f,0xffffcc8c}, null, Shader.TileMode.CLAMP));
            p.setAlpha(Math.round(alpha * 255)); canvas.drawRect(bounds, p);
            p.setShader(null); p.setColor(0xffffedbc); p.setAlpha(Math.round(alpha * 255));
            canvas.drawCircle(bounds.width()*.65f,bounds.height()*.39f,bounds.width()*.12f,p);
            for (int i=0; i<3; i++) {
                Path path = new Path(); path.moveTo(0, bounds.bottom);
                for(int j=0;j<=50;j++) path.lineTo(bounds.width()*j/50f, bounds.height()*(.57f+.12f*i+.09f*(float)Math.cos(j*.13f+i*2)));
                path.lineTo(bounds.right,bounds.bottom); path.close();
                p.setColor(new int[]{0xff9f5274,0xff71385b,0xff45263c}[i]); p.setAlpha(Math.round(alpha*255)); canvas.drawPath(path,p);
            }
        }
    }

    class AvatarImageView extends View {
        boolean blurEnabled, isPulledDown, hasStories, drawAvatar = true, drawForeground = true;
        int roundRadiusExpand, maskWidth, maskHeight, shapeRevision = -1;
        final ProfileAvatarShape.Morph shape;
        float avatarScale, blurSizeFraction, foregroundAlpha, crossfadeProgress, progressToExpand, progressToInsets, bounceScale=1, maskProgress=-1, maskCollapse=-1;
        final Path mask=new Path(), clipPath=new Path(); final RectF rect=new RectF();
        final Paint placeholderPaint=new Paint();
        ImageReceiver animateFromImageReceiver, animatedEmojiDrawable, imageReceiver=new ImageReceiver(), foregroundImageReceiver=new ImageReceiver();
        AvatarImageView(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_HARDWARE, null);
            shape = expressiveProfile == null ? null : new ProfileAvatarShape.Morph(
                    BuiltInFeatures.profileAvatarShape(), this::postInvalidateOnAnimation);
        }
        ProfileAvatarShape.Morph getMaterialAvatarShape() { return shape; }
        AvatarPhotoCropValues getMaterialPhotoCrop() { return AvatarPhotoCropValues.DEFAULT; }
        float getMaterialPhotoCropStrength() { return 1f - ExpressiveProfile.photoFrameProgress(currentExpandAnimatorValue); }
        void drawCroppedImage(Canvas canvas, ImageReceiver receiver, AvatarPhotoCropValues value, float strength) {
            int save = AvatarPhotoCrop.apply(canvas, value, receiver.getImageX(), receiver.getImageY(),
                    receiver.getImageWidth(), receiver.getImageHeight(), strength);
            try { receiver.draw(canvas); } finally { if (save != 0) canvas.restoreToCount(save); }
        }
        void setRoundRadiusForExpand(int radius) { roundRadiusExpand=radius; }
        void setForegroundAlpha(float value) { foregroundAlpha=value; invalidate(); }
        // AVATAR
        // MASK
    }

    static class SizeNotifierFrameLayout {
        interface IViewWithInvalidateCallback { void listenInvalidate(Runnable callback); }
    }

    class ProfileGalleryBlurView extends View {
        int actionSize, size, offset, currentPosition;
        final SizeNotifierFrameLayout.IViewWithInvalidateCallback[] listeners = new SizeNotifierFrameLayout.IViewWithInvalidateCallback[3];
        final Runnable invalidateTask = this::invalidate;
        final AnimatedFloat alpha = new AnimatedFloat(this,0,350,CubicBezierInterpolator.DEFAULT);
        Gallery view;
        RenderNode blurNode;
        ProfileGalleryBlurView(Context c) { super(c); alpha.set(1f,true); }
        @Override protected void onDraw(Canvas c) { drawRenderNode(c,getWidth()); }
        float getBlurRadius() { return 12; }
        void notifyUpdateSize() { invalidate(); }
        boolean isUsingRenderNode() { return true; }
        void draw(Canvas canvas, AvatarImageView avatar, float width, float height, boolean translate, float fraction, float alpha) {
            drawOpeningRenderNode(avatar,canvas,width,height,fraction,alpha);
        }
        // BLUR
    }
}
