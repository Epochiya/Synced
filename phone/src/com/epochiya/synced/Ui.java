package com.epochiya.synced;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/** Shared look: colors, shapes, icon buttons, haptics and hold-to-repeat. */
final class Ui {
    static final int INK = 0xFF0B1020;
    static final int TEXT = 0xFFF1F5F9;
    static final int MUTED = 0xFF94A3B8;
    private static final long REPEAT_DELAY_MS = 380, REPEAT_EVERY_MS = 90;

    final Context context;
    final Prefs prefs;
    final int accent;
    final int background;
    final int surface;
    final int surfaceHigh;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());

    Ui(Context context, Prefs prefs) {
        this.context = context;
        this.prefs = prefs;
        this.accent = prefs.accent();
        boolean amoled = prefs.get(Prefs.THEME) == 1;
        this.background = amoled ? Color.BLACK : INK;
        this.surface = amoled ? 0xFF111111 : 0xFF161D30;
        this.surfaceHigh = amoled ? 0xFF1C1C1C : 0xFF212A44;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    GradientDrawable shape(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    Drawable pressable(int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), shape(color, radiusDp), shape(Color.WHITE, radiusDp));
    }

    TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    ImageView icon(int res, int tint, float sizeDp) {
        ImageView v = new ImageView(context);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(tint));
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(sizeDp * 0.28f);
        v.setPadding(pad, pad, pad, pad);
        return v;
    }

    /** Round (or pill) icon button. */
    ImageView button(int res, String label, int bg, int tint, float radiusDp) {
        ImageView b = icon(res, tint, 56);
        b.setBackground(pressable(bg, radiusDp));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    TextView chip(String label, int bg, int fg) {
        TextView t = text(14, fg, true);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(pressable(bg, 22));
        t.setClickable(true);
        return t;
    }

    TextView sectionLabel(String name) {
        TextView t = text(13, MUTED, true);
        t.setText(name.toUpperCase());
        t.setLetterSpacing(0.1f);
        t.setPadding(dp(4), dp(18), 0, dp(8));
        return t;
    }

    void haptic(View v) {
        if (prefs.on(Prefs.HAPTICS)) {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    /** Fires on press, then repeats while held, like a real remote. */
    void repeatOnHold(View v, Runnable action) {
        final Runnable[] repeat = new Runnable[1];
        repeat[0] = () -> {
            action.run();
            handler.postDelayed(repeat[0], REPEAT_EVERY_MS);
        };
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.setPressed(true);
                    haptic(view);
                    action.run();
                    handler.postDelayed(repeat[0], REPEAT_DELAY_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);
                    handler.removeCallbacks(repeat[0]);
                    return true;
                default:
                    return true;
            }
        });
    }

    /** Sends key down on press and key up on release, so holding works exactly like the real remote. */
    void holdKey(View v, TvLink link, int keycode) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.setPressed(true);
                    haptic(view);
                    link.keyDown(keycode);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);
                    link.keyUp(keycode);
                    return true;
                default:
                    return true;
            }
        });
    }
}
