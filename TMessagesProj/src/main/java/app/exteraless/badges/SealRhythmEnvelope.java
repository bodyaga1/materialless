package app.exteraless.badges;

import com.exteragram.messenger.player.rhythm.RhythmTap;

/** Bounded, real-PCM beat envelope shared by both profile seal renderers. */
final class SealRhythmEnvelope {
    private float accent, pulse, bass, energy;

    void reset() {
        accent = pulse = bass = energy = 0f;
    }

    void advance(boolean playing, RhythmTap.State state, float streamGain, double dt) {
        float gain = unit(streamGain) * unit(state.volume);
        if (!playing || gain <= 0f) {
            reset();
            return;
        }

        // Relative spectral levels are useful for timbre, but alone they make
        // a quiet track look just as loud as a loud one. Keep absolute PCM RMS
        // (after playback and media stream volume) in the amplitude calculation.
        float loud = loudness(state.rms, gain);
        float onsetLoud = loudness(Math.max(state.rms, state.onsetRms), gain);
        float event = unit(.98f * unit(state.beat) + .28f * unit(state.hat)
                + (state.downbeat ? .1f : 0f) + (state.drop ? .16f : 0f)) * onsetLoud;

        // The analyzer timestamps detected events at the audible position.
        // Adjust the tail to actual BPM (already playback-speed adjusted);
        // don't synthesize a periodic beat when the PCM contains none.
        double speed = Float.isFinite(state.speed) && state.speed > 0f ? state.speed : 1f;
        double period = Float.isFinite(state.bpm) && state.bpm > 0f ? 60.0 / state.bpm : .5 / speed;
        double release = Math.max(.065, Math.min(.20, .28 * period));
        dt = Math.max(0, Math.min(dt, .064));
        accent = Math.max(event, accent * (float) Math.exp(-dt / release));
        bass = unit(state.bass) * loud;
        energy = unit(state.energy) * loud;
        float target = unit(.07f * loud + .14f * bass + .10f * energy + 1.05f * accent);
        // A kick should crescendo within one or two display frames, followed
        // by a softer tail. Smoothing is time-based, not frame-rate based.
        pulse += (target - pulse) * (float) (1 - Math.exp(-dt / (target > pulse ? .018 : .045)));
        if (pulse < .0005f && target < .0005f) pulse = 0f;
    }

    private static float loudness(float rms, float gain) {
        if (!Float.isFinite(rms)) return 0f;
        // A perceptual square root makes quieter musical passages still
        // visible, yet actual silence and mute produce no motion.
        return (float) Math.sqrt(unit((rms * gain - .0015f) / .24f));
    }

    private static float unit(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
    }

    float pulse() { return pulse; }
    float bass() { return bass; }
    float energy() { return energy; }
}
