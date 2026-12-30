package io.github.samiifound.earshot;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the connection while the app is closed, and shows the battery and the noise modes in a
 * notification. It goes away by itself soon after the earbuds disconnect.
 */
public class StatusService extends Service implements EarshotApp.Watcher {
    private static final int ID = 1;
    private static final long GRACE = 45000;
    private static final String SET_NOISE = "io.github.muzammilpatel.air7pro.SET_NOISE";
    private static final String MODE = "mode";

    private final Handler main = new Handler(Looper.getMainLooper());
    private EarshotApp app;
    private String shown = "";
    private boolean ending;
    private boolean foreground;
    private boolean stopping;
    private int lastStart;
    private static StatusService running;

    static void start(Context context) {
        // The ACL broadcast may have already started this service. A second foreground
        // start on each handshake is unnecessary while it is watching the same app.
        if (running != null && running.foreground && !running.stopping) return;
        try {
            context.startForegroundService(new Intent(context, StatusService.class));
        } catch (RuntimeException e) { // Android decides when apps may start one from the background
            Log.i("Earshot", "Couldn't start the notification: " + e.getMessage());
        }
    }

    /** Ends it, unless Android is just about to start it again. */
    static void stop() {
        if (running != null) {
            running.stopping = true;
            running.stopSelf(running.lastStart);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        app = EarshotApp.of(this);
        app.watch(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStart = startId;
        stopping = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else {
                startForeground(ID, build());
            }
        } catch (RuntimeException e) {
            Log.w("Earshot", "Couldn't show the notification", e);
            stopping = true;
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        foreground = true;
        if (intent != null && SET_NOISE.equals(intent.getAction())) {
            app.setNoise(intent.getStringExtra(MODE), null);
        }
        shown = "";
        onChanged();
        return START_NOT_STICKY;
    }

    @Override
    public void onChanged() {
        if (!foreground || stopping) return;
        if (app.isConnected() || app.backgroundAudio() || app.sleeping()) {
            ending = false;
            main.removeCallbacks(end);
        } else if (!ending) {
            ending = true;
            main.postDelayed(end, GRACE);
        }
        String now = title() + text() + app.mode() + app.noiseReady();
        if (now.equals(shown)) return;
        Notification notification = build();
        try {
            getSystemService(NotificationManager.class).notify(ID, notification);
            shown = now;
        } catch (RuntimeException unavailable) {
            Log.w("Earshot", "Could not refresh the Bluetooth notification", unavailable);
        }
    }

    private final Runnable end = new Runnable() {
        @Override
        public void run() {
            // Never without the number: a start that is still on its way would crash the app.
            stopping = true;
            stopSelf(lastStart);
            ending = false;
        }
    };

    private String title() {
        return app.deviceName();
    }

    private String text() {
        if (!app.isConnected()) return getString(app.audioStatus());
        Battery battery = app.battery();
        List<String> parts = new ArrayList<>();
        if (battery.left != null) parts.add(getString(R.string.status_left, battery.left));
        if (battery.right != null) parts.add(getString(R.string.status_right, battery.right));
        if (battery.box != null) parts.add(getString(R.string.status_case, battery.box));
        if (battery.chargingLeft || battery.chargingRight || battery.chargingBox)
            parts.add("Charging");
        return parts.isEmpty() ? getString(R.string.status_connected) : String.join("  ", parts);
    }

    private Notification build() {
        Notification.Builder builder = new Notification.Builder(this, EarshotApp.STATUS_CHANNEL)
                .setSmallIcon(R.drawable.ic_mark)
                .setColor(getColor(R.color.signal))
                .setContentTitle(title())
                .setContentText(text())
                .setContentIntent(app.openApp())
                .setCategory(Notification.CATEGORY_STATUS)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(true);
        if (app.noiseReady()) {
            builder.setSubText(getString(Modes.label(app.mode())));
            builder.addAction(action(1, app.lastCancelling(), R.string.mode_cancelling));
            builder.addAction(action(2, "TRANSPARENCY", R.string.mode_transparency));
            builder.addAction(action(3, "OFF", R.string.mode_off));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private Notification.Action action(int code, String mode, int label) {
        Intent intent = new Intent(this, StatusService.class).setAction(SET_NOISE).putExtra(MODE, mode);
        PendingIntent pending = PendingIntent.getForegroundService(this, code, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Icon icon = Icon.createWithResource(this, R.drawable.ic_mark);
        return new Notification.Action.Builder(icon, getString(label), pending).build();
    }

    @Override
    public void onDestroy() {
        running = null;
        app.unwatch(this);
        main.removeCallbacks(end);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
