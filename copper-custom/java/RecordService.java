package git.artdeell.mojo.record;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Android 10+ only allows game-audio capture while a mediaProjection foreground service runs. */
public final class RecordService extends Service {
    static Runnable onReady;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 29) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("bc_rec", "Recording", NotificationManager.IMPORTANCE_LOW));
            startForeground(7311, new Notification.Builder(this, "bc_rec").setContentTitle("BlockComet")
                    .setSmallIcon(android.R.drawable.ic_menu_camera).build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        }
        if (onReady != null) { onReady.run(); onReady = null; }
        return START_NOT_STICKY;
    }
}
