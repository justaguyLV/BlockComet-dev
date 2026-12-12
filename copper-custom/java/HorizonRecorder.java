package git.artdeell.mojo.record;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Video recording with game sound for the Minecraft-in-Rust activity. That activity is a NativeActivity whose window
 * belongs to the game, so the record button is a small window of its own. The whole screen is recorded (MediaProjection)
 * together with the game's sound; the button hides while recording and the notification has a Stop action.
 */
public final class HorizonRecorder {
    private HorizonRecorder() {}

    private static final int REQ_PERMISSION = 4210, REQ_CAPTURE = 4211;
    private static TextView sButton;
    private static WindowManager sWindowManager;
    private static GameOnlyRecorder sRecorder;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static boolean ar() { return "ar".equals(Locale.getDefault().getLanguage()); }
    private static String t(String en, String arabic) { return ar() ? arabic : en; }

    /** Called from HorizonActivity.onCreate. Never throws: the game must start even if this fails. */
    public static void attach(Activity act) {
        try {
            final View decor = act.getWindow().getDecorView();
            decor.post(() -> {
                try { show(act, decor); } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    private static void show(Activity act, View decor) {
        if (sButton != null && sWindowManager != null) {
            try { sWindowManager.removeViewImmediate(sButton); } catch (Throwable ignored) { }
        }
        float dp = act.getResources().getDisplayMetrics().density;
        TextView b = new TextView(act);
        b.setText("●");
        b.setTextColor(Color.rgb(255, 70, 70));
        b.setTextSize(18);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(110, 0, 0, 0));
        b.setBackground(bg);
        b.setOnClickListener(v -> toggle(act));
        int size = (int) (40 * dp);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.token = decor.getWindowToken();
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = (int) (12 * dp);
        lp.y = (int) (12 * dp);
        sWindowManager = act.getWindowManager();
        sWindowManager.addView(b, lp);
        sButton = b;
    }

    private static void toggle(Activity act) {
        if (sRecorder != null && sRecorder.isRunning()) { stop(); return; }
        if (Build.VERSION.SDK_INT < 29) {
            Toast.makeText(act, t("Recording with sound needs Android 10 or newer", "التسجيل بالصوت يحتاج أندرويد 10 أو أحدث"), Toast.LENGTH_LONG).show();
            return;
        }
        if (act.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_PERMISSION);
        } else {
            askCapture(act);
        }
    }

    private static void askCapture(Activity act) {
        MediaProjectionManager mpm = (MediaProjectionManager) act.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        act.startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    /** From HorizonActivity.onRequestPermissionsResult. */
    public static void onPermission(Activity act, int request, int[] results) {
        if (request != REQ_PERMISSION) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) askCapture(act);
        else Toast.makeText(act, t("Microphone permission is needed to capture the game sound", "إذن الميكروفون مطلوب لالتقاط صوت اللعبة"), Toast.LENGTH_LONG).show();
    }

    /** From HorizonActivity.onActivityResult; true when the result was ours. */
    public static boolean onResult(Activity act, int request, int result, Intent data) {
        if (request != REQ_CAPTURE) return false;
        if (result == Activity.RESULT_OK && data != null) {
            CaptureService.start(act, result, data, () -> begin(act));
        } else {
            Toast.makeText(act, t("Recording was not allowed", "لم يتم السماح بالتسجيل"), Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private static void begin(Activity act) {
        try {
            if (CaptureService.projection() == null) throw new IllegalStateException("no capture permission");
            SharedPreferences p = act.getSharedPreferences("blockcomet_recorder", Context.MODE_PRIVATE);
            int fps = p.getInt("fps", 30), q = p.getInt("quality", 720);
            DisplayMetrics dm = new DisplayMetrics();
            act.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            float scale = Math.min(1f, (float) q / Math.min(dm.widthPixels, dm.heightPixels));
            int w = Math.max(2, ((int) (dm.widthPixels * scale)) & ~1), h = Math.max(2, ((int) (dm.heightPixels * scale)) & ~1);
            int base = q >= 1080 ? 10_000_000 : q >= 720 ? 5_000_000 : 2_500_000;
            File dir = BlockCometRecorder.recordingsDirFor(act);
            File out = new File(dir, "BlockComet_Rust_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4");
            sRecorder = new GameOnlyRecorder(null, w, h, fps, (int) (base * (fps / 30f)), true, CaptureService.projection(), dm.densityDpi, out, (file, err) -> {
                GameOnlyRecorder finished = sRecorder;
                sRecorder = null;
                CaptureService.release(act);
                setButtonVisible(true);
                Toast.makeText(act, err == null
                        ? t("Video saved: ", "تم حفظ الفيديو: ") + file.getName() + ". " + BlockCometRecorder.soundReport(finished, true)
                        : t("Recording error: ", "خطأ في التسجيل: ") + err, Toast.LENGTH_LONG).show();
            });
            sRecorder.setMic(p.getBoolean("mic", false));
            CaptureService.setStopHandler(() -> MAIN.post(HorizonRecorder::stop));
            sRecorder.start();
            setButtonVisible(false);
            Toast.makeText(act, sRecorder.hasAudio()
                    ? t("Recording with game sound. Stop it from the notification", "يسجّل مع صوت اللعبة. أوقفه من الإشعار")
                    : t("Recording without sound. Stop it from the notification", "يسجّل بدون صوت. أوقفه من الإشعار"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            sRecorder = null;
            CaptureService.release(act);
            setButtonVisible(true);
            Toast.makeText(act, t("Could not start: ", "تعذّر البدء: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static void stop() {
        GameOnlyRecorder r = sRecorder;
        if (r != null && r.isRunning()) r.stop();
    }

    private static void setButtonVisible(boolean visible) {
        if (sButton != null) sButton.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
