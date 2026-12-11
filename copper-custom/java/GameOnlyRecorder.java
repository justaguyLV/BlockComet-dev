package git.artdeell.mojo.record;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * "Game only" recording. Copies the frames of the game's own render surface (SurfaceView via PixelCopy, or
 * TextureView) into a hardware H.264 encoder. The on-screen controls are separate views drawn on top of the game,
 * so they are simply not in the copied frames: the player keeps seeing and using them, the video does not have them.
 * No screen-capture permission is needed. Video only (no audio).
 */
final class GameOnlyRecorder {
    interface Callback { void onFinished(File file, String error); }

    private final View source;
    private final int w, h, fps, bitrate;
    private final File file;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();

    private MediaCodec codec;
    private MediaMuxer muxer;
    private Surface input;
    private HandlerThread copyThread;
    private Handler copyHandler;
    private Thread drainThread;
    private final Bitmap[] bitmaps = new Bitmap[2];
    private int bitmapIndex;
    private volatile boolean running;
    private volatile boolean inFlight;
    private volatile boolean muxerStarted;
    private int track = -1;
    private long lastPts = -1;
    private volatile long frames;

    android.media.projection.MediaProjection projection; // null = no sound
    private android.media.AudioRecord audio;
    private MediaCodec aac;
    private Thread audioThread;
    private final java.util.concurrent.CountDownLatch audioTrack = new java.util.concurrent.CountDownLatch(1);
    private long baseUs;

    @android.annotation.SuppressLint({"MissingPermission", "NewApi"})
    private void startAudio() {
        if (projection == null || Build.VERSION.SDK_INT < 29) return;
        try {
            audio = new android.media.AudioRecord.Builder()
                    .setAudioFormat(new android.media.AudioFormat.Builder().setSampleRate(44100)
                            .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(android.media.AudioFormat.CHANNEL_IN_STEREO).build())
                    .setAudioPlaybackCaptureConfig(new android.media.AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(android.media.AudioAttributes.USAGE_UNKNOWN).build())
                    .build();
            MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2);
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            f.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192);
            aac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            aac.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            aac.start();
            audio.startRecording();
            audioThread = new Thread(this::pumpAudio, "bc-rec-audio");
        } catch (Exception e) {
            android.util.Log.w("BlockCometRec", "no game audio", e);
            audioThread = null;
        }
    }

    private void pumpAudio() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        byte[] pcm = new byte[4096];
        int t = -1;
        long last = -1;
        try {
            while (running) {
                int n = audio.read(pcm, 0, pcm.length);
                int in = n > 0 ? aac.dequeueInputBuffer(10_000) : -1;
                if (in >= 0) {
                    ByteBuffer b = aac.getInputBuffer(in);
                    b.clear();
                    b.put(pcm, 0, n);
                    aac.queueInputBuffer(in, 0, n, System.nanoTime() / 1000, 0);
                }
                int out;
                while ((out = aac.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        t = muxer.addTrack(aac.getOutputFormat());
                        audioTrack.countDown();
                    } else if (out >= 0) {
                        if (muxerStarted && t >= 0 && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            last = Math.max(last + 1, info.presentationTimeUs - baseUs);
                            info.presentationTimeUs = Math.max(0, last);
                            muxer.writeSampleData(t, aac.getOutputBuffer(out), info);
                        }
                        aac.releaseOutputBuffer(out, false);
                    }
                }
            }
        } catch (Exception e) {
            android.util.Log.w("BlockCometRec", "audio stopped", e);
        }
    }

    GameOnlyRecorder(View source, int w, int h, int fps, int bitrate, File file, Callback callback) {
        this.source = source; this.w = w; this.h = h; this.fps = fps; this.bitrate = bitrate;
        this.file = file; this.callback = callback;
    }

    void start() throws IOException {
        if (Build.VERSION.SDK_INT < 24 && source instanceof SurfaceView) throw new IOException("Android 7 or newer is needed");
        MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        if (Build.VERSION.SDK_INT >= 24) { // say plainly how the colours are encoded, so players do not guess a different range
            fmt.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
            fmt.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            fmt.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        input = codec.createInputSurface();
        codec.start();
        muxer = new MediaMuxer(file.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        bitmaps[0] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bitmaps[1] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bitmaps[0].setHasAlpha(false);
        bitmaps[1].setHasAlpha(false); // the game's alpha channel is not meant to be shown: treat every frame as opaque
        copyThread = new HandlerThread("bc-rec-copy");
        copyThread.start();
        copyHandler = new Handler(copyThread.getLooper());
        startAudio();
        baseUs = System.nanoTime() / 1000;
        running = true;
        if (audioThread != null) audioThread.start();
        drainThread = new Thread(this::drain, "bc-rec-drain");
        drainThread.start();
        main.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (!inFlight) capture();
            main.postDelayed(this, Math.max(1, 1000L / fps));
        }
    };

    private void capture() {
        inFlight = true;
        final Bitmap bmp = bitmaps[bitmapIndex];
        bitmapIndex ^= 1;
        try {
            if (source instanceof SurfaceView && Build.VERSION.SDK_INT >= 24) {
                PixelCopy.request((SurfaceView) source, bmp, result -> {
                    if (result == PixelCopy.SUCCESS) push(bmp);
                    inFlight = false;
                }, copyHandler);
            } else if (source instanceof TextureView) {
                ((TextureView) source).getBitmap(bmp);
                push(bmp);
                inFlight = false;
            } else {
                inFlight = false;
            }
        } catch (Exception e) {
            inFlight = false;
        }
    }

    private void push(Bitmap bmp) {
        synchronized (lock) {
            if (!running) return;
            try {
                Canvas c = input.lockHardwareCanvas();
                c.drawColor(Color.BLACK);
                bmp.setHasAlpha(false);
                c.drawBitmap(bmp, 0, 0, null);
                input.unlockCanvasAndPost(c);
                frames++;
            } catch (Exception ignored) { }
        }
    }

    private void drain() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int idx;
            try { idx = codec.dequeueOutputBuffer(info, 10_000); } catch (Exception e) { break; }
            if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) continue;
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                try {
                    track = muxer.addTrack(codec.getOutputFormat());
                    if (audioThread != null) audioTrack.await(2, java.util.concurrent.TimeUnit.SECONDS);
                    muxer.start();
                    muxerStarted = true;
                } catch (Exception e) { break; }
                continue;
            }
            if (idx < 0) continue;
            ByteBuffer buf = codec.getOutputBuffer(idx);
            if (buf != null && info.size > 0 && muxerStarted && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                long pts = Math.max(lastPts + 1, Math.max(0, info.presentationTimeUs - baseUs)); // strictly increasing
                lastPts = pts;
                info.presentationTimeUs = pts;
                buf.position(info.offset);
                buf.limit(info.offset + info.size);
                try { muxer.writeSampleData(track, buf, info); } catch (Exception ignored) { }
            }
            try { codec.releaseOutputBuffer(idx, false); } catch (Exception e) { break; }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
    }

    boolean isRunning() { return running; }

    /** Finishes the file on a background thread and reports the result on the main thread. */
    void stop() {
        synchronized (lock) {
            if (!running) return;
            running = false;
        }
        main.removeCallbacks(tick);
        new Thread(() -> {
            String error = null;
            synchronized (lock) {
                try { codec.signalEndOfInputStream(); } catch (Exception ignored) { }
            }
            try { drainThread.join(8000); } catch (InterruptedException ignored) { }
            if (audioThread != null) {
                try { audioThread.join(3000); } catch (InterruptedException ignored) { }
            }
            try { if (audio != null) audio.release(); } catch (Exception ignored) { }
            try { if (aac != null) aac.release(); } catch (Exception ignored) { }
            if (projection != null) projection.stop();
            try {
                if (muxerStarted) muxer.stop(); else error = "no frames were captured";
            } catch (Exception e) { error = String.valueOf(e.getMessage()); }
            try { muxer.release(); } catch (Exception ignored) { }
            try { codec.stop(); } catch (Exception ignored) { }
            try { codec.release(); } catch (Exception ignored) { }
            try { input.release(); } catch (Exception ignored) { }
            copyThread.quitSafely();
            if (frames == 0 || error != null) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                if (error == null) error = "no frames were captured";
            }
            final String err = error;
            main.post(() -> callback.onFinished(err == null ? file : null, err));
        }, "bc-rec-stop").start();
    }
}
