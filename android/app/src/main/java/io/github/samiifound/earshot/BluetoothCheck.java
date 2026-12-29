package io.github.samiifound.earshot;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only control checks. Never export raw replies or device-provided labels. */
final class BluetoothCheck {
    interface Reader {
        Protocol.Message ask(byte[] frame, int response);
    }

    private final Reader reader;
    private final List<String> results = new ArrayList<>();

    BluetoothCheck(Reader reader) {
        this.reader = reader;
    }

    String run(Protocol p) {
        results.clear();
        probe("Battery", p.askBattery(), Protocol.BATTERY, "battery");
        probe("Noise control", p.askNoise(), Protocol.NOISE, "ancMode");
        probe("Features", p.askFeatures(), Protocol.FEATURES, null);
        if (p.model.air()) probe("Gestures", p.askGestures(), Protocol.GESTURES, "gestures");
        if (p.model.customEq()) probe("Saved EQ", p.askPresets(), Protocol.EQ_PRESETS, "eqPresets");
        probe("Firmware", p.askFirmware(), Protocol.FIRMWARE, "firmware");
        return String.join("\n", results);
    }

    private void probe(String label, byte[] frame, int response, String key) {
        long start = SystemClock.elapsedRealtime();
        Protocol.Message reply = reader.ask(frame, response);
        long elapsed = SystemClock.elapsedRealtime() - start;
        String status;
        if (reply == null) status = "no reply";
        else if (reply.isRefusal()) status = "declined";
        else if (key == null ? reply.values.isEmpty() : !reply.values.containsKey(key)) status = "no data";
        else if ("firmware".equals(key) && ((Map<?, ?>) reply.values.get(key)).isEmpty()) status = "no data";
        else status = elapsed + " ms";
        results.add(label + " · " + status);
    }

    static String versions(Map<String, String> firmware) {
        StringBuilder text = new StringBuilder("Firmware reported this connection");
        for (String part : new String[]{"left", "right", "case"}) {
            String version = firmware.get(part);
            text.append("\n").append(part).append(" · ");
            if (version == null || version.isEmpty()) text.append("unavailable");
            else if (version.matches("[0-9]{1,5}([.][0-9]{1,5}){1,5}")) text.append(version);
            else text.append("see About");
        }
        return text.toString();
    }
}
