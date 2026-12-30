package io.github.samiifound.earshot;

import android.media.audiofx.DynamicsProcessing;
import android.util.Log;
import java.util.LinkedHashMap;
import java.util.Map;

/** Applies the curves to everything the phone plays, while the earbuds are connected. */
final class Equalizer {
    static final int[] POINTS_HZ = Protocol.EQ_HZ.clone();
    static final int[] TRIM_HZ = {31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final int[] HEARING_HZ = {250, 500, 1000, 2000, 4000, 8000};
    static final Map<String, float[]> PRESETS = new LinkedHashMap<>(); // as EQ_PRESETS in state.js

    static {
        PRESETS.put("Balanced", new float[] {0, 0, 0, 0, 0, 0});
        PRESETS.put("Bass Boost", new float[] {4.5f, 3, 0.5f, 0, 0.5f, 1});
        PRESETS.put("Serenade", new float[] {-1, 1, 3, 3.5f, 2, 0.5f});
        PRESETS.put("Clear Vocals", new float[] {-2, -0.5f, 2.5f, 4, 2.5f, 1});
    }

    private static final int BANDS = 32;
    private static final int CHANNELS = 2;
    private static final int ALL_AUDIO = 0;

    private DynamicsProcessing effect;
    private boolean refused;
    private boolean fading;

    /**
     * hearing has the gains for the left and the right ear, or is null. Returns "off", "on", or
     * "refused" if this phone doesn't allow it.
     */
    String apply(float[] gains, float[] trim, float[][] hearing, boolean active, int attenuation) {
        boolean flat = hearing == null && attenuation == 0;
        for (float gain : gains) flat &= gain == 0;
        if (trim != null) for (float gain : trim) flat &= gain == 0;
        if (flat || !active) {
            release();
            return refused ? "refused" : "off";
        }
        try {
            if (effect == null || !effect.hasControl()) {
                release();
                effect = create();
            }
            for (int band = 0; band < BANDS; band++) {
                float top = edge(band + 1);
                float middle = (float) Math.sqrt(edge(band) * top);
                float gain = gainAt(POINTS_HZ, gains, middle);
                if (trim != null) gain = Math.max(-6, Math.min(6, gain + gainAt(TRIM_HZ, trim, middle)));
                for (int ear = 0; ear < CHANNELS; ear++) {
                    float extra = hearing == null ? 0 : gainAt(HEARING_HZ, hearing[ear], middle);
                    effect.setPreEqBandByChannelIndex(
                            ear, band, new DynamicsProcessing.EqBand(true, top, gain + extra));
                }
            }
            if (attenuation > 0 || fading) {
                effect.setInputGainAllChannelsTo(-Math.min(30, Math.max(0, attenuation)));
                fading = attenuation > 0;
            }
            effect.setEnabled(true);
            refused = !effect.getEnabled();
        } catch (RuntimeException e) { // each maker decides what apps may do here
            Log.w("Earshot", "This phone refused the equalizer", e);
            release();
            refused = true;
        }
        return refused ? "refused" : "on";
    }

    private static DynamicsProcessing create() {
        DynamicsProcessing.Config config = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                CHANNELS, true, BANDS, false, 0, false, 0, true).build();
        DynamicsProcessing created = new DynamicsProcessing(0, ALL_AUDIO, config);
        // Boosted sound would distort at full volume, so peaks are held just below it.
        created.setLimiterAllChannelsTo(
                new DynamicsProcessing.Limiter(true, true, 0, 1, 60, 10, -1, 0));
        return created;
    }

    private void release() {
        if (effect == null) return;
        effect.release();
        effect = null;
        fading = false;
    }

    /** Bands are spread evenly by ear, from 20 Hz to 20 kHz. */
    static float edge(int band) {
        return (float) (20 * Math.pow(1000, band / (double) BANDS));
    }

    /** The curve between the points, straight on a scale where every octave is as wide. */
    static float gainAt(int[] points, float[] gains, float hz) {
        if (hz <= points[0]) return gains[0];
        for (int i = 1; i < points.length; i++) {
            if (hz > points[i]) continue;
            double from = Math.log(points[i - 1]);
            double share = (Math.log(hz) - from) / (Math.log(points[i]) - from);
            return (float) (gains[i - 1] + (gains[i] - gains[i - 1]) * share);
        }
        return gains[gains.length - 1];
    }
}
