package app.exteraless.media;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.SurfaceTexture;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import java.io.File;
import java.util.Locale;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

/** Native, local-only circular crop/trim editor. Nothing is sent until the user presses Send. */
public final class GalleryRoundComposer {
    private GalleryRoundComposer() {}

    public static String title() { return tr("Отправить кружком", "Send as video message"); }

    public static boolean eligible(MediaController.PhotoEntry photo) {
        return photo != null && photo.isVideo && !photo.isLivePhoto() && photo.path != null
                && new File(photo.path).isFile() && new File(photo.path).canRead()
                && photo.ttl == 0 && !photo.hasSpoiler && photo.starsAmount == 0
                && !photo.isFiltered && !photo.isPainted && !photo.isCropped
                && photo.savedFilterState == null && photo.paintPath == null && photo.croppedPaintPath == null
                && (photo.cropState == null || photo.cropState.isEmpty())
                && (photo.mediaEntities == null || photo.mediaEntities.isEmpty())
                && photo.coverPhoto == null && photo.coverPath == null
                && android.text.TextUtils.isEmpty(photo.caption)
                && !photo.isMuted && compatibleInitial(photo.editedInfo);
    }

    /** Validate the explicit gallery marker again at the actual send boundary. */
    public static boolean validEditedInfo(String path, VideoEditedInfo info) {
        if (path == null || info == null || !info.galleryRound || !info.roundVideo || !path.equals(info.originalPath)
                || info.cropState == null || !info.needConvert() || info.startTime < 0
                || info.endTime <= info.startTime || info.endTime > info.originalDuration
                || info.endTime - info.startTime < Math.min(1_000_000L, info.originalDuration)
                || info.endTime - info.startTime > GalleryRoundGeometry.MAX_US
                || info.estimatedDuration <= 0 || info.estimatedDuration > GalleryRoundGeometry.MAX_US / 1000
                || info.resultWidth != GalleryRoundGeometry.SIZE || info.resultHeight != GalleryRoundGeometry.SIZE
                || info.cropState.transformWidth != GalleryRoundGeometry.SIZE || info.cropState.transformHeight != GalleryRoundGeometry.SIZE
                || !Float.isFinite(info.cropState.cropPw) || !Float.isFinite(info.cropState.cropPh)
                || !Float.isFinite(info.cropState.cropPx) || !Float.isFinite(info.cropState.cropPy)
                || info.cropState.cropPw <= 0 || info.cropState.cropPw > 1 || info.cropState.cropPh <= 0 || info.cropState.cropPh > 1
                || Math.abs(info.cropState.cropPx) + info.cropState.cropPw / 2f > .5001f
                || Math.abs(info.cropState.cropPy) + info.cropState.cropPh / 2f > .5001f) return false;
        return new File(path).isFile() && new File(path).canRead();
    }

    public static boolean compatibleInitial(VideoEditedInfo initial) {
        return initial == null || !initial.muted && !initial.roundVideo && !initial.isPhoto
                && initial.videoOffset == 0 && initial.filterState == null && initial.paintPath == null
                && initial.blurPath == null && initial.messagePath == null
                && (initial.cropState == null || initial.cropState.isEmpty())
                && (initial.mediaEntities == null || initial.mediaEntities.isEmpty())
                && initial.mixedSoundInfos.isEmpty();
    }

    public static void show(Context context, Theme.ResourcesProvider colors, String path, VideoEditedInfo initial, Utilities.Callback<VideoEditedInfo> callback) {
        if (context == null || !compatibleInitial(initial)) return;
        new Editor(context, colors, path, initial, callback).show();
    }

    private static class Editor {
        final Context context;
        final Theme.ResourcesProvider colors;
        final String path;
        final long preferredStart, preferredEnd;
        final Utilities.Callback<VideoEditedInfo> callback;
        final LinearLayout content;
        final FrameLayout preview;
        final TextureView texture;
        final TextView status, trimLabel;
        final SeekBar startBar, endBar;
        final ScaleGestureDetector pinch;
        AlertDialog dialog;
        Surface surface;
        MediaPlayer player;
        GalleryRoundGeometry crop;
        boolean closed, prepared, syncing, gesture;
        int rawWidth, rawHeight, rotation;
        float lastX, lastY;
        final Runnable loop = new Runnable() {
            @Override public void run() {
                if (closed || !prepared || player == null || crop == null) return;
                try {
                    if (preview.getWindowVisibility() != View.VISIBLE || !preview.hasWindowFocus()) {
                        if (player.isPlaying()) player.pause();
                        AndroidUtilities.runOnUIThread(this, 200);
                        return;
                    }
                    long pos = player.getCurrentPosition() * 1000L;
                    if (!player.isPlaying()) player.start();
                    if (pos >= crop.endUs() || pos + 120_000L < crop.startUs()) {
                        player.seekTo((int) (crop.startUs() / 1000L));
                        player.start();
                    }
                } catch (RuntimeException e) {
                    failed();
                    return;
                }
                AndroidUtilities.runOnUIThread(this, 80);
            }
        };

        Editor(Context context, Theme.ResourcesProvider colors, String path, VideoEditedInfo initial, Utilities.Callback<VideoEditedInfo> callback) {
            this.context = context;
            this.colors = colors;
            this.path = path;
            this.callback = callback;
            preferredStart = initial != null ? initial.startTime : -1;
            preferredEnd = initial != null ? initial.endTime : -1;
            content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(16), dp(4), dp(16), dp(8));
            preview = new FrameLayout(context) {
                @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                    super.onSizeChanged(w, h, oldw, oldh);
                    if (crop != null) updateTransform();
                }
            };
            preview.setBackgroundColor(Color.BLACK);
            preview.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            preview.setClipToOutline(true);
            texture = new TextureView(context);
            preview.addView(texture, new FrameLayout.LayoutParams(-1, -1));
            int size = Math.min(dp(248), Math.max(dp(112), AndroidUtilities.displaySize.x - dp(100)));
            // Keep the entire editor available on short displays too.
            size = Math.min(size, Math.max(dp(112), AndroidUtilities.displaySize.y / 3));
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(size, size);
            pp.gravity = Gravity.CENTER_HORIZONTAL;
            content.addView(preview, pp);
            status = label(tr("Загрузка видео…", "Loading video…"), 14);
            content.addView(status);
            trimLabel = label("", 13);
            content.addView(trimLabel);
            startBar = new SeekBar(context);
            endBar = new SeekBar(context);
            startBar.setContentDescription(tr("Начало кружка", "Video message start"));
            endBar.setContentDescription(tr("Конец кружка", "Video message end"));
            content.addView(startBar);
            content.addView(endBar);
            startBar.setEnabled(false);
            endBar.setEnabled(false);
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    if (crop == null || preview.getWidth() == 0) return false;
                    gesture = true;
                    crop.magnify(detector.getScaleFactor(), detector.getFocusX() / preview.getWidth(), detector.getFocusY() / preview.getHeight());
                    updateTransform();
                    return true;
                }
            });
            preview.setOnTouchListener((v, event) -> {
                if (crop == null) return true;
                pinch.onTouchEvent(event);
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN || event.getActionMasked() == MotionEvent.ACTION_POINTER_UP) {
                    gesture = event.getPointerCount() > 1;
                    lastX = event.getX();
                    lastY = event.getY();
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1) {
                    if (!gesture && preview.getWidth() > 0) {
                        crop.pan((event.getX() - lastX) / preview.getWidth(), (event.getY() - lastY) / preview.getHeight());
                        updateTransform();
                    }
                    gesture = false;
                    lastX = event.getX();
                    lastY = event.getY();
                }
                return true;
            });
            SeekBar.OnSeekBarChangeListener trim = new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser || syncing || crop == null) return;
                    long timeUs = progress * 1000L;
                    if (bar == startBar) crop.setStart(timeUs); else crop.setEnd(timeUs);
                    updateTrim();
                    seekStart();
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) { seekStart(); }
            };
            startBar.setOnSeekBarChangeListener(trim);
            endBar.setOnSeekBarChangeListener(trim);
            texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture available, int w, int h) {
                    surface = new Surface(available);
                    tryPrepare();
                }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture available, int w, int h) { updateTransform(); }
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture available) {
                    releasePlayer();
                    startBar.setEnabled(false);
                    endBar.setEnabled(false);
                    if (dialog != null && dialog.getButton(DialogInterface.BUTTON_POSITIVE) != null)
                        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
                    if (surface != null) { surface.release(); surface = null; }
                    return true;
                }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture available) {}
            });
        }

        TextView label(String text, int sp) {
            TextView result = new TextView(context);
            result.setTextSize(sp);
            result.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, colors));
            result.setGravity(Gravity.CENTER_HORIZONTAL);
            result.setPadding(0, dp(7), 0, dp(2));
            result.setText(text);
            return result;
        }

        void show() {
            dialog = new AlertDialog.Builder(context, colors)
                    .setTitle(title()).setView(content)
                    .setNegativeButton(LocaleController.getString(org.telegram.messenger.R.string.Cancel), null)
                    .setPositiveButton(LocaleController.getString(org.telegram.messenger.R.string.Send), (d, w) -> {
                        if (prepared && crop != null && !closed) callback.run(info());
                    }).create();
            dialog.setOnDismissListener(d -> {
                closed = true;
                releasePlayer();
                if (surface != null) { surface.release(); surface = null; }
            });
            dialog.show();
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
            Utilities.globalQueue.postRunnable(() -> {
                int w = 0, h = 0, r = 0;
                long duration = 0;
                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                try {
                    metadata.setDataSource(path);
                    w = Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                    h = Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                    String rotate = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    r = rotate == null ? 0 : Integer.parseInt(rotate);
                    duration = Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                } catch (Exception ignored) {} finally {
                    try { metadata.release(); } catch (Exception ignored) {}
                }
                final int width = w, height = h, videoRotation = r;
                final long durationMs = duration;
                AndroidUtilities.runOnUIThread(() -> {
                    if (closed) return;
                    if (width <= 0 || height <= 0 || durationMs <= 0 || durationMs > Integer.MAX_VALUE
                            || (videoRotation != 0 && videoRotation != 90 && videoRotation != 180 && videoRotation != 270)) {
                        failed();
                        return;
                    }
                    rawWidth = width;
                    rawHeight = height;
                    rotation = videoRotation;
                    crop = GalleryRoundGeometry.fromVideo(width, height, rotation, durationMs * 1000L, preferredStart, preferredEnd);
                    startBar.setMax((int) durationMs);
                    endBar.setMax((int) durationMs);
                    updateTrim();
                    updateTransform();
                    tryPrepare();
                });
            });
        }

        void tryPrepare() {
            if (closed || surface == null || crop == null || player != null) return;
            try {
                player = new MediaPlayer();
                player.setDataSource(path);
                player.setSurface(surface);
                // The original audio stays in the sent video; this crop preview is quiet.
                player.setVolume(0f, 0f);
                player.setOnErrorListener((mp, what, extra) -> {
                    if (mp == player) failed();
                    return true;
                });
                player.setOnPreparedListener(mp -> {
                    if (closed || player != mp) return;
                    prepared = true;
                    status.setText(tr("Перемещай видео, изменяй масштаб двумя пальцами", "Drag to frame; pinch to zoom"));
                    startBar.setEnabled(true);
                    endBar.setEnabled(true);
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
                    seekStart();
                    if (prepared) AndroidUtilities.runOnUIThread(loop);
                });
                player.setOnCompletionListener(mp -> {
                    if (mp == player) seekStart();
                });
                player.prepareAsync();
            } catch (Exception e) {
                failed();
            }
        }

        void failed() {
            if (closed) return;
            releasePlayer();
            startBar.setEnabled(false);
            endBar.setEnabled(false);
            if (dialog != null && dialog.getButton(DialogInterface.BUTTON_POSITIVE) != null)
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
            status.setText(tr("Не удалось открыть это видео", "Could not open this video"));
        }

        void releasePlayer() {
            prepared = false;
            AndroidUtilities.cancelRunOnUIThread(loop);
            if (player != null) {
                try { player.release(); } catch (RuntimeException ignored) {}
                player = null;
            }
        }

        void seekStart() {
            if (!prepared || player == null || crop == null || closed) return;
            try {
                player.seekTo((int) (crop.startUs() / 1000L));
                player.start();
            } catch (RuntimeException e) { failed(); }
        }

        void updateTransform() {
            if (crop == null || preview.getWidth() <= 0 || preview.getHeight() <= 0) return;
            float w = preview.getWidth(), h = preview.getHeight();
            Matrix matrix = new Matrix();
            matrix.setScale(crop.width / crop.side(), crop.height / crop.side());
            matrix.postTranslate(w / 2f - crop.centerX() / crop.side() * w, h / 2f - crop.centerY() / crop.side() * h);
            texture.setTransform(matrix);
        }

        void updateTrim() {
            syncing = true;
            startBar.setProgress((int) (crop.startUs() / 1000L));
            endBar.setProgress((int) (crop.endUs() / 1000L));
            syncing = false;
            trimLabel.setText(format(crop.startUs()) + " – " + format(crop.endUs())
                    + "  ·  " + tr("Макс. 1 мин", "Max. 1 min"));
        }

        String format(long us) {
            long seconds = us / 1_000_000L;
            return String.format(Locale.ROOT, "%d:%02d.%01d", seconds / 60, seconds % 60, us / 100_000L % 10);
        }

        VideoEditedInfo info() {
            VideoEditedInfo info = new VideoEditedInfo();
            info.originalPath = path;
            info.originalWidth = rawWidth;
            info.originalHeight = rawHeight;
            info.rotationValue = rotation;
            info.originalDuration = crop.durationUs;
            info.startTime = crop.startUs();
            info.endTime = crop.endUs();
            info.start = (float) crop.startUs() / crop.durationUs;
            info.end = (float) crop.endUs() / crop.durationUs;
            info.estimatedDuration = (crop.endUs() - crop.startUs()) / 1000L;
            info.resultWidth = info.resultHeight = GalleryRoundGeometry.SIZE;
            info.framerate = 30;
            info.bitrate = 800_000;
            info.estimatedSize = 1 + (info.estimatedDuration * 960_000L / 8000);
            info.roundVideo = true;
            info.galleryRound = true;
            info.cropState = new MediaController.CropState();
            info.cropState.cropPx = crop.cropPx();
            info.cropState.cropPy = crop.cropPy();
            info.cropState.cropPw = crop.cropPw();
            info.cropState.cropPh = crop.cropPh();
            info.cropState.transformWidth = info.cropState.transformHeight = GalleryRoundGeometry.SIZE;
            info.cropState.initied = true;
            return info;
        }
    }
}
