package io.github.samiifound.earshot;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** Run with assertions enabled and android.jar on the classpath. */
public final class UpgradeChecks {
    public static void main(String[] args) {
        ListeningLog log = new ListeningLog(new ListeningLog.Store() {
            public String load() {
                return "2026-01-01 10 20 30\n   \n2026-01-02 NaN 0 0\n2026-01-03 1 2 3";
            }
            public void save(String text) { throw new AssertionError("Startup rewrote history"); }
        });
        assert log.days().size() == 2;
        assert log.days().get("2026-01-01")[1] == 20;
        assert log.days().get("2026-01-03")[2] == 3;

        Map<String, Object> old = new HashMap<>();
        old.put("theme", "dark");
        old.put("listening", 42);
        old.put("reminder_hour", "bad");
        old.put("seen_case_at", 1);
        old.put("can_eq", "true");
        old.put("drain_left", 10);
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
                UpgradeChecks.class.getClassLoader(), new Class<?>[]{SharedPreferences.class},
                (proxy, method, params) -> {
                    if (!method.getName().startsWith("get")) throw new AssertionError(method);
                    return old.getOrDefault(params[0], params[1]);
                });
        SavedSettings saved = new SavedSettings(prefs);
        assert saved.getString("listening", "").isEmpty();
        assert saved.getInt("reminder_hour", 12) == 12;
        assert saved.getLong("seen_case_at", 0) == 0;
        assert !saved.getBoolean("can_eq", false);
        assert saved.getFloat("drain_left", 2f) == 2f;
        assert saved.getString("theme", "auto").equals("dark");
        System.out.println("Upgrade checks passed");
    }
}
