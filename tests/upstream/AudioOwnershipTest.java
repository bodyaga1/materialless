import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;

public class AudioOwnershipTest {
    static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
    static void reset() {
        MediaExtractor.failDataSource = false;
        MediaExtractor.last = null;
        MediaCodec.failConfigure = MediaCodec.failStart = false;
        MediaCodec.last = null;
    }
    interface Action { void run() throws Exception; }
    static void fails(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected failure");
        } catch (IOException | IllegalStateException expected) {}
    }
    static class Build { static class VERSION { static final int SDK_INT=30; } }
    static class FileLog { static void e(Throwable ignored) {} }
    static class MediaController { static final String AUDIO_MIME_TYPE="audio/test"; }
    static class MediaFormat {
        static final String KEY_MIME="mime", KEY_DURATION="duration", KEY_SAMPLE_RATE="rate", KEY_CHANNEL_COUNT="channels", KEY_BIT_RATE="bitrate";
        static MediaFormat createAudioFormat(String mime, int rate, int channels) { return new MediaFormat(); }
        String getString(String key) { return MediaController.AUDIO_MIME_TYPE; }
        long getLong(String key) { return 20000; }
        int getInteger(String key) { return KEY_CHANNEL_COUNT.equals(key) ? 2 : 1000; }
        void setInteger(String key, int value) {}
    }
    static class MediaExtractor {
        static final int SEEK_TO_PREVIOUS_SYNC=0;
        static boolean failDataSource;
        static MediaExtractor last;
        int releases;
        boolean failRelease;
        MediaExtractor() { last=this; }
        void setDataSource(String path) throws IOException { if(failDataSource) throw new IOException("source"); }
        int getTrackCount() { return 1; }
        MediaFormat getTrackFormat(int track) { return new MediaFormat(); }
        void selectTrack(int track) {}
        void seekTo(long time, int mode) {}
        int readSampleData(ByteBuffer buffer,int off) { return -1; }
        long getSampleTime() { return -1; }
        int getSampleFlags() { return 0; }
        void advance() {}
        void release() { releases++; if(failRelease) throw new IllegalStateException(); }
    }
    static class MediaCodec {
        static final int CONFIGURE_FLAG_ENCODE=1, BUFFER_FLAG_KEY_FRAME=1, BUFFER_FLAG_CODEC_CONFIG=2,
                BUFFER_FLAG_END_OF_STREAM=4, INFO_TRY_AGAIN_LATER=-1, INFO_OUTPUT_BUFFERS_CHANGED=-3;
        static boolean failConfigure, failStart;
        static MediaCodec last;
        boolean failStop, failRelease, isEncoder, availableInput;
        int releases;
        List<Integer> inputSizes = new ArrayList<>(), inputFlags = new ArrayList<>();
        ArrayDeque<BufferInfo> output=new ArrayDeque<>();
        BufferInfo current;
        List<Integer> releasedOutputs=new ArrayList<>();
        static class BufferInfo { int offset,size,flags,index;long presentationTimeUs; }
        static MediaCodec createDecoderByType(String mime) { return last=new MediaCodec(); }
        static MediaCodec createEncoderByType(String mime) { last=new MediaCodec(); last.isEncoder=true; return last; }
        void configure(MediaFormat format,Object surface,Object crypto,int flags) { if(failConfigure) throw new IllegalStateException("configure"); }
        void start() { if(failStart) throw new IllegalStateException("start"); }
        void stop() { if(failStop) throw new IllegalStateException("stop"); }
        void release() { releases++; if(failRelease) throw new IllegalStateException("release"); }
        MediaFormat getOutputFormat() { return new MediaFormat(); }
        int dequeueInputBuffer(int timeout) { return availableInput ? 0 : -1; }
        ByteBuffer getInputBuffer(int index) { return ByteBuffer.allocate(16); }
        ByteBuffer[] getInputBuffers() { return new ByteBuffer[]{getInputBuffer(0)}; }
        ByteBuffer[] getOutputBuffers() { return new ByteBuffer[]{getOutputBuffer(0)}; }
        void queueInputBuffer(int index,int off,int size,long pts,int flags) {inputSizes.add(size);inputFlags.add(flags);}
        void flush() {}
        void enqueue(int index,int offset,int size,long pts,int flags) {
            BufferInfo b=new BufferInfo();
            b.index=index;b.offset=offset;b.size=size;b.presentationTimeUs=pts;b.flags=flags;
            output.add(b);
        }
        int dequeueOutputBuffer(BufferInfo info,int timeout) {
            current=output.poll();
            if(current==null) {
                if (isEncoder) return INFO_TRY_AGAIN_LATER;
                throw new AssertionError("decode kept polling after EOS");
            }
            info.offset=current.offset;info.size=current.size;info.presentationTimeUs=current.presentationTimeUs;info.flags=current.flags;
            return current.index;
        }
        ByteBuffer getOutputBuffer(int index) {
            if(current==null)return ByteBuffer.allocate(16);
            ByteBuffer b=ByteBuffer.allocate(current.offset+current.size+8);
            b.position(current.offset);b.limit(current.offset+current.size);
            return b;
        }
        void releaseOutputBuffer(int index,boolean render) {
            expect(!releasedOutputs.contains(index),"double native output release");
            releasedOutputs.add(index);
        }
    }
    static class AudioInput {
        boolean failStart,failRelease;
        int starts,releases;
        public int getSampleRate() { return 1000; }
        public void start(int rate,int channels) { starts++; if(failStart)throw new IllegalStateException("input start"); }
        public void release() { releases++; if(failRelease)throw new IllegalStateException("input release"); }
        public boolean hasRemaining(){return false;}
        public short getNext(){return 0;}
        public float getVolume(){return 1f;}
        public void setLoopingEnabled(boolean enabled){}
        public boolean isLoopingEnabled(){return false;}
        public long getStartTimeUs(){return 0;}
        public long getEndTimeUs(){return 0;}
        public long getDurationUs(){return 0;}
        public int getBitrate(){return 0;}
        public int getChannelCount(){return 2;}
        public void setStartTimeUs(long us){}
        public void setEndTimeUs(long us){}
    }
    static class AudioBufferConverter {
        static boolean failConvert;
        ShortBuffer convert(ShortBuffer b,int rate,int channels,int outRate,int outChannels) {
            if(failConvert) throw new IllegalStateException("convert");
            return ShortBuffer.allocate(b.remaining());
        }
    }
    static class MediaCodecVideoConvertor {
        static class Muxer {
            int finishes;
            boolean failWrite;
            void writeSampleData(int track,ByteBuffer b,MediaCodec.BufferInfo info,boolean ignored) {
                if(failWrite) throw new IllegalStateException("muxer write");
            }
            void finishMovie(){finishes++;}
            long getLastFrameTimestamp(int index,MediaCodec.BufferInfo info){return 0;}
        }
    }
    static class DecoderFeeder {int finishes;void finish(){finishes++;}}
    static class Surface { int releases; boolean failRelease; void release(){releases++;if(failRelease)throw new IllegalStateException();}}
    static long endPresentationTime;
    static boolean cleanup(DecoderFeeder feeder,AudioRecoder audioRecoder,ArrayList<AudioInput> audioInputs,
                           MediaCodec decoder,Surface outputSurface,Surface inputSurface,MediaCodec encoder,
                           MediaExtractor extractor,MediaCodecVideoConvertor.Muxer muxer) {
        boolean error=false;
        int videoTrackIndex=0;
        MediaCodec.BufferInfo info=null;
        // OUTER_CLEANUP
        return error;
    }
    // DECODER
    // RECODER
    // CONVERSIONS
    // GENERAL_INPUT
    // BLANK_INPUT

    static void constructorFailures() throws Exception {
        reset();
        MediaExtractor.failDataSource=true;
        fails(()->new AudioDecoder("invalid"));
        expect(MediaExtractor.last.releases==1 && MediaCodec.last==null,"setDataSource failure leaked extractor");
        reset();MediaCodec.failConfigure=true;
        fails(()->new AudioDecoder("configure failure"));
        expect(MediaExtractor.last.releases==1 && MediaCodec.last.releases==1,"decoder configure failure leaked native resources");

        ArrayList<AudioInput> inputs=new ArrayList<>();
        AudioInput first=new AudioInput(), second=new AudioInput();
        inputs.add(first);inputs.add(second);
        reset();MediaCodec.failStart=true;
        ArrayList<AudioInput> initial=inputs;
        fails(()->new AudioRecoder(initial,20000));
        expect(MediaCodec.last.releases==1 && first.releases==0 && second.releases==0,"ctor start ownership must stay with caller");
        AudioRecoder.releaseInputs(inputs);
        expect(first.releases==1 && second.releases==1,"caller must release all inputs on constructor failure");

        inputs=new ArrayList<>();
        first=new AudioInput();second=new AudioInput();second.failStart=true;
        inputs.add(first);inputs.add(second);
        ArrayList<AudioInput> partial=inputs;
        reset();
        fails(()->new AudioRecoder(partial,20000));
        expect(MediaCodec.last.releases==1 && first.starts==1 && second.starts==1,"partial start encoder leak");
        first.failRelease=true;
        AudioRecoder.releaseInputs(inputs);
        expect(first.releases==1 && second.releases==1,"partial input cleanup cannot skip later input");
    }
    static void decodeDrain() throws Exception {
        reset();
        AudioDecoder d=new AudioDecoder("test");
        d.setStartTimeUs(2500);d.setEndTimeUs(5750);d.start();
        MediaCodec c=MediaCodec.last;
        c.enqueue(1,8,0,0,0);
        c.enqueue(2,8,8,0,0); // 2 stereo frames, wholly before selection
        c.enqueue(3,8,16,2000,MediaCodec.BUFFER_FLAG_END_OF_STREAM); // PTS 2,3,4,5ms
        AudioDecoder.DecodedBufferData result=d.decode();
        expect(result.index==3 && result.offset==12 && result.size==12 && result.presentationTimeUs==3000
            && result.byteBuffer.position()==12 && result.byteBuffer.limit()==24
            && result.flags==MediaCodec.BUFFER_FLAG_END_OF_STREAM && d.isDecodingDone(),"valid EOS clip and metadata");
        expect(c.releasedOutputs.equals(List.of(1,2)),"discarded output released before delivery");
        d.releaseOutputBuffer(result.index);
        expect(d.decode().index==-1 && c.releasedOutputs.equals(List.of(1,2,3)),"nonempty EOS delivered once");
        d.release();d.release();
        expect(c.releases==1 && MediaExtractor.last.releases==1,"decoder idempotence");

        reset();d=new AudioDecoder("test");d.setEndTimeUs(2000);d.start();c=MediaCodec.last;
        c.enqueue(4,8,16,3000,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        expect(d.decode().index==-1 && d.isDecodingDone() && c.releasedOutputs.equals(List.of(4)),"EOS outside end released, not returned");
        d.release();

        reset();d=new AudioDecoder("test");d.setEndTimeUs(0);d.start();
        expect(d.decode().index==-1,"zero interval must not spin");
        d.release();
    }
    static void outputFailureOwnership() throws Exception {
        reset();
        GeneralAudioInput general=new GeneralAudioInput("test");
        MediaCodec decoder=MediaCodec.last;
        decoder.enqueue(5,8,16,0,0);
        AudioBufferConverter.failConvert=true;
        fails(()->general.start(1000,2));
        AudioBufferConverter.failConvert=false;
        expect(decoder.releasedOutputs.equals(List.of(5)),"conversion failure leaked acquired PCM output");
        general.release();

        ArrayList<AudioInput> inputs=new ArrayList<>();inputs.add(new AudioInput());
        AudioRecoder recoder=new AudioRecoder(inputs,20000);
        MediaCodec encoder=MediaCodec.last;
        encoder.enqueue(0,0,4,0,0);
        MediaCodecVideoConvertor.Muxer muxer=new MediaCodecVideoConvertor.Muxer();muxer.failWrite=true;
        fails(()->recoder.step(muxer,0));
        expect(encoder.releasedOutputs.equals(List.of(0)),"muxer write failure leaked acquired encoder output");
        recoder.release();
    }
    static void completeFrames() throws Exception {
        reset();
        GeneralAudioInput empty=new GeneralAudioInput("test");
        empty.setEndTimeUs(0);
        ArrayList<AudioInput> inputs=new ArrayList<>();inputs.add(empty);
        AudioRecoder r=new AudioRecoder(inputs,20000);
        MediaCodec encoder=MediaCodec.last;encoder.availableInput=true;
        MediaCodecVideoConvertor.Muxer muxer=new MediaCodecVideoConvertor.Muxer();
        expect(!empty.hasRemaining(),"empty selection offered a fabricated sample");
        r.step(muxer,0);
        expect(encoder.inputSizes.equals(List.of(0)) && encoder.inputFlags.equals(List.of(MediaCodec.BUFFER_FLAG_END_OF_STREAM)),
            "zero selection queues EOS rather than partial stereo frame");
        r.release();

        reset();
        GeneralAudioInput offset=new GeneralAudioInput("test");offset.setEndTimeUs(0);offset.setStartOffsetUs(1);
        inputs=new ArrayList<>();inputs.add(offset);
        r=new AudioRecoder(inputs,20000);
        encoder=MediaCodec.last;encoder.availableInput=true;
        r.step(muxer,0);r.step(muxer,0);
        expect(encoder.inputSizes.equals(List.of(4,0)),"nonzero sub-frame offset emits exactly one whole silent stereo frame");
        r.release();

        reset();
        GeneralAudioInput oneFrame=new GeneralAudioInput("test");
        MediaCodec decoder=MediaCodec.last;
        decoder.enqueue(9,8,4,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        inputs=new ArrayList<>();inputs.add(oneFrame);inputs.add(new BlankAudioInput(1));
        r=new AudioRecoder(inputs,20000);
        encoder=MediaCodec.last;encoder.availableInput=true;
        r.step(muxer,0);r.step(muxer,0);
        expect(encoder.inputSizes.equals(List.of(4,0)) && decoder.releasedOutputs.equals(List.of(9)),
            "one EOS stereo frame delivered completely, then EOS");
        r.release();
    }
    static void outerOwnership() throws Exception {
        reset();
        ArrayList<AudioInput> inputs=new ArrayList<>();
        AudioInput input=new AudioInput();inputs.add(input);
        AudioRecoder recoder=new AudioRecoder(inputs,20000);
        MediaCodec audioEncoder=MediaCodec.last;
        audioEncoder.failStop=true;
        DecoderFeeder feeder=new DecoderFeeder();
        MediaCodec decoder=new MediaCodec(),encoder=new MediaCodec();
        decoder.failStop=true;encoder.failRelease=true;
        MediaExtractor extractor=new MediaExtractor();extractor.failRelease=true;
        Surface output=new Surface(),in=new Surface();output.failRelease=true;
        MediaCodecVideoConvertor.Muxer muxer=new MediaCodecVideoConvertor.Muxer();
        expect(cleanup(feeder,recoder,null,decoder,output,in,encoder,extractor,muxer),"cleanup exceptions should report conversion failure");
        expect(feeder.finishes==1 && input.releases==1 && audioEncoder.releases==1 && decoder.releases==1
            && encoder.releases==1 && output.releases==1 && in.releases==1 && extractor.releases==1 && muxer.finishes==1,
            "outer cleanup must release every resource despite earlier failures");
        recoder.release();
        expect(input.releases==1 && audioEncoder.releases==1,"recoder release idempotence");
        ArrayList<AudioInput> pending=new ArrayList<>();AudioInput notStarted=new AudioInput();pending.add(notStarted);
        cleanup(null,null,pending,null,null,null,null,null,null);
        expect(notStarted.releases==1,"outer cleanup releases caller-owned pending audio");
    }
    public static void main(String[] args) throws Exception {
        constructorFailures();decodeDrain();outputFailureOwnership();completeFrames();outerOwnership();
        System.out.println("Audio ownership, trim, EOS, outer cleanup: all checks passed");
    }
}
