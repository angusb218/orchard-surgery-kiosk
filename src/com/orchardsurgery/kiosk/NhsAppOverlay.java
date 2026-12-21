package com.orchardsurgery.kiosk;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * A small "Back to Orchard Surgery" button that floats on top of the NHS App.
 * It also notices every touch anywhere on the screen (without seeing where or what),
 * so the kiosk knows when the NHS App has been left untouched.
 *
 * Needs the "Appear on top" permission, which staff switch on once from the staff menu.
 */
final class NhsAppOverlay {
    interface Listener {
        void onBackTapped();
        void onScreenTouched();
    }

    private static final int NORMAL_BG = 0xEE005EB8;   // NHS blue
    private static final int WARNING_BG = 0xEEFFB81C;  // NHS warm yellow

    private final Context ctx;
    private final WindowManager wm;
    private TextView view;
    private GradientDrawable bg;
    private String countdown;

    NhsAppOverlay(Context context) {
        ctx = context.getApplicationContext();
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    static boolean allowed(Context c) {
        return Settings.canDrawOverlays(c);
    }

    boolean isShowing() { return view != null; }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics());
    }

    /** Returns false if the permission hasn't been given. */
    boolean show(final Listener listener) {
        if (view != null) return true;
        if (!allowed(ctx)) return false;
        TextView t = new TextView(ctx);
        t.setText("◀  Back to Orchard Surgery");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(22), dp(12), dp(22), dp(12));
        bg = new GradientDrawable();
        bg.setColor(NORMAL_BG);
        bg.setCornerRadius(dp(28));
        t.setBackground(bg);
        t.setElevation(dp(6));
        t.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE:
                        listener.onScreenTouched();
                        return false;
                    case MotionEvent.ACTION_UP:
                        listener.onBackTapped();
                        return true;
                    default:
                        listener.onScreenTouched();
                        return true;
                }
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        // Sits above the NHS App's tab bar at the bottom of the screen.
        lp.y = dp(96);
        try {
            wm.addView(t, lp);
        } catch (RuntimeException e) {
            return false;
        }
        view = t;
        countdown = null;
        return true;
    }

    /** Shows a countdown in place of the label, or the normal label when text is null. */
    void setCountdown(String text) {
        if (view == null) return;
        if (text == null ? countdown == null : text.equals(countdown)) return;
        countdown = text;
        view.setText(text == null ? "◀  Back to Orchard Surgery" : text);
        view.setTextColor(text == null ? Color.WHITE : 0xFF212B32);
        bg.setColor(text == null ? NORMAL_BG : WARNING_BG);
    }

    void hide() {
        if (view == null) return;
        try { wm.removeView(view); } catch (RuntimeException ignored) {}
        view = null;
    }
}
