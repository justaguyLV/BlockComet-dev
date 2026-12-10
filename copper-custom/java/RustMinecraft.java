package git.artdeell.mojo.rustmc;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.io.File;
import java.util.Arrays;
import java.util.Locale;

/**
 * "Minecraft in Rust", running inside this app. The game is Horizon (Minecraft Java rewritten in Rust) through the
 * community Android port by GoyDevv. Its native library and Java glue are added to this app at build time
 * (rustmc.py, pinned by SHA-256); this class only explains what it is and starts the game's activity.
 */
public final class RustMinecraft {
    private RustMinecraft() {}

    private static boolean ar() { return "ar".equals(Locale.getDefault().getLanguage()); }
    private static String t(String en, String arabic) { return ar() ? arabic : en; }

    public static void open(Activity act) {
        boolean arm64 = Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
        File lib = new File(act.getApplicationInfo().nativeLibraryDir, "libhorizon_android.so");
        if (!arm64 || Build.VERSION.SDK_INT < 28 || !lib.exists()) {
            Toast.makeText(act, t("This device is not supported (needs Android 9+ and a 64-bit ARM processor)",
                    "هذا الجهاز غير مدعوم (يحتاج أندرويد 9 أو أحدث ومعالج ARM بـ 64 بت)"), Toast.LENGTH_LONG).show();
            return;
        }
        String msg = t(
                "Minecraft Java 26.3 rewritten in Rust (Horizon, LGPL-3.0), Android port by GoyDevv (MIT). It runs inside BlockComet.\n\n"
                        + "• First start: it downloads Minecraft (about 500 MB) from Mojang's official servers, so keep Wi-Fi on.\n"
                        + "• Experimental: it can be slow or crash on some phones (needs Vulkan or OpenGL ES 3).\n"
                        + "• Its worlds and settings are separate from the normal Java game.\n"
                        + "• Not made by BlockComet, Mojang or the Horizon team.",
                "ماين كرافت جافا 26.3 معاد كتابتها بلغة Rust (Horizon، رخصة LGPL-3.0)، نسخة أندرويد من GoyDevv (MIT). تعمل داخل BlockComet.\n\n"
                        + "• أول تشغيل: تنزّل ماين كرافت (حوالي 500 ميغابايت) من سيرفرات Mojang الرسمية، فخلّ الواي فاي شغّال.\n"
                        + "• تجريبية: قد تكون بطيئة أو تتعطل في بعض الجوالات (تحتاج Vulkan أو OpenGL ES 3).\n"
                        + "• عوالمها وإعداداتها منفصلة عن لعبة جافا العادية.\n"
                        + "• ليست من صنع BlockComet ولا Mojang ولا فريق Horizon.");
        new AlertDialog.Builder(act).setTitle(t("Minecraft in Rust", "ماين كرافت بلغة Rust")).setMessage(msg)
                .setPositiveButton(t("Play", "العب"), (d, w) -> {
                    try {
                        act.startActivity(new Intent().setClassName(act.getPackageName(), "dev.horizon.android.HorizonActivity"));
                    } catch (Exception e) {
                        Toast.makeText(act, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(t("Close", "إغلاق"), null).show();
    }
}
