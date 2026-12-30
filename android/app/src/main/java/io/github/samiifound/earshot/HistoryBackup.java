package io.github.samiifound.earshot;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** App-private daily recovery points and an optional user-created document. */
final class HistoryBackup {
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable changed;
    private static final long INTERVAL = 15 * 60 * 1000L;
    private long next;
    private String previous;
    private volatile String document;
    private final File[] files = new File[3];

    HistoryBackup(Context app, Runnable changed) {
        context = app;
        this.changed = changed;
        prefs = app.getSharedPreferences("auto_history", Context.MODE_PRIVATE);
        document = prefs.getString("document", "");
        for (int i=0; i<files.length; i++)
            files[i] = new File(app.getNoBackupFilesDir(), "listening-" + i);
    }

    boolean external() { return !document.isEmpty(); }
    long last() { return prefs.getLong("last", 0); }
    boolean failed() { return prefs.getBoolean("failed", false); }

    void setDocument(Uri uri, ListeningLog log) {
        String old = document;
        document = uri == null ? "" : uri.toString();
        prefs.edit().putString("document", document).putBoolean("failed", false).apply();
        if (!old.isEmpty() && !old.equals(document)) worker.execute(() -> {
            try {
                context.getContentResolver().releasePersistableUriPermission(Uri.parse(old),
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (RuntimeException ignored) {}
        });
        previous = null;
        save(log, true);
        changed.run();
    }

    // Called on the main thread. Serialize only when due, never do file I/O here.
    void save(ListeningLog log, boolean flush) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!flush && now < next) return;
        if (log.days().isEmpty() && log.worn().isEmpty() && log.lifetimeMinutes() == 0) return;
        String snapshot = log.backup();
        if (snapshot.equals(previous)) return;
        previous = snapshot;
        next = now + INTERVAL;
        String target = document;
        worker.execute(() -> {
            boolean local = false, error = false;
            try {
                ListeningLog.parseBackup(snapshot);
                byte[] bytes = snapshot.getBytes(StandardCharsets.UTF_8);
                int slot = (int) Math.floorMod(LocalDate.now().toEpochDay(), 3L);
                AtomicFile file = new AtomicFile(files[slot]);
                FileOutputStream out = file.startWrite();
                try {
                    out.write(bytes);
                    file.finishWrite(out);
                } catch (IOException | RuntimeException problem) {
                    file.failWrite(out);
                    throw problem;
                }
                local = true;
                if (!target.isEmpty() && target.equals(document)) {
                    try (OutputStream stream = context.getContentResolver().openOutputStream(Uri.parse(target), "wt")) {
                        if (stream == null) throw new IOException();
                        stream.write(bytes);
                    }
                }
            } catch (IOException | RuntimeException problem) { error = true; }
            SharedPreferences.Editor result = prefs.edit();
            if (local) result.putLong("last", System.currentTimeMillis());
            if (target.equals(document)) result.putBoolean("failed", error);
            result.apply();
            main.post(() -> {
                if (failed()) previous = null;
                changed.run();
            });
        });
    }

    void latest(Consumer<ListeningLog> ready) {
        worker.execute(() -> {
            long newest = 0;
            ListeningLog result = null;
            for (File path : files) {
                try {
                    AtomicFile file = new AtomicFile(path);
                    long time = path.lastModified();
                    if (time <= newest) continue;
                    result = ListeningLog.parseBackup(new String(file.readFully(), StandardCharsets.UTF_8));
                    newest = time;
                } catch (IOException | RuntimeException ignored) {}
            }
            ListeningLog backup = result;
            main.post(() -> ready.accept(backup));
        });
    }
}
