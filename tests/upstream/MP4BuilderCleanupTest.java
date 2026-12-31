import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

public class MP4BuilderCleanupTest {
    // Inject failures at the production writer's exact I/O calls. Underneath the
    // doubles the stream/channel really own an OS file descriptor, so closure can
    // be checked independently of the mocked boxes and Android media types.
    static class Faults {
        Throwable header, mdat, movie, flush, sync, close;
        int syncAt = 1;
    }

    static void raise(Throwable failure) throws IOException {
        if (failure instanceof IOException) throw (IOException) failure;
        if (failure instanceof RuntimeException) throw (RuntimeException) failure;
        if (failure instanceof Error) throw (Error) failure;
        if (failure != null) throw new AssertionError(failure);
    }

    static class FileChannel implements AutoCloseable {
        final java.nio.channels.FileChannel real;
        final Faults faults;
        int explicitCloses;
        FileChannel(java.nio.channels.FileChannel real, Faults faults) {
            this.real = real;
            this.faults = faults;
        }
        long position() throws IOException { return real.position(); }
        void position(long offset) throws IOException { real.position(offset); }
        void write(ByteBuffer bytes) throws IOException { while (bytes.hasRemaining()) real.write(bytes); }
        public void close() throws IOException { explicitCloses++; real.close(); }
    }

    static class FileOutputStream {
        static Faults next;
        static FileOutputStream last;
        final java.io.FileOutputStream real;
        final FileChannel channel;
        final Faults faults;
        int closes, syncs;
        FileOutputStream(File file) throws IOException {
            real = new java.io.FileOutputStream(file);
            faults = next;
            channel = new FileChannel(real.getChannel(), faults);
            last = this;
        }
        FileChannel getChannel() { return channel; }
        void flush() throws IOException { raise(faults.flush); real.flush(); }
        FileOutputStream getFD() { return this; }
        void sync() throws IOException {
            if (++syncs == faults.syncAt) raise(faults.sync);
            real.getFD().sync();
        }
        void close() throws IOException {
            closes++;
            real.close();
            raise(faults.close);
        }
    }

    static class RandomAccessFile implements AutoCloseable {
        final java.io.RandomAccessFile real;
        RandomAccessFile(File file, String mode) throws IOException { real = new java.io.RandomAccessFile(file, mode); }
        FileChannel getChannel() { return new FileChannel(real.getChannel(), new Faults()); }
        public void close() throws IOException { real.close(); }
    }

    static class AndroidUtilities {
        static void copyFile(File from, File to) throws IOException {
            Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    interface Box { void getBox(FileChannel channel) throws IOException; }
    static class FileTypeBox implements Box {
        public void getBox(FileChannel channel) throws IOException {
            raise(channel.faults.header);
            channel.write(ByteBuffer.wrap(new byte[]{1}));
        }
        long getSize() { return 1; }
    }
    static class InterleaveChunkMdat implements Box {
        long contentSize, offset;
        long getContentSize() { return contentSize; }
        long getOffset() { return offset; }
        void setContentSize(long size) { contentSize = size; }
        void setDataOffset(long value) { offset = value; }
        public void getBox(FileChannel channel) throws IOException {
            raise(channel.faults.mdat);
            byte[] header = new byte[16];
            header[0] = (byte) contentSize;
            channel.write(ByteBuffer.wrap(header));
        }
    }
    static class MediaCodec { static class BufferInfo { int offset, size; } }
    static class MediaFormat {}
    static class Sample {
        final long size;
        Sample(long size) { this.size = size; }
        long getSize() { return size; }
    }
    static class Track {
        final ArrayList<Sample> samples = new ArrayList<>();
        List<Sample> getSamples() { return samples; }
    }
    static class Mp4Movie {
        final File file;
        final Track track = new Track();
        Mp4Movie(File file) { this.file = file; }
        File getCacheFile() { return file; }
        List<Track> getTracks() { return List.of(track); }
        void addSample(int index, long offset, MediaCodec.BufferInfo info) { track.samples.add(new Sample(info.size)); }
        long getLastFrameTimestamp(int index) { return 0; }
        int addTrack(MediaFormat format, boolean audio) { return 0; }
    }

    static class MP4Builder {
        // PRODUCTION
        protected FileTypeBox createFileTypeBox(boolean hevc) { return new FileTypeBox(); }
        protected Box createMovieBox(Mp4Movie movie) {
            return channel -> {
                raise(channel.faults.movie);
                channel.write(ByteBuffer.wrap(new byte[]{2}));
            };
        }
    }

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    interface Operation { void run() throws Exception; }
    static void expect(Operation operation, Throwable expected, Throwable suppressed) throws Exception {
        try {
            operation.run();
        } catch (Exception | Error failure) {
            check(failure == expected, "original failure was replaced: " + failure);
            Throwable[] actual = failure.getSuppressed();
            check(suppressed == null ? actual.length == 0 : actual.length == 1 && actual[0] == suppressed,
                    "incorrect suppressed close error");
            return;
        }
        throw new AssertionError("expected failure");
    }
    static MP4Builder start(File file, Faults faults) throws Exception {
        FileOutputStream.next = faults;
        return new MP4Builder().createMovie(new Mp4Movie(file), false, false);
    }
    static void sample(MP4Builder builder) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        info.size = 3;
        builder.writeSampleData(0, ByteBuffer.wrap(new byte[]{5, 6, 7}), info, false);
    }
    static void closed(FileOutputStream output) throws IOException {
        check(output.closes == 1 && output.channel.explicitCloses == 0, "descriptor closed more than once or through wrong owner");
        check(!output.real.getFD().valid() && !output.channel.real.isOpen(), "output descriptor/channel leaked");
    }
    static void failedFinish(File file, Faults faults, Throwable expected, Throwable suppressed) throws Exception {
        // The injected final faults must not interfere with writing the sample.
        MP4Builder builder = start(file, new Faults());
        sample(builder);
        FileOutputStream output = FileOutputStream.last;
        output.faults.mdat = faults.mdat;
        output.faults.movie = faults.movie;
        output.faults.flush = faults.flush;
        output.faults.sync = faults.sync;
        output.faults.syncAt = faults.syncAt;
        output.faults.close = faults.close;
        expect(builder::finishMovie, expected, suppressed);
        closed(output);
        check(builder.fos == null && builder.fc == null, "finished builder retained the failed owner");
        try { builder.finishMovie(); } catch (Exception ignored) {}
        closed(output); // repeated termination must not close the old stream again
    }

    public static void main(String[] args) throws Exception {
        File base = new File(args[0], "movie.mp4");

        Faults header = new Faults();
        header.header = new IOException("header write");
        header.close = new IOException("close during creation");
        expect(() -> start(base, header), header.header, header.close);
        closed(FileOutputStream.last);

        Faults error = new Faults();
        error.header = new AssertionError("header failure");
        error.close = error.header; // a second throw of the same object cannot be self-suppressed
        expect(() -> start(base, error), error.header, null);
        closed(FileOutputStream.last);

        Faults mdat = new Faults();
        mdat.mdat = new IOException("mdat final write");
        failedFinish(base, mdat, mdat.mdat, null);
        Faults movie = new Faults();
        movie.movie = new IOException("moov final write");
        movie.close = new IOException("close during finalization");
        failedFinish(base, movie, movie.movie, movie.close);
        Faults flush = new Faults();
        flush.flush = new IOException("flush");
        failedFinish(base, flush, flush.flush, null);
        Faults sync = new Faults();
        sync.sync = new IOException("final movie sync");
        failedFinish(base, sync, sync.sync, null);
        Faults close = new Faults();
        close.close = new IOException("close after successful finalization");
        failedFinish(base, close, close.close, null);

        MP4Builder success = start(base, new Faults());
        sample(success);
        FileOutputStream output = FileOutputStream.last;
        File preview = new File(args[0], "preview.mp4");
        check(output.syncs == 0, "Recording samples must not block on intermediate descriptor sync");
        output.faults.sync = new IOException("preview sync");
        expect(() -> success.finishMovie(preview), output.faults.sync, null);
        check(output.real.getFD().valid() && output.closes == 0, "Failed preview must keep the original open");
        output.faults.sync = null;
        success.finishMovie(preview);
        check(output.syncs == 2, "Preview still synchronizes the original before copying");
        check(output.real.getFD().valid() && output.channel.real.isOpen() && output.closes == 0,
                "preview must not close the still-recording original");
        byte[] expected = new byte[21];
        expected[0] = 1; expected[1] = 3; expected[17] = 5; expected[18] = 6; expected[19] = 7; expected[20] = 2;
        check(Arrays.equals(Files.readAllBytes(preview.toPath()), expected), "preview bytes changed");
        success.finishMovie();
        check(output.syncs == 3, "Final movie must still synchronize exactly once");
        closed(output);
        check(Arrays.equals(Files.readAllBytes(base.toPath()), expected), "successful final bytes changed");
        check(success.track2SampleSizes.get(success.currentMp4Movie.track)[0] == 3, "sample table lost during finalization");
    }
}
