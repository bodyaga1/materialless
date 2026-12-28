package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

public class PlayerBarView extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

    public static final int HEIGHT_DP = 52;
    private static final ArrayList<PlayerBarView> attachedViews = new ArrayList<>();

    private final Theme.ResourcesProvider resourcesProvider;
    private final GradientDrawable barBg = new GradientDrawable();
    private final CoverImage cover;
    private final LinearLayout texts;
    private final TextView titleView;
    private final TextView artistView;
    private final RingPlayButton playButton;
    private final ImageView prevButton;
    private final ImageView nextButton;
    private final ImageView closeButton;
    private final PlayerIcon prevIcon = PlayerIcon.fill(PlayerIcon.PREV, 20);
    private final PlayerIcon nextIcon = PlayerIcon.fill(PlayerIcon.NEXT, 22);
    private final PlayerIcon closeIcon = PlayerIcon.stroke(PlayerIcon.CLOSE, 20);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF progressRect = new RectF();
    private boolean dark;
    private int seed;
    private PlayerColors colors;
    private int progressStyle;
    private float cardRadius = dp(20);
    private MessageObject current;
    private CharSequence titleText;
    private CharSequence artistText;

    public PlayerBarView(Context context, Theme.ResourcesProvider resourcesProvider, Runnable onOpen, Runnable onClose) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        dark = PlayerColors.isDark(resourcesProvider);
        seed = PlayerColors.fallbackSeed(resourcesProvider);
        colors = PlayerColors.fromSeed(seed, dark);

        barBg.setCornerRadius(cardRadius);
        barBg.setColor(colors.primaryContainer | 0xff000000);
        setBackground(barBg);
        setClipToOutline(true);
        setOnClickListener(v -> onOpen.run());
        setContentDescription(getString(R.string.OEPlayerOpen));

        cover = new CoverImage(context, 18);
        cover.setRadius(dp(10));
        addView(cover, LayoutHelper.createFrame(36, 36, Gravity.LEFT | Gravity.CENTER_VERTICAL, 12, 0, 0, 0));

        texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        artistView = new TextView(context);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(artistView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL, 60, 0, 6 + 40 * 4 + 4, 0));

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        prevButton = new ImageView(context);
        prevButton.setScaleType(ImageView.ScaleType.CENTER);
        prevButton.setImageDrawable(prevIcon);
        prevButton.setContentDescription(getString(R.string.AccDescrPrevious));
        prevButton.setOnClickListener(v -> MediaController.getInstance().playPreviousMessage());
        buttons.addView(prevButton, LayoutHelper.createLinear(40, 40));

        playButton = new RingPlayButton(context, 15, 2.5f, 16, 1.1f, 10);
        playButton.setOnClickListener(v -> {
            MediaController mc = MediaController.getInstance();
            MessageObject mo = mc.getPlayingMessageObject();
            if (mo == null || mc.isDownloadingCurrentMessage()) {
                return;
            }
            if (mc.isMessagePaused()) {
                mc.playMessage(mo);
            } else {
                mc.pauseMessage(mo);
            }
        });
        buttons.addView(playButton, LayoutHelper.createLinear(40, 40));
        nextButton = new ImageView(context);
        nextButton.setScaleType(ImageView.ScaleType.CENTER);
        nextButton.setImageDrawable(nextIcon);
        nextButton.setContentDescription(getString(R.string.Next));
        nextButton.setOnClickListener(v -> MediaController.getInstance().playNextMessage());
        buttons.addView(nextButton, LayoutHelper.createLinear(40, 40));
        closeButton = new ImageView(context);
        closeButton.setScaleType(ImageView.ScaleType.CENTER);
        closeButton.setImageDrawable(closeIcon);
        closeButton.setContentDescription(getString(R.string.AccDescrClosePlayer));
        closeButton.setOnClickListener(v -> onClose.run());
        buttons.addView(closeButton, LayoutHelper.createLinear(40, 40));
        addView(buttons, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 40, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 6, 0));

        applyColors(colors);
        applyStyle(false);
    }

    public static void styleChanged() {
        for (int i = 0; i < attachedViews.size(); i++) {
            attachedViews.get(i).applyStyle(true);
        }
    }

    public void applyStyle(boolean animated) {
        boolean compact = PlayerStyle.miniCompact();
        int coverSize = dp(compact ? 30 : 36);
        int coverMode = PlayerStyle.miniCover();
        int shape = PlayerStyle.miniShape();
        int height = dp(HEIGHT_DP);
        cardRadius = shape == PlayerStyle.MINI_SHAPE_PILL ? height / 2f
                : dp(shape == PlayerStyle.MINI_SHAPE_SQUARE ? 10 : 20);
        barBg.setCornerRadius(cardRadius);
        invalidateOutline();
        barBg.setColor((colors.primaryContainer | 0xff000000));
        barBg.invalidateSelf();

        boolean coverVisible = coverMode != PlayerStyle.MINI_COVER_HIDDEN;
        cover.setVisibility(coverVisible ? VISIBLE : GONE);
        FrameLayout.LayoutParams coverParams = (FrameLayout.LayoutParams) cover.getLayoutParams();
        if (coverParams.width != coverSize) {
            coverParams.width = coverSize;
            coverParams.height = coverSize;
            cover.setLayoutParams(coverParams);
        }
        int coverRadius = coverMode == PlayerStyle.MINI_COVER_ROUND ? coverSize / 2 : dp(compact ? 8 : 10);
        cover.setRadius(coverRadius);

        boolean showPrev = PlayerStyle.miniPrevious();
        boolean showNext = PlayerStyle.miniNext();
        boolean showClose = PlayerStyle.miniClose();
        prevButton.setVisibility(showPrev ? VISIBLE : GONE);
        nextButton.setVisibility(showNext ? VISIBLE : GONE);
        closeButton.setVisibility(showClose ? VISIBLE : GONE);
        int visibleButtons = 1 + (showPrev ? 1 : 0) + (showNext ? 1 : 0) + (showClose ? 1 : 0);
        FrameLayout.LayoutParams textParams = (FrameLayout.LayoutParams) texts.getLayoutParams();
        textParams.leftMargin = coverVisible ? dp(12 + (compact ? 30 : 36) + 12) : dp(16);
        textParams.rightMargin = dp(6 + visibleButtons * 40 + 4);
        texts.setLayoutParams(textParams);

        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, compact ? 14 : 15);
        bindTexts();
        progressStyle = PlayerStyle.miniProgress();
        playButton.setRingVisible(progressStyle == PlayerStyle.MINI_PROGRESS_RING);
        cover.setListener(seed, PlayerStyle.miniThemeColors() ? null : this::onSeed);
        refreshColors(animated);
        invalidate();
    }

    private void refreshColors(boolean animated) {
        if (PlayerStyle.miniThemeColors() || current == null) {
            applyColors(PlayerColors.fromSeed(seed, dark));
            return;
        }
        Integer cached = PlayerArt.cachedSeed(current);
        if (cached != null) {
            applyColors(PlayerColors.fromSeed(cached, dark));
            return;
        }
        Bitmap bitmap = cover.getImageReceiver().getBitmap();
        if (bitmap != null) {
            MessageObject target = current;
            PlayerArt.requestSeed(target, bitmap, seed, value -> onSeed(target, value));
        }
    }

    private void onSeed(MessageObject mo, int value) {
        if (mo == current && !PlayerStyle.miniThemeColors()) {
            applyColors(PlayerColors.fromSeed(value, dark));
        }
    }

    private void checkThemeColors() {
        boolean themeDark = PlayerColors.isDark(resourcesProvider);
        int themeSeed = PlayerColors.fallbackSeed(resourcesProvider);
        if (themeDark != dark || themeSeed != seed) {
            dark = themeDark;
            seed = themeSeed;
            cover.setListener(seed, PlayerStyle.miniThemeColors() ? null : this::onSeed);
            refreshColors(false);
        }
    }

    private void bindTexts() {
        CharSequence title = titleText != null ? titleText : "";
        boolean showArtist = PlayerStyle.miniArtist() && !TextUtils.isEmpty(artistText);
        if (PlayerStyle.miniCompact()) {
            titleView.setText(showArtist ? title + " · " + artistText : title);
            artistView.setVisibility(GONE);
        } else {
            titleView.setText(title);
            artistView.setText(artistText);
            artistView.setVisibility(showArtist ? VISIBLE : GONE);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyStyle(false);
        attachedViews.add(this);
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            NotificationCenter nc = NotificationCenter.getInstance(a);
            nc.addObserver(this, NotificationCenter.messagePlayingDidStart);
            nc.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
            nc.addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
            nc.addObserver(this, NotificationCenter.fileLoaded);
            nc.addObserver(this, NotificationCenter.audioInfoLoaded);
        }
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attachedViews.remove(this);
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            NotificationCenter nc = NotificationCenter.getInstance(a);
            nc.removeObserver(this, NotificationCenter.messagePlayingDidStart);
            nc.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
            nc.removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
            nc.removeObserver(this, NotificationCenter.fileLoaded);
            nc.removeObserver(this, NotificationCenter.audioInfoLoaded);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            playButton.progressChanged();
            if (progressStyle == PlayerStyle.MINI_PROGRESS_LINE || progressStyle == PlayerStyle.MINI_PROGRESS_BORDER) {
                invalidate();
            }
        } else if (id == NotificationCenter.audioInfoLoaded) {
            MessageObject mo = current;
            if (mo != null && PlayerArt.isPlaying(mo)) {
                cover.setMessage(mo);
            }
        } else if (id == NotificationCenter.fileLoaded) {
            MessageObject mo = current;
            if (mo != null && mo.getDocument() != null && TextUtils.equals((String) args[0], FileLoader.getAttachFileName(mo.getDocument()))) {
                cover.setMessage(mo);
            }
        } else {
            update();
        }
    }

    public void update() {
        checkThemeColors();
        MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
        if (mo == null || !mo.isMusic()) {
            return;
        }
        boolean changed = current != mo;
        current = mo;
        titleText = mo.getMusicTitle();
        artistText = mo.getMusicAuthor();
        bindTexts();
        cover.setMessage(mo);
        playButton.setMessage(mo);
        boolean paused = MediaController.getInstance().isMessagePaused();
        playButton.setPlaying(!paused, isAttachedToWindow());
        playButton.setContentDescription(getString(paused ? R.string.AccActionPlay : R.string.AccActionPause));
        if (changed) {
            refreshColors(isAttachedToWindow());
            invalidate();
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (progressStyle != PlayerStyle.MINI_PROGRESS_LINE && progressStyle != PlayerStyle.MINI_PROGRESS_BORDER) {
            return;
        }
        MessageObject mo = current;
        if (mo == null || colors == null) {
            return;
        }
        float progress = Math.max(0f, Math.min(1f, mo.audioProgress));
        int color = colors.onPrimaryContainer;
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        if (progressStyle == PlayerStyle.MINI_PROGRESS_BORDER) {
            linePaint.setStrokeWidth(dp(2));
            float inset = dp(1) + dp(1);
            progressRect.set(inset, inset, getWidth() - inset, getHeight() - inset);
            float radius = Math.max(0f, cardRadius - inset);
            linePaint.setColor(ColorUtils.setAlphaComponent(color, 46));
            canvas.drawRoundRect(progressRect, radius, radius, linePaint);
            if (progress > 0f) {
                linePaint.setColor(color);
                float y = getHeight() - inset;
                float start = inset + radius;
                float end = getWidth() - inset - radius;
                if (end > start) {
                    canvas.drawLine(start, y, start + (end - start) * progress, y, linePaint);
                }
            }
        } else {
            linePaint.setStrokeWidth(dp(3));
            float inset = Math.max(dp(16), cardRadius);
            float y = getHeight() - dp(4);
            float right = getWidth() - inset;
            linePaint.setColor(ColorUtils.setAlphaComponent(color, 46));
            canvas.drawLine(inset, y, right, y, linePaint);
            if (progress > 0f) {
                linePaint.setColor(color);
                canvas.drawLine(inset, y, inset + (right - inset) * progress, y, linePaint);
            }
        }
    }

    private void applyColors(PlayerColors c) {
        colors = c;
        barBg.setCornerRadius(cardRadius);
        barBg.setColor(c.primaryContainer | 0xff000000);
        barBg.invalidateSelf();
        cover.setColors(c.secondaryContainer, c.onSecondaryContainer);
        titleView.setTextColor(c.onPrimaryContainer);
        artistView.setTextColor(ColorUtils.setAlphaComponent(c.onPrimaryContainer, 0xbf));
        prevIcon.setColor(c.onPrimaryContainer);
        nextIcon.setColor(c.onPrimaryContainer);
        closeIcon.setColor(c.onPrimaryContainer);
        int ripple = ColorUtils.setAlphaComponent(c.onPrimaryContainer, 0x1f);
        prevButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        nextButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        closeButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        playButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        playButton.setColors(c.onPrimaryContainer, ColorUtils.setAlphaComponent(c.onPrimaryContainer, 46), c.onPrimaryContainer);
        setForeground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_ALL));
        invalidate();
    }
}
