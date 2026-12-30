package io.github.samiifound.earshot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Counts how long the earbuds are worn and play sound each day, and how long a charge really lasts.
 * Everything stays on this phone, unless it is synced with a PC.
 */
final class ListeningLog {
    private static final int KEEP_DAYS = 400;
    private static final int KEEP_MONTHS = 24;
    private static final float SAVE_EVERY = 10; // seconds of listening
    private static final int SAVE_WORN_EVERY = 1; // minutes
    private static final float ENOUGH_DROP = 15; // percent used before battery life means anything
    private static final float BIGGEST_STEP = 5; // percent; more is a freshly reported earbud

    private static final int MIDNIGHT = 24 * 60;
    private static final String WORN = "worn-"; // starts the lines about it

    interface Store {
        String load();

        void save(String text);
    }

    private final Store store;
    /** By date: seconds with noise cancelling, transparency, and neither. */
    private final TreeMap<String, float[]> days = new TreeMap<>();
    /** By month: seconds and percent used with noise control on, then with it off. */
    private final TreeMap<String, float[]> drain = new TreeMap<>();
    /** By date: the minutes of the day in an ear, as start, end, start, end. */
    private final TreeMap<String, List<Integer>> worn = new TreeMap<>();
    // Local playback only. Legacy and PC totals cannot be assigned to a pair.
    private final TreeMap<String, Float> byPair = new TreeMap<>();
    private double lifetime;
    private String lastKey;
    private float lastLevel;
    private float unsaved;

    ListeningLog(Store store) {
        this.store = store;
        for (String line : store.load().split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] words = line.split(" +");
            if (line.startsWith("played ") || line.startsWith("pair ")) {
                try {
                    if (words.length == 2 && words[0].equals("played")) {
                        double value = Double.parseDouble(words[1]);
                        if (Double.isFinite(value) && value >= 0) lifetime = value;
                    } else if (words.length == 3 && words[1].matches("[0-9-]{10}/[a-f0-9-]{36}")) {
                        float value = Float.parseFloat(words[2]);
                        if (Float.isFinite(value) && value >= 0) byPair.put(words[1], value);
                    }
                } catch (NumberFormatException ignored) {}
                continue;
            }
            if (line.startsWith(WORN)) {
                readWorn(words);
                continue;
            }
            boolean isDay = words[0].length() == 10 && words.length == 4;
            boolean isMonth = words[0].length() == 7 && words.length == 5;
            if (!isDay && !isMonth) continue;
            float[] row = new float[words.length - 1];
            try {
                for (int i = 0; i < row.length; i++) {
                    row[i] = Float.parseFloat(words[i + 1]);
                    if (!Float.isFinite(row[i])) throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                continue;
            }
            (isDay ? days : drain).put(words[0], row);
        }
        if (lifetime == 0) lifetime = retainedSeconds();
    }

    private double retainedSeconds() {
        double seconds = 0;
        for (float[] day : days.values()) for (float part : day) seconds += part;
        return seconds;
    }

    double lifetimeMinutes() { return lifetime / 60; }

    float pairMinutes(String date, String pair) {
        return byPair.getOrDefault(date + "/" + pair, 0f) / 60;
    }

    private void readWorn(String[] words) {
        List<Integer> spans = new ArrayList<>();
        try {
            for (int i = 1; i < words.length; i++) spans.add(Integer.valueOf(words[i]));
        } catch (NumberFormatException e) {
            return;
        }
        if (spans.size() % 2 == 0) worn.put(words[0].substring(WORN.length()), spans);
    }

    private static float[] row(TreeMap<String, float[]> table, String key, int width) {
        float[] row = table.get(key);
        if (row == null) table.put(key, row = new float[width]);
        return row;
    }

    /** Counts a stretch of listening. The date is like 2026-12-28. True after saving. */
    boolean add(float seconds, String mode, Battery battery, String date) {
        return add(seconds, mode, battery, date, null);
    }

    boolean add(float seconds, String mode, Battery battery, String date, String pair) {
        lifetime += seconds;
        if (pair != null) byPair.merge(date + "/" + pair, seconds, Float::sum);
        int kind = mode.startsWith("ANC_") ? 0 : mode.equals("TRANSPARENCY") ? 1 : 2;
        row(days, date, 3)[kind] += seconds;
        addDrain(seconds, date.substring(0, 7), mode.equals("OFF") ? 2 : 0, battery);
        unsaved += seconds;
        if (unsaved < SAVE_EVERY) return false;
        save();
        return true;
    }

    /** They were in an ear from one time to another, in milliseconds. True after saving. */
    boolean wear(long from, long to) {
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(from);
        Calendar end = Calendar.getInstance();
        end.setTimeInMillis(to);
        String last = dateOf(end);
        boolean news = false;
        while (dateOf(day).compareTo(last) <= 0) {
            boolean ends = dateOf(day).equals(last);
            news |= addWorn(dateOf(day), minuteOf(day), ends ? minuteOf(end) + 1 : MIDNIGHT);
            day.add(Calendar.DATE, 1);
            day.set(Calendar.HOUR_OF_DAY, 0);
            day.set(Calendar.MINUTE, 0);
        }
        if (news) save();
        return news;
    }

    private static int minuteOf(Calendar time) {
        return time.get(Calendar.HOUR_OF_DAY) * 60 + time.get(Calendar.MINUTE);
    }

    private static String dateOf(Calendar day) {
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", day.get(Calendar.YEAR),
                day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH));
    }

    private boolean addWorn(String date, int start, int end) {
        List<Integer> spans = worn.get(date);
        if (spans == null) worn.put(date, spans = new ArrayList<>());
        int before = spans.isEmpty() ? -1 : spans.get(spans.size() - 1);
        addSpan(spans, start, end);
        int now = spans.get(spans.size() - 1);
        return now / SAVE_WORN_EVERY > before / SAVE_WORN_EVERY;
    }

    /** Adds a stretch that comes after the others, and joins it to the last one if they touch. */
    private static void addSpan(List<Integer> spans, int start, int end) {
        int last = spans.size() - 1;
        if (last >= 0 && start <= spans.get(last)) {
            spans.set(last, Math.max(spans.get(last), end));
        } else {
            spans.add(start);
            spans.add(end);
        }
    }

    /** The minutes that are in any of the lists. Two devices may have seen the same ones. */
    private static List<Integer> union(List<List<Integer>> lists) {
        List<int[]> spans = new ArrayList<>();
        for (List<Integer> list : lists) {
            for (int i = 0; i + 1 < list.size(); i += 2) {
                spans.add(new int[] {list.get(i), list.get(i + 1)});
            }
        }
        Collections.sort(spans, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return Integer.compare(a[0], b[0]);
            }
        });
        List<Integer> joined = new ArrayList<>();
        for (int[] span : spans) addSpan(joined, span[0], span[1]);
        return joined;
    }

    static int minutesIn(List<List<Integer>> lists) {
        List<Integer> joined = union(lists);
        int minutes = 0;
        for (int i = 0; i < joined.size(); i += 2) minutes += joined.get(i + 1) - joined.get(i);
        return minutes;
    }

    private void addDrain(float seconds, String month, int at, Battery battery) {
        Integer left = battery.left;
        Integer right = battery.right;
        boolean charging = battery.chargingLeft || battery.chargingRight;
        if (charging || (left == null && right == null)) {
            pause();
            return;
        }
        float level = left == null ? right : right == null ? left : (left + right) / 2f;
        String key = (left != null) + " " + (right != null) + " " + at;
        float drop = lastLevel - level;
        boolean follows = key.equals(lastKey);
        lastKey = key;
        lastLevel = level;
        if (!follows || drop < 0 || drop > BIGGEST_STEP) return;
        float[] row = row(drain, month, 4);
        row[at] += seconds;
        row[at + 1] += drop;
    }

    /** Nothing is playing. The battery used until the next sound doesn't count. */
    void pause() {
        lastKey = null;
    }

    void save() {
        unsaved = 0;
        while (days.size() > KEEP_DAYS) days.pollFirstEntry();
        while (worn.size() > KEEP_DAYS) worn.pollFirstEntry();
        while (drain.size() > KEEP_MONTHS) drain.pollFirstEntry();
        while (byPair.size() > 3200) byPair.pollFirstEntry();
        store.save(serialize());
    }

    private String serialize() {
        StringBuilder text = new StringBuilder();
        for (TreeMap<String, float[]> table : Arrays.asList(days, drain)) {
            for (Map.Entry<String, float[]> entry : table.entrySet()) {
                text.append(entry.getKey());
                for (float value : entry.getValue()) text.append(' ').append(value);
                text.append('\n');
            }
        }
        for (Map.Entry<String, List<Integer>> entry : worn.entrySet()) {
            text.append(WORN).append(entry.getKey());
            for (int minute : entry.getValue()) text.append(' ').append(minute);
            text.append('\n');
        }
        text.append("played ").append(lifetime).append('\n');
        byPair.forEach((key,value) -> text.append("pair ").append(key).append(' ').append(value).append('\n'));
        return text.toString();
    }

    String backup() {
        String body = serialize();
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return "Earshot listening 1 " + crc.getValue() + "\n" + body;
    }

    static ListeningLog parseBackup(String file) {
        int start = file.indexOf('\n');
        if (start < 0 || !file.startsWith("Earshot listening 1 ")) throw new IllegalArgumentException();
        ListeningLog log = new ListeningLog(new Store() {
            public String load() { return file.substring(start + 1); }
            public void save(String text) { throw new UnsupportedOperationException(); }
        });
        // Reject truncation, unknown formats and invalid rows before touching the live store.
        if (!file.equals(log.backup()) || log.days.size() > KEEP_DAYS || log.worn.size() > KEEP_DAYS
                || log.drain.size() > KEEP_MONTHS || log.byPair.size() > 3200 || log.lifetime > 1e10)
            throw new IllegalArgumentException();
        for (String date : log.days.keySet()) java.time.LocalDate.parse(date);
        for (String month : log.drain.keySet()) java.time.YearMonth.parse(month);
        for (String key : log.byPair.keySet()) {
            java.time.LocalDate.parse(key.substring(0, 10));
            if (log.byPair.get(key) > 100000) throw new IllegalArgumentException();
        }
        for (Map<String,float[]> table : Arrays.asList(log.days, log.drain))
            for (float[] row : table.values()) for (float part : row)
                if (part < 0 || part > (row.length == 3 ? 100000 : 3000000)) throw new IllegalArgumentException();
        for (Map.Entry<String,List<Integer>> entry : log.worn.entrySet()) {
            java.time.LocalDate.parse(entry.getKey());
            int previous = -1;
            for (int minute : entry.getValue()) {
                if (minute < previous || minute > MIDNIGHT || minute < 0) throw new IllegalArgumentException();
                previous = minute;
            }
        }
        return log;
    }

    // Restore snapshots from this phone without adding the same intervals twice.
    void merge(ListeningLog incoming) {
        incoming.days.forEach((date, values) -> {
            float[] current = row(days, date, 3);
            for (int i = 0; i < 3; i++) current[i] = Math.max(current[i], values[i]);
        });
        incoming.worn.forEach((date, spans) -> worn.merge(date, spans,
                (a, b) -> union(Arrays.asList(a, b))));
        incoming.drain.forEach((month, values) -> drain.merge(month, values, (a, b) -> {
            for (int i = 0; i < 4; i += 2) if (b[i] > a[i]) {
                a[i] = b[i]; a[i + 1] = b[i + 1];
            }
            return a;
        }));
        incoming.byPair.forEach((key, value) -> byPair.merge(key, value, Math::max));
        lifetime = Math.max(retainedSeconds(), Math.max(lifetime, incoming.lifetime));
        save();
    }

    /** Seconds per kind for every day. */
    Map<String, float[]> days() {
        return days;
    }

    /** For every day, the minutes in an ear, as start, end, start, end. */
    Map<String, List<Integer>> worn() {
        return worn;
    }

    /** For every month, seconds and percent used with noise control on, then with it off. */
    Map<String, float[]> drain() {
        return drain;
    }

    /** The minutes a full charge lasted in a month, or null if too little was used to tell. */
    static Integer life(float[] row, boolean noiseControl) {
        int at = noiseControl ? 0 : 2;
        if (row == null || row[at + 1] < ENOUGH_DROP) return null;
        return Math.round(row[at] / row[at + 1] * 100 / 60);
    }
}
