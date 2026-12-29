package io.github.samiifound.earshot;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Bluetooth messages of realme, OPPO and OnePlus earbuds (OPOv1, as used by HeyMelody).
 *
 * <p>A message: AA | length | 00 00 | command (2) | sequence | payload length (2) | payload. Numbers
 * are little-endian. The length counts everything after itself.
 */
final class Protocol {
    static final int SYNC = 0xAA;

    volatile Models model = Models.OTHER;
    static final int PRO_ID = 0x064C12;
    static final int ASK_PRODUCT = 0x0103, PRODUCT = 0x8103;
    static final int SUBSCRIBE = 0x0205, FEATURE_EVENT = 0x0503;
    static final int FIT = 0x0405, FIT_ACK = 0x8405;
    static final int HELLO = 0x0100;
    static final int ASK_FIRMWARE = 0x0105;
    static final int ASK_BATTERY = 0x0106;
    static final int ASK_GESTURES = 0x0108;
    static final int ASK_WORN = 0x0109;
    static final int ASK_COLOR = 0x010B;
    static final int ASK_NOISE = 0x010C;
    static final int ASK_FEATURES = 0x010D;
    static final int ASK_EQ = 0x010F;
    static final int ASK_VOLUME_ENHANCER = 0x0110;
    static final int ASK_DEVICES = 0x0112;
    static final int ASK_EQ_PRESETS = 0x0122;
    static final int RING = 0x0400;
    static final int SET_GESTURE = 0x0401;
    static final int SET_FEATURE = 0x0403;
    static final int SET_NOISE = 0x0404;
    static final int SELECT_EQ = 0x0406;
    static final int SET_VOLUME_ENHANCER = 0x0407;
    static final int DEVICE_ACTION = 0x040B;
    static final int SET_EQ_PRESET = 0x0418;
    static final int AUTH = 0x8500;

    static final int NEWS = 0x0204; // sent by the buds on their own when something changes
    static final int EQ_CHANGED = 0x0504;
    static final int ABILITIES = 0x8100;
    static final int FIRMWARE = 0x8105;
    static final int BATTERY = 0x8106;
    static final int GESTURES = 0x8108;
    static final int WORN = 0x8109;
    static final int COLOR = 0x810B;
    static final int NOISE = 0x810C;
    static final int FEATURES = 0x810D;
    static final int EQ = 0x810F;
    static final int VOLUME_ENHANCER = 0x8110;
    static final int DEVICES = 0x8112;
    static final int EQ_PRESETS = 0x8122;
    static final int RING_SET = 0x8400;
    static final int GESTURE_SET = 0x8401;
    static final int NOISE_SET = 0x8404;
    static final int EQ_SELECTED = 0x8406;
    static final int EQ_PRESET_SET = 0x8418;

    // The buds answer the greeting with a row of bits, one for each group of commands they know.
    private static final int[] CAN_RING = {5};
    private static final int[] CAN_EQ = {10, 34};
    static final int[] EQ_HZ = {50, 250, 1000, 4000, 8000, 16000};
    static final int EQ_LIMIT = 6;

    static final int CYCLE_ALL = 0x0B; // off 1, transparency 2, noise cancelling 8
    static final List<String> SIDES = Arrays.asList("left", "right");
    static final List<String> TOUCHES = Arrays.asList("double", "triple", "hold");

    /** Noise modes by their code, named as the pages know them. */
    static final Map<Integer, String> MODES = new LinkedHashMap<>();

    /** Switches by their code, named as the pages know them. */
    static final Map<Integer, String> SWITCHES = new LinkedHashMap<>();

    static {
        MODES.put(0x01, "OFF");
        MODES.put(0x02, "TRANSPARENCY");
        MODES.put(0x04, "ANC_MILD");
        MODES.put(0x08, "ANC_MAX");
        MODES.put(0x10, "ANC_MODERATE");
        MODES.put(0x20, "ANC_SMART");

        SWITCHES.put(0x04, "inEar");
        SWITCHES.put(0x06, "gameMode");
        SWITCHES.put(0x08, "autoAnswer");
        SWITCHES.put(0x09, "voiceEnhancement");
        SWITCHES.put(0x11, "dualEnabled");
        SWITCHES.put(0x18, "hiRes");
        SWITCHES.put(0x1A, "windNoise");
        SWITCHES.put(0x1B, "spatialAudio");
        SWITCHES.put(0x1D, "dynamicBass");
        SWITCHES.put(0x26, "findPhone");
    }

    private static final byte[] AUTH_TOKEN = bytes(0x00, 0xB5, 0x50, 0xA0, 0x69); // same for all
    private static final int TOUCH_AREA = 0x01;
    /** One message from the buds. Values the app understands are in {@code values}. */
    static final class Message {
        final int command, sequence;
        final byte[] payload;
        final Map<String, Object> values = new LinkedHashMap<>();

        boolean matches(int expectedCommand, int expectedSequence) {
            return command == expectedCommand && sequence != 255 && sequence == expectedSequence;
        }

        Message(int command, int sequence, byte[] payload) {
            this.sequence = sequence;
            this.command = command;
            this.payload = payload;
        }

        boolean isRefusal() {
            return payload.length > 0 && payload[0] != 0;
        }
    }

    /** An equalizer preset saved on the buds. */
    static final class Preset {
        int id;
        boolean selected;
        String name;
        int[] gains, frequencies;

        boolean compatible(Models model) {
            if (!model.customEq() || gains.length != EQ_HZ.length) return false;
            for (int i = 0; i < gains.length; i++) {
                if (frequencies[i] != model.hz(i) || Math.abs(gains[i]) > EQ_LIMIT) return false;
            }
            return true;
        }
    }

    /** Another phone or computer the buds are paired with. */
    static final class Device {
        String name;
        String address;
        String code; // the address in the order the buds sent it
        boolean connected;
        boolean isThisDevice;
        boolean isPlaying;
    }

    private int sequence;

    static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) out[i] = (byte) values[i];
        return out;
    }

    static int keyOf(Map<Integer, String> names, String name) {
        for (Map.Entry<Integer, String> entry : names.entrySet()) {
            if (entry.getValue().equals(name)) return entry.getKey();
        }
        throw new IllegalArgumentException(name);
    }

    // Messages to the buds

    synchronized byte[] build(int command, byte... payload) {
        if (payload.length > 248) throw new IllegalArgumentException("OPO payload too long");
        sequence = sequence % 250 + 1; // 0xff is reserved for events
        int size = payload.length;
        byte[] out = new byte[9 + size];
        byte[] head = bytes(SYNC, 7 + size, 0, 0, command, command >> 8, sequence, size, size >> 8);
        System.arraycopy(head, 0, out, 0, 9);
        System.arraycopy(payload, 0, out, 9, size);
        return out;
    }

    static boolean proName(String name) {
        if (name == null) return false;
        String compact = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return compact.contains("realmebudsair7pro") || compact.startsWith("budsair7pro")
                || compact.equals("rma2407");
    }

    static boolean allowed(byte[] frame, boolean verified) {
        if (frame == null || frame.length < 9 || (frame[0] & 255) != SYNC) return false;
        return verified || frame[5] == 1 || (frame[5] == (byte)0x85 && frame[4] == 0);
    }

    byte[] subscribe() {
        return build(SUBSCRIBE, bytes(12, 1, 2, 3, 4, 5, 6, 13, 14, 15, 16, 0xf1, 0xf2));
    }

    byte[] spatialType(boolean on) { return build(0x041E, bytes(on ? 1 : 0)); }

    byte[] fit(boolean start) {
        return build(FIT, bytes(start ? 1 : 0));
    }

    byte[] hello() {
        return build(HELLO);
    }

    byte[] auth() {
        return build(AUTH, AUTH_TOKEN);
    }

    byte[] askBattery() {
        return build(ASK_BATTERY);
    }

    byte[] askFirmware() {
        return build(ASK_FIRMWARE);
    }

    byte[] askColor() {
        return build(ASK_COLOR);
    }

    byte[] askNoise() {
        return build(ASK_NOISE, bytes(0x01, 0x01));
    }

    byte[] askNoiseCycle() {
        return build(ASK_NOISE, bytes(0x02, 0x01));
    }

    byte[] askGestures() {
        return build(ASK_GESTURES, bytes(2, 1, 2)); // query both sides
    }

    byte[] askFeatures() {
        return askRemainingFeatures(java.util.Collections.emptyMap());
    }

    // A partial reply is not proof that the omitted switches are disabled.
    byte[] askRemainingFeatures(Map<String, Object> reported) {
        byte[] payload = new byte[SWITCHES.size() + 1];
        int at = 1;
        for (Map.Entry<Integer, String> entry : SWITCHES.entrySet()) {
            if (model.supports(entry.getValue()) && !reported.containsKey(entry.getValue()))
                payload[at++] = entry.getKey().byteValue();
        }
        payload[0] = (byte) (at - 1);
        return build(ASK_FEATURES, Arrays.copyOf(payload, at));
    }

    byte[] setBassLevel(int level) {
        if (Math.abs((long) level) > 5) throw new IllegalArgumentException("Bass level");
        return build(0x041B, bytes(-5, 5, level));
    }

    byte[] askVolumeEnhancer() {
        return build(ASK_VOLUME_ENHANCER);
    }

    byte[] askDevices() {
        return build(ASK_DEVICES);
    }

    byte[] setNoise(String mode) {
        return build(SET_NOISE, bytes(0x01, 0x01, model.modeCode(mode)));
    }

    byte[] setNoiseCycle(int mask) {
        return build(SET_NOISE, bytes(0x02, 0x01, mask & CYCLE_ALL));
    }

    byte[] setGesture(String side, String touch, int action) {
        int sideCode = SIDES.indexOf(side) + 1;
        int touchCode = TOUCHES.indexOf(touch) + 2;
        if (sideCode == 0 || touchCode == 1) throw new IllegalArgumentException(side + ":" + touch);
        return build(SET_GESTURE, bytes(0x01, sideCode, TOUCH_AREA, touchCode, action));
    }

    byte[] setSwitch(String name, boolean on) {
        if (model == Models.AIR7_PRO && name.equals("volumeEnhancer"))
            return build(SET_FEATURE, bytes(9, on ? 1 : 0));
        if (name.equals("volumeEnhancer")) return build(SET_VOLUME_ENHANCER, bytes(on ? 1 : 0));
        return build(SET_FEATURE, bytes(keyOf(SWITCHES, name), on ? 1 : 0));
    }

    /** action: 0 disconnects, 1 connects, 2 forgets. */
    byte[] deviceAction(String code, int action) {
        byte[] payload = new byte[8];
        payload[0] = 0x01;
        for (int i = 0; i < 6; i++) {
            payload[i + 1] = (byte) Integer.parseInt(code.substring(i * 2, i * 2 + 2), 16);
        }
        payload[7] = (byte) action;
        return build(DEVICE_ACTION, payload);
    }

    byte[] askWorn() {
        return build(ASK_WORN);
    }

    byte[] ring(boolean on) {
        return build(RING, bytes(on ? 1 : 0));
    }

    byte[] askEqualizer() {
        return build(ASK_EQ);
    }

    byte[] askPresets() {
        return build(ASK_EQ_PRESETS);
    }

    byte[] selectEqualizer(int id) {
        return build(SELECT_EQ, bytes(id));
    }

    byte[] deletePreset(int id) {
        return build(SET_EQ_PRESET, bytes(3, -EQ_LIMIT, EQ_LIMIT, id, 0));
    }

    /** Saves and selects a preset, or makes a new one if there is no id yet. */
    byte[] setPreset(int id, String name, int[] gains, boolean add) {
        byte[] text = name.getBytes(StandardCharsets.UTF_8);
        if (id < model.firstCustom() || id > 254 || text.length == 0 || text.length > 64
                || gains.length != EQ_HZ.length) throw new IllegalArgumentException("Invalid preset");
        for (int gain : gains) if (gain < -EQ_LIMIT || gain > EQ_LIMIT) throw new IllegalArgumentException("Gain");
        byte[] payload = new byte[6 + text.length + gains.length * 3];
        byte[] head = bytes(add ? 1 : 2, -EQ_LIMIT, EQ_LIMIT, id, text.length);
        System.arraycopy(head, 0, payload, 0, 5);
        System.arraycopy(text, 0, payload, 5, text.length);
        int at = 5 + text.length;
        payload[at++] = (byte) gains.length;
        for (int i = 0; i < gains.length; i++) {
            payload[at++] = (byte) model.hz(i);
            payload[at++] = (byte) (model.hz(i) >> 8);
            payload[at++] = (byte) gains[i];
        }
        return build(SET_EQ_PRESET, payload);
    }

    // Messages from the buds

    /** Collects bytes as they arrive and hands out the messages that are complete. */
    static final class Reader {
        private byte[] pending = new byte[0];

        List<Message> add(byte[] received, int count) {
            byte[] data = Arrays.copyOf(pending, pending.length + count);
            System.arraycopy(received, 0, data, pending.length, count);
            List<Message> messages = new ArrayList<>();
            int start = 0;
            while (start < data.length) {
                if ((data[start] & 0xFF) != SYNC) {
                    start++;
                    continue;
                }
                // BudsLink uses an unsigned octet even for long preset lists.
                // Also accept Earshot's older variable-length form when the inner
                // payload size agrees. Reject bad headers before buffering a body.
                if (data.length - start < 9) break;
                int at = start + 2;
                int length = at(data, start + 1);
                if (length >= 128 && !validHeader(data, at, length)) {
                    int high = at(data, at++);
                    if (high == 0 || high >= 128) { start++; continue; }
                    if (data.length - at < 7) break;
                    length = (length & 127) | (high << 7);
                }
                if (!validHeader(data, at, length)) { start++; continue; }
                if (at + length > data.length) break;
                messages.add(decode(data, at, length));
                start = at + length;
            }
            pending = Arrays.copyOfRange(data, start, data.length);
            return messages;
        }
    }

    private static boolean validHeader(byte[] data, int offset, int length) {
        return length >= 7 && data[offset] == 0 && data[offset+1] == 0
                && (at(data,offset+5) | at(data,offset+6) << 8) == length - 7;
    }

    private static int at(byte[] data, int index) {
        return data[index] & 0xFF;
    }

    private static byte[] from(byte[] data, int start) {
        return Arrays.copyOfRange(data, Math.min(start, data.length), data.length);
    }

    private static Message decode(byte[] data, int start, int length) {
        int command = at(data, start + 2) | at(data, start + 3) << 8;
        int size = Math.min(at(data, start + 5) | at(data, start + 6) << 8, length - 7);
        byte[] payload = Arrays.copyOfRange(data, start + 7, start + 7 + size);
        Message message = new Message(command, at(data, start + 4), payload);
        Map<String, Object> values = message.values;

        if (command == PRODUCT && size >= 4 && payload[0] == 0) {
            values.put("productId", at(payload, 1) | (at(payload, 2) << 8) | (at(payload, 3) << 16));
        } else if (command == FEATURE_EVENT && size > 0) {
            decodeSwitches(payload, 0, values);
        } else if (command == NEWS) {
            decodeNews(payload, values);
        } else if (command == BATTERY && size >= 2 && payload[0] == 0) {
            decodeBattery(from(payload, 1), values);
        } else if (command == EQ_CHANGED && size > 0) {
            values.put("eqChanged", true);
            values.put("eqId", at(payload, size > 1 && payload[0] == 0 ? 1 : 0));
        } else if (command == 0x0506 && size > 0) {
            decodePresets(from(payload, 1), at(payload, 0), values);
        } else if (command == 0x0512 && size > 0) {
            values.put("devices", decodeDevices(payload));
        } else if (command == 0x0501) {
            values.put("refreshGestures", true);
        } else if (command == 0x050E || command == 0x0513 || command == 0x0516 || command == 0x840B) {
            values.put("refreshDevices", true);
        } else if (command == 0x0508 || command == 0x8124) {
            int offset = size == 4 && payload[0] == 0 ? 1 : 0;
            if (size == offset + 3 && payload[offset] == -5 && payload[offset+1] == 5
                    && Math.abs(payload[offset+2]) <= 5) values.put("bassLevel", (int) payload[offset+2]);
        } else if (command == WORN && size >= 2 && payload[0] == 0) {
            decodeWear(payload, values, false);
        } else if (payload.length < 2 || payload[0] != 0) {
            return message; // the answers below start with a status
        } else if (command == ABILITIES) {
            values.put("canRing", hasBits(payload, CAN_RING));
            values.put("canEq", hasBits(payload, CAN_EQ));
        } else if (command == EQ) {
            values.put("eqId", at(payload, 1));
        } else if (command == EQ_PRESETS) {
            decodePresets(from(payload, 2), at(payload, 1), values);
        } else if (command == FIRMWARE) {
            values.put("firmware", decodeFirmware(payload));
        } else if (command == COLOR) {
            values.put("colorId", at(payload, 1));
        } else if (command == NOISE) {
            if (payload.length >= 4 && payload[3] != 0) decodeNoise(at(payload, 1), at(payload, 3), values);
        } else if (command == GESTURES) {
            decodeGestures(from(payload, 2), at(payload, 1), values);
        } else if (command == FEATURES) {
            decodeSwitches(payload, 1, values);
        } else if (command == VOLUME_ENHANCER) {
            values.put("volumeEnhancer", payload[1] != 0);
        } else if (command == DEVICES) {
            values.put("devices", decodeDevices(from(payload, 1)));
        }
        return message;
    }

    // Both OPO notification and response layouts put the mode at offset 3.
    void applyModel(Message msg) {
        byte[] p = msg.payload;
        if (p.length < 3 || p[1] != 1) return;
        if (!((msg.command == NOISE && p[0] == 0) || (msg.command == NEWS && p[0] == 3))) return;
        int lo = at(p,p.length >= 4 ? 3 : 2);
        String mode = model.noise(lo,p.length >= 5 ? at(p,4) : 0);
        if (mode != null) msg.values.put("ancMode",mode);
        else msg.values.remove("ancMode");
    }

    private static boolean hasBits(byte[] payload, int[] bits) {
        for (int bit : bits) {
            int place = 1 + bit / 8;
            if (place >= payload.length || (payload[place] >> bit % 8 & 1) == 0) return false;
        }
        return true;
    }

    /** For each: selected, lowest, highest, id, name length, name, count, then the bands. */
    private static void decodePresets(byte[] data, int count, Map<String, Object> values) {
        List<Preset> presets = new ArrayList<>();
        int at = 0;
        for (int i = 0; i < count && at + 5 <= data.length; i++) {
            int nameEnd = at + 5 + at(data, at + 4);
            if (nameEnd >= data.length) break;
            int bands = nameEnd + 1;
            int end = bands + at(data, nameEnd) * 3;
            if (end > data.length) break;
            Preset preset = new Preset();
            preset.id = at(data, at + 3);
            preset.selected = data[at] == 1;
            preset.name = new String(data, at + 5, nameEnd - at - 5, StandardCharsets.UTF_8).trim();
            preset.gains = new int[(end - bands) / 3];
            preset.frequencies = new int[preset.gains.length];
            for (int b = 0; b < preset.gains.length; b++) {
                int pos = bands + b * 3;
                preset.frequencies[b] = at(data, pos) | at(data, pos + 1) << 8;
                preset.gains[b] = data[pos + 2];
            }
            presets.add(preset);
            at = end;
        }
        if (presets.size() == count && at == data.length) values.put("eqPresets", presets);
    }

    private static void decodeSwitches(byte[] p, int offset, Map<String, Object> values) {
        int count = at(p, offset);
        for (int i = offset + 1; count-- > 0 && i + 1 < p.length; i += 2) {
            String key = SWITCHES.get(at(p, i));
            if (key != null && (p[i+1] == 0 || p[i+1] == 1)) values.put(key, p[i+1] == 1);
        }
    }

    // Canonical seal result: 1 both good, 2 left poor, 3 right poor, 4 both poor.
    static int seal(byte[] report) {
        if (report.length == 1) return report[0] >= 1 && report[0] <= 4 ? report[0] : 0;
        if (report.length == 4 && report[0] == 1 && report[2] == 2)
            return 1 + (report[1] == 1 ? 0 : 1) + (report[3] == 1 ? 0 : 2);
        if (report.length == 2)
            return 1 + (report[0] == 1 ? 0 : 1) + (report[1] == 1 ? 0 : 2);
        return 0;
    }

    private static void decodeWear(byte[] payload, Map<String, Object> values, boolean event) {
        int count = at(payload, 1);
        if (count < 1 || count > 2 || payload.length < 2 + 2 * count) return;
        for (int i = 2; i < 2 + 2 * count; i += 2) {
            int side = payload[i], state = payload[i + 1];
            if (side != 1 && side != 2) continue;
            if (state != 0 && state != 3) continue;
            values.put(side == 1 ? "wornLeft" : "wornRight", state == 3);
            if (event && state == 0) values.put("fitInterrupted", true);
        }
        Object left = values.get("wornLeft"), right = values.get("wornRight");
        if (Boolean.TRUE.equals(left) || Boolean.TRUE.equals(right)) values.put("worn", true);
        else if (left != null && right != null) values.put("worn", false);
    }

    private static void decodeNews(byte[] payload, Map<String, Object> values) {
        int kind = payload.length > 0 ? at(payload, 0) : 0;
        if (kind == 0x01 && payload.length >= 3) {
            decodeBattery(from(payload, 1), values);
        } else if (kind == 0x03 && payload.length >= 4) {
            decodeNoise(at(payload, 1), at(payload, 3), values);
        } else if (kind == 0x04 && payload.length > 1) {
            values.put("fitResult", seal(from(payload, 1)));
        } else if (kind == 0x02 && payload.length > 1) {
            decodeWear(payload, values, true);
        } else if (kind == 0xf1 || kind == 0xf2) {
            if (kind == 0xf1 && payload.length >= 5 && payload[2] == TOUCH_AREA
                    && (payload[1] == 1 || payload[1] == 2) && payload[3] >= 2 && payload[3] <= 4) {
                values.put("touchSide", (int)payload[1]);
                values.put("touchType", (int)payload[3]);
                values.put("touchAction", at(payload, 4));
            } else values.put("refreshGestures", true);
        } else if (kind == 0x05 && payload.length > 1) {
            values.put("gameMode", payload[1] == 1);
        } else if (kind == 0x0F && payload.length > 1) {
            values.put("spatialAudio", payload[1] == 1);
        } else if (kind == 0x10 && payload.length > 1) {
            values.put("hiRes", payload[1] == 1);
        } else if (kind == 6 || kind == 13 || kind == 18 || kind == 19 || kind == 22) {
            values.put("refreshDevices", true);
        }
    }

    private static void decodeNoise(int kind, int value, Map<String, Object> values) {
        if (kind == 0x01) {
            String mode = MODES.get(value);
            values.put("ancMode", mode == null ? "OFF" : mode);
        } else if (kind == 0x02) {
            values.put("ancCycleMask", value & CYCLE_ALL);
        }
    }

    /** [status], count, then part and level for each. The top bit of a level means charging. */
    private static void decodeBattery(byte[] payload, Map<String, Object> values) {
        if (payload.length < 3 || payload[0] < 1 || payload[0] > 4
                || payload.length < 1 + 2 * payload[0]) return;
        Battery battery = new Battery();
        boolean known = false;
        for (int i = 1; i <= 2 * payload[0]; i += 2) {
            int part = at(payload, i);
            int level = at(payload, i + 1) & 0x7F;
            boolean charging = (at(payload, i + 1) & 0x80) != 0;
            if (level > 100 || part < 1 || part > 4) continue;
            known = true;
            if (part == 1 || part == 4) battery.left = level;
            if (part == 2 || part == 4) battery.right = level;
            if (part == 1 || part == 4) battery.chargingLeft = charging;
            if (part == 2 || part == 4) battery.chargingRight = charging;
            if (part == 3) {
                battery.box = level == 0 ? null : level;
                battery.chargingBox = charging;
            }
        }
        if (known) values.put("battery", battery);
    }

    /** Text: part, kind and version, over and over. Kind 2 is the version realme Link shows. */
    private static Map<String, String> decodeFirmware(byte[] payload) {
        List<String> parts = Arrays.asList("", "left", "right", "case");
        String text = new String(payload, 2, payload.length - 2, StandardCharsets.US_ASCII);
        String[] words = text.replaceAll("\\x00+$", "").split(",");
        Map<String, String> versions = new LinkedHashMap<>();
        for (int i = 0; i + 2 < words.length; i += 3) {
            boolean known = words[i].matches("[123]") && words[i + 1].equals("2");
            if (known) versions.put(parts.get(Integer.parseInt(words[i])), words[i + 2]);
        }
        return versions;
    }

    private static void decodeGestures(byte[] data, int count, Map<String, Object> values) {
        Map<String, Integer> gestures = new LinkedHashMap<>();
        for (int i = 0; i < count && i * 4 + 3 < data.length; i++) {
            int side = at(data, i * 4) - 1;
            int area = at(data, i * 4 + 1);
            int touch = at(data, i * 4 + 2) - 2;
            boolean known = side >= 0 && side < 2 && touch >= 0 && touch < 3 && area == TOUCH_AREA;
            if (known) gestures.put(SIDES.get(side) + ":" + TOUCHES.get(touch), at(data, i * 4 + 3));
        }
        if (!gestures.isEmpty()) values.put("gestures", gestures);
    }

    /** Count, then for each: address (6, reversed), size, state, flags, name length, name. */
    private static List<Device> decodeDevices(byte[] data) {
        List<Device> devices = new ArrayList<>();
        int count = data.length > 0 ? at(data, 0) : 0;
        int at = 1;
        for (int i = 0; i < count && at + 7 <= data.length; i++) {
            int size = at(data, at + 6);
            int entry = at + 7;
            if (size < 3 || entry + size > data.length) break;
            Device device = new Device();
            StringBuilder address = new StringBuilder();
            StringBuilder code = new StringBuilder();
            for (int b = 0; b < 6; b++) {
                address.append(b == 0 ? "" : ":").append(String.format("%02X", at(data, at + 5 - b)));
                code.append(String.format("%02x", at(data, at + b)));
            }
            device.address = address.toString();
            device.code = code.toString();
            device.connected = at(data, entry) == 0x02;
            device.isThisDevice = (at(data, entry + 1) & 0x01) != 0;
            device.isPlaying = (at(data, entry + 1) & 0x04) != 0;
            int nameSize = Math.min(at(data, entry + 2), size - 3);
            String name = new String(data, entry + 3, nameSize, StandardCharsets.UTF_8);
            device.name = name.replaceAll("\\x00+$", "");
            if (device.name.isEmpty()) device.name = "Unknown device";
            devices.add(device);
            at = entry + size;
        }
        return devices;
    }
}
