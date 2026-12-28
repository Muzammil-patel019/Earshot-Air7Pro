package io.github.samiifound.earshot;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.text.DateFormat;
import java.util.Date;

/** Remembers why the app stopped, so that it can be reported. Nothing is sent anywhere. */
final class LastCrash {
    private static final String TEXT = "crash";
    private static final String SEEN = "crash_seen_at";
    private static final int LONGEST = 6000;

    private LastCrash() {}

    /** Writes down the error of a crash before Android closes the app. */
    static void watch(final SharedPreferences saved) {
        final Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                try {
                    saved.edit().putString(TEXT, shorten(Log.getStackTraceString(error))).commit();
                } finally {
                    if (system != null) system.uncaughtException(thread, error);
                }
            }
        });
    }

    private static String shorten(String text) {
        return text.length() > LONGEST ? text.substring(0, LONGEST) : text;
    }

    /** What to report about the last crash, or null if there was none since the last look. */
    static String report(Context context, SharedPreferences saved, String version) {
        String error = saved.getString(TEXT, "");
        String reason = "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            for (ApplicationExitInfo exit
                    : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 8)) {
                boolean isCrash = exit.getReason() == ApplicationExitInfo.REASON_CRASH
                        || exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE
                        || exit.getReason() == ApplicationExitInfo.REASON_ANR
                        || exit.getReason() == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE;
                if (!isCrash || exit.getTimestamp() <= saved.getLong(SEEN, 0)) continue;
                reason += DateFormat.getDateTimeInstance().format(new Date(exit.getTimestamp()))
                        + ", reason " + exit.getReason() + ": " + exit.getDescription() + "\n";
            }
        }
        if (error.isEmpty() && reason.isEmpty()) return null;
        return "Earshot " + version + ", Android " + Build.VERSION.RELEASE + ", "
                + Build.MANUFACTURER + " " + Build.MODEL + "\n" + reason + error;
    }

    static void forget(SharedPreferences saved) {
        saved.edit().remove(TEXT).putLong(SEEN, System.currentTimeMillis()).apply();
    }
}
