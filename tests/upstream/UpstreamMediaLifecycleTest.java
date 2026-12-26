import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;

class UpstreamMediaLifecycleTest {
    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static class Build { static class VERSION { static final int SDK_INT = 30; } }
    static class FileLog { static void e(Exception ignored) {} static void e(String label, Exception ignored) {} }
    static class AudioConversions {
        static long shortsToUs(int n, int rate, int channels) { return 0; }
    }
    static class MediaCodecVideoConvertor {
        static class Muxer {
            int writes;
            void writeSampleData(int track, ByteBuffer buffer, MediaCodec.BufferInfo info, boolean unused) { writes++; }
        }
    }
    static class MediaCodec {
        static final int INFO_TRY_AGAIN_LATER = -1, INFO_OUTPUT_FORMAT_CHANGED = -2, INFO_OUTPUT_BUFFERS_CHANGED = -3;
        static final int BUFFER_FLAG_KEY_FRAME = 1, BUFFER_FLAG_CODEC_CONFIG = 2, BUFFER_FLAG_END_OF_STREAM = 4;
        static class BufferInfo { int flags; int size; }
        int status = INFO_TRY_AGAIN_LATER, flags, size, refreshes, releasedOutputs, releases;
        boolean failStop, failRelease;
        int dequeueInputBuffer(int timeout) { return -1; }
        ByteBuffer getInputBuffer(int index) { return ByteBuffer.allocate(8); }
        ByteBuffer[] getInputBuffers() { return new ByteBuffer[]{ByteBuffer.allocate(8)}; }
        void queueInputBuffer(int i, int offset, int size, long time, int flags) {}
        ByteBuffer[] getOutputBuffers() { refreshes++; return new ByteBuffer[]{ByteBuffer.allocate(8)}; }
        int dequeueOutputBuffer(BufferInfo info, int timeout) { info.flags = flags; info.size = size; return status; }
        void releaseOutputBuffer(int index, boolean render) { expect(index >= 0, "negative output index"); releasedOutputs++; }
        void stop() { if (failStop) throw new IllegalStateException(); }
        void release() { releases++; if (failRelease) throw new IllegalStateException(); }
    }
    static class AudioInput {
        boolean failRelease;
        int releases;
        void release() { releases++; if (failRelease) throw new IllegalStateException(); }
    }
    static class Recoder {
        static final int TIMEOUT_USEC = 0, BYTES_PER_SHORT = 2;
        boolean encoderInputDone = true, encoderDone, released;
        MediaCodec encoder = new MediaCodec();
        MediaCodec.BufferInfo encoderOutputBufferInfo = new MediaCodec.BufferInfo();
        ByteBuffer[] encoderOutputBuffers = new ByteBuffer[]{ByteBuffer.allocate(8)};
        ByteBuffer[] encoderInputBuffers = new ByteBuffer[]{ByteBuffer.allocate(8)};
        ArrayList<AudioInput> audioInputs = new ArrayList<>();
        long encoderInputPresentationTimeUs;
        int sampleRate = 48000, channelCount = 1;
        boolean isInputAvailable() { return false; }
        void mix(ShortBuffer target) {}
        // RECODER_METHODS
    }
    static class FakeExtractor {
        int releases;
        void release() { releases++; }
    }
    static class DecodedBufferData {
        ByteBuffer byteBuffer;
        int index, size, offset;
        long presentationTimeUs;
    }
    // CLIP_METHODS
    static class Decoder {
        MediaCodec decoder = new MediaCodec();
        FakeExtractor extractor = new FakeExtractor();
        DecodedBufferData data = new DecodedBufferData();
        boolean currentOutputDone, decodingDone, released;
        long startTimeUs = 0, endTimeUs = 1000000;
        int getSampleRate() { return 1000; }
        int getChannelCount() { return 2; }
        void stop() { decoder.stop(); }
        void output(ByteBuffer buffer, int flags, int outputBufferIndex) {
            data.byteBuffer = buffer;
            data.index = outputBufferIndex;
            data.size = buffer.remaining();
            data.offset = buffer.position();
            data.presentationTimeUs = 0;
            decodingDone = currentOutputDone = false;
            MediaCodec.BufferInfo outputBufferInfo = new MediaCodec.BufferInfo();
            outputBufferInfo.flags = flags;
            // DECODED_OUTPUT
        }
        // DECODER_RELEASE
    }

    static class GeneralInput {
        ShortBuffer buffer = ShortBuffer.allocate(4);
        boolean hasRemaining = true;
        Decoder decoder = new Decoder();
        // GENERAL_RELEASE
    }

    // Only synthetic row ownership is simulated; no chats, database or real accounts.
    static class NativeByteBuffer {
        int id, releases;
        boolean failRead;
        NativeByteBuffer(int id) { this.id = id; }
        int readInt32(boolean unused) {
            if (failRead) throw new IllegalStateException("dummy decode failed");
            return id;
        }
        void reuse() {
            if (++releases > 1) throw new AssertionError("row buffer released twice");
        }
    }
    static class SQLiteCursor {
        final NativeByteBuffer[] rows;
        int position = -1, disposals;
        SQLiteCursor(NativeByteBuffer... rows) { this.rows = rows; }
        boolean next() { return ++position < rows.length; }
        NativeByteBuffer byteBufferValue(int index) { return rows[position]; }
        void dispose() { disposals++; }
    }
    static class TLRPC {
        static class Message {
            int id;
            long dialog_id;
            static Message TLdeserialize(NativeByteBuffer data, int id, boolean unused) {
                Message m = new Message(); m.id = id; return m;
            }
            void readAttachPath(NativeByteBuffer data, long id) {}
        }
    }
    static class AyuSavePreferences {
        AyuSavePreferences(TLRPC.Message message, int account) {}
        void setDialogId(long id) {}
    }
    static class AyuMessagesController {
        static AyuMessagesController getInstance() { return new AyuMessagesController(); }
        void onMessageDeleted(AyuSavePreferences prefs, boolean unused) {}
    }
    static class AndroidUtilities {
        static void runOnUIThread(Runnable task) { task.run(); }
    }
    static class AyuConstants { static final int MESSAGES_DELETED_NOTIFICATION = 1; }
    static class SecretFixture {
        final SQLiteCursor cursor;
        int currentAccount, notifications;
        SecretFixture(SQLiteCursor cursor) { this.cursor = cursor; }
        static class Config { long clientUserId = 1L; }
        Config getUserConfig() { return new Config(); }
        SecretFixture getMessagesStorage() { return this; }
        SecretFixture getDatabase() { return this; }
        SQLiteCursor queryFinalized(String query) { return cursor; }
        SecretFixture getNotificationCenter() { return this; }
        void postNotificationName(int type, long dialogId, ArrayList<Integer> ids) { notifications++; }
        // SECRET_METHOD
    }
    static void secretBufferOwnership() {
        NativeByteBuffer first = new NativeByteBuffer(1), last = new NativeByteBuffer(2);
        SQLiteCursor cursor = new SQLiteCursor(first, last);
        SecretFixture f = new SecretFixture(cursor);
        f.saveAllMessagesFromEncryptedChat(10L);
        expect(first.releases == 1 && last.releases == 1 && cursor.disposals == 1 && f.notifications == 1,
                "both rows release once and notify normally");
        NativeByteBuffer failing = new NativeByteBuffer(3);
        failing.failRead = true;
        SQLiteCursor incomplete = new SQLiteCursor(failing);
        new SecretFixture(incomplete).saveAllMessagesFromEncryptedChat(11L);
        expect(failing.releases == 1 && incomplete.disposals == 1, "exception releases outstanding row and cursor");
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) { secretBufferOwnership(); return; }
        Recoder r = new Recoder();
        MediaCodecVideoConvertor.Muxer muxer = new MediaCodecVideoConvertor.Muxer();
        r.encoder.status = MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED;
        expect(!r.step(muxer, 0), "buffer list change must not complete encode");
        expect(r.encoder.refreshes == 1 && r.encoder.releasedOutputs == 0, "refresh list, don't use negative index");
        r.encoder.status = MediaCodec.INFO_OUTPUT_FORMAT_CHANGED;
        expect(!r.step(muxer, 0), "format change must not complete encode");
        r.encoder.status = -7;
        expect(!r.step(muxer, 0), "unknown negative status must not use a buffer");
        r.encoder.status = 0;
        r.encoder.size = 3;
        expect(!r.step(muxer, 0) && muxer.writes == 1 && r.encoder.releasedOutputs == 1, "valid audio sample written");
        r.encoder.flags = MediaCodec.BUFFER_FLAG_END_OF_STREAM;
        expect(r.step(muxer, 0) && r.encoder.releasedOutputs == 2, "valid EOS buffer released");

        AudioInput failing = new AudioInput(), second = new AudioInput();
        failing.failRelease = true;
        r.audioInputs.add(failing);
        r.audioInputs.add(second);
        r.encoder.failStop = r.encoder.failRelease = true;
        r.release();
        expect(r.encoder.releases == 1 && failing.releases == 1 && second.releases == 1,
                "every recoder resource releases after earlier failure");

        Decoder d = new Decoder();
        d.output(ByteBuffer.allocate(0), 0, 5);
        expect(d.decoder.releasedOutputs == 1 && d.data.byteBuffer == null && d.data.index == -1,
                "empty non-EOS buffer released before looping");
        d.output(ByteBuffer.allocate(4), 0, 6);
        expect(d.decoder.releasedOutputs == 1 && d.currentOutputDone && d.data.index == 6,
                "nonempty buffer handed to caller");
        d.output(ByteBuffer.allocate(0), MediaCodec.BUFFER_FLAG_END_OF_STREAM, 7);
        expect(d.decodingDone && d.decoder.releasedOutputs == 2 && d.data.index == -1,
                "empty EOS released, no fake audio returned");

        d.startTimeUs = 10000;
        d.endTimeUs = 20000;
        d.output(ByteBuffer.allocate(16), 0, 8);
        expect(d.decoder.releasedOutputs == 3 && !d.currentOutputDone && d.data.index == -1,
                "buffer entirely before selection must be discarded");
        d.startTimeUs = 250;
        d.endTimeUs = 3750;
        ByteBuffer offsetBuffer = ByteBuffer.allocate(24);
        offsetBuffer.position(8);
        d.output(offsetBuffer, MediaCodec.BUFFER_FLAG_END_OF_STREAM, 9);
        expect(d.decodingDone && d.currentOutputDone && d.data.index == 9
                && d.data.offset == 12 && d.data.size == 12
                && d.data.byteBuffer.position() == 12 && d.data.byteBuffer.limit() == 24,
                "fractional bounds clip to whole stereo frames inside original offset");
        d.startTimeUs = 0;
        d.endTimeUs = 2000;
        DecodedBufferData after = new DecodedBufferData();
        after.byteBuffer = ByteBuffer.allocate(16);
        after.size = 16;
        after.presentationTimeUs = 3000;
        expect(!clipOutput(after, d.startTimeUs, d.endTimeUs, 1000, 2), "buffer entirely after selection discarded");
        d.decoder.failStop = d.decoder.failRelease = true;
        d.release();
        expect(d.decoder.releases == 1 && d.extractor.releases == 1, "decoder/extractor release independently");

        GeneralInput input = new GeneralInput();
        input.decoder.decoder.failStop = true;
        input.release();
        expect(input.decoder.decoder.releases == 1 && input.decoder.extractor.releases == 1
                && input.buffer == null && !input.hasRemaining, "GeneralAudioInput delegates cleanup even when stop fails");
        secretBufferOwnership();
    }
}
