package io.github.samiifound.earshot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The days on the Stats page. listening.py does the same on the PC. */
final class Stats {
    private static final int SHOW_DAYS = 31;

    private Stats() {}

    /** This phone first, then the others. Empty if there are no others. */
    static JSONArray devices(JSONObject own, List<JSONObject> others) throws JSONException {
        JSONArray devices = new JSONArray();
        if (others.isEmpty()) return devices;
        devices.put(new JSONObject().put("name", JSONObject.NULL)
                .put("days", days(Collections.singletonList(own))));
        for (JSONObject other : others) {
            devices.put(new JSONObject().put("name", other.optString("name"))
                    .put("days", days(Collections.singletonList(other))));
        }
        return devices;
    }

    /** For each day the minutes of sound in each mode, and the minutes in an ear. */
    static JSONObject days(List<JSONObject> logs) throws JSONException {
        TreeSet<String> dates = new TreeSet<>();
        for (JSONObject log : logs) {
            for (String name : Arrays.asList("days", "worn")) {
                JSONObject table = log.optJSONObject(name);
                if (table == null) continue;
                for (Iterator<String> keys = table.keys(); keys.hasNext(); ) dates.add(keys.next());
            }
        }
        while (dates.size() > SHOW_DAYS) dates.pollFirst();
        JSONObject days = new JSONObject();
        for (String date : dates) days.put(date, day(logs, date));
        return days;
    }

    private static JSONArray day(List<JSONObject> logs, String date) throws JSONException {
        double[] seconds = new double[3];
        List<List<Integer>> worn = new ArrayList<>();
        for (JSONObject log : logs) {
            JSONArray heard = row(log, "days", date);
            for (int i = 0; i < 3; i++) seconds[i] += heard.optDouble(i, 0);
            JSONArray spans = row(log, "worn", date);
            List<Integer> minutes = new ArrayList<>();
            for (int i = 0; i < spans.length(); i++) minutes.add(spans.optInt(i));
            worn.add(minutes);
        }
        JSONArray row = new JSONArray();
        double sound = 0;
        for (double part : seconds) {
            double minutes = Math.round(part / 6) / 10.0;
            sound += minutes;
            row.put(minutes);
        }
        return row.put(Math.max(ListeningLog.minutesIn(worn), Math.round(sound * 10) / 10.0));
    }

    private static JSONArray row(JSONObject log, String table, String date) {
        JSONObject rows = log.optJSONObject(table);
        JSONArray row = rows == null ? null : rows.optJSONArray(date);
        return row == null ? new JSONArray() : row;
    }
}
