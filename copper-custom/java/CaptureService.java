package git.artdeell.mojo.record;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Holds the screen-capture permission while a video is recorded. Android only hands out the game's sound
 * (AudioPlaybackCapture) to an app that runs a foreground service of the mediaProjection type.
 */
public final class CaptureService extends Service {
    private static final String CHANNEL = "blockcomet_capture";
    private static final String EXTRA_CODE = "code", EXTRA_DATA = "data";
    private static volatile MediaProjection sProjection;
    private static volatile Runnable sReady;
    private static volatile Runnable sStop;
    private static final String ACTION_STOP = "git.artdeell.mojo.record.STOP";

    /** What the notification's Stop button does. */
    static void setStopHandler(Runnable r) { sStop = r; }

    /** The permission for the running capture, or null. */
    static MediaProjection projection() { return sProjection; }

    /** The service class that lives in the caller's process: the game runs in ":game", the rest in the main process. */
    private static Class<?> serviceFor(Context c) {
        String process = Build.VERSION.SDK_INT >= 28 ? android.app.Application.getProcessName() : null;
        return process != null && process.endsWith(":game") ? CaptureService.class : CaptureServiceMain.class;
    }

    /** Starts the service with the result of the system capture dialog; onReady runs on the main thread. */
    static void start(Context c, int resultCode, Intent data, Runnable onReady) {
        sReady = onReady;
        Intent i = new Intent(c, serviceFor(c)).putExtra(EXTRA_CODE, resultCode).putExtra(EXTRA_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void release(Context c) {
        MediaProjection p = sProjection;
        sProjection = null;
        sReady = null;
        sStop = null;
        if (p != null) {
            try { p.stop(); } catch (Exception ignored) { }
        }
        c.stopService(new Intent(c, serviceFor(c)));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return handle(this, intent);
    }

    /** Shared by both service classes. */
    static int handle(Service service, Intent intent) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            Runnable stop = sStop;
            if (stop != null) stop.run();
            return Service.START_NOT_STICKY;
        }
        if (intent == null || !intent.hasExtra(EXTRA_DATA)) { service.stopSelf(); return Service.START_NOT_STICKY; }
        NotificationManager nm = (NotificationManager) service.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "BlockComet recording", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(service, CHANNEL) : new Notification.Builder(service);
        b.setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("BlockComet")
                .setContentText("Recording the game").setOngoing(true);
        if (Build.VERSION.SDK_INT >= 23) {
            android.app.PendingIntent stopIntent = android.app.PendingIntent.getService(service, 1,
                    new Intent(service, service.getClass()).setAction(ACTION_STOP), android.app.PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(service, android.R.drawable.ic_media_pause),
                    "Stop", stopIntent).build());
        }
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) service.startForeground(4210, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else service.startForeground(4210, n);
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) service.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            MediaProjection p = mpm.getMediaProjection(intent.getIntExtra(EXTRA_CODE, 0), (Intent) intent.getParcelableExtra(EXTRA_DATA));
            p.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { sProjection = null; }
            }, new Handler(Looper.getMainLooper()));
            sProjection = p;
        } catch (Exception e) {
            sProjection = null;
        }
        Runnable ready = sReady;
        sReady = null;
        if (ready != null) new Handler(Looper.getMainLooper()).post(ready);
        return Service.START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
