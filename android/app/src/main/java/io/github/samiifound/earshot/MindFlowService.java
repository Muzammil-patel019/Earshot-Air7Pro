package io.github.samiifound.earshot;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** A user-initiated playback session, independent of the Bluetooth control service. */
public final class MindFlowService extends Service {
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
            if (intent != null && "stop".equals(intent.getAction())) app.stopAmbient();
            if (!app.ambientActive()) stopSelf(id);
        } catch (RuntimeException blocked) {
            app.stopAmbient();
            stopSelf(id);
        }
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent root) {
        EarshotApp.of(this).stopAmbient();
    }
}
