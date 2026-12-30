package io.github.samiifound.earshot;

import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.AudioFormat;
import android.os.SystemClock;

/** One foreground session. Route loss or focus loss requires a new user tap. */
final class AmbientPlayer {
    final int scene;
    private final AudioDeviceInfo target;
    private final AudioManager audio;
    private volatile boolean cancelled;
    private volatile int mix;
    void mix(int layer, int percent) { mix = layer * 101 + percent; }


    AmbientPlayer(int scene, AudioDeviceInfo target, AudioManager audio) {
        this.scene = scene;
        this.target = target;
        this.audio = audio;
    }

    void cancel() { cancelled = true; }

    boolean play() {
        AudioTrack track = null;
        AudioFocusRequest focus = null;
        boolean granted = false;
        try {
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN).build();
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change -> { if (change < 0) cancel(); }).build();
            if (cancelled || audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                return false;
            granted = true;
            AudioFormat format = new AudioFormat.Builder().setSampleRate(AmbientNoise.RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
            track = new AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            if (!track.setPreferredDevice(target) || cancelled) return false;
            AmbientNoise noise = new AmbientNoise(scene);
            AmbientNoise layer = null;
            int activeLayer = 0;
            short[] second = new short[AmbientNoise.RATE / 100];
            double blend = 0;
            short[] block = new short[AmbientNoise.RATE / 100];
            long deadline = SystemClock.elapsedRealtime() + 1500;
            boolean routed = false;
            track.play();
            while (!cancelled && audio.getMode() == AudioManager.MODE_NORMAL) {
                AudioDeviceInfo actual = track.getRoutedDevice();
                if (actual != null && actual.getId() == target.getId()) {
                    routed = true;
                    noise.fill(block);
                    int setting = mix;
                    if (activeLayer != setting / 101) {
                        activeLayer = setting / 101;
                        layer = activeLayer == 0 ? null : new AmbientNoise(activeLayer);
                        blend = 0;
                    }
                    if (layer != null) {
                        layer.fill(second);
                        blend += .08 * (setting % 101 / 100.0 - blend);
                        for (int i=0; i<block.length; i++)
                            block[i]=(short)(block[i]*(1-blend)+second[i]*blend);
                    }
                } else if (routed || SystemClock.elapsedRealtime() >= deadline) {
                    return false;
                } // silent lead-in until the selected output is confirmed
                if (cancelled || track.write(block, 0, block.length) != block.length) return false;
            }
            return cancelled;
        } catch (RuntimeException unavailable) {
            return false;
        } finally {
            if (track != null) track.release();
            if (granted) audio.abandonAudioFocusRequest(focus);
        }
    }
}
