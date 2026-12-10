package git.artdeell.mojo.intro;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Short animated welcome, shown once on the first start of this version. Tap to skip. */
public final class Intro {
    private Intro() {}

    private static final String VERSION = "1.3";
    private static boolean showing;

    public static void showOnce(Activity act) {
        SharedPreferences prefs = act.getSharedPreferences("blockcomet_intro", Context.MODE_PRIVATE);
        if (showing || act.isFinishing() || VERSION.equals(prefs.getString("seen", ""))) return;

        float dp = act.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.rgb(7, 6, 15));

        ImageView logo = new ImageView(act);
        logo.setImageDrawable(act.getApplicationInfo().loadIcon(act.getPackageManager()));
        box.addView(logo, new LinearLayout.LayoutParams((int) (120 * dp), (int) (120 * dp)));
        TextView name = text(act, "BlockComet", 34, Color.WHITE);
        TextView version = text(act, VERSION, 18, Color.rgb(154, 134, 255));
        box.addView(name);
        box.addView(version);

        Dialog dialog = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setContentView(box);
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.rgb(7, 6, 15)));
        box.setOnClickListener(v -> close(act, dialog, box));
        dialog.setOnDismissListener(d -> {
            showing = false;
            prefs.edit().putString("seen", VERSION).apply();
        });
        // the activity can be rebuilt (rotation) while the intro is up: its window is then already gone
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { showing = false; }
        });
        showing = true;
        dialog.show();

        logo.setScaleX(0f);
        logo.setScaleY(0f);
        logo.setRotation(-120f);
        logo.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(900).setInterpolator(new OvershootInterpolator()).start();
        rise(name, 600, 40 * dp);
        rise(version, 1000, 40 * dp);
        box.postDelayed(() -> box.animate().alpha(0f).setDuration(400).withEndAction(() -> close(act, dialog, box)).start(), 2800);
    }

    private static void close(Activity act, Dialog dialog, View box) {
        if (!dialog.isShowing() || act.isFinishing() || act.isDestroyed() || !box.isAttachedToWindow()) return;
        try {
            dialog.dismiss();
        } catch (IllegalArgumentException ignored) {
            // the window was removed in the meantime
        }
    }

    private static TextView text(Activity act, String value, int size, int color) {
        TextView t = new TextView(act);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private static void rise(View v, long delay, float distance) {
        v.setAlpha(0f);
        v.setTranslationY(distance);
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(600).setInterpolator(new DecelerateInterpolator()).start();
    }
}
