package io.github.samiifound.earshot;

import java.util.Random;

/** Quiet, continuous filtered noise. No recording, network or volume changes. */
final class AmbientNoise {
    static final int RATE = 24000;
    private final Random random = new Random();
    private final int scene;
    private long frames;
    private double low, mid, slow;

    AmbientNoise(int scene) {
        if (scene < 1 || scene > 5) throw new IllegalArgumentException();
        this.scene = scene;
    }

    void fill(short[] samples) {
        double t = frames / (double) RATE;
        double tide = .54 + .29 * Math.sin(.78 * t) + .13 * Math.sin(1.37 * t);
        for (int i = 0; i < samples.length; i++) {
            double white = 2 * random.nextDouble() - 1;
            mid += .44 * (white - mid);
            low += .075 * (white - low);
            slow += .018 * (white - slow);
            double sound;
            switch (scene) {
                case 1: sound = (mid - low + .22 * white) * 1250; break; // rain
                case 2: sound = (low + .19 * mid) * tide * 3100; break; // surf
                case 4: sound = (mid - slow) * (0.75 + .2 * Math.sin(t * .37)) * 1300; break; // waterfall
                case 5: sound = (slow + low * .45) * (.68 + .28 * Math.sin(t*.49)) * 3450; break; // wind
                default: sound = (slow + .25 * low) * 3850; // deep noise
            }
            double fade = Math.min(1, frames++ / (RATE * .65));
            samples[i] = (short) (Math.max(-2100, Math.min(2100, sound)) * fade);
        }
    }
}
