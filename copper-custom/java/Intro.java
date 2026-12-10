package git.artdeell.mojo.intro;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Short animated intro, shown once on the first start. A tap skips it. */
public final class Intro {
    private Intro() {}

    public static void show(Activity act) {
        SharedPreferences prefs = act.getSharedPreferences("blockcomet_intro", Context.MODE_PRIVATE);
        if (prefs.getBoolean("seen_1_3", false)) return;
        prefs.edit().putBoolean("seen_1_3", true).apply();

        float dp = act.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.rgb(7, 6, 15));

        ImageView logo = new ImageView(act);
        logo.setImageResource(act.getApplicationInfo().icon);
        box.addView(logo, new LinearLayout.LayoutParams((int) (112 * dp), (int) (112 * dp)));
        TextView name = text(act, "BlockComet", 34, Color.WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        TextView version = text(act, "1.3", 18, Color.rgb(154, 134, 255));
        box.addView(name);
        box.addView(version);

        Dialog dialog = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setContentView(box);
        box.setOnClickListener(v -> dialog.dismiss());
        dialog.show();

        // the logo falls in like a comet, then the name and the version rise
        logo.setTranslationX(260 * dp);
        logo.setTranslationY(-260 * dp);
        logo.setRotation(180);
        logo.setScaleX(0.2f);
        logo.setScaleY(0.2f);
        logo.animate().translationX(0).translationY(0).rotation(0).scaleX(1).scaleY(1)
                .setDuration(900).setInterpolator(new OvershootInterpolator(1.2f)).start();
        rise(name, 800, dp);
        rise(version, 1100, dp);

        box.postDelayed(() -> {
            if (dialog.isShowing() && !act.isFinishing() && !act.isDestroyed()) dialog.dismiss();
        }, 3200);
    }

    private static TextView text(Activity act, String value, int sp, int color) {
        TextView view = new TextView(act);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private static void rise(TextView view, long delay, float dp) {
        view.setAlpha(0);
        view.setTranslationY(30 * dp);
        view.animate().alpha(1).translationY(0).setStartDelay(delay).setDuration(500)
                .setInterpolator(new DecelerateInterpolator()).start();
    }
}
