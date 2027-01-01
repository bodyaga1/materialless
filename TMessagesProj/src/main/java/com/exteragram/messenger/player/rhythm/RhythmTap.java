/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.exteragram.md at the root of this repository.
 Adapted for materialless; not endorsed by exteraGram.

*/

package com.exteragram.messenger.player.rhythm;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.WeakHashMap;

@OptIn(markerClass = UnstableApi.class)
public final class RhythmTap implements TeeAudioProcessor.AudioBufferSink {

    public static final class State {
        public float bass;
        public float mid;
        public float high;
        public float energy;
        public float rms;
        public float onsetRms;
        public float volume = 1f, speed = 1f;
        public float beat;
        public float bpm;
        public float hat;
        public float intensity = 0.5f;
        public boolean downbeat;
        public int phrases;
        public boolean drop;

        public void clearEvents() {
            beat = hat = onsetRms = 0f;
            downbeat = drop = false;
            phrases = 0;
        }
    }

    private static final int CAPACITY = 512;
    private static final long MAX_EXTRAPOLATION_US = 120_000;
    private static final long DISPLAY_LEAD_US = 40_000;
    private static final long STALE_EVENT_US = 300_000;
    private static final int FLAG_DOWNBEAT = 1;
    private static final int FLAG_PHRASE = 2;
    private static final int FLAG_DROP = 4;

    private static volatile boolean enabled;
    private static final Object SOURCE_LOCK = new Object();
    private static final WeakHashMap<Object, Cursor> orbitConsumers = new WeakHashMap<>();
    private static volatile RhythmTap current;
    private static Object musicSource;
    private static RhythmTap latestTap;
    private final Object source;

    private static final class Cursor {
        RhythmTap tap;
        long sequence, lastTimeUs = C.TIME_UNSET;
        int generation;
        final State levels = new State();
    }

    private long nextSequence;
    private int generation;
    private final Cursor backgroundCursor = new Cursor();

    public RhythmTap(Object source) {
        this.source = source;
        synchronized (SOURCE_LOCK) {
            if (source == musicSource) {
                latestTap = this;
                current = null;
            }
        }
    }

    public static void setMusicSource(Object source) {
        synchronized (SOURCE_LOCK) {
            if (musicSource != source) {
                musicSource = source;
                latestTap = current = null;
            }
        }
    }

    public static void clearMusicSource(Object source) {
        synchronized (SOURCE_LOCK) {
            if (musicSource == source) {
                musicSource = null;
                latestTap = current = null;
            }
        }
    }

    public static void setOrbitConsumer(Object key, boolean active) {
        synchronized (SOURCE_LOCK) {
            if (active) {
                if (!orbitConsumers.containsKey(key)) orbitConsumers.put(key, new Cursor());
            } else {
                orbitConsumers.remove(key);
            }
        }
    }

    private boolean publishIfActive() {
        synchronized (SOURCE_LOCK) {
            if (musicSource != source || latestTap != this || (!enabled && orbitConsumers.isEmpty())) return false;
            current = this;
            return true;
        }
    }

    private final RhythmAnalyzer analyzer = new RhythmAnalyzer(this::onFrame);
    private final long[] frameTime = new long[CAPACITY];
    private final float[] frameBass = new float[CAPACITY];
    private final float[] frameMid = new float[CAPACITY];
    private final float[] frameHigh = new float[CAPACITY];
    private final float[] frameEnergy = new float[CAPACITY];
    private final float[] frameRms = new float[CAPACITY];
    private final float[] frameBeat = new float[CAPACITY];
    private final float[] frameBpm = new float[CAPACITY];
    private final float[] frameHat = new float[CAPACITY];
    private final float[] frameIntensity = new float[CAPACITY];
    private final byte[] frameFlags = new byte[CAPACITY];
    private int head;
    private int count;

    private int sampleRate;
    private int channelCount;
    private int encoding = C.ENCODING_INVALID;
    private boolean analyzerReady;
    private float[] mono = new float[0];
    private volatile long baseTimeUs = C.TIME_UNSET;
    private long consumedFrames;

    private long positionUs = C.TIME_UNSET;
    private long positionAtNs;
    private boolean playing;
    private float speed = 1f, volume = 1f;

    public static void setEnabled(boolean enabled) {
        RhythmTap.enabled = enabled;
    }

    public static RhythmTap getCurrent() {
        synchronized (SOURCE_LOCK) {
            return enabled || !orbitConsumers.isEmpty() ? current : null;
        }
    }

    public AudioProcessor createProcessor() {
        return new TeeAudioProcessor(this);
    }

    public AudioSink wrap(AudioSink sink) {
        return new ForwardingAudioSink(sink) {
            @Override
            public boolean handleBuffer(@NonNull ByteBuffer buffer, long presentationTimeUs, int encodedAccessUnitCount) throws InitializationException, WriteException {
                if (baseTimeUs == C.TIME_UNSET) {
                    baseTimeUs = presentationTimeUs;
                    consumedFrames = 0;
                }
                return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount);
            }

            @Override
            public long getCurrentPositionUs(boolean sourceEnded) {
                final long position = super.getCurrentPositionUs(sourceEnded);
                onPosition(position);
                return position;
            }

            @Override
            public void setPlaybackParameters(@NonNull PlaybackParameters playbackParameters) {
                super.setPlaybackParameters(playbackParameters);
                synchronized (RhythmTap.this) {
                    speed = playbackParameters.speed;
                }
            }

            @Override
            public void setVolume(float volume) {
                super.setVolume(volume);
                synchronized (RhythmTap.this) {
                    RhythmTap.this.volume = Float.isFinite(volume) ? Math.max(0, volume) : 0f;
                }
            }

            @Override
            public void play() {
                super.play();
                setPlaying(true);
            }

            @Override
            public void pause() {
                super.pause();
                setPlaying(false);
            }

            @Override
            public void flush() {
                super.flush();
                clear();
            }

            @Override
            public void reset() {
                super.reset();
                clear();
                synchronized (SOURCE_LOCK) {
                    if (current == RhythmTap.this) current = null;
                }
            }
        };
    }

    @Override
    public void flush(int sampleRateHz, int channelCount, int encoding) {
        this.sampleRate = sampleRateHz;
        this.channelCount = channelCount;
        this.encoding = encoding;
        analyzerReady = false;
        clear();
    }

    @Override
    public void handleBuffer(@NonNull ByteBuffer buffer) {
        final int bytesPerSample = encoding == C.ENCODING_PCM_16BIT ? 2 : encoding == C.ENCODING_PCM_FLOAT ? 4 : 0;
        if (bytesPerSample == 0 || channelCount <= 0 || sampleRate <= 0 || baseTimeUs == C.TIME_UNSET) {
            return;
        }
        final int frames = buffer.remaining() / (bytesPerSample * channelCount);
        if (!publishIfActive()) {
            analyzerReady = false;
            consumedFrames += frames;
            return;
        }
        if (!analyzerReady) {
            analyzer.reset(sampleRate);
            analyzerReady = true;
            clearFrames();
        }
        final ByteBuffer data = buffer.duplicate().order(ByteOrder.nativeOrder());
        final int start = data.position();
        if (mono.length < frames) {
            mono = new float[frames];
        }
        final float scale = 1f / channelCount;
        for (int i = 0; i < frames; i++) {
            float sum = 0;
            for (int c = 0; c < channelCount; c++) {
                final int index = start + (i * channelCount + c) * bytesPerSample;
                sum += bytesPerSample == 2 ? data.getShort(index) / 32768f : data.getFloat(index);
            }
            mono[i] = sum * scale;
        }
        analyzer.process(mono, frames, baseTimeUs + consumedFrames * 1_000_000L / sampleRate);
        consumedFrames += frames;
    }

    private synchronized void onFrame(RhythmAnalyzer.Frame frame) {
        if (count == CAPACITY) {
            head = (head + 1) % CAPACITY;
            count--;
        }
        final int index = (head + count) % CAPACITY;
        frameTime[index] = frame.timeUs;
        frameBass[index] = frame.bass;
        frameMid[index] = frame.mid;
        frameHigh[index] = frame.high;
        frameEnergy[index] = frame.energy;
        frameRms[index] = frame.rms;
        frameBeat[index] = frame.beat;
        frameBpm[index] = frame.bpm;
        frameHat[index] = frame.hat;
        frameIntensity[index] = frame.intensity;
        frameFlags[index] = (byte) ((frame.downbeat ? FLAG_DOWNBEAT : 0) | (frame.phrase ? FLAG_PHRASE : 0) | (frame.drop ? FLAG_DROP : 0));
        count++;
        nextSequence++;
    }

    public synchronized boolean read(State out) {
        return readFrames(backgroundCursor, out, false);
    }

    public boolean readOrbit(Object key, State out) {
        Cursor cursor;
        synchronized (SOURCE_LOCK) {
            cursor = orbitConsumers.get(key);
        }
        synchronized (this) {
            out.clearEvents();
            if (cursor != null && isPlaying()) {
                boolean consumed = readFrames(cursor, out, true);
                if (cursor.lastTimeUs != C.TIME_UNSET && presentationPosition() - cursor.lastTimeUs <= STALE_EVENT_US) {
                    if (!consumed) copyLevels(cursor.levels, out);
                    out.volume = volume;
                    out.speed = speed;
                    return true;
                }
            }
            out.clearEvents();
            out.bass = out.mid = out.high = out.energy = out.bpm = out.rms = 0f;
            out.volume = 0f;
            out.speed = 1f;
            out.intensity = 0.5f;
            if (cursor != null) cursor.lastTimeUs = C.TIME_UNSET;
            return false;
        }
    }

    public synchronized boolean isPlaying() {
        return getCurrent() == this && playing && positionUs != C.TIME_UNSET
                && SystemClock.elapsedRealtimeNanos() - positionAtNs <= 1_000_000_000L;
    }

    private long presentationPosition() {
        long position = positionUs + DISPLAY_LEAD_US;
        if (playing) {
            position += Math.min(MAX_EXTRAPOLATION_US, (long) ((SystemClock.elapsedRealtimeNanos() - positionAtNs) / 1000f * speed));
        }
        return position;
    }

    private static void copyLevels(State from, State out) {
        out.bass = from.bass;
        out.mid = from.mid;
        out.high = from.high;
        out.energy = from.energy;
        out.rms = from.rms;
        out.bpm = from.bpm;
        out.intensity = from.intensity;
    }

    private boolean readFrames(Cursor cursor, State out, boolean orbit) {
        if (positionUs == C.TIME_UNSET) return false;
        long position = presentationPosition();
        long first = nextSequence - count;
        boolean initial = cursor.tap != this || cursor.generation != generation;
        if (initial) {
            cursor.tap = this;
            cursor.generation = generation;
            cursor.sequence = first;
            cursor.lastTimeUs = C.TIME_UNSET;
        }
        cursor.sequence = Math.max(cursor.sequence, first);
        boolean consumed = false;
        while (cursor.sequence < nextSequence) {
            int index = (head + (int)(cursor.sequence - first)) % CAPACITY;
            if (frameTime[index] > position) break;
            out.bass = frameBass[index];
            out.mid = frameMid[index];
            out.high = frameHigh[index];
            out.energy = frameEnergy[index];
            out.rms = frameRms[index];
            out.bpm = frameBpm[index] * speed;
            out.intensity = frameIntensity[index];
            if ((!orbit || !initial) && position - frameTime[index] <= STALE_EVENT_US) {
                out.beat = Math.max(out.beat, frameBeat[index]);
                out.hat = Math.max(out.hat, frameHat[index]);
                int flags = frameFlags[index];
                if (frameBeat[index] > 0f || frameHat[index] > 0f || (flags & FLAG_DROP) != 0) {
                    out.onsetRms = Math.max(out.onsetRms, frameRms[index]);
                }
                out.downbeat |= (flags & FLAG_DOWNBEAT) != 0;
                out.drop |= (flags & FLAG_DROP) != 0;
                if ((flags & FLAG_PHRASE) != 0) out.phrases++;
            }
            cursor.lastTimeUs = frameTime[index];
            cursor.sequence++;
            consumed = true;
        }
        if (consumed && orbit) copyLevels(out, cursor.levels);
        return consumed;
    }

    private synchronized void onPosition(long position) {
        if (position == AudioSink.CURRENT_POSITION_NOT_SET) {
            return;
        }
        positionUs = position;
        positionAtNs = SystemClock.elapsedRealtimeNanos();
    }

    private synchronized void setPlaying(boolean playing) {
        this.playing = playing;
        positionAtNs = SystemClock.elapsedRealtimeNanos();
    }

    private synchronized void clearFrames() {
        head = count = 0;
        generation++;
    }

    private synchronized void clear() {
        clearFrames();
        positionUs = C.TIME_UNSET;
        baseTimeUs = C.TIME_UNSET;
        consumedFrames = 0;
        analyzerReady = false;
    }
}
