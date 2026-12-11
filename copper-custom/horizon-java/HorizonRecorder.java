package dev.horizon.android;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.*;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Floating record button: screen + game audio -> Movies/Horizon (MP4). Android 10+ for sound. */
public final class HorizonRecorder {
    public static final int REQUEST = 4201;
    private static HorizonRecorder cur;
    private static TextView button;

    private final Activity act;
    private final MediaProjection projection;
    private MediaCodec venc, aenc;
    private MediaMuxer muxer;
    private VirtualDisplay display;
    private AudioRecord audio;
    private ParcelFileDescriptor pfd;
    private Uri uri;
    private volatile boolean running, muxerStarted;
    private final CountDownLatch audioTrackReady = new CountDownLatch(1);
    private long baseUs;
    private Thread vt, at;

    private HorizonRecorder(Activity a, MediaProjection p) { act = a; projection = p; }

    // ---------- button ----------
    public static void attachButton(final Activity act) {
        act.runOnUiThread(() -> {
            try {
                float d = act.getResources().getDisplayMetrics().density;
                button = new TextView(act);
                button.setText("\u25CF");
                button.setTextColor(Color.WHITE);
                button.setGravity(Gravity.CENTER);
                button.setTextSize(18);
                button.setAlpha(0.75f);
                paint(false);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (44 * d), (int) (44 * d),
                        Gravity.TOP | Gravity.END);
                lp.setMargins(0, (int) (56 * d), (int) (12 * d), 0);
                button.setOnTouchListener(new View.OnTouchListener() {
                    float sx, sy, ox, oy; boolean moved;
                    @Override public boolean onTouch(View v, MotionEvent e) {
                        switch (e.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                sx = e.getRawX(); sy = e.getRawY(); ox = v.getTranslationX(); oy = v.getTranslationY(); moved = false;
                                return true;
                            case MotionEvent.ACTION_MOVE:
                                if (Math.abs(e.getRawX() - sx) + Math.abs(e.getRawY() - sy) > 12 * d) moved = true;
                                if (moved) { v.setTranslationX(ox + e.getRawX() - sx); v.setTranslationY(oy + e.getRawY() - sy); }
                                return true;
                            case MotionEvent.ACTION_UP:
                                if (!moved) toggle(act);
                                return true;
                        }
                        return false;
                    }
                });
                act.addContentView(button, lp);
            } catch (Throwable t) { android.util.Log.w("HorizonRec", "button", t); }
        });
    }

    private static void paint(boolean rec) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(rec ? Color.rgb(220, 30, 30) : Color.argb(170, 20, 20, 20));
        g.setStroke(3, Color.WHITE);
        button.setBackground(g);
    }

    private static void toast(Activity a, String s) { a.runOnUiThread(() -> Toast.makeText(a, s, Toast.LENGTH_SHORT).show()); }

    private static void toggle(Activity act) {
        if (cur != null) { cur.stop(); return; }
        if (Build.VERSION.SDK_INT >= 23 && act.checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
            act.requestPermissions(new String[] {"android.permission.RECORD_AUDIO"}, 4202);
        }
        MediaProjectionManager m = (MediaProjectionManager) act.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        act.startActivityForResult(m.createScreenCaptureIntent(), REQUEST);
    }

    public static void onProjectionResult(final Activity act, final int result, final Intent data) {
        if (result != Activity.RESULT_OK || data == null) { toast(act, "Recording not allowed"); return; }
        final MediaProjectionManager m = (MediaProjectionManager) act.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        HorizonRecordService.onReady = () -> {
            try {
                HorizonRecorder r = new HorizonRecorder(act, m.getMediaProjection(result, data));
                r.start();
                cur = r;
                act.runOnUiThread(() -> paint(true));
                toast(act, "Recording started");
            } catch (Throwable t) {
                android.util.Log.e("HorizonRec", "start failed", t);
                act.stopService(new Intent(act, HorizonRecordService.class));
                toast(act, "Recording failed: " + t.getClass().getSimpleName());
            }
        };
        Intent s = new Intent(act, HorizonRecordService.class);
        if (Build.VERSION.SDK_INT >= 26) act.startForegroundService(s); else act.startService(s);
    }

    // ---------- recording ----------
    private void start() throws Exception {
        DisplayMetrics dm = new DisplayMetrics();
        act.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        float scale = Math.min(1f, 1280f / Math.max(dm.widthPixels, dm.heightPixels));
        int w = ((int) (dm.widthPixels * scale)) & ~1, h = ((int) (dm.heightPixels * scale)) & ~1;

        MediaFormat vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        vf.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        vf.setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000);
        vf.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        venc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        venc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface in = venc.createInputSurface();
        venc.start();

        String name = "Horizon_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".mp4";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Horizon");
            uri = act.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
            pfd = act.getContentResolver().openFileDescriptor(uri, "rw");
            muxer = new MediaMuxer(pfd.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        } else {
            File dir = new File(act.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Horizon");
            dir.mkdirs();
            muxer = new MediaMuxer(new File(dir, name).getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        }

        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { if (cur == HorizonRecorder.this) stop(); }
        }, new Handler(Looper.getMainLooper()));
        display = projection.createVirtualDisplay("HorizonRec", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, in, null, null);

        startAudio();
        baseUs = System.nanoTime() / 1000;
        running = true;
        vt = new Thread(this::pumpVideo, "hz-rec-video");
        vt.start();
        if (at != null) at.start();
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void startAudio() {
        if (Build.VERSION.SDK_INT < 29 || act.checkSelfPermission("android.permission.RECORD_AUDIO") != 0) return;
        try {
            audio = new AudioRecord.Builder()
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(44100)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build())
                    .setAudioPlaybackCaptureConfig(new AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build())
                    .build();
            MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2);
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            f.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192);
            aenc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            aenc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            aenc.start();
            audio.startRecording();
            at = new Thread(this::pumpAudio, "hz-rec-audio");
        } catch (Throwable e) {
            android.util.Log.w("HorizonRec", "no game audio", e);
            at = null;
        }
    }

    private void pumpVideo() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int track = -1;
        long last = -1;
        try {
            while (running) {
                int o = venc.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(venc.getOutputFormat());
                    if (at != null) audioTrackReady.await(2, TimeUnit.SECONDS);
                    muxer.start();
                    muxerStarted = true;
                } else if (o >= 0) {
                    if (muxerStarted && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        last = Math.max(last + 1, info.presentationTimeUs - baseUs);
                        info.presentationTimeUs = Math.max(0, last);
                        muxer.writeSampleData(track, venc.getOutputBuffer(o), info);
                    }
                    venc.releaseOutputBuffer(o, false);
                }
            }
        } catch (Throwable e) { android.util.Log.w("HorizonRec", "video stopped", e); }
    }

    private void pumpAudio() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        byte[] pcm = new byte[4096];
        int t = -1;
        long last = -1;
        try {
            while (running) {
                int n = audio.read(pcm, 0, pcm.length);
                int in = n > 0 ? aenc.dequeueInputBuffer(10_000) : -1;
                if (in >= 0) {
                    ByteBuffer b = aenc.getInputBuffer(in);
                    b.clear(); b.put(pcm, 0, n);
                    aenc.queueInputBuffer(in, 0, n, System.nanoTime() / 1000, 0);
                }
                int o;
                while ((o = aenc.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        t = muxer.addTrack(aenc.getOutputFormat());
                        audioTrackReady.countDown();
                    } else if (o >= 0) {
                        if (muxerStarted && t >= 0 && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            last = Math.max(last + 1, info.presentationTimeUs - baseUs);
                            info.presentationTimeUs = Math.max(0, last);
                            muxer.writeSampleData(t, aenc.getOutputBuffer(o), info);
                        }
                        aenc.releaseOutputBuffer(o, false);
                    }
                }
            }
        } catch (Throwable e) { android.util.Log.w("HorizonRec", "audio stopped", e); }
    }

    private synchronized void stop() {
        if (!running) return;
        running = false;
        cur = null;
        new Thread(() -> {
            try { if (vt != null) vt.join(3000); if (at != null) at.join(3000); } catch (InterruptedException ignored) { }
            try { if (display != null) display.release(); } catch (Throwable ignored) { }
            try { if (audio != null) audio.release(); } catch (Throwable ignored) { }
            try { if (aenc != null) aenc.release(); } catch (Throwable ignored) { }
            try { venc.release(); } catch (Throwable ignored) { }
            boolean ok = false;
            try { if (muxerStarted) { muxer.stop(); ok = true; } } catch (Throwable ignored) { }
            try { muxer.release(); } catch (Throwable ignored) { }
            try { if (pfd != null) pfd.close(); } catch (Throwable ignored) { }
            try { projection.stop(); } catch (Throwable ignored) { }
            act.stopService(new Intent(act, HorizonRecordService.class));
            if (!ok && uri != null) act.getContentResolver().delete(uri, null, null);
            act.runOnUiThread(() -> paint(false));
            toast(act, ok ? "Saved to Movies/Horizon" : "Recording was empty");
        }, "hz-rec-stop").start();
    }
}
