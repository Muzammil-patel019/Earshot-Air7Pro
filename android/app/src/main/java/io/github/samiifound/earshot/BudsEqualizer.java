package io.github.samiifound.earshot;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Keeps the equalizer on the earbuds, under the app's own name, so it sounds the same on every
 * device. The methods that take a Link wait for answers, so they are only for jobs on its thread.
 */
final class BudsEqualizer {
    static final String NAME = "EarshotPro";
    static final int OWN_SOUND = 0; // the preset realme calls Pure Raw

    private BudsEqualizer() {}

    /** The buds only know whole decibels. The same rounding as wholeGain in eq.js. */
    static int[] whole(float[] gains) {
        int[] whole = new int[gains.length];
        for (int i = 0; i < gains.length; i++) {
            float gain = Math.max(-Protocol.EQ_LIMIT, Math.min(Protocol.EQ_LIMIT, gains[i]));
            whole[i] = (int) (Math.signum(gain) * Math.floor(Math.abs(gain) + 0.5));
        }
        return whole;
    }

    /** The name of the app's preset that gives this curve on the buds, or "Custom". */
    static String presetOf(int[] gains) {
        for (Map.Entry<String, float[]> preset : Equalizer.PRESETS.entrySet()) {
            if (Arrays.equals(whole(preset.getValue()), gains)) return preset.getKey();
        }
        return "Custom";
    }

    static Protocol.Preset ours(List<Protocol.Preset> presets) {
        if (presets == null) return null;
        for (Protocol.Preset preset : presets) if (preset.name.equals(NAME) && preset.gains.length==6) return preset;
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<Protocol.Preset> cast(Object presets) {
        return (List<Protocol.Preset>) presets;
    }

    private static List<Protocol.Preset> presets(Link link) {
        Protocol.Message answer = link.ask(link.protocol.askPresets(), Protocol.EQ_PRESETS);
        return answer == null ? null : cast(answer.values.get("eqPresets"));
    }

    /** The preset the buds had before ours, or null if ours is in use already. */
    static Integer before(Link link) {
        Protocol.Preset ours = ours(presets(link));
        if (ours != null && ours.selected) return null;
        Protocol.Message answer = link.ask(link.protocol.askEqualizer(), Protocol.EQ);
        return answer == null ? null : (Integer) answer.values.get("eqId");
    }

    /** Sends the curve and checks that the buds now use it. */
    static boolean store(Link link, int[] gains) {
        List<Protocol.Preset> presets = presets(link);
        if (presets == null) return false;
        Protocol.Preset kept = ours(presets);
        if (kept != null && kept.selected && Arrays.equals(kept.gains, gains)) return true;
        if (kept == null) {
            byte[] make = link.protocol.setPreset(null, NAME, gains);
            if (!link.isAccepted(make, Protocol.EQ_PRESET_SET)) return false;
            kept = ours(presets(link));
            if (kept == null) return false;
        }
        byte[] save = link.protocol.setPreset(kept.id, NAME, gains);
        if (!link.isAccepted(save, Protocol.EQ_PRESET_SET)) return false;
        Protocol.Preset now = ours(presets(link));
        return now != null && now.selected && Arrays.equals(now.gains, gains);
    }
}
