package dev.horizon.android;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Android 10+ allows screen/game-audio capture only while a mediaProjection foreground service runs. */
public final class HorizonRecordService extends Service {
    static Runnable onReady;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 29) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("hz_rec", "Recording", NotificationManager.IMPORTANCE_LOW));
            startForeground(7312, new Notification.Builder(this, "hz_rec").setContentTitle("Recording")
                    .setSmallIcon(android.R.drawable.ic_menu_camera).build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        }
        Runnable r = onReady; onReady = null;
        if (r != null) r.run();
        return START_NOT_STICKY;
    }
}
