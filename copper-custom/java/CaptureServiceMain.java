package git.artdeell.mojo.record;

/**
 * Same service, declared in the app's main process. The game (GameActivity) runs in the ":game" process and the
 * Minecraft-in-Rust activity in the main one; the capture permission and the callbacks are static, so the service has
 * to live in the same process as the code that records.
 */
public final class CaptureServiceMain extends android.app.Service {
    @Override public android.os.IBinder onBind(android.content.Intent intent) { return null; }
    @Override public int onStartCommand(android.content.Intent intent, int flags, int startId) {
        return CaptureService.handle(this, intent);
    }
}
