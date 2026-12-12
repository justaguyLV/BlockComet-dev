package git.artdeell.mojo.record;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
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
 * The game's own sound (only this app's) is captured with AudioPlaybackCapture, encoded to AAC and muxed in;
 * that part needs the screen-capture permission (CaptureService) and Android 10.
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
    private long firstPts = -1, lastPts = -1;
    private volatile long frames;

    private final boolean wantAudio;
    private final android.media.projection.MediaProjection screen;
    private final int dpi;
    private android.hardware.display.VirtualDisplay display;
    private AudioRecord audioRecord, micRecord;
    private boolean mic;
    private volatile int peak, readErrors, lastReadError;
    private volatile long capturedFrames;

    /** What the game-sound capture really did, to show after a recording (0..100 for the loudest moment). */
    int audioPeakPercent() { return peak * 100 / 32768; }
    long audioSeconds() { return capturedFrames / RATE; }
    int audioErrors() { return readErrors; }
    int audioLastError() { return lastReadError; }
    private Runnable onSilent;
    void setMic(boolean mic) { this.mic = mic; }
    /** Runs once (main thread) if no game sound has been heard after a few seconds. */
    void setOnSilent(Runnable r) { this.onSilent = r; }
    private MediaCodec audioCodec;
    private Thread audioThread;
    private int audioTrack = -1;
    private volatile boolean audioOn;
    private long startNs, firstPushNs;
    private static final int RATE = 44100;

    GameOnlyRecorder(View source, int w, int h, int fps, int bitrate, boolean audio, File file, Callback callback) {
        this(source, w, h, fps, bitrate, audio, null, 0, file, callback);
    }

    /** screen != null: records the whole screen through a virtual display instead of copying a view. */
    GameOnlyRecorder(View source, int w, int h, int fps, int bitrate, boolean audio,
                     android.media.projection.MediaProjection screen, int dpi, File file, Callback callback) {
        this.source = source; this.w = w; this.h = h; this.fps = fps; this.bitrate = bitrate;
        this.wantAudio = audio; this.screen = screen; this.dpi = dpi; this.file = file; this.callback = callback;
    }

    /** True when the game sound is part of this recording. */
    boolean hasAudio() { return audioOn; }

    private void startAudio() {
        if (!wantAudio || Build.VERSION.SDK_INT < 29 || CaptureService.projection() == null) return;
        try {
            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(CaptureService.projection())
                    .addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).addMatchingUid(android.os.Process.myUid()).build();
            AudioFormat af = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            int buf = Math.max(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT) * 2, 32768);
            audioRecord = new AudioRecord.Builder().setAudioPlaybackCaptureConfig(cfg).setAudioFormat(af).setBufferSizeInBytes(buf).build();
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) { audioRecord.release(); audioRecord = null; return; }
            MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2);
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            if (mic) {
                try {
                    int mb = Math.max(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2, 16384);
                    micRecord = new AudioRecord(android.media.MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, mb);
                    if (micRecord.getState() != AudioRecord.STATE_INITIALIZED) { micRecord.release(); micRecord = null; }
                } catch (Exception e) {
                    if (micRecord != null) { try { micRecord.release(); } catch (Exception ignored) { } micRecord = null; }
                }
            }
            audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            audioCodec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            audioCodec.start();
            audioOn = true;
        } catch (Exception e) {
            audioOn = false;
            if (audioRecord != null) { try { audioRecord.release(); } catch (Exception ignored) { } audioRecord = null; }
            if (audioCodec != null) { try { audioCodec.release(); } catch (Exception ignored) { } audioCodec = null; }
        }
    }

    private void startMuxerIfReady() {
        synchronized (muxLock) {
            if (!muxerStarted && track >= 0 && (!audioOn || audioTrack >= 0)) {
                muxer.start();
                muxerStarted = true;
            }
        }
    }

    private final Object muxLock = new Object();

    private void audioLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        byte[] pcm = new byte[8192], micPcm = new byte[4096];
        long frames = 0, offsetUs = -1;
        boolean eos = false, heard = false, warned = false;
        if (micRecord != null) { try { micRecord.startRecording(); } catch (Exception e) { micRecord.release(); micRecord = null; } }
        try { audioRecord.startRecording(); } catch (Exception e) { audioOn = false; startMuxerIfReady(); return; }
        while (true) {
            if (!eos) {
                int n = audioRecord.read(pcm, 0, pcm.length);
                if (n < 0) { readErrors++; lastReadError = n; }
                if (n > 0) {
                    for (int i = 0; i + 1 < n; i += 2) {
                        int v = Math.abs((short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8)));
                        if (v > peak) peak = v;
                    }
                    heard = peak > 30;
                    if (micRecord != null) {
                        int m = micRecord.read(micPcm, 0, Math.min(n / 2, micPcm.length), AudioRecord.READ_NON_BLOCKING);
                        // the microphone is mono: add each sample to the left and the right game channel
                        for (int i = 0; i + 1 < m; i += 2) {
                            int sample = (short) ((micPcm[i] & 0xff) | (micPcm[i + 1] << 8));
                            for (int ch = 0; ch < 2; ch++) {
                                int at = i * 2 + ch * 2;
                                int mixed = (short) ((pcm[at] & 0xff) | (pcm[at + 1] << 8)) + sample;
                                mixed = Math.max(-32768, Math.min(32767, mixed));
                                pcm[at] = (byte) mixed;
                                pcm[at + 1] = (byte) (mixed >> 8);
                            }
                        }
                    }
                    if (!heard && !warned && onSilent != null && frames > RATE * 6L) { warned = true; main.post(onSilent); }
                    if (offsetUs < 0) offsetUs = Math.max(0, (System.nanoTime() - startNs) / 1000);
                    int in = audioCodec.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        ByteBuffer b = audioCodec.getInputBuffer(in);
                        b.clear();
                        b.put(pcm, 0, n);
                        audioCodec.queueInputBuffer(in, 0, n, offsetUs + frames * 1_000_000L / RATE, 0);
                        frames += n / 4; // 16-bit stereo
                        capturedFrames = frames;
                    }
                }
                if (!running) {
                    int in = audioCodec.dequeueInputBuffer(100_000);
                    if (in >= 0) {
                        audioCodec.queueInputBuffer(in, 0, 0, offsetUs + frames * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        eos = true;
                    }
                }
            }
            int idx = audioCodec.dequeueOutputBuffer(info, eos ? 20_000 : 0);
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                try {
                    synchronized (muxLock) { audioTrack = muxer.addTrack(audioCodec.getOutputFormat()); }
                    startMuxerIfReady();
                } catch (Exception e) { break; }
            } else if (idx >= 0) {
                ByteBuffer buf = audioCodec.getOutputBuffer(idx);
                if (buf != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    synchronized (muxLock) {
                        if (muxerStarted && audioTrack >= 0) {
                            buf.position(info.offset);
                            buf.limit(info.offset + info.size);
                            try { muxer.writeSampleData(audioTrack, buf, info); } catch (Exception ignored) { }
                        }
                    }
                }
                audioCodec.releaseOutputBuffer(idx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }
        try { audioRecord.stop(); } catch (Exception ignored) { }
        if (micRecord != null) { try { micRecord.stop(); micRecord.release(); } catch (Exception ignored) { } }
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
        startNs = System.nanoTime();
        startAudio();
        bitmaps[0] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bitmaps[1] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bitmaps[0].setHasAlpha(false);
        bitmaps[1].setHasAlpha(false); // the game's alpha channel is not meant to be shown: treat every frame as opaque
        copyThread = new HandlerThread("bc-rec-copy");
        copyThread.start();
        copyHandler = new Handler(copyThread.getLooper());
        running = true;
        drainThread = new Thread(this::drain, "bc-rec-drain");
        drainThread.start();
        if (audioOn) { audioThread = new Thread(this::audioLoop, "bc-rec-audio"); audioThread.start(); }
        if (screen != null) {
            firstPushNs = startNs;
            display = screen.createVirtualDisplay("BlockComet", w, h, dpi,
                    android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, input, null, null);
        } else {
            main.post(tick);
        }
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
                if (firstPushNs == 0) firstPushNs = System.nanoTime();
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
                    synchronized (muxLock) { track = muxer.addTrack(codec.getOutputFormat()); }
                    startMuxerIfReady();
                } catch (Exception e) { break; }
                continue;
            }
            if (idx < 0) continue;
            ByteBuffer buf = codec.getOutputBuffer(idx);
            if (buf != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                if (firstPts < 0) firstPts = info.presentationTimeUs;
                // line the video up with the sound: both clocks start when the recording starts
                long offset = firstPushNs == 0 ? 0 : Math.max(0, (firstPushNs - startNs) / 1000);
                long pts = Math.max(lastPts + 1, info.presentationTimeUs - firstPts + offset); // strictly increasing
                lastPts = pts;
                info.presentationTimeUs = pts;
                buf.position(info.offset);
                buf.limit(info.offset + info.size);
                synchronized (muxLock) {
                    if (muxerStarted) { try { muxer.writeSampleData(track, buf, info); if (screen != null) frames++; } catch (Exception ignored) { } }
                }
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
        if (display != null) { try { display.release(); } catch (Exception ignored) { } }
        new Thread(() -> {
            String error = null;
            synchronized (lock) {
                try { codec.signalEndOfInputStream(); } catch (Exception ignored) { }
            }
            try { drainThread.join(8000); } catch (InterruptedException ignored) { }
            if (audioThread != null) { try { audioThread.join(8000); } catch (InterruptedException ignored) { } }
            if (audioCodec != null) { try { audioCodec.stop(); } catch (Exception ignored) { } try { audioCodec.release(); } catch (Exception ignored) { } }
            if (audioRecord != null) { try { audioRecord.release(); } catch (Exception ignored) { } }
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
