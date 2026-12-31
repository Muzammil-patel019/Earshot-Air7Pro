package io.github.samiifound.earshot;

import android.content.SharedPreferences;
import org.json.JSONObject;
import org.json.JSONException;
import java.util.Iterator;
import java.util.Map;
import java.util.zip.CRC32;
import java.nio.charset.StandardCharsets;

/** Portable app preferences only. Never import location records, sync identities,
 * URI grants, crash logs, transient commands or update state. */
final class PortableBackup {
    static final int LIMIT = 8*1024*1024;
    private static final String HEADER = "Earshot portable 1 ";
    final ListeningLog history;
    private final JSONObject values;

    private static char kind(String key) {
        if (key.length()>512) return 0;
        boolean pair=key.startsWith("finish.device.") || key.startsWith("finish.name.");
        String k=pair ? key.substring(key.lastIndexOf('.')+1) : key;
        if (pair) {
            // A low-case alert latch is transient and belongs only to this connection.
            if (k.equals("case_latched")) return 0;
            if (k.matches("initialized|trim_on|caseAlert|readyAlert|auto_game|auto_sound|connectionCard|matchFinish")) return 'b';
            if (k.matches("alert_level|break_minutes|hearing_strength_[01]|case_level")) return 'i';
            if (k.equals("case_seen")) return 'l';
            if (k.matches("drain_(left|right|case)_(charge|off|noise_control)(_count|_base)?")) return 'f';
            return 's';
        }
        if (key.matches("background|lowAlert|awayAlert|reminder|waveMotion|connectionCard|matchFinish")) return 'b';
        if (key.matches("reminder_hour|preferred_(left|right):[a-zA-Z]+_.*")) return 'i';
        if (key.matches("name|theme|color|hearing|eq_preset|eq_gains|eq_custom|last_cancelling|preferred_noise_.*|touch_lock_.*")) return 's';
        return 0;
    }

    private static String checksum(String body) {
        CRC32 crc=new CRC32();
        crc.update(body.getBytes(StandardCharsets.UTF_8));
        return Long.toHexString(crc.getValue());
    }

    static String encode(Map<String,?> prefs, String history) throws JSONException {
        JSONObject values=new JSONObject();
        for (Map.Entry<String,?> entry:prefs.entrySet()) {
            String k=entry.getKey();
            if (kind(k)!=0) values.put(k,entry.getValue());
        }
        String body=new JSONObject().put("settings",values).put("history",history).toString();
        String file=HEADER+checksum(body)+"\n"+body;
        new PortableBackup(file); // accept only files that this build can read
        return file;
    }

    PortableBackup(String file) throws JSONException {
        int split=file.indexOf('\n');
        if (split<0 || file.getBytes(StandardCharsets.UTF_8).length>LIMIT) throw new JSONException("Size");
        String body=file.substring(split+1);
        if (!file.substring(0,split).equals(HEADER+checksum(body))) throw new JSONException("Checksum");
        JSONObject root=new JSONObject(body);
        history=ListeningLog.parseBackup(root.getString("history"));
        values=root.getJSONObject("settings");
        if (values.length()>20000) throw new JSONException("Count");
        apply(null);
    }

    void apply(SharedPreferences.Editor out) throws JSONException {
        for (Iterator<String> it=values.keys();it.hasNext();) {
            String k=it.next();
            Object v=values.get(k);
            switch (kind(k)) {
                case 's':
                    if (!(v instanceof String) || ((String)v).length()>65536) throw new JSONException("Text");
                    if (k.matches("finish\\..*\\.daily_[0-2]") && !v.equals("")) new DailyProfile((String)v);
                    if (out!=null) out.putString(k,(String)v);
                    break;
                case 'b':
                    if (!(v instanceof Boolean)) throw new JSONException("Flag");
                    if (out!=null) out.putBoolean(k,(Boolean)v);
                    break;
                case 'i':
                    if (!(v instanceof Integer) || (Integer)v<0 || (Integer)v>1440) throw new JSONException("Integer");
                    if (out!=null) out.putInt(k,(Integer)v);
                    break;
                case 'l':
                    if (!(v instanceof Long || v instanceof Integer)) throw new JSONException("Timestamp");
                    if (out!=null) out.putLong(k,((Number)v).longValue());
                    break;
                case 'f':
                    if (!(v instanceof Number) || !(values.getDouble(k)>0 && values.getDouble(k)<=1000000))
                        throw new JSONException("Rate");
                    if (out!=null) out.putFloat(k,((Number)v).floatValue());
                    break;
                default: throw new JSONException("Unsupported key");
            }
        }
    }
}
