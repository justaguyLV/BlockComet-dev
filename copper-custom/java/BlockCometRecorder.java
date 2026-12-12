package git.artdeell.mojo.record;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import git.artdeell.mojo.game.GameActivity;
import git.artdeell.mojo.input.ControlLayout;
import git.artdeell.mojo.input.buttons.ControlInterface;

/**
 * BlockComet in-game video recording. Wraps the open-source HBRecorder library (MIT), which uses Android's own
 * screen-capture API, so it behaves the same on every device (no per-chip or per-vendor code).
 * Videos are saved in the launcher's own folder (Android/data/&lt;app&gt;/files/Recordings) and listed in "My videos".
 */
public final class BlockCometRecorder {
    private BlockCometRecorder() {}

    private static final String PREFS = "blockcomet_recorder";
    private static GameActivity sActivity;
    private static boolean sControlsWereVisible;
    private static boolean sControlsHidden;
    private static int[] sSavedVisibility = new int[0];
    private static GameOnlyRecorder sGame;

    private static boolean ar() { return "ar".equals(Locale.getDefault().getLanguage()); }
    private static String t(String en, String arabic) { return ar() ? arabic : en; }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** The in-game menu entries plus our own. */
    public static String[] menuItems(Context c, String[] base) {
        String[] out = Arrays.copyOf(base, base.length + 1);
        out[base.length] = t("Video recording", "تسجيل الفيديو");
        return out;
    }

    public static File recordingsDirFor(Context c) { return recordingsDir(c); }

    public static File recordingsDir(Context c) {
        File base = c.getExternalFilesDir("Recordings");
        if (base == null) base = new File(c.getFilesDir(), "Recordings");
        //noinspection ResultOfMethodCallIgnored
        base.mkdirs();
        return base;
    }

    // ---- main dialog -------------------------------------------------------------------------------------------

    public static void open(GameActivity act) {
        sActivity = act;
        boolean busy = sGame != null && sGame.isRunning();
        if (!busy) setControlsHidden(false);
        String[] items = {
                busy ? t("Stop recording", "إيقاف التسجيل") : t("Start recording", "بدء التسجيل"),
                t("Recording settings", "إعدادات التسجيل"),
                t("My videos", "فيديوهاتي")
        };
        new AlertDialog.Builder(act).setTitle(t("Video recording", "تسجيل الفيديو"))
                .setItems(items, (d, which) -> {
                    if (which == 0) { if (busy) stop(act); else start(act); }
                    else if (which == 1) settings(act);
                    else videos(act);
                }).show();
    }

    // ---- settings ----------------------------------------------------------------------------------------------

    private static final int[] FPS = {24, 30, 60};
    private static final int[] QUALITY = {480, 720, 1080};

    private static int next(int[] values, int cur) {
        for (int i = 0; i < values.length; i++) if (values[i] == cur) return values[(i + 1) % values.length];
        return values[0];
    }

    private static void settings(GameActivity act) {
        SharedPreferences p = prefs(act);
        int fps = p.getInt("fps", 30), q = p.getInt("quality", 720);
        boolean mic = p.getBoolean("mic", false), hide = p.getBoolean("hide_controls", true);
        boolean gameOnly = p.getBoolean("game_only", true);
        String on = t("on", "مفعّل"), off = t("off", "متوقف");
        String[] items = {
                "FPS: " + fps,
                t("Quality: ", "الجودة: ") + q + "p",
                t("Microphone, mixed with the game sound: ", "الميكروفون، ينمزج مع صوت اللعبة: ") + (mic ? on : off),
                t("Game only: controls stay on your screen, not in the video: ", "اللعبة فقط: الأزرار لك وما تظهر في الفيديو: ") + (gameOnly ? on : off),
                t("Full-screen mode: hide controls: ", "وضع الشاشة الكاملة: إخفاء الأزرار: ") + (hide ? on : off)
        };
        new AlertDialog.Builder(act).setTitle(t("Recording settings", "إعدادات التسجيل"))
                .setItems(items, (d, which) -> {
                    SharedPreferences.Editor e = p.edit();
                    if (which == 0) e.putInt("fps", next(FPS, fps));
                    else if (which == 1) e.putInt("quality", next(QUALITY, q));
                    else if (which == 2) e.putBoolean("mic", !mic);
                    else if (which == 3) e.putBoolean("game_only", !gameOnly);
                    else e.putBoolean("hide_controls", !hide);
                    e.apply();
                    settings(act); // show the new value
                })
                .setPositiveButton(t("Back", "رجوع"), (d, w) -> open(act)).show();
    }

    // ---- start / stop ------------------------------------------------------------------------------------------

    /** Game sound always goes into the video; the microphone is added on top when it is switched on. */
    private static void start(GameActivity act) {
        boolean gameOnly = prefs(act).getBoolean("game_only", true);
        if (Build.VERSION.SDK_INT < 29) {
            if (!gameOnly) {
                Toast.makeText(act, t("Full-screen recording needs Android 10 or newer", "تسجيل الشاشة الكاملة يحتاج أندرويد 10 أو أحدث"), Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(act, t("Game sound needs Android 10 or newer: recording without sound", "صوت اللعبة يحتاج أندرويد 10 أو أحدث: التسجيل بدون صوت"), Toast.LENGTH_LONG).show();
            beginRecording(act, false);
            return;
        }
        if (ContextCompat.checkSelfPermission(act, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { askCapture(act); return; }
        final ActivityResultLauncher<?>[] holder = new ActivityResultLauncher<?>[1];
        ActivityResultLauncher<String> l = act.getActivityResultRegistry().register("bc_rec_perm_" + System.nanoTime(),
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (holder[0] != null) holder[0].unregister();
                    if (granted) { askCapture(act); return; }
                    soundPermissionDialog(act, gameOnly);
                });
        holder[0] = l;
        l.launch(android.Manifest.permission.RECORD_AUDIO);
    }

    /** Android only hands out the game sound to an app that has the microphone permission: send the user to allow it. */
    private static void soundPermissionDialog(GameActivity act, boolean gameOnly) {
        new AlertDialog.Builder(act).setTitle(t("Game sound is off", "صوت اللعبة مطفي"))
                .setMessage(t("Android only lets an app record the game's sound when the Microphone permission is allowed. Open the settings, allow Microphone, then record again.",
                        "أندرويد ما يسمح للتطبيق يسجّل صوت اللعبة إلا إذا إذن الميكروفون مسموح. افتح الإعدادات، اسمح بالميكروفون، وبعدها سجّل من جديد."))
                .setPositiveButton(t("Open settings", "فتح الإعدادات"), (d, w) -> act.startActivity(
                        new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + act.getPackageName()))))
                .setNegativeButton(gameOnly ? t("Record without sound", "سجّل بدون صوت") : t("Cancel", "إلغاء"),
                        (d, w) -> { if (gameOnly) beginRecording(act, false); })
                .show();
    }

    private static void askCapture(GameActivity act) {
        android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager) act.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        final ActivityResultLauncher<?>[] holder = new ActivityResultLauncher<?>[1];
        ActivityResultLauncher<Intent> l = act.getActivityResultRegistry().register("bc_rec_cap_" + System.nanoTime(),
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (holder[0] != null) holder[0].unregister();
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        CaptureService.start(act, result.getResultCode(), result.getData(), () -> beginRecording(act, true));
                    } else {
                        Toast.makeText(act, t("Recording was not allowed", "لم يتم السماح بالتسجيل"), Toast.LENGTH_SHORT).show();
                        if (prefs(act).getBoolean("game_only", true)) beginRecording(act, false);
                    }
                });
        holder[0] = l;
        l.launch(mpm.createScreenCaptureIntent());
    }

    private static void stop(GameActivity act) {
        if (sGame != null && sGame.isRunning()) {
            Toast.makeText(act, t("Saving the video...", "جاري حفظ الفيديو..."), Toast.LENGTH_SHORT).show();
            sGame.stop();
        }
        setControlsHidden(false);
    }

    /** One line that says what happened to the game sound, so a missing sound can be explained. */
    static String soundReport(GameOnlyRecorder r, boolean wanted) {
        if (!wanted) return t("Game sound: not recorded (no permission).", "صوت اللعبة: ما انسجّل (بدون إذن).");
        if (r == null || !r.hasAudio()) return t("Game sound: the capture could not start.", "صوت اللعبة: تعذّر بدء الالتقاط.");
        String detail = " (" + r.audioSeconds() + "s, " + r.audioErrors() + " errors" + (r.audioErrors() > 0 ? " " + r.audioLastError() : "") + ")";
        if (r.audioPeakPercent() == 0) return t("Game sound: SILENT, nothing reached the recorder", "صوت اللعبة: صامت، ما وصل شيء للمسجّل") + detail;
        return t("Game sound: captured, loudest ", "صوت اللعبة: انسجّل، أعلى مستوى ") + r.audioPeakPercent() + "%" + detail;
    }

    private static void ui(Runnable r) {
        if (sActivity != null) sActivity.runOnUiThread(r);
    }

    /**
     * Hides every on-screen control while recording and puts them back afterwards, in the state they were in.
     * Copper never hides its own "GUI" and "Mouse" buttons (they bring the controls back), so they are hidden here
     * by hand too, or they would stay in the video. Only ControlInterface views are touched: the ControlLayout also
     * holds the game view itself and the menu (drawer) button. The recording is stopped from the in-game menu.
     */
    private static void setControlsHidden(boolean hide) {
        if (sActivity == null) return;
        ControlLayout layout = sActivity.bcControlLayout();
        if (layout == null) return;
        if (hide && !sControlsHidden) {
            sControlsWereVisible = layout.areControlVisible();
            int n = layout.getChildCount();
            sSavedVisibility = new int[n];
            for (int i = 0; i < n; i++) sSavedVisibility[i] = layout.getChildAt(i).getVisibility();
            layout.setControlVisible(false);   // keeps them hidden when the game switches between menu and play
            for (int i = 0; i < n; i++) {
                View child = layout.getChildAt(i);
                if (child instanceof ControlInterface) child.setVisibility(View.GONE); // never the game view or the menu button
            }
            sControlsHidden = true;
        } else if (!hide && sControlsHidden) {
            layout.setControlVisible(sControlsWereVisible);
            int n = Math.min(layout.getChildCount(), sSavedVisibility.length);
            for (int i = 0; i < n; i++) {
                View child = layout.getChildAt(i);
                if (child instanceof ControlInterface) child.setVisibility(sSavedVisibility[i]);
            }
            sControlsHidden = false;
        }
    }

    // ---- game only ---------------------------------------------------------------------------------------------

    private static View findRenderView(View v) {
        if (v instanceof android.view.SurfaceView || v instanceof android.view.TextureView) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = findRenderView(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    /** sound: the capture permission is held, so the game sound can be recorded. */
    private static void beginRecording(GameActivity act, boolean sound) {
        SharedPreferences p = prefs(act);
        boolean gameOnly = p.getBoolean("game_only", true);
        boolean mic = sound && p.getBoolean("mic", false)
                && ContextCompat.checkSelfPermission(act, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        int fps = p.getInt("fps", 30), q = p.getInt("quality", 720);
        int base = q >= 1080 ? 10_000_000 : q >= 720 ? 5_000_000 : 2_500_000;
        int bitrate = (int) (base * (fps / 30f));
        File out = new File(recordingsDir(act), "BlockComet_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4");
        sActivity = act;
        GameOnlyRecorder.Callback done = (file, err) -> {
            GameOnlyRecorder finished = sGame;
            sGame = null;
            CaptureService.release(act);
            setControlsHidden(false);
            if (err == null) Toast.makeText(act, t("Video saved in My videos. ", "تم حفظ الفيديو في فيديوهاتي. ") + soundReport(finished, sound), Toast.LENGTH_LONG).show();
            else Toast.makeText(act, t("Recording error: ", "خطأ في التسجيل: ") + err, Toast.LENGTH_LONG).show();
        };
        try {
            if (gameOnly) {
                int id = act.getResources().getIdentifier("main_game_render_view", "id", act.getPackageName());
                View root = id == 0 ? null : act.findViewById(id);
                View rv = root == null ? null : findRenderView(root);
                if (rv == null || rv.getWidth() <= 0 || rv.getHeight() <= 0) {
                    CaptureService.release(act);
                    Toast.makeText(act, t("The game is not ready to record yet", "اللعبة ما جهزت للتسجيل بعد"), Toast.LENGTH_LONG).show();
                    return;
                }
                float scale = Math.min(1f, (float) q / Math.min(rv.getWidth(), rv.getHeight()));
                int outW = Math.max(2, ((int) (rv.getWidth() * scale)) & ~1), outH = Math.max(2, ((int) (rv.getHeight() * scale)) & ~1);
                sGame = new GameOnlyRecorder(rv, outW, outH, fps, bitrate, sound, out, done);
            } else {
                if (CaptureService.projection() == null) throw new IllegalStateException("no capture permission");
                DisplayMetrics dm = new DisplayMetrics();
                act.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
                float scale = Math.min(1f, (float) q / Math.min(dm.widthPixels, dm.heightPixels));
                int outW = Math.max(2, ((int) (dm.widthPixels * scale)) & ~1), outH = Math.max(2, ((int) (dm.heightPixels * scale)) & ~1);
                sGame = new GameOnlyRecorder(null, outW, outH, fps, bitrate, sound, CaptureService.projection(), dm.densityDpi, out, done);
                if (p.getBoolean("hide_controls", true)) setControlsHidden(true);
            }
            sGame.setMic(mic);
            sGame.setOnSilent(() -> Toast.makeText(act, t("No game sound is being captured. Turn on \"Forcefully use OpenSL\" in Settings > Experimental",
                    "ما يتم التقاط صوت اللعبة. شغّل \"Forcefully use OpenSL\" من الإعدادات > Experimental"), Toast.LENGTH_LONG).show());
            sGame.start();
            Toast.makeText(act, sound && !sGame.hasAudio()
                    ? t("Recording, but the game sound could not start", "يسجّل لكن تعذّر تشغيل صوت اللعبة")
                    : t("Recording" + (sound ? " with game sound" : "") + (mic ? " and microphone" : "") + ". Stop it from the in-game menu",
                        "يسجّل" + (sound ? " مع صوت اللعبة" : "") + (mic ? " والميكروفون" : "") + ". أوقفه من قائمة اللعبة"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            sGame = null;
            CaptureService.release(act);
            setControlsHidden(false);
            Toast.makeText(act, t("Could not start: ", "تعذّر البدء: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---- My videos ---------------------------------------------------------------------------------------------

    private static void videos(GameActivity act) {
        File[] found = recordingsDir(act).listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".mp4"));
        List<File> files = new ArrayList<>(found == null ? new ArrayList<File>() : Arrays.asList(found));
        files.sort(Comparator.comparingLong(File::lastModified).reversed());
        if (files.isEmpty()) {
            Toast.makeText(act, t("No videos yet", "لا توجد فيديوهات بعد"), Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[files.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = files.get(i).getName().replace(".mp4", "") + "  (" + (files.get(i).length() / 1_000_000) + " MB)";
        }
        new AlertDialog.Builder(act).setTitle(t("My videos", "فيديوهاتي"))
                .setItems(names, (d, which) -> videoActions(act, files.get(which)))
                .setPositiveButton(t("Back", "رجوع"), (d, w) -> open(act)).show();
    }

    private static void videoActions(GameActivity act, File f) {
        String[] items = {t("Play", "تشغيل"), t("Share", "مشاركة"), t("Delete", "حذف")};
        new AlertDialog.Builder(act).setTitle(f.getName()).setItems(items, (d, which) -> {
            Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".bcfiles", f);
            try {
                if (which == 0) {
                    Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(i);
                } else if (which == 1) {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(Intent.createChooser(i, f.getName()));
                } else {
                    new AlertDialog.Builder(act).setMessage(t("Delete this video?", "حذف هذا الفيديو؟"))
                            .setPositiveButton(t("Delete", "حذف"), (dd, ww) -> { //noinspection ResultOfMethodCallIgnored
                                f.delete(); videos(act); })
                            .setNegativeButton(t("Cancel", "إلغاء"), null).show();
                }
            } catch (Exception e) {
                Toast.makeText(act, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
            }
        }).show();
    }
}
