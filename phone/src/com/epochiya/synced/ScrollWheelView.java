package com.epochiya.synced;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * A ribbed scroll wheel strip: drag along it to scroll the TV at the pointer, with a tick of haptic
 * feedback for every notch, like a real mouse wheel. Tap the top or bottom end for a single notch.
 */
final class ScrollWheelView extends View {
    private static final float NOTCH_DP = 22;

    private final Ui ui;
    private final TvLink link;
    private final boolean vertical;
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rib = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint active = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float last, carry, offset, downAt;
    private boolean dragging, moved;

    ScrollWheelView(Context c, Ui ui, TvLink link, boolean vertical) {
        super(c);
        this.ui = ui;
        this.link = link;
        this.vertical = vertical;
        body.setColor(ui.surfaceHigh);
        rib.setColor(0x33FFFFFF);
        rib.setStrokeWidth(ui.dp(2));
        rib.setStrokeCap(Paint.Cap.ROUND);
        active.setColor(ui.accent);
        active.setAlpha(70);
        setContentDescription(vertical ? "Scroll wheel" : "Horizontal scroll wheel");
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, dragging ? active : body);
        if (dragging) canvas.drawRoundRect(rect, r, r, body);
        float step = ui.dp(NOTCH_DP) / 2f;
        float length = vertical ? h : w;
        float shift = ((offset % step) + step) % step;
        for (float p = shift; p < length; p += step) {
            float fade = 1f - Math.abs(p - length / 2f) / (length / 2f);
            rib.setAlpha((int) (30 + 120 * fade));
            if (vertical) canvas.drawLine(w * 0.28f, p, w * 0.72f, p, rib);
            else canvas.drawLine(p, h * 0.28f, p, h * 0.72f, rib);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float pos = vertical ? e.getY() : e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                last = downAt = pos;
                carry = 0;
                dragging = true;
                moved = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float d = pos - last;
                last = pos;
                offset += d;
                carry += d;
                if (Math.abs(pos - downAt) > ui.dp(6)) moved = true;
                float notch = ui.dp(NOTCH_DP) / ui.prefs.scrollSpeed();
                int steps = (int) (carry / notch);
                if (steps != 0) {
                    carry -= steps * notch;
                    send(steps);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (!moved) send(pos < (vertical ? getHeight() : getWidth()) / 2f ? 1 : -1);
                // fall through
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /** steps > 0: finger moved down/right. Natural scrolling makes the page follow the finger. */
    private void send(int steps) {
        ui.haptic(this);
        int sign = ui.prefs.on(Prefs.NATURAL_SCROLL) ? 1 : -1;
        if (vertical) link.scroll(0, sign * steps);
        else link.scroll(sign * steps, 0);
    }
}
