import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

public class WebMMuxerCleanupTest {
    static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
    interface Action { void run() throws Exception; }
    static void expectFailure(Action action, Throwable primary, Throwable suppressed) throws Exception {
        try {
            action.run();
            throw new AssertionError("This operation must report failure");
        } catch (RuntimeException | Error failure) {
            expect(failure == primary, "Original finalization failure must survive");
            expect(suppressed == null ? failure.getSuppressed().length == 0
                    : List.of(failure.getSuppressed()).equals(List.of(suppressed)),
                    "Secondary release failure must not mask stop failure");
        }
    }

    static class MediaFormat {}
    static class MediaCodec { static class BufferInfo { long presentationTimeUs; } }
    static class MediaMuxer {
        boolean started;
        final RuntimeException notStarted = new IllegalStateException("MediaMuxer not started");
        RuntimeException failStop, failRelease;
        Error releaseError;
        final List<String> operations = new ArrayList<>();
        int addTrack(MediaFormat format) { return 7; }
        void start() { operations.add("start"); started = true; }
        void writeSampleData(int track, ByteBuffer buffer, MediaCodec.BufferInfo info) {
            expect(started && track == 7, "Write requires correct track and a started muxer");
            operations.add("write");
        }
        void stop() {
            operations.add("stop");
            if (failStop != null) throw failStop;
            if (!started) throw notStarted;
        }
        void release() {
            operations.add("release");
            if (failRelease != null) throw failRelease;
            if (releaseError != null) throw releaseError;
        }
    }
    static class MP4Builder {
        int finishes;
        int addTrack(MediaFormat format, boolean audio) { return 0; }
        long writeSampleData(int track, ByteBuffer buffer, MediaCodec.BufferInfo info, boolean writeLength) { return 42; }
        long getLastFrameTimestamp(int index) { return 123; }
        void finishMovie() { finishes++; }
    }

    // PRODUCTION_MUXER

    static Muxer writing(MediaMuxer nativeMuxer) throws Exception {
        Muxer muxer = new Muxer(nativeMuxer);
        int track = muxer.addTrack(new MediaFormat(), false);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        info.presentationTimeUs = 99;
        expect(muxer.writeSampleData(track, ByteBuffer.allocate(4), info, false) == 0
                && muxer.getLastFrameTimestamp(track, info) == 99, "Normal WebM write and timestamp");
        return muxer;
    }

    public static void main(String[] args) throws Exception {
        // Successful output starts lazily and completes exactly once.
        MediaMuxer successful = new MediaMuxer();
        Muxer normal = writing(successful);
        normal.finishMovie();
        normal.finishMovie();
        expect(successful.operations.equals(List.of("start", "write", "stop", "release")), "Normal WebM lifecycle");

        // Cancellation after allocation but before the first sample is an
        // incomplete movie; still release its native resources.
        MediaMuxer canceled = new MediaMuxer();
        Muxer incomplete = new Muxer(canceled);
        expectFailure(incomplete::finishMovie, canceled.notStarted, null);
        incomplete.finishMovie();
        expect(canceled.operations.equals(List.of("stop", "release")), "Canceled WebM still releases exactly once");

        MediaMuxer stopFails = new MediaMuxer();
        Muxer damaged = writing(stopFails);
        stopFails.failStop = new IllegalStateException("stop");
        stopFails.releaseError = new AssertionError("release");
        expectFailure(damaged::finishMovie, stopFails.failStop, stopFails.releaseError);
        damaged.finishMovie();
        expect(stopFails.operations.equals(List.of("start", "write", "stop", "release")), "Failed stop and release tried once");

        MediaMuxer releaseFails = new MediaMuxer();
        Muxer releaseOnly = writing(releaseFails);
        releaseFails.failRelease = new IllegalStateException("release");
        expectFailure(releaseOnly::finishMovie, releaseFails.failRelease, null);
        releaseOnly.finishMovie();
        expect(releaseFails.operations.equals(List.of("start", "write", "stop", "release")), "Release failure tried once");

        MediaMuxer sameFailure = new MediaMuxer();
        Muxer same = writing(sameFailure);
        sameFailure.failStop = sameFailure.failRelease = new IllegalStateException("same failure");
        expectFailure(same::finishMovie, sameFailure.failStop, null);

        // The parallel custom MP4 path is still delegated to its own owner.
        MP4Builder mp4 = new MP4Builder();
        Muxer movie = new Muxer(mp4);
        expect(movie.writeSampleData(0, ByteBuffer.allocate(4), new MediaCodec.BufferInfo(), true) == 42
                && movie.getLastFrameTimestamp(0, new MediaCodec.BufferInfo()) == 123, "Normal MP4 delegation");
        movie.finishMovie();
        expect(mp4.finishes == 1, "MP4 finalization delegated once");
        System.out.println("WebM stop/release failure ownership, normal lifecycle, and MP4 delegation: all checks passed");
    }
}
