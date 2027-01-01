package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Collections;

public class PlayerQueueSheet extends BottomSheet implements NotificationCenter.NotificationCenterDelegate {

    private PlayerColors colors;
    private final int account;
    private final FrameLayout root;
    private final RecyclerListView list;
    private final LinearLayoutManager layoutManager;
    private final GradientDrawable background = new GradientDrawable();
    private final GradientDrawable handleBg = new GradientDrawable();
    private final TextView titleText;
    private final TextView subtitle;
    private final TextView chip;
    private final GradientDrawable chipBg = new GradientDrawable();
    private final PlayerIcon chipIcon = PlayerIcon.stroke(PlayerIcon.SHUFFLE, 18);
    private final Adapter adapter = new Adapter();
    private final ArrayList<MessageObject> items = new ArrayList<>();
    private boolean touchInList;
    private boolean dragging;
    private ItemTouchHelper touchHelper;

    public PlayerQueueSheet(Context context, PlayerColors colors, Theme.ResourcesProvider resourcesProvider) {
        super(context, false, resourcesProvider);
        this.colors = colors;
        occupyNavigationBar = true;
        drawNavigationBar = false;
        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        account = playing != null ? playing.currentAccount : currentAccount;
        currentAccount = account;

        background.setColor(colors.surfaceLow);
        background.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        root = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int h = (int) (MeasureSpec.getSize(heightMeasureSpec) * 0.78f);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    touchInList = ev.getY() >= list.getTop();
                }
                boolean result = super.dispatchTouchEvent(ev);
                if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && touchInList) {
                    touchInList = false;
                    container.requestDisallowInterceptTouchEvent(false);
                }
                return result;
            }
        };
        root.setBackground(background);
        containerView = root;

        View handle = new View(context);
        handleBg.setCornerRadius(dp(2));
        handleBg.setColor(ColorUtils.setAlphaComponent(colors.onSurfaceVariant, 0x73));
        handle.setBackground(handleBg);
        root.addView(handle, LayoutHelper.createFrame(32, 4, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 18, 0, 0));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(24), 0, dp(24), 0);
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleText = new TextView(context);
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        titleText.setTypeface(AndroidUtilities.bold());
        titleText.setTextColor(colors.onSurface);
        titleText.setText(getString(R.string.OEPlayerQueue));
        titles.addView(titleText, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitle.setTextColor(colors.onSurfaceVariant);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        header.addView(titles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        chip = new TextView(context);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        chip.setTypeface(AndroidUtilities.bold());
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(12), 0, dp(16), 0);
        chip.setCompoundDrawablePadding(dp(8));
        chip.setCompoundDrawablesWithIntrinsicBounds(chipIcon, null, null, null);
        chip.setText(getString(R.string.OEPlayerShuffle));
        chip.setBackground(chipBg);
        chip.setOnClickListener(v -> {
            MediaController.getInstance().setPlaybackOrderType(SharedConfig.shuffleMusic ? 0 : 2);
            updateChip();
            syncItems(true);
            PlayerSheet.onModesChanged();
        });
        header.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 12, 0, 0, 0));
        root.addView(header, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 72, Gravity.TOP, 0, 34, 0, 0));

        list = new RecyclerListView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                setPadding(dp(12), 0, dp(12), dp(24) + getBottomInset());
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        layoutManager = new LinearLayoutManager(context);
        list.setLayoutManager(layoutManager);
        syncItems(true);
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setSelectorDrawableColor(0);
        list.setOnItemClickListener((view, position) -> onItemClick(position));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                final MediaController controller = MediaController.getInstance();
                final MessageObject playing = controller.getPlayingMessageObject();
                if (playing == null || playing.currentAccount != account || !playing.isMusic()) return;
                // Chat pages prepend and saved music appends. Both are mirrored in reverse order.
                int first = layoutManager.findFirstVisibleItemPosition();
                int last = layoutManager.findLastVisibleItemPosition();
                if (first < 0 || last < 0) return;
                if (SharedConfig.playOrderReversed ? first < 5 : last >= adapter.getItemCount() - 5) {
                    controller.loadMoreMusic();
                }
            }
        });
        root.addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 34 + 72 + 8, 0, 0));
        touchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                return makeMovementFlags(SharedConfig.shuffleMusic ? 0 : ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return !SharedConfig.shuffleMusic;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder source, @NonNull RecyclerView.ViewHolder target) {
                return moveItem(source.getAdapterPosition(), target.getAdapterPosition());
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null && viewHolder.itemView instanceof Row) {
                    dragging = true;
                    container.requestDisallowInterceptTouchEvent(true);
                    viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    ((Row) viewHolder.itemView).setDragging(true);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                dragging = false;
                if (viewHolder.itemView instanceof Row) {
                    ((Row) viewHolder.itemView).setDragging(false);
                }
            }
        });
        touchHelper.attachToRecyclerView(list);

        updateChip();
        updateSubtitle();
        int index = indexOfPlaying();
        if (index > 0) {
            layoutManager.scrollToPositionWithOffset(index, dp(72));
        }
    }

    @Override
    protected boolean canDismissWithSwipe() {
        return !dragging && (!touchInList || !list.canScrollVertically(-1));
    }

    private int playlistIndex(int position) {
        return direct() ? position : items.size() - 1 - position;
    }

    private boolean moveItem(int from, int to) {
        if (from < 0 || to < 0 || from >= items.size() || to >= items.size() || from == to) {
            return false;
        }
        MediaController controller = MediaController.getInstance();
        ArrayList<MessageObject> playlist = controller.getPlaylist();
        int source = playlistIndex(from), destination = playlistIndex(to);
        MessageObject playing = controller.getPlayingMessageObject();
        if (playing == null || playing.currentAccount != account || !playing.isMusic()
                || SharedConfig.shuffleMusic || playlist.size() != items.size()
                || playlist.get(source) != items.get(from) || playlist.get(destination) != items.get(to)
                || items.get(from).currentAccount != account || items.get(to).currentAccount != account) {
            return false;
        }
        if (!controller.movePlaylistItem(source, destination)) {
            return false;
        }
        items.add(to, items.remove(from));
        adapter.notifyItemMoved(from, to);
        return true;
    }

    @Override
    public void show() {
        super.show();
        NotificationCenter nc = NotificationCenter.getInstance(account);
        PlayerArt.observePlayback(this, true);
        nc.addObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.addObserver(this, NotificationCenter.moreMusicDidLoad);
        nc.addObserver(this, NotificationCenter.musicDidLoad);
        AndroidUtilities.setLightNavigationBar(this, ColorUtils.calculateLuminance(colors.surfaceLow) > 0.5);
    }

    @Override
    public void dismiss() {
        super.dismiss();
        removeObservers();
    }

    @Override
    public void dismissInternal() {
        removeObservers();
        super.dismissInternal();
    }

    private void removeObservers() {
        NotificationCenter nc = NotificationCenter.getInstance(account);
        PlayerArt.observePlayback(this, false);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.removeObserver(this, NotificationCenter.moreMusicDidLoad);
        nc.removeObserver(this, NotificationCenter.musicDidLoad);
    }

    public void setColors(PlayerColors c) {
        colors = c;
        background.setColor(c.surfaceLow);
        handleBg.setColor(ColorUtils.setAlphaComponent(c.onSurfaceVariant, 0x73));
        titleText.setTextColor(c.onSurface);
        subtitle.setTextColor(c.onSurfaceVariant);
        updateChip();
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof Row) {
                ((Row) child).updateColors();
            }
        }
        AndroidUtilities.setLightNavigationBar(this, ColorUtils.calculateLuminance(c.surfaceLow) > 0.5);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
        if (mo == null || mo.currentAccount != this.account || !mo.isMusic()) {
            dismiss();
            return;
        }
        if (account != this.account) return;
        if (id == NotificationCenter.moreMusicDidLoad || id == NotificationCenter.musicDidLoad) {
            syncItems(true);
            updateSubtitle();
            return;
        }
        if (syncItems(false)) {
            updateSubtitle();
            return;
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof Row) {
                ((Row) child).updateState();
            }
        }
    }

    private void updateChip() {
        boolean on = SharedConfig.shuffleMusic;
        chipBg.setCornerRadius(dp(on ? 12 : 20));
        chipBg.setColor(on ? colors.secondaryContainer : 0);
        chipBg.setStroke(on ? 0 : dp(1), colors.outlineVariant);
        int fg = on ? colors.onSecondaryContainer : colors.onSurfaceVariant;
        chip.setTextColor(fg);
        chipIcon.setColor(fg);
    }

    private void updateSubtitle() {
        int count = MediaController.getInstance().getPlaylist().size();
        subtitle.setText(LocaleController.formatPluralString("OEPlayerTracks", count));
    }

    private static boolean direct() {
        return MediaController.getInstance().currentSavedMusicList != null ? !SharedConfig.playOrderReversed : SharedConfig.playOrderReversed;
    }

    private MessageObject itemAt(int position) {
        if (position < 0 || position >= items.size()) {
            return null;
        }
        return items.get(position);
    }

    private boolean syncItems(boolean force) {
        ArrayList<MessageObject> playlist = MediaController.getInstance().getPlaylist();
        ArrayList<MessageObject> ordered = new ArrayList<>(playlist);
        if (!direct()) {
            Collections.reverse(ordered);
        }
        boolean changed = force || ordered.size() != items.size();
        for (int i = 0; !changed && i < ordered.size(); i++) {
            changed = ordered.get(i) != items.get(i);
        }
        if (!changed) {
            return false;
        }
        items.clear();
        items.addAll(ordered);
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        return true;
    }

    private static MessageObject currentItem() {
        MediaController mc = MediaController.getInstance();
        MessageObject playing = mc.getPlayingMessageObject();
        if (playing == null) {
            return null;
        }
        ArrayList<MessageObject> playlist = mc.getPlaylist();
        for (int i = 0; i < playlist.size(); i++) {
            if (playlist.get(i) == playing) {
                return playing;
            }
        }
        for (int i = 0; i < playlist.size(); i++) {
            MessageObject mo = playlist.get(i);
            if (mo.currentAccount == playing.currentAccount && mo.eventId == playing.eventId
                    && mo.getDialogId() == playing.getDialogId() && mo.getId() == playing.getId()) {
                return mo;
            }
        }
        String key = PlayerArt.key(playing);
        for (int i = 0; i < playlist.size(); i++) {
            MessageObject mo = playlist.get(i);
            if (key.equals(PlayerArt.key(mo))) {
                return mo;
            }
        }
        return null;
    }

    private int indexOfPlaying() {
        MessageObject playing = currentItem();
        if (playing == null) return -1;
        int count = adapter.getItemCount();
        for (int i = 0; i < count; i++) {
            if (itemAt(i) == playing) {
                return i;
            }
        }
        return -1;
    }

    private void onItemClick(int position) {
        MessageObject mo = itemAt(position);
        if (mo == null || mo.currentAccount != account) {
            return;
        }
        MediaController mc = MediaController.getInstance();
        if (mc.getPlayingMessageObject() == null || mc.getPlayingMessageObject().currentAccount != account) {
            dismiss();
            return;
        }
        if (syncItems(false)) {
            updateSubtitle();
            return;
        }
        MessageObject playing = mc.getPlayingMessageObject();
        if (mo == currentItem() && mc.isPlayingMessage(playing)) {
            if (mc.isMessagePaused()) {
                mc.playMessage(playing);
            } else {
                mc.pauseMessage(playing);
            }
        } else {
            mc.findMessageInPlaylistAndPlay(mo);
        }
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Row row = new Row(parent.getContext());
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72)));
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ((Row) holder.itemView).bind(itemAt(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private class Row extends FrameLayout {

        private final CoverImage cover;
        private final LinearLayout texts;
        private final TextView title;
        private final TextView artist;
        private final TextView duration;
        private final Equalizer equalizer;
        private final View handle;
        private final PlayerIcon handleIcon = PlayerIcon.stroke(PlayerIcon.DRAG, 22);
        private final GradientDrawable bg = new GradientDrawable();
        private MessageObject message;
        private boolean draggingRow;
        private boolean isCurrent;

        Row(Context context) {
            super(context);
            bg.setCornerRadius(dp(20));
            setBackground(bg);
            setPadding(dp(10), 0, dp(14), 0);
            cover = new CoverImage(context, 22);
            cover.setRadius(dp(14));
            cover.setColors(colors.primaryContainer, colors.onPrimaryContainer);
            addView(cover, LayoutHelper.createFrame(52, 52, Gravity.LEFT | Gravity.CENTER_VERTICAL));
            texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTypeface(AndroidUtilities.bold());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            artist = new TextView(context);
            artist.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            artist.setSingleLine(true);
            artist.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(artist, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL, 66, 0, 88, 0));
            duration = new TextView(context);
            duration.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            duration.setFontFeatureSettings("tnum");
            duration.setTextColor(colors.onSurfaceVariant);
            addView(duration, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 36, 0));
            equalizer = new Equalizer(context);
            addView(equalizer, LayoutHelper.createFrame(22, 20, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 36, 0));
            handle = new View(context);
            handleIcon.setColor(colors.onSurfaceVariant);
            handle.setBackground(handleIcon);
            handle.setContentDescription(getString(R.string.OEPlayerDragToReorder));
            handle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !SharedConfig.shuffleMusic) {
                    RecyclerView.ViewHolder holder = list.findContainingViewHolder(this);
                    if (holder != null) {
                        touchHelper.startDrag(holder);
                    }
                }
                return false;
            });
            addView(handle, LayoutHelper.createFrame(22, 22, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            LayoutParams params = (LayoutParams) texts.getLayoutParams();
            int rightMargin = dp(88);
            if (duration.getVisibility() != GONE) {
                int durationWidth = (int) Math.ceil(duration.getPaint().measureText(duration.getText().toString()))
                        + duration.getCompoundPaddingLeft() + duration.getCompoundPaddingRight();
                rightMargin = Math.max(rightMargin, ((LayoutParams) duration.getLayoutParams()).rightMargin + durationWidth);
            }
            params.rightMargin = rightMargin;
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        void setDragging(boolean value) {
            draggingRow = value;
            setElevation(value ? dp(4) : 0);
            updateState();
        }

        void bind(MessageObject mo) {
            message = mo;
            if (mo == null) {
                return;
            }
            cover.setMessage(mo);
            title.setText(mo.getMusicTitle());
            artist.setText(mo.getMusicAuthor());
            int d = (int) Math.round(mo.getDuration());
            duration.setText(AndroidUtilities.formatShortDuration(d));
            updateState();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            updateColors();
        }

        void updateState() {
            boolean current = message != null && message == currentItem();
            isCurrent = current;
            handle.setVisibility(SharedConfig.shuffleMusic ? INVISIBLE : VISIBLE);
            duration.setVisibility(current ? GONE : VISIBLE);
            equalizer.setVisibility(current ? VISIBLE : GONE);
            equalizer.setPlaying(current && !MediaController.getInstance().isMessagePaused());
            updateColors();
        }

        void updateColors() {
            bg.setColor(isCurrent ? colors.secondaryContainer : draggingRow ? colors.surfaceHigh : 0);
            title.setTextColor(isCurrent ? colors.onSecondaryContainer : colors.onSurface);
            artist.setTextColor(isCurrent ? colors.onSecondaryContainer : colors.onSurfaceVariant);
            cover.setColors(colors.primaryContainer, colors.onPrimaryContainer);
            duration.setTextColor(colors.onSurfaceVariant);
            handleIcon.setColor(colors.onSurfaceVariant);
            equalizer.setColor(colors.primary);
        }
    }

    private class Equalizer extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean playing;
        private float phase;
        private long lastFrame;

        Equalizer(Context context) {
            super(context);
            paint.setColor(colors.primary);
        }

        void setColor(int color) {
            if (paint.getColor() != color) {
                paint.setColor(color);
                invalidate();
            }
        }

        void setPlaying(boolean value) {
            if (playing != value) {
                playing = value;
                lastFrame = 0;
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            long now = SystemClock.elapsedRealtime();
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;
            boolean animate = playing && app.exteraless.appearance.MaterialMotion.enabled();
            if (animate) {
                phase += 6f * dt;
            }
            float barW = dp(4);
            float gap = dp(3);
            float total = barW * 3 + gap * 2;
            float x = (getWidth() - total) / 2f;
            float bottom = getHeight();
            for (int k = 0; k < 3; k++) {
                float h = animate ? dp(5 + Math.abs((float) Math.sin(phase * 1.6f + k * 2.1f)) * 13) : dp(k == 0 ? 6 : k == 1 ? 11 : 8);
                rect.set(x, bottom - h, x + barW, bottom);
                canvas.drawRoundRect(rect, dp(2), dp(2), paint);
                x += barW + gap;
            }
            if (animate) {
                postInvalidateOnAnimation();
            } else {
                lastFrame = 0;
            }
        }
    }
}
