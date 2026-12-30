package io.github.samiifound.earshot;

import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/** A local-time window can wrap midnight. The first active slot wins. */
final class DailyProfile {
    final int start, end;
    final String name, noise, value;
    final float[] trim = new float[10];

    DailyProfile(String json) throws JSONException {
        JSONObject obj = new JSONObject(json);
        start = obj.getInt("start");
        end = obj.getInt("end");
        name = obj.getString("name").trim();
        noise = obj.getString("noise");
        JSONArray bands = obj.getJSONArray("trim");
        if (start < 0 || end < 0 || start >= 1440 || end >= 1440 || start == end
                || name.isEmpty() || name.length()>32 || bands.length()!=10
                || !Arrays.asList("","OFF","TRANSPARENCY","ANC_MAX","ANC_SMART").contains(noise))
            throw new JSONException("Invalid schedule");
        for (int i=0;i<10;i++) {
            double db = bands.getDouble(i);
            if (!(db>=-6 && db<=6)) throw new JSONException("Invalid gain");
            trim[i]=(float)db;
        }
        value=json;
    }
    boolean includes(int minute) {
        return start<end ? minute>=start && minute<end : minute>=start || minute<end;
    }
}
