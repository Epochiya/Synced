package com.epochiya.synced;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * Round D-pad with OK in the middle. Arrows repeat while held; OK sends down/up so holding it
 * long-presses on the TV just like the physical remote.
 */
final class DpadView extends View {
    private static final int NONE = -1, CENTER = 0, UP = 1, RIGHT = 2, DOWN = 3, LEFT = 4;
    private static final int[] KEYS = {KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};
    private static final long REPEAT_DELAY_MS = 380, REPEAT_EVERY_MS = 95;

    private final Ui ui;
    private final TvLink link;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint center = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevron = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private int active = NONE;

    private final Runnable repeat = new Runnable() {
        @Override
        public void run() {
            if (active > CENTER) {
                link.press(KEYS[active]);
                postDelayed(this, REPEAT_EVERY_MS);
            }
        }
    };

    DpadView(Context c, Ui ui, TvLink link) {
        super(c);
        this.ui = ui;
        this.link = link;
        ring.setColor(ui.surface);
        pressed.setColor(ui.surfaceHigh);
        center.setColor(ui.accent);
        chevron.setColor(Ui.TEXT);
        chevron.setStyle(Paint.Style.STROKE);
        chevron.setStrokeCap(Paint.Cap.ROUND);
        chevron.setStrokeJoin(Paint.Join.ROUND);
        label.setColor(Ui.INK);
        label.setTextAlign(Paint.Align.CENTER);
        label.setFakeBoldText(true);
        setContentDescription("Direction pad");
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) size = MeasureSpec.getSize(w);
        size = Math.min(size, ui.dp(340));
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - ui.dp(2);
        canvas.drawCircle(cx, cy, r, ring);
        if (active > CENTER) {
            oval.set(cx - r, cy - r, cx + r, cy + r);
            float start = (active - 1) * 90 - 135;
            canvas.drawArc(oval, start, 90, true, pressed);
            canvas.drawCircle(cx, cy, r * 0.42f, ring);
        }
        float inner = r * 0.36f;
        center.setAlpha(active == CENTER ? 200 : 255);
        canvas.drawCircle(cx, cy, active == CENTER ? inner * 0.94f : inner, center);
        label.setTextSize(inner * 0.5f);
        canvas.drawText("OK", cx, cy + inner * 0.18f, label);

        chevron.setStrokeWidth(r * 0.045f);
        float d = r * 0.72f, s = r * 0.09f;
        drawChevron(canvas, cx, cy - d, s, 0);
        drawChevron(canvas, cx + d, cy, s, 90);
        drawChevron(canvas, cx, cy + d, s, 180);
        drawChevron(canvas, cx - d, cy, s, 270);
    }

    private void drawChevron(Canvas c, float x, float y, float s, float rotation) {
        c.save();
        c.rotate(rotation, x, y);
        path.reset();
        path.moveTo(x - s, y + s * 0.5f);
        path.lineTo(x, y - s * 0.5f);
        path.lineTo(x + s, y + s * 0.5f);
        c.drawPath(path, chevron);
        c.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                active = zone(e.getX(), e.getY());
                if (active == NONE) return false;
                ui.haptic(this);
                if (active == CENTER) {
                    link.keyDown(KEYS[CENTER]);
                } else {
                    link.press(KEYS[active]);
                    postDelayed(repeat, REPEAT_DELAY_MS);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(repeat);
                if (active == CENTER) link.keyUp(KEYS[CENTER]);
                active = NONE;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private int zone(float x, float y) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float dx = x - cx, dy = y - cy;
        float dist = (float) Math.hypot(dx, dy), r = Math.min(cx, cy);
        if (dist > r) return NONE;
        if (dist < r * 0.38f) return CENTER;
        if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? RIGHT : LEFT;
        return dy > 0 ? DOWN : UP;
    }
}
