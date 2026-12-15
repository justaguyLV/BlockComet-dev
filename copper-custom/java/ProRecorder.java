package git.artdeell.mojo.record;

import android.content.Context;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.Looper;

import com.pedro.common.ConnectChecker;
import com.pedro.encoder.input.sources.audio.AudioSource;
import com.pedro.encoder.input.sources.audio.InternalAudioSource;
import com.pedro.encoder.input.sources.audio.MixAudioSource;
import com.pedro.encoder.input.sources.video.ScreenSource;
import com.pedro.library.base.recording.RecordController;
import com.pedro.library.generic.GenericStream;

import java.io.File;

/** Screen recording with the game's sound (and optionally the microphone), built on RootEncoder (Apache-2.0). */
final class ProRecorder {
    interface Callback { void onFinished(File file, String error); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final GenericStream stream;
    private final File file;
    private final Callback callback;
    private boolean running;

    /** Needs Android 10, the RECORD_AUDIO permission and a running CaptureService. */
    ProRecorder(Context c, MediaProjection projection, int w, int h, int fps, int bitrate, boolean mic,
                File file, Callback callback) {
        this.file = file;
        this.callback = callback;
        AudioSource audio = mic ? new MixAudioSource(projection, null, 0) : new InternalAudioSource(projection, null);
        stream = new GenericStream(c.getApplicationContext(), new ConnectChecker() {
            @Override public void onConnectionStarted(String url) { }
            @Override public void onConnectionSuccess() { }
            @Override public void onConnectionFailed(String reason) { }
            @Override public void onNewBitrate(long bitrate) { }
            @Override public void onDisconnect() { }
            @Override public void onAuthError() { }
            @Override public void onAuthSuccess() { }
        }, new ScreenSource(c.getApplicationContext(), projection), audio);
        // keep producing frames while the picture does not change
        stream.getGlInterface().setForceRender(true, fps);
        if (!stream.prepareVideo(w, h, bitrate, fps) || !stream.prepareAudio(48000, true, 192_000)) {
            stream.release();
            throw new IllegalStateException("this device rejected the recording settings");
        }
    }

    boolean isRunning() { return running; }

    void start() throws Exception {
        try {
            stream.startRecord(file.getAbsolutePath(), new RecordController.Listener() {
                @Override public void onStatusChange(RecordController.Status status) { }
                @Override public void onNewBitrate(long bitrate) { }
                @Override public void onError(Exception e) { main.post(() -> finish(String.valueOf(e.getMessage()))); }
            });
            running = true;
        } catch (Exception e) {
            stream.release();
            throw e;
        }
    }

    void stop() { finish(null); }

    private void finish(String error) {
        if (!running) return;
        running = false;
        try {
            stream.stopRecord();
        } catch (Exception e) {
            if (error == null) error = String.valueOf(e.getMessage());
        }
        stream.release();
        callback.onFinished(file, error);
    }
}
