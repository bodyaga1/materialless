package org.telegram.utils.recorder.round;

import android.media.MediaMetadataRetriever;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import app.exteraless.camera.LongRoundConfig;
import org.telegram.messenger.VideoEditedInfo;

/** Uses the native round recorder's exact-boundary remux/transcode path for finalized recordings. */
public final class LongRoundVideoSplitter {
    private LongRoundVideoSplitter() {}

    public static final class Part {
        public final File file;
        public final VideoEditedInfo info;
        private Part(File file, VideoEditedInfo info) { this.file = file; this.info = info; }
    }

    private static final class Metadata {
        final long duration; final int width, height; final boolean audio;
        Metadata(File file) throws IOException {
            MediaMetadataRetriever reader = new MediaMetadataRetriever();
            try {
                reader.setDataSource(file.getAbsolutePath());
                duration = Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                width = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                height = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                audio = "yes".equals(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
                if (duration <= 0 || width <= 0 || width != height) throw new IOException("Invalid round-video metadata");
            } catch (RuntimeException e) {
                throw new IOException("Cannot read round-video metadata", e);
            } finally { reader.release(); }
        }
    }

    public static void discard(List<Part> parts) {
        for (Part part : parts) part.file.delete();
    }

    /** Called on a background worker; returns only once every part has been finalized and inspected. */
    public static List<Part> split(File source, File directory, long startMs, long endMs,
                                   long partMs, int frameRate) throws IOException {
        Metadata original = new Metadata(source);
        long end = endMs < 0 ? original.duration : Math.min(endMs, original.duration);
        startMs = Math.max(0, startMs);
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Cannot create output directory");
        if (directory.getUsableSpace() < source.length() * 2L + 16 * 1024 * 1024L) throw new IOException("Not enough storage");
        List<long[]> windows = LongRoundConfig.ranges(startMs, end, partMs);
        ArrayList<Part> parts = new ArrayList<>();
        ArrayList<File> created = new ArrayList<>();
        int fps = frameRate > 0 && frameRate <= 60 ? frameRate : 30;
        int bitrate = (int)Math.max(400_000, Math.min(8_000_000, source.length() * 8000L / original.duration));
        RoundVideoRemuxer.EncoderConfig config = new RoundVideoRemuxer.EncoderConfig(original.width, bitrate, fps);
        boolean success = false;
        try {
            for (long[] window : windows) {
                File output = File.createTempFile("round_part_", ".mp4", directory);
                created.add(output);
                // Parts are uploaded only after the whole split succeeds, never while the MP4 is growing.
                RoundVideoMp4Writer writer = new RoundVideoMp4Writer(output, original.width, original.audio,
                        false, new RoundVideoDiagnostics(), ignored -> {});
                try {
                    RoundVideoRemuxer.copyRange(source, writer, window[0], window[1], original.audio, config);
                    writer.finish();
                } catch (Exception e) {
                    try { writer.closeForReplacement(); } catch (Exception ignored) {}
                    throw new IOException("Unable to finalize round-video part", e);
                }
                Metadata metadata = new Metadata(output);
                if (metadata.duration > 60_000 || metadata.duration < Math.max(1, window[1] - window[0] - 500)
                        || metadata.width != original.width || metadata.audio != original.audio || output.length() <= 0) {
                    throw new IOException("Invalid finalized round-video part");
                }
                VideoEditedInfo info = new VideoEditedInfo();
                info.roundVideo = true;
                info.originalPath = output.getAbsolutePath();
                info.originalWidth = info.resultWidth = metadata.width;
                info.originalHeight = info.resultHeight = metadata.height;
                info.startTime = info.endTime = -1;
                info.estimatedDuration = metadata.duration;
                info.estimatedSize = output.length();
                info.framerate = fps;
                parts.add(new Part(output, info));
            }
            success = true;
            return parts;
        } finally {
            if (!success) for (File file : created) file.delete();
        }
    }
}
