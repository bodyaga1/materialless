package org.telegram.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.CombinedDrawable;
import org.telegram.ui.Components.CounterView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.Components.LetterDrawable;
import org.telegram.ui.Components.StaticLayoutEx;

import java.util.ArrayList;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;
import tw.nekomimi.nekogram.NekoConfig;

public class ChatPullingDownDrawable implements NotificationCenter.NotificationCenterDelegate {

    public int dialogFolderId;
    public int dialogFilterId;
    int lastWidth;
    float circleRadius;

    Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    TextPaint textPaint2 = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Paint xRefPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    Path path = new Path();

    StaticLayout chatNameLayout;
    StaticLayout layout1;
    StaticLayout layout2;

    int chatNameWidth;
    int layout1Width;
    int layout2Width;

    private final ImageReceiver imageReceiver;
    TLRPC.Chat nextChat;
    TLRPC.TL_forumTopic nextTopic;
    private long lastWidthTopicId = 0L;

    private AnimatorSet showReleaseAnimator;

    float swipeToReleaseProgress;
    float bounceProgress;

    public boolean animateSwipeToRelease;
    boolean animateCheck;
    float checkProgress;
    long lastHapticTime;
    float lastProgress;
    boolean emptyStub;
    float progressToBottomPanel;
    private final View fragmentView;
    public long lastShowingReleaseTime;

    boolean recommendedChannel;
    boolean drawFolderBackground;
    private final boolean isTopic;
    public long nextDialogId;
    View parentView;

    private boolean visibleCounterDrawable = true;
    CounterView.CounterDrawable counterDrawable = new CounterView.CounterDrawable(null, true, null);
    int params[] = new int[3];
    private final int currentAccount;
    private final int folderId;
    private final int filterId;
    private final long topicId;
    private final long currentDialog;
    private final Theme.ResourcesProvider resourcesProvider;
    private AnimatedEmojiDrawable animatedEmojiDrawable;
    private final boolean showPreviewCard = BuiltInFeatures.nextChatPreview();
    private final Paint previewPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint previewTitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint previewHintPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unreadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ExpressiveStyle previewColors;
    private int previewBackground, previewAccent;
    private StaticLayout previewTitle, previewPullHint, previewReleaseHint;
    private int unreadCount;
    private Runnable cancelPrefetchedMessages;
    private boolean layoutDirty = true;

    public boolean showsPreviewCard() {
        return showPreviewCard;
    }

    private void setUnreadCount(int count, boolean animated) {
        unreadCount = count;
        counterDrawable.setCount(count, animated);
        visibleCounterDrawable = count > 0;
    }

    public ChatPullingDownDrawable(int currentAccount, View fragmentView, long currentDialog, int folderId, int filterId, long topicId, Theme.ResourcesProvider resourcesProvider) {
        this.fragmentView = fragmentView;
        this.currentAccount = currentAccount;
        this.currentDialog = currentDialog;
        this.folderId = folderId;
        this.filterId = filterId;
        this.topicId = topicId;
        this.isTopic = MessagesController.getInstance(currentAccount).isForum(currentDialog);
        this.resourcesProvider = resourcesProvider;
        this.imageReceiver = new ImageReceiver(fragmentView);

        arrowPaint.setStrokeWidth(AndroidUtilities.dpf2(2.8f));
        arrowPaint.setStrokeCap(Paint.Cap.ROUND);
        counterDrawable.gravity = Gravity.LEFT;
        counterDrawable.setType(CounterView.CounterDrawable.TYPE_CHAT_PULLING_DOWN);
        counterDrawable.addServiceGradient = true;
        counterDrawable.circlePaint = getThemedPaint(Theme.key_paint_chatActionBackground);
        counterDrawable.textPaint = textPaint;

        textPaint.setTextSize(AndroidUtilities.dp(13));
        textPaint.setTypeface(AndroidUtilities.bold());
        textPaint2.setTextSize(AndroidUtilities.dp(14));

        xRefPaint.setColor(0xff000000);
        xRefPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
    }

    private void prefetch(long dialogId) {
        cancelPrefetch();
        cancelPrefetchedMessages = MessagesController.getInstance(currentAccount).ensureMessagesLoaded(dialogId, 0, null);
    }

    private void cancelPrefetch() {
        if (cancelPrefetchedMessages != null) {
            cancelPrefetchedMessages.run();
            cancelPrefetchedMessages = null;
        }
    }

    public void updateDialog(TLRPC.Chat chat) {
        if (chat == null) {
            updateDialog();
            return;
        }

        layoutDirty = true;
        nextDialogId = -chat.id;
        drawFolderBackground = params[0] == 1;
        dialogFolderId = params[1];
        dialogFilterId = params[2];
        emptyStub = false;
        nextChat = chat;
        AvatarDrawable avatarDrawable = new AvatarDrawable();
        avatarDrawable.setInfo(currentAccount, nextChat);
        imageReceiver.setImage(ImageLocation.getForChat(nextChat, ImageLocation.TYPE_SMALL), "50_50", avatarDrawable, null, UserConfig.getInstance(currentAccount).getCurrentUser(), 0);
        prefetch(nextDialogId);

        TLRPC.Dialog dialog = MessagesController.getInstance(currentAccount).getDialog(-chat.id);
        final int count = dialog == null ? 0 : dialog.unread_count;
        setUnreadCount(count, false);

        recommendedChannel = true;
        nextTopic = null;
    }

    public void updateDialog() {
        layoutDirty = true;
        recommendedChannel = false;
        nextTopic = null;
        TLRPC.Dialog dialog = getNextUnreadDialog(currentAccount, currentDialog, folderId, filterId, true, params);
        if (dialog != null) {
            nextDialogId = dialog.id;
            drawFolderBackground = params[0] == 1;
            dialogFolderId = params[1];
            dialogFilterId = params[2];
            emptyStub = false;
            nextChat = MessagesController.getInstance(currentAccount).getChat(-dialog.id);
            if (nextChat == null) {
                nextChat = MessagesController.getInstance(currentAccount).getChat(dialog.id);
            }
            AvatarDrawable avatarDrawable = new AvatarDrawable();
            avatarDrawable.setInfo(currentAccount, nextChat);
            imageReceiver.setImage(ImageLocation.getForChat(nextChat, ImageLocation.TYPE_SMALL), "50_50", avatarDrawable, null, UserConfig.getInstance(currentAccount).getCurrentUser(), 0);
            prefetch(dialog.id);
            final int count = dialog.unread_count;
            setUnreadCount(count, false);
        } else {
            nextChat = null;
            nextDialogId = 0;
            imageReceiver.clearImage();
            setUnreadCount(0, false);
            drawFolderBackground = false;
            emptyStub = true;
        }
    }

    public void updateTopic() {
        layoutDirty = true;
        recommendedChannel = false;
        drawFolderBackground = false;
        nextChat = null;
        nextDialogId = 0;
        imageReceiver.clearImage();

        TLRPC.TL_forumTopic topic = getNextUnreadTopic(-currentDialog);
        if (topic != null) {
            emptyStub = false;
            nextTopic = topic;
            Drawable forumIcon;
            if (topic.id == 1) {
                if (parentView != null && animatedEmojiDrawable != null) {
                    animatedEmojiDrawable.removeView(parentView);
                }
                animatedEmojiDrawable = null;
                forumIcon = ForumUtilities.createGeneralTopicDrawable(fragmentView.getContext(), 1f, getThemedColor(Theme.key_chat_inMenu), false, true);
                generalTopicDrawable = forumIcon instanceof ForumUtilities.GeneralTopicDrawable ? (ForumUtilities.GeneralTopicDrawable) forumIcon : null;
                generalTopicColor = getThemedColor(Theme.key_chat_inMenu);
                imageReceiver.setImageBitmap(forumIcon);
            } else if (topic.icon_emoji_id != 0) {
                if (animatedEmojiDrawable == null || animatedEmojiDrawable.getDocumentId() != topic.icon_emoji_id) {
                    if (animatedEmojiDrawable != null && parentView != null) {
                        animatedEmojiDrawable.removeView(parentView);
                    }
                    animatedEmojiDrawable = new AnimatedEmojiDrawable(AnimatedEmojiDrawable.CACHE_TYPE_FORUM_TOPIC_PULL_DOWN, currentAccount, topic.icon_emoji_id);
                    animatedEmojiDrawable.setColorFilter(new PorterDuffColorFilter(animatedEmojiColor = getThemedColor(Theme.key_chat_serviceText), PorterDuff.Mode.SRC_IN));
                }
                if (animatedEmojiDrawable != null && parentView != null) {
                    animatedEmojiDrawable.addView(parentView);
                }
                imageReceiver.setImageBitmap((Bitmap) null);
            } else {
                if (parentView != null && animatedEmojiDrawable != null) {
                    animatedEmojiDrawable.removeView(parentView);
                }
                animatedEmojiDrawable = null;
                forumIcon = ForumUtilities.createTopicDrawable(topic, false);
                imageReceiver.setImageBitmap(forumIcon);
            }
            final int count = topic.unread_count;
            setUnreadCount(count, false);
        } else {
            nextTopic = null;
            setUnreadCount(0, false);
            emptyStub = true;
        }
    }

    public void setWidth(int width) {
        if (width <= AndroidUtilities.dp(80)) return;
        if (layoutDirty || width != lastWidth || (isTopic && nextTopic != null && lastWidthTopicId != nextTopic.id)) {
            layoutDirty = false;
            circleRadius = AndroidUtilities.dp(56) / 2f;
            lastWidth = width;

            CharSequence nameStr;
            if (nextChat != null) {
                nameStr = nextChat.title;
            } else if (nextTopic != null) {
                nameStr = nextTopic.title;
            } else if (isTopic) {
                TLRPC.Chat forum = MessagesController.getInstance(currentAccount).getChat(-currentDialog);
                String forumName = forum == null ? "" : forum.title;
                nameStr = LocaleController.formatString(R.string.SwipeToGoNextTopicEnd, forumName);
            } else {
                nameStr = LocaleController.getString(R.string.SwipeToGoNextChannelEnd);
            }
            chatNameWidth = Math.max(1, (int) textPaint.measureText(nameStr, 0, nameStr.length()));
            chatNameWidth = Math.min(chatNameWidth, lastWidth - AndroidUtilities.dp(60));
            chatNameLayout = StaticLayoutEx.createStaticLayout(nameStr, textPaint, chatNameWidth, Layout.Alignment.ALIGN_NORMAL, 1.0f, 0.0f, false, TextUtils.TruncateAt.END, chatNameWidth, 1);

            String str1 = null;
            String str2 = null;

            if (recommendedChannel) {
                str1 = LocaleController.getString(R.string.SwipeToGoNextRecommendedChannel);
                str2 = LocaleController.getString(R.string.ReleaseToGoNextRecommendedChannel);
            } else if (isTopic) {
                str1 = LocaleController.getString(R.string.SwipeToGoNextUnreadTopic);
                str2 = LocaleController.getString(R.string.ReleaseToGoNextUnreadTopic);
            } else if (drawFolderBackground && dialogFolderId != folderId && dialogFolderId != 0) {
                str1 = LocaleController.getString(R.string.SwipeToGoNextArchive);
                str2 = LocaleController.getString(R.string.ReleaseToGoNextArchive);
            } else if (drawFolderBackground) {
                str1 = LocaleController.getString(R.string.SwipeToGoNextFolder);
                str2 = LocaleController.getString(R.string.ReleaseToGoNextFolder);
            } else {
                str1 = LocaleController.getString(R.string.SwipeToGoNextChannel);
                str2 = LocaleController.getString(R.string.ReleaseToGoNextChannel);
            }
            if (showPreviewCard) {
                buildPreviewLabels(nameStr, str1, str2);
            }
            layout1Width = (int) textPaint2.measureText(str1);
            layout1Width = Math.min(layout1Width, lastWidth - AndroidUtilities.dp(60));
            layout1 = new StaticLayout(str1, textPaint2, layout1Width, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);


            layout2Width = (int) textPaint2.measureText(str2);
            layout2Width = Math.min(layout2Width, lastWidth - AndroidUtilities.dp(60));
            layout2 = new StaticLayout(str2, textPaint2, layout2Width, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);


            float cx = lastWidth / 2f;
            float cy = AndroidUtilities.dp(12) + circleRadius;
            imageReceiver.setImageCoords(cx - AndroidUtilities.dp(40) / 2f, cy - AndroidUtilities.dp(40) / 2f, AndroidUtilities.dp(40), AndroidUtilities.dp(40));
            imageReceiver.setRoundRadius((int) (AndroidUtilities.dp(40) / 2f));

            counterDrawable.setSize(AndroidUtilities.dp(28), AndroidUtilities.dp(100));
            if (isTopic) {
                lastWidthTopicId = nextTopic == null ? 0 : nextTopic.id;
            }
        }

    }

    private ForumUtilities.GeneralTopicDrawable generalTopicDrawable;
    private int generalTopicColor, animatedEmojiColor;

    // topic icons colored once on creation: follow theme changes (only a new color filter / color when the color changed)
    private void updateTopicIconColors() {
        try {
            if (generalTopicDrawable != null && nextTopic != null && nextTopic.id == 1) {
                final int color = getThemedColor(Theme.key_chat_inMenu);
                if (color != generalTopicColor) {
                    generalTopicColor = color;
                    generalTopicDrawable.setColor(color);
                }
            }
            if (animatedEmojiDrawable != null) {
                final int color = getThemedColor(Theme.key_chat_serviceText);
                if (color != animatedEmojiColor) {
                    animatedEmojiColor = color;
                    animatedEmojiDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public void draw(Canvas canvas, View parent, float progress, float alpha) {
        if (this.parentView != parent) {
            this.parentView = parent;
            if (animatedEmojiDrawable != null) {
                animatedEmojiDrawable.addView(parent);
            }
        }
        counterDrawable.setParent(parent);
        int oldAlpha, oldAlpha1, oldAlpha2, oldAlpha3;
        float offset = AndroidUtilities.dp(110) * progress;
        if (offset < AndroidUtilities.dp(8)) {
            return;
        }

        if (progress < 0.2f) {
            alpha *= progress * 5f;
        }
        if (showPreviewCard) {
            drawPreviewCard(canvas, parent, offset, progress, alpha);
            return;
        }
        Theme.applyServiceShaderMatrix(lastWidth, parent.getMeasuredHeight(), 0, parent.getMeasuredHeight() - offset);

        updateTopicIconColors();
        final int textColor = getThemedColor(Theme.isCompactMode(resourcesProvider) ? Theme.key_chat_compact_pullingDownText : Theme.key_chat_serviceText);
        textPaint.setColor(textColor);
        arrowPaint.setColor(textColor);
        textPaint2.setColor(getThemedColor(Theme.key_chat_messagePanelHint));

        oldAlpha = getThemedPaint(Theme.key_paint_chatActionBackground).getAlpha();
        oldAlpha1 = Theme.chat_actionBackgroundGradientDarkenPaint.getAlpha();
        oldAlpha2 = textPaint.getAlpha();
        oldAlpha3 = arrowPaint.getAlpha();
        Theme.chat_actionBackgroundGradientDarkenPaint.setAlpha((int) (oldAlpha1 * alpha));
        getThemedPaint(Theme.key_paint_chatActionBackground).setAlpha((int) (oldAlpha * alpha));
        textPaint.setAlpha((int) (oldAlpha2 * alpha));

        if ((progress >= 1f && lastProgress < 1f) || (progress < 1f && lastProgress == 1f)) {
            long time = System.currentTimeMillis();
            if (time - lastHapticTime > 100) {
                try {
                    if (!NekoConfig.disableVibration.Bool()) parent.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                } catch (Exception ignored) {}
                lastHapticTime = time;
            }
            lastProgress = progress;
        }

        if (progress == 1f && !animateSwipeToRelease) {
            animateSwipeToRelease = true;
            animateCheck = true;
            showReleaseState(true, parent);
            lastShowingReleaseTime = System.currentTimeMillis();
        } else if (progress != 1f && animateSwipeToRelease) {
            animateSwipeToRelease = false;
            showReleaseState(false, parent);
        }

        float cx = lastWidth / 2f;
        float bounceOffset = bounceProgress * -AndroidUtilities.dp(4);

        if (emptyStub) {
            offset -= bounceOffset;
        }


        float widthRadius = Math.max(0, Math.min(circleRadius, offset / 2f - AndroidUtilities.dp(16) * progress - AndroidUtilities.dp(4)));
        float widthRadius2 = Math.max(0, Math.min(circleRadius * progress, offset / 2f - AndroidUtilities.dp(8) * progress));
        float size = (widthRadius2 * 2 - AndroidUtilities.dp2(16)) * (1f - swipeToReleaseProgress) + AndroidUtilities.dp(56) * swipeToReleaseProgress;

        if (swipeToReleaseProgress < 1f || emptyStub) {
            float bottom = -AndroidUtilities.dp(8) * (1f - swipeToReleaseProgress) + (-offset + AndroidUtilities.dp(56)) * swipeToReleaseProgress;
            AndroidUtilities.rectTmp.set(cx - widthRadius, -offset, cx + widthRadius, bottom);
            float bgAlpha = 1f;
            if (swipeToReleaseProgress > 0 && !emptyStub) {
                float inset = AndroidUtilities.dp(16) * swipeToReleaseProgress;
                AndroidUtilities.rectTmp.inset(inset, inset);
                bgAlpha = 1 - swipeToReleaseProgress;
            }
            drawBackground(canvas, AndroidUtilities.rectTmp, bgAlpha);

            float arrowCy = -offset + AndroidUtilities.dp(24) + AndroidUtilities.dp(8) * (1f - progress) - AndroidUtilities.dp(36) * swipeToReleaseProgress;
            canvas.save();
            AndroidUtilities.rectTmp.inset(AndroidUtilities.dp(1), AndroidUtilities.dp(1));
            canvas.clipRect(AndroidUtilities.rectTmp);
            if (swipeToReleaseProgress > 0f) {
                arrowPaint.setAlpha((int) ((1f - swipeToReleaseProgress) * 255));
            }
            drawArrow(canvas, cx, arrowCy, AndroidUtilities.dp(24) * progress);

            if (emptyStub) {
                float top = (-AndroidUtilities.dp(8) - AndroidUtilities.dp2(8) * progress - size) * (1f - swipeToReleaseProgress) + (-offset - AndroidUtilities.dp(2)) * swipeToReleaseProgress + bounceOffset;
                arrowPaint.setAlpha(oldAlpha3);
                canvas.save();
                canvas.scale(progress, progress, cx, top + AndroidUtilities.dp(28));
                drawCheck(canvas, cx, top + AndroidUtilities.dp(28));
                canvas.restore();
            }
            canvas.restore();
        }

        if (chatNameLayout != null && swipeToReleaseProgress > 0) {
            getThemedPaint(Theme.key_paint_chatActionBackground).setAlpha((int) (oldAlpha * alpha));
            textPaint.setAlpha((int) (oldAlpha2 * alpha));

            float y = AndroidUtilities.dp(20) * (1f - swipeToReleaseProgress) - AndroidUtilities.dp(36) * swipeToReleaseProgress + bounceOffset;
            AndroidUtilities.rectTmp.set((lastWidth - chatNameWidth) / 2f, y, lastWidth - (lastWidth - chatNameWidth) / 2f, y + chatNameLayout.getHeight());
            AndroidUtilities.rectTmp.inset(-AndroidUtilities.dp(8), -AndroidUtilities.dp(4));
            canvas.drawRoundRect(AndroidUtilities.rectTmp, AndroidUtilities.dp(15), AndroidUtilities.dp(15), getThemedPaint(Theme.key_paint_chatActionBackground));
            if (hasGradientService()) {
                canvas.drawRoundRect(AndroidUtilities.rectTmp, AndroidUtilities.dp(15), AndroidUtilities.dp(15), Theme.chat_actionBackgroundGradientDarkenPaint);
            }

            canvas.save();
            canvas.translate((lastWidth - chatNameWidth) / 2f, y);
            chatNameLayout.draw(canvas);
            canvas.restore();
        }

        if (!emptyStub && size > 0) {
            float top = (-AndroidUtilities.dp(8) - AndroidUtilities.dp2(8) * progress - size) * (1f - swipeToReleaseProgress) + (-offset + AndroidUtilities.dp(4)) * swipeToReleaseProgress + bounceOffset;
            ImageReceiver finalImageReceiver;
            if (animatedEmojiDrawable != null && animatedEmojiDrawable.getImageReceiver() != null) {
                finalImageReceiver = animatedEmojiDrawable.getImageReceiver();
            } else {
                finalImageReceiver = imageReceiver;
            }
            finalImageReceiver.setAlpha(alpha);
            finalImageReceiver.setRoundRadius((int) (size / 2f));
            finalImageReceiver.setImageCoords(cx - size / 2f, top, size, size);
            if (isTopic && finalImageReceiver.getDrawable() != null && finalImageReceiver.getDrawable() instanceof CombinedDrawable && ((CombinedDrawable) finalImageReceiver.getDrawable()).getIcon() instanceof LetterDrawable) {
                ((LetterDrawable) ((CombinedDrawable) finalImageReceiver.getDrawable()).getIcon()).scale = progress;
            }

            if (swipeToReleaseProgress > 0 && visibleCounterDrawable) {
                canvas.saveLayerAlpha(finalImageReceiver.getImageX(), finalImageReceiver.getImageY(), finalImageReceiver.getImageX() + finalImageReceiver.getImageWidth(), finalImageReceiver.getImageY() + finalImageReceiver.getImageHeight(), 255, Canvas.ALL_SAVE_FLAG);
                finalImageReceiver.draw(canvas);
                canvas.scale(swipeToReleaseProgress, swipeToReleaseProgress, cx + AndroidUtilities.dp(12) + counterDrawable.getCenterX(), top - AndroidUtilities.dp(6) + AndroidUtilities.dp(14));
                canvas.translate(cx + AndroidUtilities.dp(12), top - AndroidUtilities.dp(6));
                counterDrawable.updateBackgroundRect();
                counterDrawable.rectF.inset(-AndroidUtilities.dp(2), -AndroidUtilities.dp(2));
                canvas.drawRoundRect(counterDrawable.rectF, counterDrawable.rectF.height() / 2f, counterDrawable.rectF.height() / 2f, xRefPaint);
                canvas.restore();

                canvas.save();
                canvas.scale(swipeToReleaseProgress, swipeToReleaseProgress, cx + AndroidUtilities.dp(12) + counterDrawable.getCenterX(), top - AndroidUtilities.dp(6) + AndroidUtilities.dp(14));
                canvas.translate(cx + AndroidUtilities.dp(12), top - AndroidUtilities.dp(6));
                counterDrawable.draw(canvas);
                canvas.restore();
            } else {
                finalImageReceiver.draw(canvas);
            }
            finalImageReceiver.setAlpha(1f);
        }

        getThemedPaint(Theme.key_paint_chatActionBackground).setAlpha(oldAlpha);
        Theme.chat_actionBackgroundGradientDarkenPaint.setAlpha(oldAlpha1);
        textPaint.setAlpha(oldAlpha2);
        arrowPaint.setAlpha(oldAlpha3);
    }

    private void buildPreviewLabels(CharSequence title, String pullHint, String releaseHint) {
        float fontScale = Math.min(1.3f, fragmentView.getResources().getConfiguration().fontScale);
        previewTitlePaint.setTextSize(AndroidUtilities.dp(15) * fontScale);
        previewTitlePaint.setTypeface(AndroidUtilities.bold());
        previewHintPaint.setTextSize(AndroidUtilities.dp(12) * fontScale);
        previewHintPaint.setTypeface(AndroidUtilities.regular());
        unreadPaint.setTextSize(AndroidUtilities.dp(10));
        unreadPaint.setTypeface(AndroidUtilities.bold());
        unreadPaint.setTextAlign(Paint.Align.CENTER);
        int width = Math.max(1, previewWidth() - AndroidUtilities.dp(96));
        previewTitle = previewLine(title, previewTitlePaint, width);
        previewPullHint = previewLine(pullHint, previewHintPaint, width);
        previewReleaseHint = previewLine(releaseHint, previewHintPaint, width);
    }

    private StaticLayout previewLine(CharSequence text, TextPaint paint, int width) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setTextDirection(LocaleController.isRTL ? android.text.TextDirectionHeuristics.RTL : android.text.TextDirectionHeuristics.LTR)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setMaxLines(1)
                .setIncludePad(false)
                .build();
    }

    private int previewWidth() {
        return Math.max(0, Math.min(lastWidth - AndroidUtilities.dp(24), AndroidUtilities.dp(340)));
    }

    private void drawPreviewCard(Canvas canvas, View parent, float offset, float progress, float alpha) {
        if (previewTitle == null || alpha <= 0f) return;
        final boolean ready = !emptyStub && progress >= 1f;
        if (ready && lastProgress < 1f && !NekoConfig.disableVibration.Bool()) {
            parent.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
        lastProgress = progress;
        updateTopicIconColors();

        int background = getThemedColor(Theme.key_windowBackgroundGray);
        int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        if (previewColors == null || background != previewBackground || accent != previewAccent) {
            previewBackground = background;
            previewAccent = accent;
            previewColors = new ExpressiveStyle(resourcesProvider);
        }
        final int width = previewWidth(), height = AndroidUtilities.dp(64);
        final float cx = lastWidth / 2f, bottom = -AndroidUtilities.dp(6);
        final float scale = Math.min(1f, (offset - AndroidUtilities.dp(6)) / height);
        final int opacity = (int) (alpha * 255);
        final boolean rtl = LocaleController.isRTL;
        final float left = cx - width / 2f, right = left + width;
        final float cy = bottom - height / 2f;
        canvas.save();
        canvas.scale(scale, scale, cx, bottom);
        float highlight = emptyStub ? 0f : Math.max(0f, (progress - .5f) * 2f);
        previewPaint.setColor(ExpressiveStyle.mix(previewColors.surface, previewColors.hero, highlight));
        previewPaint.setAlpha(opacity);
        canvas.drawRoundRect(left, bottom - height, right, bottom, AndroidUtilities.dp(28), AndroidUtilities.dp(28), previewPaint);

        final float iconCx = rtl ? right - AndroidUtilities.dp(32) : left + AndroidUtilities.dp(32);
        final int avatarSize = AndroidUtilities.dp(38);
        if (emptyStub) {
            previewPaint.setColor(previewColors.hero);
            previewPaint.setAlpha(opacity);
            canvas.drawCircle(iconCx, cy, avatarSize / 2f, previewPaint);
            previewPaint.setColor(previewColors.primary);
            previewPaint.setAlpha(opacity);
            previewPaint.setStrokeWidth(AndroidUtilities.dpf2(2));
            previewPaint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(iconCx - AndroidUtilities.dp(7), cy, iconCx - AndroidUtilities.dp(2), cy + AndroidUtilities.dp(5), previewPaint);
            canvas.drawLine(iconCx - AndroidUtilities.dp(2), cy + AndroidUtilities.dp(5), iconCx + AndroidUtilities.dp(8), cy - AndroidUtilities.dp(6), previewPaint);
        } else {
            ImageReceiver emoji = animatedEmojiDrawable == null ? null : animatedEmojiDrawable.getImageReceiver();
            ImageReceiver avatar = emoji == null ? imageReceiver : emoji;
            avatar.setImageCoords(iconCx - avatarSize / 2f, cy - avatarSize / 2f, avatarSize, avatarSize);
            avatar.setRoundRadius(avatarSize / 2);
            avatar.setAlpha(alpha);
            avatar.draw(canvas);
            avatar.setAlpha(1f);
            if (unreadCount > 0) drawPreviewUnread(canvas, iconCx, cy, opacity);
        }

        final StaticLayout hint = ready ? previewReleaseHint : previewPullHint;
        final boolean showHint = !emptyStub;
        final int gap = AndroidUtilities.dp(5);
        final float titleTop = cy - (previewTitle.getHeight() + (showHint ? gap + hint.getHeight() : 0)) / 2f;
        previewTitlePaint.setColor(previewColors.text);
        previewTitlePaint.setAlpha(opacity);
        previewHintPaint.setColor(previewColors.secondary);
        previewHintPaint.setAlpha(opacity);
        canvas.save();
        canvas.translate(rtl ? left + AndroidUtilities.dp(34) : left + AndroidUtilities.dp(62), titleTop);
        previewTitle.draw(canvas);
        if (showHint) {
            canvas.translate(0, previewTitle.getHeight() + gap);
            hint.draw(canvas);
        }
        canvas.restore();
        if (!emptyStub) {
            arrowPaint.setColor(previewColors.primary);
            arrowPaint.setAlpha(opacity);
            drawArrow(canvas, rtl ? left + AndroidUtilities.dp(18) : right - AndroidUtilities.dp(18), cy, AndroidUtilities.dp(24));
        }
        canvas.restore();
    }

    private void drawPreviewUnread(Canvas canvas, float avatarX, float avatarY, int opacity) {
        String count = unreadCount > 99 ? "99+" : Integer.toString(unreadCount);
        float x = avatarX + AndroidUtilities.dp(LocaleController.isRTL ? -16 : 16);
        float y = avatarY - AndroidUtilities.dp(15);
        float radius = AndroidUtilities.dp(8);
        float halfWidth = Math.max(radius, unreadPaint.measureText(count) / 2f + AndroidUtilities.dp(4));
        previewPaint.setColor(previewColors.primary);
        previewPaint.setAlpha(opacity);
        canvas.drawRoundRect(x - halfWidth, y - radius, x + halfWidth, y + radius, radius, radius, previewPaint);
        unreadPaint.setColor(ExpressiveStyle.ink(previewColors.primary));
        unreadPaint.setAlpha(opacity);
        canvas.drawText(count, x, y - (unreadPaint.ascent() + unreadPaint.descent()) / 2f, unreadPaint);
    }

    private void drawCheck(Canvas canvas, float cx, float cy) {
        if (!animateCheck) {
            return;
        }
        if (checkProgress < 1f) {
            checkProgress += 16 / 220f;
            if (checkProgress > 1f) {
                checkProgress = 1f;
            }
        }
        float p1 = checkProgress > 0.5f ? 1f : checkProgress / 0.5f;
        float p2 = checkProgress < 0.5f ? 0 : (checkProgress - 0.5f) / 0.5f;
        canvas.save();
        canvas.clipRect(AndroidUtilities.rectTmp);
        canvas.translate(cx - AndroidUtilities.dp(24), cy - AndroidUtilities.dp(24));
        float x1 = AndroidUtilities.dp(16);
        float y1 = AndroidUtilities.dp(26);
        float x2 = AndroidUtilities.dp(22);
        float y2 = AndroidUtilities.dp(32);
        float x3 = AndroidUtilities.dp(32);
        float y3 = AndroidUtilities.dp(20);
        canvas.drawLine(x1, y1, x1 * (1f - p1) + x2 * p1, y1 * (1f - p1) + y2 * p1, arrowPaint);
        if (p2 > 0) {
            canvas.drawLine(x2, y2, x2 * (1f - p2) + x3 * p2, y2 * (1f - p2) + y3 * p2, arrowPaint);
        }
        canvas.restore();
    }

    private void drawBackground(Canvas canvas, RectF rectTmp, float alpha) {
        if (drawFolderBackground) {
            path.reset();
            float roundRadius = rectTmp.width() * 0.2f;
            float folderOffset = rectTmp.width() * 0.1f;
            float folderOffset2 = rectTmp.width() * 0.03f;
            float roundRadius2 = folderOffset / 2f;

            float h = rectTmp.height() - folderOffset;

            path.moveTo(rectTmp.right, rectTmp.top + roundRadius + folderOffset);
            path.rQuadTo(0, -roundRadius, -roundRadius, -roundRadius);
            path.rLineTo(-(rectTmp.width() - (2 * roundRadius)) / 2 + roundRadius2 * 2 - folderOffset2, 0);
            path.rQuadTo(-roundRadius2 / 2, 0, -roundRadius2 * 2, -folderOffset / 2);
            path.rQuadTo(-roundRadius2 / 2, -folderOffset / 2, -roundRadius2 * 2, -folderOffset / 2);
            path.rLineTo(-(rectTmp.width() - (2 * roundRadius)) / 2 + roundRadius2 * 2 + folderOffset2, 0);
            path.rQuadTo(-roundRadius, 0, -roundRadius, roundRadius);
            path.rLineTo(0, (h + folderOffset - (2 * roundRadius)));
            path.rQuadTo(0, roundRadius, roundRadius, roundRadius);
            path.rLineTo((rectTmp.width() - (2 * roundRadius)), 0);
            path.rQuadTo(roundRadius, 0, roundRadius, -roundRadius);
            path.rLineTo(0, -(h - (2 * roundRadius)));
            path.close();
            canvas.drawPath(path, getThemedPaint(Theme.key_paint_chatActionBackground));
            if (hasGradientService()) {
                canvas.drawPath(path, Theme.chat_actionBackgroundGradientDarkenPaint);
            }
        } else {
            int oldAlpha1 = getThemedPaint(Theme.key_paint_chatActionBackground).getAlpha();
            getThemedPaint(Theme.key_paint_chatActionBackground).setAlpha((int) (oldAlpha1 * alpha));
            final float avatarCorners = app.exteraless.appearance.AppearanceConfig.getAvatarCorners(AndroidUtilities.rectTmp.width());
            canvas.drawRoundRect(AndroidUtilities.rectTmp, avatarCorners, avatarCorners, getThemedPaint(Theme.key_paint_chatActionBackground));
            getThemedPaint(Theme.key_paint_chatActionBackground).setAlpha(oldAlpha1);
            if (hasGradientService()) {
                int oldAlpha2 = Theme.chat_actionBackgroundGradientDarkenPaint.getAlpha();
                Theme.chat_actionBackgroundGradientDarkenPaint.setAlpha((int) (oldAlpha2 * alpha));
                canvas.drawRoundRect(AndroidUtilities.rectTmp, avatarCorners, avatarCorners, Theme.chat_actionBackgroundGradientDarkenPaint);
                Theme.chat_actionBackgroundGradientDarkenPaint.setAlpha(oldAlpha2);
            }
        }
    }

    private void cancelReleaseAnimation() {
        if (showReleaseAnimator != null) {
            showReleaseAnimator.removeAllListeners();
            showReleaseAnimator.cancel();
            showReleaseAnimator = null;
        }
    }

    private void showReleaseState(boolean show, View parent) {
        cancelReleaseAnimation();
        if (show) {
            ValueAnimator out = ValueAnimator.ofFloat(swipeToReleaseProgress, 1f);
            out.addUpdateListener(animation -> {
                swipeToReleaseProgress = (float) animation.getAnimatedValue();
                parent.invalidate();
                fragmentView.invalidate();
            });

            out.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            out.setDuration(250);

            bounceProgress = 0;

            ValueAnimator bounceUp = ValueAnimator.ofFloat(0f, 1f);
            bounceUp.addUpdateListener(animation -> {
                bounceProgress = (float) animation.getAnimatedValue();
                parent.invalidate();
            });

            bounceUp.setInterpolator(CubicBezierInterpolator.EASE_BOTH);
            bounceUp.setDuration(180);

            ValueAnimator bounceDown = ValueAnimator.ofFloat(1f, -0.5f);
            bounceDown.addUpdateListener(animation -> {
                bounceProgress = (float) animation.getAnimatedValue();
                parent.invalidate();
            });

            bounceDown.setInterpolator(CubicBezierInterpolator.EASE_BOTH);
            bounceDown.setDuration(120);

            ValueAnimator bounceOut = ValueAnimator.ofFloat(-0.5f, 0f);
            bounceOut.addUpdateListener(animation -> {
                bounceProgress = (float) animation.getAnimatedValue();
                parent.invalidate();
            });

            bounceOut.setInterpolator(CubicBezierInterpolator.EASE_BOTH);
            bounceOut.setDuration(100);

            showReleaseAnimator = new AnimatorSet();
            showReleaseAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    bounceProgress = 0f;
                    swipeToReleaseProgress = 1f;
                    parent.invalidate();
                    fragmentView.invalidate();
                    showReleaseAnimator = null;
                }
            });

            AnimatorSet bounce = new AnimatorSet();
            bounce.playSequentially(bounceUp, bounceDown, bounceOut);

            showReleaseAnimator.playTogether(out, bounce);
            showReleaseAnimator.start();
        } else {
            ValueAnimator out = ValueAnimator.ofFloat(swipeToReleaseProgress, 0f);
            out.addUpdateListener(animation -> {
                swipeToReleaseProgress = (float) animation.getAnimatedValue();
                fragmentView.invalidate();
                parent.invalidate();
            });

            out.setInterpolator(CubicBezierInterpolator.DEFAULT);
            out.setDuration(220);
            showReleaseAnimator = new AnimatorSet();
            showReleaseAnimator.playTogether(out);
            showReleaseAnimator.start();
        }
    }

    private void drawArrow(Canvas canvas, float cx, float cy, float size) {
        canvas.save();
        float s = size / AndroidUtilities.dpf2(24);
        canvas.scale(s, s, cx, cy - AndroidUtilities.dp(20));
        canvas.translate(cx - AndroidUtilities.dp2(12), cy - AndroidUtilities.dp(12));
        canvas.drawLine(AndroidUtilities.dpf2(12.5f), AndroidUtilities.dpf2(4f), AndroidUtilities.dpf2(12.5f), AndroidUtilities.dpf2(22), arrowPaint);
        canvas.drawLine(AndroidUtilities.dpf2(3.5f), AndroidUtilities.dpf2(12), AndroidUtilities.dpf2(12.5f), AndroidUtilities.dpf2(3.5f), arrowPaint);
        canvas.drawLine(AndroidUtilities.dpf2(25 - 3.5f), AndroidUtilities.dpf2(12), AndroidUtilities.dpf2(12.5f), AndroidUtilities.dpf2(3.5f), arrowPaint);
        canvas.restore();
    }

    public void onAttach() {
        imageReceiver.onAttachedToWindow();
        if (animatedEmojiDrawable != null && parentView != null) {
            animatedEmojiDrawable.addView(parentView);
        }
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.updateInterfaces);
    }

    public void onDetach() {
        reset();
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.updateInterfaces);
        imageReceiver.onDetachedFromWindow();
        if (animatedEmojiDrawable != null && parentView != null) {
            animatedEmojiDrawable.removeView(parentView);
        }
        lastProgress = 0;
        lastHapticTime = 0;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (nextDialogId != 0) {
            TLRPC.Dialog dialog = MessagesController.getInstance(currentAccount).dialogs_dict.get(nextDialogId);
            if (dialog != null) {
                final int count = dialog.unread_count;
                setUnreadCount(count, true);
                if (parentView != null) {
                    parentView.invalidate();
                }
            }
        }
    }


    public static TLRPC.Dialog getNextUnreadDialog(long currentDialogId, int folderId, int filterId) {
        return getNextUnreadDialog(currentDialogId, folderId, filterId, true, null);
    }

    public static TLRPC.Dialog getNextUnreadDialog(long currentDialogId, int folderId, int filterId, boolean searchNext, int[] params) {
        return getNextUnreadDialog(UserConfig.selectedAccount, currentDialogId, folderId, filterId, searchNext, params);
    }

    static TLRPC.Dialog getNextUnreadDialog(int account, long currentDialogId, int folderId, int filterId, boolean searchNext, int[] params) {
        MessagesController messagesController = AccountInstance.getInstance(account).getMessagesController();
        if (params != null) {
            params[0] = 0;
            params[1] = folderId;
            params[2] = filterId;
        }
        ArrayList<TLRPC.Dialog> dialogs;
        if (filterId != 0) {
            MessagesController.DialogFilter filter = messagesController.dialogFiltersById.get(filterId);
            if (filter == null) {
                return null;
            }
            dialogs = filter.dialogs;
        } else {
            dialogs = messagesController.getDialogs(folderId);
        }
        if (dialogs == null) {
            return null;
        }
        for (int i = 0; i < dialogs.size(); i++) {
            TLRPC.Dialog dialog = dialogs.get(i);
            TLRPC.Chat chat = messagesController.getChat(-dialog.id);
            if (chat != null && dialog.id != currentDialogId && dialog.unread_count > 0 && DialogObject.isChannel(dialog) && !chat.megagroup && !messagesController.isPromoDialog(dialog.id, false)) {
                String reason = messagesController.getRestrictionReason(chat.restriction_reason);
                if (reason == null) {
                    return dialog;
                }
            }
        }

        if (searchNext) {
            if (filterId != 0) {
                for (int i = 0; i < messagesController.dialogFilters.size(); i++) {
                    int newFilterId = messagesController.dialogFilters.get(i).id;
                    if (filterId != newFilterId) {
                        TLRPC.Dialog dialog = getNextUnreadDialog(account, currentDialogId, folderId, newFilterId, false, params);
                        if (dialog != null) {
                            if (params != null) {
                                params[0] = 1;
                            }
                            return dialog;
                        }
                    }
                }
            }

            for (int i = 0; i < messagesController.dialogsByFolder.size(); i++) {
                int newFolderId = messagesController.dialogsByFolder.keyAt(i);
                if (folderId != newFolderId) {
                    TLRPC.Dialog dialog = getNextUnreadDialog(account, currentDialogId, newFolderId, 0, false, params);
                    if (dialog != null) {
                        if (params != null) {
                            params[0] = 1;
                        }
                        return dialog;
                    }
                }
            }
        }

        return null;
    }

    private TLRPC.TL_forumTopic getNextUnreadTopic(long currentDialogId) {
        ArrayList<TLRPC.TL_forumTopic> topics = MessagesController.getInstance(currentAccount).getTopicsController().getTopics(currentDialogId);
        TLRPC.TL_forumTopic nextUnreadTopic = null;
        if (topics != null && topics.size() > 1) {
            for (int i = 0; i < topics.size(); i++) {
                TLRPC.TL_forumTopic topic = topics.get(i);
                if (topic.id != topicId && !topic.hidden && topic.unread_count > 0 && (nextUnreadTopic == null || topic.topMessage != null && nextUnreadTopic.topMessage != null && topic.topMessage.date > nextUnreadTopic.topMessage.date)) {
                    nextUnreadTopic = topic;
                }
            }
        }
        return nextUnreadTopic;
    }

    public long getChatId() {
        if (nextChat == null) return 0;
        return nextChat.id;
    }

    public TLRPC.TL_forumTopic getTopic() {
        return nextTopic;
    }

    private final Paint hintPlatePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void drawHintPlate(Canvas canvas, float left, float y, int width, int height, float alpha) {
        if (!app.exteraless.appearance.ChatHeaderUiHelper.isSeparateButtonsStyle()) return;
        int color = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(resourcesProvider);
        hintPlatePaint.setColor(color);
        hintPlatePaint.setAlpha(Math.round(Color.alpha(color) * Math.max(0f, Math.min(1f, alpha))));
        int h = AndroidUtilities.dp(12), v = AndroidUtilities.dp(5);
        float radius = (height + v * 2f) / 2f;
        canvas.drawRoundRect(left - h, y - v, left + width + h, y + height + v, radius, radius, hintPlatePaint);
    }

    public void drawBottomPanel(Canvas canvas, int top, int bottom, int width) {
        textPaint2.setColor(getThemedColor(Theme.key_glass_defaultText));
        Paint composeBackgroundPaint = getThemedPaint(Theme.key_paint_chatComposeBackground);
        int oldAlpha = composeBackgroundPaint.getAlpha();
        int oldAlphaText = textPaint2.getAlpha();

        composeBackgroundPaint.setAlpha((int) (oldAlpha * progressToBottomPanel));
        // canvas.drawRect(0, top, width, bottom, composeBackgroundPaint);

        if (layout1 != null && swipeToReleaseProgress < 1f) {
            textPaint2.setAlpha((int) (oldAlphaText * (1f - swipeToReleaseProgress) * progressToBottomPanel));
            float y = top + (bottom - top - layout1.getHeight()) / 2f - AndroidUtilities.dp(10) * swipeToReleaseProgress;
            canvas.save();
            float left = (lastWidth - layout1Width) / 2f;
            drawHintPlate(canvas, left, y, layout1Width, layout1.getHeight(),
                    (1f - swipeToReleaseProgress) * progressToBottomPanel);
            canvas.translate(left, y);
            layout1.draw(canvas);
            canvas.restore();
        }

        if (layout2 != null && swipeToReleaseProgress > 0) {
            textPaint2.setAlpha((int) (oldAlphaText * swipeToReleaseProgress * progressToBottomPanel));
            float y = top + (bottom - top - layout2.getHeight()) / 2f + AndroidUtilities.dp(10) * (1f - swipeToReleaseProgress);
            canvas.save();
            float left = (lastWidth - layout2Width) / 2f;
            drawHintPlate(canvas, left, y, layout2Width, layout2.getHeight(),
                    swipeToReleaseProgress * progressToBottomPanel);
            canvas.translate(left, y);
            layout2.draw(canvas);
            canvas.restore();
        }

        textPaint2.setAlpha(oldAlphaText);
        composeBackgroundPaint.setAlpha(oldAlpha);
    }

    public boolean needDrawBottomPanel() {
        return !showPreviewCard && progressToBottomPanel > 0 && !emptyStub;
    }

    public boolean animationIsRunning() {
        return !showPreviewCard && swipeToReleaseProgress != 1f;
    }

    public void runOnAnimationFinish(Runnable runnable) {
        cancelReleaseAnimation();
        // The finger can lift before draw() has switched the classic hint to its release state.
        animateSwipeToRelease = true;
        showReleaseAnimator = new AnimatorSet();

        ValueAnimator out = ValueAnimator.ofFloat(swipeToReleaseProgress, 1f);
        out.addUpdateListener(animation -> {
            swipeToReleaseProgress = (float) animation.getAnimatedValue();
            fragmentView.invalidate();
            if (parentView != null) {
                parentView.invalidate();
            }
        });
        ValueAnimator bounceOut = ValueAnimator.ofFloat(bounceProgress, 0f);
        bounceOut.addUpdateListener(animation -> {
            bounceProgress = (float) animation.getAnimatedValue();
            if (parentView != null) {
                parentView.invalidate();
            }
        });
        showReleaseAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                bounceProgress = 0f;
                swipeToReleaseProgress = 1f;
                if (parentView != null) {
                    parentView.invalidate();
                }
                fragmentView.invalidate();
                showReleaseAnimator = null;
                runnable.run();
            }
        });
        showReleaseAnimator.playTogether(out, bounceOut);
        showReleaseAnimator.setDuration(120);
        showReleaseAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
        showReleaseAnimator.start();
    }

    public void reset() {
        cancelReleaseAnimation();
        cancelPrefetch();
        lastProgress = swipeToReleaseProgress = bounceProgress = checkProgress = 0f;
        animateSwipeToRelease = animateCheck = false;
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private Paint getThemedPaint(String paintKey) {
        Paint paint = resourcesProvider != null ? resourcesProvider.getPaint(paintKey) : null;
        return paint != null ? paint : Theme.getThemePaint(paintKey);
    }

    private boolean hasGradientService() {
        return resourcesProvider != null ? resourcesProvider.hasGradientService() : Theme.hasGradientService();
    }
}
