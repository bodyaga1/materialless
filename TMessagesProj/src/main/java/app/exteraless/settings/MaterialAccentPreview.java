package app.exteraless.settings;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.SparseIntArray;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;

import java.util.HashMap;

import app.exteraless.settingslist.ExpressiveStyle;
import tw.nekomimi.nekogram.ui.icons.IconsResources;

/** Read-only native message cells with their own draft theme resources. No dialogs or messages are opened or sent. */
final class MaterialAccentPreview extends LinearLayout {
    private final Palette palette;
    private final int account;

    MaterialAccentPreview(Context context, int account, SparseIntArray colors) {
        this(context, account, colors, false);
    }

    MaterialAccentPreview(Context context, int account, SparseIntArray colors, boolean expanded) {
        super(context);
        this.account = account;
        Theme.createChatResources(context, false);
        palette = new Palette(context, colors);
        setOrientation(VERTICAL);
        setPadding(dp(6), dp(6), dp(6), dp(6));
        int backgroundKey = Theme.isCompactMode(palette) ? Theme.key_chat_compact_background : Theme.key_chat_wallpaper;
        setBackground(ExpressiveStyle.shape(palette.getColor(backgroundKey), 22, 22));
        // When an actual wallpaper override survives applying the active Monet theme,
        // use an independent drawable; never resize or recolor the live chat wallpaper.
        Theme.ThemeInfo active = Theme.getActiveTheme();
        if (!Theme.isCompactMode(palette) && active != null && active.isMonet() && active.overrideWallpaper != null) {
            Drawable wallpaper = Theme.getCachedWallpaperNonBlocking();
            Drawable.ConstantState state = wallpaper == null ? null : wallpaper.getConstantState();
            if (state != null) setBackground(state.newDrawable(context.getResources()).mutate());
        }
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
            }
        });
        setClipToOutline(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(tr("Предпросмотр оформления сообщений и элементов чата",
                "Preview of message and chat appearance"));
        addHeader();
        if (expanded) addView(new View(context), new LayoutParams(-1, 0, 1));

        TextView date = label(tr("Сегодня", "Today"), 12, palette.getColor(Theme.key_chat_serviceText), true);
        date.setBackground(ExpressiveStyle.shape(palette.getColor(Theme.key_chat_serviceBackground), 15, 15));
        date.setPadding(dp(10), dp(5), dp(10), dp(5));
        LayoutParams dateParams = new LayoutParams(-2, -2);
        dateParams.gravity = Gravity.CENTER_HORIZONTAL;
        dateParams.topMargin = dp(8);
        dateParams.bottomMargin = dp(4);
        addView(date, dateParams);
        addMessage(tr("Привет!", "Hey!"), false, 1, true, false);
        addMessage(tr("Как тебе новая тема?", "How do you like the new theme?"), false, 2, false, true);
        addMessage(tr("Отлично выглядит!", "Looks great!"), true, 3, false, false);
        addComposer();
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    private TextView label(CharSequence text, int size, int color, boolean bold) {
        return ExpressiveStyle.label(getContext(), text, size, color, bold);
    }

    private LinearLayout line() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(HORIZONTAL);
        row.setBaselineAligned(false);
        return row;
    }

    private void addHeader() {
        int plate = palette.getColor(Theme.key_actionBarDefault);
        int ink = palette.getColor(Theme.key_actionBarDefaultIcon);
        LinearLayout header = line();
        header.addView(icon(getContext(), R.drawable.ic_ab_back, ink, plate), new LayoutParams(dp(36), dp(36)));
        LinearLayout identity = line();
        identity.setBackground(ExpressiveStyle.shape(plate, 18, 18));
        identity.setPadding(dp(6), dp(4), dp(6), dp(4));
        ImageView avatar = icon(getContext(), R.drawable.msg_openprofile,
                ExpressiveStyle.ink(palette.getColor(Theme.key_featuredStickers_addButton)),
                palette.getColor(Theme.key_featuredStickers_addButton));
        identity.addView(avatar, new LayoutParams(dp(30), dp(30)));
        LinearLayout name = new LinearLayout(getContext());
        name.setOrientation(VERTICAL);
        TextView title = label("materialless", 13, palette.getColor(Theme.key_actionBarDefaultTitle), true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.addView(title);
        TextView online = label(tr("в сети", "online"), 11, palette.getColor(Theme.key_actionBarDefaultSubtitle), false);
        online.setSingleLine(true);
        name.addView(online);
        LayoutParams nameParams = new LayoutParams(0, -2, 1);
        nameParams.setMarginStart(dp(6));
        identity.addView(name, nameParams);
        LayoutParams identityParams = new LayoutParams(0, -2, 1);
        identityParams.setMarginStart(dp(4));
        identityParams.setMarginEnd(dp(4));
        header.addView(identity, identityParams);
        header.addView(icon(getContext(), R.drawable.msg_calls, ink, plate), new LayoutParams(dp(36), dp(36)));
        LayoutParams menuParams = new LayoutParams(dp(36), dp(36));
        menuParams.setMarginStart(dp(4));
        header.addView(icon(getContext(), R.drawable.ic_ab_other, ink, plate), menuParams);
        addView(header, new LayoutParams(-1, -2));
    }

    private void addMessage(String text, boolean outgoing, int id, boolean bottomNear, boolean topNear) {
        long self = UserConfig.getInstance(account).getClientUserId();
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = id;
        message.dialog_id = self == 1 ? 2 : 1; // Synthetic preview, never a saved-messages dialog.
        message.message = text;
        message.date = (int) (System.currentTimeMillis() / 1000) - 60;
        message.flags = TLRPC.MESSAGE_FLAG_HAS_FROM_ID;
        message.media = new TLRPC.TL_messageMediaEmpty();
        message.from_id = new TLRPC.TL_peerUser();
        message.from_id.user_id = outgoing ? self : 0;
        message.peer_id = new TLRPC.TL_peerUser();
        message.peer_id.user_id = outgoing ? 0 : self;
        message.out = outgoing;
        message.unread = false;
        MessageObject sample = new MessageObject(account, message, true, false);
        sample.preview = true;
        sample.eventId = 1;
        sample.resetLayout();
        ChatMessageCell cell = new ChatMessageCell(getContext(), account, false, null, palette) {
            private int width;
            @Override public int getParentWidth() {
                int available = MaterialAccentPreview.this.getMeasuredWidth()
                        - MaterialAccentPreview.this.getPaddingLeft() - MaterialAccentPreview.this.getPaddingRight();
                return width > 0 ? width : available > 0 ? available : Math.max(dp(120), AndroidUtilities.displaySize.x - dp(44));
            }

            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int next = MeasureSpec.getSize(widthSpec);
                if (width != next) {
                    width = next;
                    setParentViewSize(next, dp(300));
                    if (getMessageObject() != null) forceResetMessageObject();
                }
                super.onMeasure(widthSpec, heightSpec);
            }

            // Use the entire native drawing path (including compact/adaptive geometry), while
            // keeping the synthetic MessageObject.preview read-only flag enabled.
            @Override protected boolean drawInlinePreviewText() { return true; }

            @Override public boolean onTouchEvent(MotionEvent event) { return false; }
        };
        cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
            @Override public boolean canPerformActions() { return false; }
        });
        cell.setFullyDraw(true);
        cell.setMessageObject(sample, null, bottomNear, topNear, false);
        addView(cell, new LayoutParams(-1, -2));
    }

    private void addComposer() {
        int panel = palette.getColor(Theme.key_chat_messagePanelBackground);
        int tint = palette.getColor(Theme.key_chat_messagePanelIcons);
        LinearLayout composer = line();
        composer.addView(icon(getContext(), R.drawable.input_smile, tint, panel), new LayoutParams(dp(36), dp(36)));
        TextView input = label(tr("Сообщение", "Message"), 13, palette.getColor(Theme.key_chat_messagePanelHint), false);
        input.setSingleLine(true);
        input.setEllipsize(android.text.TextUtils.TruncateAt.END);
        input.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        input.setPaddingRelative(dp(10), 0, dp(8), 0);
        input.setBackground(ExpressiveStyle.shape(panel, 18, 18));
        LayoutParams inputParams = new LayoutParams(0, dp(36), 1);
        inputParams.setMarginStart(dp(4));
        inputParams.setMarginEnd(dp(4));
        composer.addView(input, inputParams);
        composer.addView(icon(getContext(), R.drawable.input_attach, tint, panel), new LayoutParams(dp(36), dp(36)));
        int send = palette.getColor(Theme.key_chat_messagePanelSend);
        LayoutParams sendParams = new LayoutParams(dp(36), dp(36));
        sendParams.setMarginStart(dp(4));
        composer.addView(icon(getContext(), R.drawable.send_plane_24, ExpressiveStyle.ink(send), send), sendParams);
        LayoutParams row = new LayoutParams(-1, -2);
        row.topMargin = dp(8);
        addView(composer, row);
    }

    /** The same Resources bridge used by the app's normal icons, including configured replacements. */
    static Drawable packedIcon(Context context, int id) {
        Resources resources = context.getResources();
        if (!(resources instanceof IconsResources)) resources = new IconsResources(resources);
        return resources.getDrawable(id, context.getTheme()).mutate();
    }

    static ImageView icon(Context context, int res, int tint, int fill) {
        ImageView image = new ImageView(context);
        image.setImageDrawable(packedIcon(context, res));
        image.setColorFilter(tint);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setPadding(dp(8), dp(8), dp(8), dp(8));
        if (fill != Color.TRANSPARENT) image.setBackground(ExpressiveStyle.shape(fill, 18, 18));
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private static final class Palette implements Theme.ResourcesProvider {
        private final SparseIntArray colors;
        private final Context context;
        private final HashMap<String, Drawable> drawables = new HashMap<>();
        private final HashMap<String, Paint> paints = new HashMap<>();

        Palette(Context context, SparseIntArray colors) {
            this.context = context;
            this.colors = colors;
        }

        @Override public int getColor(int key) {
            int idx = colors.indexOfKey(key);
            if (idx >= 0) return colors.valueAt(idx);
            int fallback = Theme.getFallbackKeys().indexOfKey(key);
            if (fallback >= 0) {
                idx = colors.indexOfKey(Theme.getFallbackKey(key));
                if (idx >= 0) return colors.valueAt(idx);
            }
            return Theme.getDefaultColor(key);
        }

        @Override public boolean isDark() { return Theme.isCurrentThemeDark(); }
        @Override public boolean hasGradientService() { return false; }
        @Override public void applyServiceShaderMatrix(int w, int h, float x, float y) {}

        @Override public Drawable getDrawable(String key) {
            Drawable existing = drawables.get(key);
            if (existing != null) return existing;
            Drawable created = switch (key) {
                case Theme.key_drawable_msgIn -> new MessageDrawable(MessageDrawable.TYPE_TEXT, false, false, this);
                case Theme.key_drawable_msgInSelected -> new MessageDrawable(MessageDrawable.TYPE_TEXT, false, true, this);
                case Theme.key_drawable_msgInMedia -> new MessageDrawable(MessageDrawable.TYPE_MEDIA, false, false, this);
                case Theme.key_drawable_msgInMediaSelected -> new MessageDrawable(MessageDrawable.TYPE_MEDIA, false, true, this);
                case Theme.key_drawable_msgOut -> new MessageDrawable(MessageDrawable.TYPE_TEXT, true, false, this);
                case Theme.key_drawable_msgOutSelected -> new MessageDrawable(MessageDrawable.TYPE_TEXT, true, true, this);
                case Theme.key_drawable_msgOutMedia -> new MessageDrawable(MessageDrawable.TYPE_MEDIA, true, false, this);
                case Theme.key_drawable_msgOutMediaSelected -> new MessageDrawable(MessageDrawable.TYPE_MEDIA, true, true, this);
                case Theme.key_drawable_msgOutCheck, Theme.key_drawable_msgOutCheckSelected,
                        Theme.key_drawable_msgOutCheckRead, Theme.key_drawable_msgOutCheckReadSelected ->
                        packedIcon(context, R.drawable.msg_check_s);
                case Theme.key_drawable_msgOutHalfCheck, Theme.key_drawable_msgOutHalfCheckSelected ->
                        packedIcon(context, R.drawable.msg_halfcheck);
                default -> {
                    Drawable original = Theme.getThemeDrawable(key);
                    Drawable.ConstantState state = original == null ? null : original.getConstantState();
                    yield state == null ? null : state.newDrawable(context.getResources()).mutate();
                }
            };
            if (created != null) {
                int colorKey = Theme.getThemeDrawablesMap().containsKey(key) ? Theme.getThemeDrawableColorKey(key) : -1;
                if (!(created instanceof MessageDrawable) && colorKey >= 0) Theme.setDrawableColor(created, Theme.getColor(colorKey, this));
                drawables.put(key, created);
            }
            return created;
        }

        @Override public Paint getPaint(String key) {
            Paint existing = paints.get(key);
            if (existing != null) return existing;
            Paint source = Theme.getThemePaint(key);
            if (source == null) return null;
            Paint created = source instanceof TextPaint ? new TextPaint(source) : new Paint(source);
            created.setShader(null);
            created.setColorFilter(null);
            int colorKey = Theme.getThemePaintsMap().containsKey(key) ? Theme.getThemePaintColorKey(key) : -1;
            if (colorKey >= 0) created.setColor(Theme.getColor(colorKey, this));
            paints.put(key, created);
            return created;
        }
    }
}
