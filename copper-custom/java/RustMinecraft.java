package git.artdeell.mojo.rustmc;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * "Minecraft in Rust": downloads the community Android build of Horizon (Minecraft Java rewritten in Rust,
 * github.com/GoyDevv/Horizon-Android, MIT) and hands it to Android's installer. It becomes a separate app; this
 * launcher can then start it. The exact file is pinned by SHA-256, so a changed or tampered download is refused.
 */
public final class RustMinecraft {
    private RustMinecraft() {}

    private static final String PKG = "dev.horizon.android.dev";
    private static final String BASE = "https://github.com/GoyDevv/Horizon-Android/releases/download/v1.0.1/";
    // {ABI, file name, SHA-256, size in MB}
    private static final String[][] BUILDS = {
            {"arm64-v8a", "Horizon-Android-v1.0.1-arm64-v8a.apk", "712f83a8f74651e66a813e8680289e2918b932de998d28e312ece961910fb3ed", "39"},
            {"x86_64", "Horizon-Android-v1.0.1-x86_64.apk", "715e72fec5de18258b96468158aa7a823ecac26af81f61d91fe05b4a17315d2d", "43"},
            {"armeabi-v7a", "Horizon-Android-v1.0.1-armeabi-v7a.apk", "e80173fb5af9b14a69994e8abe6a57e33e9a414d36d8c56c8bb24ae441b69a68", "34"},
    };

    private static boolean ar() { return "ar".equals(Locale.getDefault().getLanguage()); }
    private static String t(String en, String arabic) { return ar() ? arabic : en; }

    private static String[] pickBuild() {
        for (String abi : Build.SUPPORTED_ABIS) for (String[] b : BUILDS) if (b[0].equals(abi)) return b;
        return null;
    }

    private static boolean installed(Activity a) {
        try { a.getPackageManager().getPackageInfo(PKG, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    public static void open(Activity act) {
        String[] build = pickBuild();
        if (build == null || Build.VERSION.SDK_INT < 27) {
            Toast.makeText(act, t("This device is not supported (needs Android 9+, ARM64 or x86_64)",
                    "هذا الجهاز غير مدعوم (يحتاج أندرويد 9 أو أحدث، ARM64 أو x86_64)"), Toast.LENGTH_LONG).show();
            return;
        }
        boolean have = installed(act);
        String msg = t(
                "Minecraft Java 26.3 rewritten in Rust (Horizon). Community Android build by GoyDevv (v1.0.1, MIT licence).\n\n"
                        + "• It installs as a separate app; it does not run inside BlockComet.\n"
                        + "• On first start it downloads Minecraft (about 500 MB) from Mojang's official servers.\n"
                        + "• Download now: about " + build[3] + " MB. Needs Android 9 or newer.\n"
                        + "• Not made by BlockComet, Mojang or the Horizon team.",
                "ماين كرافت جافا 26.3 معاد كتابتها بلغة Rust (Horizon). نسخة أندرويد من المجتمع بواسطة GoyDevv (v1.0.1، رخصة MIT).\n\n"
                        + "• تُثبَّت كتطبيق منفصل ولا تعمل داخل BlockComet.\n"
                        + "• عند أول تشغيل تنزّل ماين كرافت (حوالي 500 ميغابايت) من سيرفرات Mojang الرسمية.\n"
                        + "• التحميل الآن: حوالي " + build[3] + " ميغابايت. يحتاج أندرويد 9 أو أحدث.\n"
                        + "• ليست من صنع BlockComet ولا Mojang ولا فريق Horizon.");
        AlertDialog.Builder b = new AlertDialog.Builder(act).setTitle(t("Minecraft in Rust", "ماين كرافت بلغة Rust")).setMessage(msg)
                .setNegativeButton(t("Close", "إغلاق"), null);
        if (have) {
            b.setPositiveButton(t("Play", "العب"), (d, w) -> launch(act));
            b.setNeutralButton(t("Reinstall / update", "إعادة تثبيت / تحديث"), (d, w) -> download(act, build));
        } else {
            b.setPositiveButton(t("Download and install", "تحميل وتثبيت"), (d, w) -> download(act, build));
        }
        b.show();
    }

    private static void launch(Activity act) {
        Intent i = act.getPackageManager().getLaunchIntentForPackage(PKG);
        if (i == null) Toast.makeText(act, t("The game is not installed", "اللعبة غير مثبّتة"), Toast.LENGTH_SHORT).show();
        else act.startActivity(i);
    }

    // ---- download ----------------------------------------------------------------------------------------------

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static void download(Activity act, String[] build) {
        File dir = act.getExternalFilesDir("RustMC");
        if (dir == null) { Toast.makeText(act, t("No storage available", "لا توجد مساحة تخزين"), Toast.LENGTH_LONG).show(); return; }
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File apk = new File(dir, build[1]);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, 0);
        TextView label = new TextView(act);
        label.setText(t("Preparing...", "جاري التجهيز..."));
        ProgressBar bar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        box.addView(label);
        box.addView(bar);
        final boolean[] cancel = {false};
        AlertDialog dlg = new AlertDialog.Builder(act).setTitle(t("Minecraft in Rust", "ماين كرافت بلغة Rust")).setView(box)
                .setCancelable(false).setNegativeButton(t("Cancel", "إلغاء"), (d, w) -> cancel[0] = true).show();

        new Thread(() -> {
            String error = null;
            try {
                boolean ready = false;
                if (apk.length() > 0) ready = build[2].equals(sha256(apk)); // a verified copy from an earlier try
                if (!ready) {
                    File part = new File(dir, build[1] + ".part");
                    HttpURLConnection c = (HttpURLConnection) new URL(BASE + build[1]).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "BlockComet");
                    long total = c.getContentLengthLong();
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                        byte[] buf = new byte[1 << 16];
                        long done = 0, lastUi = 0;
                        for (int n; (n = in.read(buf)) > 0 && !cancel[0]; ) {
                            out.write(buf, 0, n);
                            md.update(buf, 0, n);
                            done += n;
                            long now = System.currentTimeMillis();
                            if (now - lastUi > 250) {
                                lastUi = now;
                                final long dn = done;
                                act.runOnUiThread(() -> {
                                    bar.setProgress(total > 0 ? (int) (dn * 1000 / total) : 0);
                                    label.setText(t("Downloading... ", "جاري التحميل... ") + (dn / 1_000_000) + " MB");
                                });
                            }
                        }
                    } finally { c.disconnect(); }
                    if (cancel[0]) { //noinspection ResultOfMethodCallIgnored
                        part.delete(); act.runOnUiThread(dlg::dismiss); return; }
                    StringBuilder sb = new StringBuilder();
                    for (byte x : md.digest()) sb.append(String.format("%02x", x));
                    if (!build[2].equals(sb.toString())) {
                        //noinspection ResultOfMethodCallIgnored
                        part.delete();
                        throw new Exception(t("The file does not match the expected checksum, so it was not installed",
                                "الملف لا يطابق البصمة المتوقعة، فلم يتم تثبيته"));
                    }
                    //noinspection ResultOfMethodCallIgnored
                    apk.delete();
                    if (!part.renameTo(apk)) throw new Exception("rename failed");
                }
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            final String err = error;
            act.runOnUiThread(() -> {
                dlg.dismiss();
                if (err != null) Toast.makeText(act, t("Download failed: ", "فشل التحميل: ") + err, Toast.LENGTH_LONG).show();
                else install(act, apk);
            });
        }, "bc-rust-download").start();
    }

    private static void install(Activity act, File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(act, t("Allow BlockComet to install apps, then come back and tap again",
                    "اسمح لـ BlockComet بتثبيت التطبيقات، ثم ارجع واضغط الزر مرة ثانية"), Toast.LENGTH_LONG).show();
            act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName())));
            return;
        }
        Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".bcfiles", apk);
        act.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
