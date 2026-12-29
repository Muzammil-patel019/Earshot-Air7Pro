package io.github.samiifound.earshot;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Looper;
import android.os.Process;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

/** Private, local diagnostics. No packet contents, device addresses or exception messages. */
final class LastCrash {
    private static final String TEXT = "crash"; // test4 and earlier
    private static final String SEEN = "crash_seen_at";
    private static final int LONGEST = 6000;
    private final AtomicFile file;
    private final String version;
    private volatile String phase = "application startup";
    private volatile Link link;

    LastCrash(Context context) {
        version = context.getString(R.string.version);
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "last-crash.txt"));
    }

    void watch() {
        Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                record(thread, error);
            } finally {
                if (system != null) system.uncaughtException(thread, error);
            }
        });
    }

    void stage(String name) { phase = name; }
    void track(Link current) { link = current; }

    // Avoid waiting for queued SharedPreferences writes during process termination.
    synchronized void record(Thread thread, Throwable error) {
        FileOutputStream out = null;
        try {
            StringBuilder trace = new StringBuilder("Crash in ").append(version)
                    .append(" pid ").append(Process.myPid())
                    .append(thread == Looper.getMainLooper().getThread() ? " main" : " worker")
                    .append(", ").append(phase).append('\n');
            for (int depth = 0; error != null && depth < 6; depth++, error = error.getCause()) {
                if (depth > 0) trace.append("Caused by ");
                trace.append(error.getClass().getName()).append('\n');
                StackTraceElement[] frames = error.getStackTrace();
                for (int i = 0; i < Math.min(12, frames.length); i++)
                    trace.append("  at ").append(frames[i]).append('\n');
            }
            if (trace.length() > LONGEST) trace.setLength(LONGEST);
            if (link != null) trace.append('\n').append(link.report());
            out = file.startWrite();
            out.write(trace.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException | RuntimeException ignored) {
            if (out != null) file.failWrite(out);
        }
    }

    String header() {
        return "Earshot reporter " + version + ", Android " + Build.VERSION.RELEASE + ", "
                + Build.MANUFACTURER + " " + Build.MODEL + "\n";
    }

    String report(Context context, SharedPreferences saved) {
        String error;
        try {
            error = new String(file.readFully(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException unavailable) {
            error = saved.getString(TEXT, "");
        }
        StringBuilder history = new StringBuilder();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                ActivityManager manager = context.getSystemService(ActivityManager.class);
                Set<String> seen = new HashSet<>();
                for (ApplicationExitInfo exit
                        : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 12)) {
                    int reason = exit.getReason();
                    if (reason != ApplicationExitInfo.REASON_CRASH
                            && reason != ApplicationExitInfo.REASON_CRASH_NATIVE
                            && reason != ApplicationExitInfo.REASON_ANR
                            && reason != ApplicationExitInfo.REASON_INITIALIZATION_FAILURE) continue;
                    if (exit.getTimestamp() <= saved.getLong(SEEN, 0)) continue;
                    if (!seen.add(exit.getPid() + "/" + exit.getTimestamp() + "/" + reason)) continue;
                    history.append(DateFormat.getDateTimeInstance().format(new Date(exit.getTimestamp())))
                            .append(context.getPackageName().equals(exit.getProcessName()) ? " app" : " other")
                            .append(" pid ").append(exit.getPid()).append(" reason ").append(reason);
                    byte[] tag = exit.getProcessStateSummary();
                    if (tag != null) {
                        String build = new String(tag, StandardCharsets.UTF_8);
                        if (build.matches("Earshot [a-zA-Z0-9.\\-]+")) history.append(" ").append(build);
                    }
                    history.append('\n');
                }
                manager.setProcessStateSummary(("Earshot " + version).getBytes(StandardCharsets.UTF_8));
            } catch (RuntimeException ignored) {
                // Vendor history and process tags are optional. Keep the local trace.
            }
        }
        if (error.isEmpty() && history.length() == 0) return null;
        if (history.length() > 0) history.insert(0, "Android exit history (untagged build unknown)\n");
        return header() + history + error;
    }

    void forget(SharedPreferences saved) {
        file.delete();
        saved.edit().remove(TEXT).putLong(SEEN, System.currentTimeMillis()).apply();
    }
}
