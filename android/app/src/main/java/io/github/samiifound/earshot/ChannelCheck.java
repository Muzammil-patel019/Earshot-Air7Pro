package io.github.samiifound.earshot;

import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;

/** A short, quiet stereo check. The selected output must actually receive the silent lead-in. */
final class ChannelCheck {
    private static final int RATE = 48000;
    private volatile boolean cancelled;

    void cancel() { cancelled = true; }

    boolean play(AudioDeviceInfo device, boolean right) {
        AudioTrack track = null;
        try {
            AudioFormat format = new AudioFormat.Builder()
                    .setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            track = new AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            if (!track.setPreferredDevice(device) || cancelled) return false;
            track.play();
            short[] block = new short[960]; // 10 ms
            long deadline = SystemClock.elapsedRealtime() + 1500;
            while (!cancelled && !routed(track, device)) {
                if (SystemClock.elapsedRealtime() >= deadline || !write(track, block)) return false;
            }
            // 440 Hz at -36 dBFS with gentle ramps. Never change the user's media volume.
            for (int chunk = 0; chunk < 50; chunk++) {
                if (cancelled || !routed(track, device)) return false;
                for (int i = 0; i < block.length / 2; i++) {
                    int sample = 480 * chunk + i;
                    double ramp = Math.min(1, Math.min(sample, RATE / 2 - sample) / 1440.0);
                    block[2*i + (right ? 1 : 0)] = (short)(512 * ramp * Math.sin(2 * Math.PI * 440 * sample / RATE));
                }
                if (!write(track, block)) return false;
            }
            track.stop();
            return !cancelled;
        } catch (RuntimeException unavailable) {
            return false;
        } finally {
            if (track != null) track.release();
        }
    }

    private static boolean routed(AudioTrack track, AudioDeviceInfo device) {
        AudioDeviceInfo actual = track.getRoutedDevice();
        return actual != null && actual.getId() == device.getId();
    }

    private static boolean write(AudioTrack track, short[] samples) {
        return track.write(samples, 0, samples.length) == samples.length;
    }
}
