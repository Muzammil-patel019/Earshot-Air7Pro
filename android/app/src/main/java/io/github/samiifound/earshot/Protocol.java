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
    // Every touch action the app has a name for; see GESTURE_LABELS in state.js.
    private static final byte[] TOUCH_ACTIONS =
            bytes(0x1F, 0x1B, 0x1A, 0x11, 0x0D, 0x0C, 0x0B, 0x0A, 0x08, 0x06, 0x05, 0x04, 0x03, 0x01, 0x00);

    /** One message from the buds. Values the app understands are in {@code values}. */
    static final class Message {
        final int command;
        final byte[] payload;
        final Map<String, Object> values = new LinkedHashMap<>();

        Message(int command, byte[] payload) {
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
        int[] gains;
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
        sequence = sequence % 255 + 1;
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
        return compact.startsWith("realmebudsair7pro") || compact.startsWith("budsair7pro")
                || compact.equals("rma2407");
    }

    static boolean allowed(byte[] frame, boolean verified) {
        if (frame == null || frame.length < 9 || (frame[0] & 255) != SYNC) return false;
        return verified || frame[5] == 1 || (frame[5] == (byte)0x85 && frame[4] == 0);
    }

    byte[] subscribe() {
        return build(SUBSCRIBE, bytes(10, 1, 2, 3, 4, 5, 6, 13, 14, 15, 16));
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
        byte[] payload = new byte[TOUCH_ACTIONS.length + 1];
        payload[0] = (byte) TOUCH_ACTIONS.length;
        System.arraycopy(TOUCH_ACTIONS, 0, payload, 1, TOUCH_ACTIONS.length);
        return build(ASK_GESTURES, payload);
    }

    byte[] askFeatures() {
        byte[] payload = new byte[SWITCHES.size() + 1];
        payload[0] = (byte) SWITCHES.size();
        int at = 1;
        for (int code : SWITCHES.keySet()) payload[at++] = (byte) code;
        return build(ASK_FEATURES, payload);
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

    /** Saves and selects a preset, or makes a new one if there is no id yet. */
    byte[] setPreset(Integer id, String name, int[] gains) {
        byte[] text = name.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[6 + text.length + gains.length * 3];
        byte[] head = bytes(id == null ? 1 : 2, -EQ_LIMIT, EQ_LIMIT, id == null ? 0 : id, text.length);
        System.arraycopy(head, 0, payload, 0, 5);
        System.arraycopy(text, 0, payload, 5, text.length);
        int at = 5 + text.length;
        payload[at++] = (byte) gains.length;
        for (int i = 0; i < gains.length; i++) {
            payload[at++] = (byte) (i == 0 && model == Models.AIR8 ? 62 : EQ_HZ[i]);
            payload[at++] = (byte) (EQ_HZ[i] >> 8);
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
                // From 128 up the length takes more bytes: 7 bits each, low bits first.
                int length = 0;
                int shift = 0;
                int at = start + 1;
                boolean complete = false;
                while (at < data.length && shift < 21) {
                    int value = data[at++] & 0xFF;
                    length |= (value & 0x7F) << shift;
                    shift += 7;
                    if (value < 0x80) {
                        complete = true;
                        break;
                    }
                }
                if (!complete) {
                    if (shift < 21) break; // the length itself hasn't fully arrived
                    start++; // not a real message
                    continue;
                }
                if (at + length > data.length) break;
                if (length >= 7) messages.add(decode(data, at, length));
                start = at + length;
            }
            pending = Arrays.copyOfRange(data, start, data.length);
            return messages;
        }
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
        Message message = new Message(command, payload);
        Map<String, Object> values = message.values;

        if (command == PRODUCT && size >= 4 && payload[0] == 0) {
            values.put("productId", at(payload, 1) | (at(payload, 2) << 8) | (at(payload, 3) << 16));
        } else if (command == FEATURE_EVENT && size > 0) {
            decodeSwitches(payload, 0, values);
        } else if (command == NEWS) {
            decodeNews(payload, values);
        } else if (command == BATTERY) {
            decodeBattery(payload, values);
        } else if (command == EQ_CHANGED) {
            values.put("eqChanged", true);
        } else if (command == WORN && payload.length > 0 && payload[0] == 0) {
            boolean worn = false;
            boolean reported = false;
            for (int i = 2; i + 1 < payload.length; i += 2) {
                reported |= (payload[i] == 1 || payload[i] == 2);
                worn |= (payload[i] == 1 || payload[i] == 2) && payload[i + 1] == 3;
            }
            if (reported) values.put("worn", worn);
        } else if (payload.length < 2 || payload[0] != 0) {
            return message; // the answers below start with a status
        } else if (command == ABILITIES) {
            values.put("canRing", hasBits(payload, CAN_RING));
            values.put("canEq", hasBits(payload, CAN_EQ));
        } else if (command == EQ) {
            values.put("eqId", at(payload, 1));
        } else if (command == EQ_PRESETS) {
            values.put("eqPresets", decodePresets(from(payload, 2), at(payload, 1)));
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
    private static List<Preset> decodePresets(byte[] data, int count) {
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
            for (int b = 0; b < preset.gains.length; b++) preset.gains[b] = data[bands + b * 3 + 2];
            presets.add(preset);
            at = end;
        }
        return presets;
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

    private static void decodeNews(byte[] payload, Map<String, Object> values) {
        int kind = payload.length > 0 ? at(payload, 0) : 0;
        if (kind == 0x01 && payload.length >= 3) {
            decodeBattery(from(payload, 1), values);
        } else if (kind == 0x03 && payload.length >= 4) {
            decodeNoise(at(payload, 1), at(payload, 3), values);
        } else if (kind == 0x04 && payload.length > 1) {
            values.put("fitResult", seal(from(payload, 1)));
        } else if (kind == 0x02) {
            for (int i = 3; i < payload.length; i += 2)
                if (payload[i] == 0) values.put("fitInterrupted", true);
        } else if (kind == 0x05 && payload.length > 1) {
            values.put("gameMode", payload[1] == 1);
        } else if (kind == 0x0F && payload.length > 1) {
            values.put("spatialAudio", payload[1] == 1);
        } else if (kind == 0x10 && payload.length > 1) {
            values.put("hiRes", payload[1] == 1);
        } else if (kind == 0x06 && payload.length >= 2) {
            values.put("devices", decodeDevices(from(payload, 1)));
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
        int first = 0;
        if (payload.length >= 3 && payload[0] == 0 && payload[1] >= 1 && payload[1] <= 4) first = 2;
        else if (payload.length >= 1 && payload[0] >= 1 && payload[0] <= 4) first = 1;

        Battery battery = new Battery();
        boolean known = false;
        for (int i = first; i + 1 < payload.length; i += 2) {
            int part = at(payload, i);
            int level = at(payload, i + 1) & 0x7F;
            boolean charging = (at(payload, i + 1) & 0x80) != 0;
            if (level > 100 || part < 1 || part > 4) continue;
            known = true;
            if (part == 1 || part == 4) battery.left = level;
            if (part == 2 || part == 4) battery.right = level;
            if (part == 1) battery.chargingLeft = charging;
            if (part == 2) battery.chargingRight = charging;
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
