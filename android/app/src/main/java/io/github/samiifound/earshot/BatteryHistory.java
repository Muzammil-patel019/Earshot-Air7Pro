package io.github.samiifound.earshot;

import java.util.ArrayDeque;

/** Local history for one output. Missing readings are -1, never a guessed zero. */
final class BatteryHistory {
    static final long SLOT = 15 * 60 * 1000L;
    private final ArrayDeque<long[]> samples = new ArrayDeque<>();

    BatteryHistory(String stored, long now) {
        if (stored.length() > 8192) return;
        for (String row : stored.split(";")) {
            String[] fields = row.split(",");
            if (fields.length != 4) continue;
            try {
                long t = Long.parseLong(fields[0]);
                if (t <= now - 96 * SLOT || t > now) continue;
                int l = Integer.parseInt(fields[1]), r = Integer.parseInt(fields[2]);
                int c = Integer.parseInt(fields[3]);
                if (l < -1 || r < -1 || c < -1 || l > 100 || r > 100 || c > 100) continue;
                if (!samples.isEmpty() && t <= samples.getLast()[0]) continue;
                add(t, l, r, c);
            } catch (NumberFormatException ignored) { /* Skip just this damaged row. */ }
        }
    }

    private static int value(Integer v) { return v == null || v < 0 || v > 100 ? -1 : v; }

    void record(long now, Battery b) {
        add(now, value(b.left), value(b.right), value(b.box));
    }

    private void add(long t, int l, int r, int c) {
        if (l == -1 && r == -1 && c == -1) return;
        if (!samples.isEmpty() && samples.getLast()[0] > t) samples.clear();
        if (!samples.isEmpty() && samples.getLast()[0] / SLOT == t / SLOT) samples.removeLast();
        samples.addLast(new long[]{t,l,r,c});
        while (samples.size() > 96 || samples.getFirst()[0] <= t - 96 * SLOT) samples.removeFirst();
    }

    String encode(long now) {
        StringBuilder result = new StringBuilder();
        for (long[] row : samples) {
            if (row[0] <= now - 96 * SLOT || row[0] > now) continue;
            if (result.length() > 0) result.append(';');
            result.append(row[0]).append(',').append(row[1]).append(',').append(row[2]).append(',').append(row[3]);
        }
        return result.toString();
    }

    // Hysteresis prevents repeated low-case alerts around the 15% threshold.
    static boolean caseLow(boolean latched, Battery b) {
        if (b.box == null) return latched;
        if (b.box >= 25) return false;
        return latched || (!b.chargingBox && b.box <= 15);
    }

    static boolean armReady(boolean armed, Battery b) {
        if (b.left == null || b.right == null) return armed;
        if (b.lowest() >= 90) return false;
        return b.chargingLeft || b.chargingRight;
    }
}
