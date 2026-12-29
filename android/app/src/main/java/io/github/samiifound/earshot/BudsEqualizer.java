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

    static List<Protocol.Preset> presets(Link link) {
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

    static int nextId(Models model, List<Protocol.Preset> presets) {
        int next = model.firstCustom();
        for (Protocol.Preset preset : presets) next = Math.max(next, preset.id + 1);
        return next;
    }

    static Protocol.Preset find(List<Protocol.Preset> presets, int id) {
        for (Protocol.Preset preset : presets) if (preset.id == id) return preset;
        return null;
    }

    /** Recheck the displayed entry before changing it, then verify the new device list. */
    static boolean edit(Link link, String operation, Protocol.Preset shown, String name, int[] gains) {
        Protocol p = link.protocol;
        List<Protocol.Preset> before = presets(link);
        if (before == null || !p.model.customEq()) return false;
        boolean add = operation.equals("add");
        boolean delete = operation.equals("delete");
        int id = add ? nextId(p.model, before) : shown.id;
        if (id < p.model.firstCustom() || id > 254) return false;
        if (!add) {
            Protocol.Preset live = find(before, id);
            if (live == null || !live.compatible(p.model) || !live.name.equals(shown.name)
                    || !Arrays.equals(live.gains, shown.gains) || (delete && live.selected)) return false;
        }
        if (!delete) for (Protocol.Preset other : before) {
            if (other.id != id && name.equalsIgnoreCase(other.name)) return false;
        }
        byte[] request = delete ? p.deletePreset(id) : p.setPreset(id, name, gains, add);
        Protocol.Message ack = link.ask(request, Protocol.EQ_PRESET_SET);
        if (ack != null && ack.isRefusal()) return false;
        List<Protocol.Preset> after = presets(link);
        if (after == null) return false;
        Protocol.Preset result = find(after, id);
        if (delete) return result == null;
        return result != null && result.name.equals(name) && Arrays.equals(gains, result.gains)
                && result.compatible(p.model) && (operation.equals("rename") || result.selected);
    }

    static boolean restore(Link link, int id) {
        Protocol p = link.protocol;
        if (id < p.model.firstCustom())
            return link.isAccepted(p.selectEqualizer(id), Protocol.EQ_SELECTED);
        List<Protocol.Preset> entries = presets(link);
        if (entries == null) return false;
        Protocol.Preset previous = find(entries, id);
        if (previous == null) // the saved slot was removed on another device
            return link.isAccepted(p.selectEqualizer(OWN_SOUND), Protocol.EQ_SELECTED);
        return previous.compatible(p.model) && !NAME.equals(previous.name)
                && edit(link, "select", previous, previous.name, previous.gains);
    }

    /** Sends the curve and checks that the buds now use it. */
    static boolean store(Link link, int[] gains) {
        List<Protocol.Preset> presets = presets(link);
        if (presets == null) return false;
        Protocol.Preset kept = ours(presets);
        if (kept != null && !kept.compatible(link.protocol.model)) return false;
        if (kept != null && kept.selected && Arrays.equals(kept.gains, gains)) return true;
        if (kept == null) {
            byte[] make = link.protocol.setPreset(nextId(link.protocol.model, presets), NAME, gains, true);
            if (!link.isAccepted(make, Protocol.EQ_PRESET_SET)) return false;
            kept = ours(presets(link));
            if (kept == null) return false;
        }
        byte[] save = link.protocol.setPreset(kept.id, NAME, gains, false);
        if (!link.isAccepted(save, Protocol.EQ_PRESET_SET)) return false;
        Protocol.Preset now = ours(presets(link));
        return now != null && now.selected && Arrays.equals(now.gains, gains);
    }
}
