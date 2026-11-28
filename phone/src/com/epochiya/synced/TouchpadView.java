package com.epochiya.synced;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Laptop-style touchpad:
 * one finger moves (with acceleration) · tap clicks · hold still long-presses ·
 * two fingers scroll · two-finger tap goes back · double-tap and hold to drag (swipe on the TV).
 */
final class TouchpadView extends View {
    private static final long TAP_MS = 220, LONG_MS = 550, DOUBLE_TAP_MS = 300;
    private static final float SCROLL_STEP_DP = 28;

    private final Ui ui;
    private final TvLink link;
    private final float slop;
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dots = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    private float lastX, lastY, startX, startY, touchX = -1, touchY = -1;
    private long downTime, lastMoveTime, lastTapTime;
    private int maxPointers;
    private boolean moved, dragging, longPressed;
    private float scrollCarryX, scrollCarryY;

    private final Runnable longPress = this::onLongPress;

    private void onLongPress() {
        if (!moved && maxPointers == 1) {
            longPressed = true;
            ui.haptic(this);
            link.longPress();
        }
    }

    TouchpadView(Context c, Ui ui, TvLink link) {
        super(c);
        this.ui = ui;
        this.link = link;
        this.slop = ui.dp(8);
        surface.setColor(ui.surface);
        dots.setColor(0x14FFFFFF);
        glow.setColor(ui.accent);
        glow.setAlpha(60);
        hint.setColor(Ui.MUTED);
        hint.setTextAlign(Paint.Align.CENTER);
        hint.setTextSize(ui.dp(13));
        setContentDescription("Touchpad. Drag to move the pointer on the TV, tap to click.");
    }

    @Override
    protected void onDraw(Canvas canvas) {
        bounds.set(0, 0, getWidth(), getHeight());
        float r = ui.dp(28);
        canvas.drawRoundRect(bounds, r, r, surface);
        float step = ui.dp(22);
        for (float x = step; x < getWidth(); x += step) {
            for (float y = step; y < getHeight(); y += step) canvas.drawCircle(x, y, ui.dp(1.2f), dots);
        }
        if (touchX >= 0) canvas.drawCircle(touchX, touchY, ui.dp(dragging ? 46 : 34), glow);
        else {
            float y = getHeight() - ui.dp(24);
            canvas.drawText("Tap to click · two fingers scroll · hold to long-press", getWidth() / 2f, y, hint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                long now = SystemClock.uptimeMillis();
                dragging = now - lastTapTime < DOUBLE_TAP_MS;
                if (dragging) {
                    ui.haptic(this);
                    link.touch(true);
                }
                downTime = lastMoveTime = now;
                startX = lastX = x;
                startY = lastY = y;
                moved = longPressed = false;
                maxPointers = 1;
                scrollCarryX = scrollCarryY = 0;
                if (!dragging) postDelayed(longPress, LONG_MS);
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                maxPointers = Math.max(maxPointers, e.getPointerCount());
                removeCallbacks(longPress);
                lastX = avgX(e);
                lastY = avgY(e);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // Re-anchor so the finger that stays down doesn't cause a jump.
                lastX = avgXExcluding(e, e.getActionIndex());
                lastY = avgYExcluding(e, e.getActionIndex());
                break;
            case MotionEvent.ACTION_MOVE: {
                if (e.getPointerCount() >= 2) {
                    float ax = avgX(e), ay = avgY(e);
                    scroll(ax - lastX, ay - lastY);
                    lastX = ax;
                    lastY = ay;
                    moved = true;
                    break;
                }
                if (Math.hypot(x - startX, y - startY) > slop) {
                    moved = true;
                    removeCallbacks(longPress);
                }
                long now = SystemClock.uptimeMillis();
                float dx = x - lastX, dy = y - lastY;
                float dt = Math.max(1, now - lastMoveTime);
                float speed = (float) Math.hypot(dx, dy) / dt / ui.dp(1);
                float gain = ui.prefs.pointerSpeed() * (0.9f + Math.min(speed, 3f) * 0.8f);
                if (moved) link.move(dx * gain, dy * gain);
                lastX = x;
                lastY = y;
                lastMoveTime = now;
                break;
            }
            case MotionEvent.ACTION_UP: {
                removeCallbacks(longPress);
                long now = SystemClock.uptimeMillis();
                if (dragging) {
                    link.touch(false);
                    dragging = false;
                    lastTapTime = 0;
                } else if (!moved && !longPressed && now - downTime < TAP_MS + 200) {
                    if (maxPointers >= 2) {
                        ui.haptic(this);
                        link.back();
                        lastTapTime = 0;
                    } else {
                        ui.haptic(this);
                        link.click();
                        lastTapTime = now;
                    }
                } else {
                    lastTapTime = 0;
                }
                touchX = touchY = -1;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                if (dragging) link.touch(false);
                dragging = false;
                touchX = touchY = -1;
                invalidate();
                return true;
            default:
                break;
        }
        touchX = x;
        touchY = y;
        invalidate();
        return true;
    }

    private void scroll(float dx, float dy) {
        float step = ui.dp(SCROLL_STEP_DP) / ui.prefs.scrollSpeed();
        float sign = ui.prefs.on(Prefs.NATURAL_SCROLL) ? 1 : -1;
        scrollCarryX += dx;
        scrollCarryY += dy;
        int stepsY = (int) (scrollCarryY / step), stepsX = (int) (scrollCarryX / step);
        if (stepsX == 0 && stepsY == 0) return;
        scrollCarryX -= stepsX * step;
        scrollCarryY -= stepsY * step;
        link.scroll(-sign * stepsX, sign * stepsY);
    }

    private static float avgX(MotionEvent e) {
        float s = 0;
        for (int i = 0; i < e.getPointerCount(); i++) s += e.getX(i);
        return s / e.getPointerCount();
    }

    private static float avgY(MotionEvent e) {
        float s = 0;
        for (int i = 0; i < e.getPointerCount(); i++) s += e.getY(i);
        return s / e.getPointerCount();
    }

    private static float avgXExcluding(MotionEvent e, int skip) {
        float s = 0;
        int n = 0;
        for (int i = 0; i < e.getPointerCount(); i++) if (i != skip) { s += e.getX(i); n++; }
        return n == 0 ? e.getX() : s / n;
    }

    private static float avgYExcluding(MotionEvent e, int skip) {
        float s = 0;
        int n = 0;
        for (int i = 0; i < e.getPointerCount(); i++) if (i != skip) { s += e.getY(i); n++; }
        return n == 0 ? e.getY() : s / n;
    }
}
