package io.github.samiifound.earshot;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** A user-initiated playback session, independent of the Bluetooth control service. */
public final class MindFlowService extends Service implements EarshotApp.Watcher {
    private int foregroundStart;

    @Override public void onCreate() {
        super.onCreate();
        EarshotApp.of(this).watch(this);
    }

    @Override public void onDestroy() {
        EarshotApp.of(this).unwatch(this);
        super.onDestroy();
    }

    @Override public void onChanged() {
        // Focus may be denied before Android delivers onStartCommand. Fulfil the
        // foreground start first, then stop only the delivered service request.
        if (foregroundStart != 0 && !EarshotApp.of(this).ambientInBackground()) {
            stopSelf(foregroundStart);
            foregroundStart = 0;
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        EarshotApp app = EarshotApp.of(this);
        try {
            PendingIntent stop = PendingIntent.getService(this, 42,
                    new Intent(this, MindFlowService.class).setAction("stop"),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(this, EarshotApp.STATUS_CHANNEL)
                    .setSmallIcon(R.drawable.ic_mark).setContentTitle("Earshot · MindFlow")
                    .setContentText("Playing ambient sound").setContentIntent(app.openApp())
                    .setCategory(Notification.CATEGORY_TRANSPORT).setOngoing(true)
                    .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stop).build())
                    .build();
            startForeground(42, n);
            foregroundStart = id;
            if (intent != null && "stop".equals(intent.getAction()) && app.ambientInBackground())
                app.stopAmbient();
            onChanged();
        } catch (RuntimeException blocked) {
            if (app.ambientInBackground()) app.stopAmbient();
            stopSelf(id);
        }
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent root) {
        EarshotApp app = EarshotApp.of(this);
        if (app.ambientInBackground()) app.stopAmbient();
    }
}
