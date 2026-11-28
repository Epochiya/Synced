package com.epochiya.synced.server;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** The virtual mouse: tracks a position, clicks as touches, scrolls as mouse wheel, shows the overlay. */
final class Pointer {
    private static final long LONG_PRESS_MS = 650;

    private final Input input;
    private final int width, height;
    private final CursorLink cursor = new CursorLink();
    private float x, y;
    private boolean visible;
    private long touchDownTime = -1;

    Pointer(Input input, int width, int height) {
        this.input = input;
        this.width = width;
        this.height = height;
        x = width / 2f;
        y = height / 2f;
    }

    void move(int dx, int dy) {
        x = Math.max(0, Math.min(width - 1, x + dx));
        y = Math.max(0, Math.min(height - 1, y + dy));
        visible = true;
        cursor.update(x, y, true);
        if (touchDownTime >= 0) {
            input.inject(motion(touchDownTime, MotionEvent.ACTION_MOVE, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        } else {
            input.inject(motion(SystemClock.uptimeMillis(), MotionEvent.ACTION_HOVER_MOVE, InputDevice.SOURCE_MOUSE, 0, 0));
        }
    }

    void setVisible(boolean show) {
        visible = show;
        cursor.update(x, y, show);
    }

    void click(int button) {
        if (button == 1) {
            input.key(2, KeyEvent.KEYCODE_BACK, 0);
            return;
        }
        long down = SystemClock.uptimeMillis();
        input.inject(motion(down, MotionEvent.ACTION_DOWN, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        input.inject(motion(down, MotionEvent.ACTION_UP, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
    }

    void longPress() {
        final long down = SystemClock.uptimeMillis();
        input.inject(motion(down, MotionEvent.ACTION_DOWN, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        SystemClock.sleep(LONG_PRESS_MS);
        input.inject(motion(down, MotionEvent.ACTION_UP, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
    }

    /** Press and hold at the pointer so following moves become a swipe. */
    void touch(boolean down) {
        if (down && touchDownTime < 0) {
            touchDownTime = SystemClock.uptimeMillis();
            input.inject(motion(touchDownTime, MotionEvent.ACTION_DOWN, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        } else if (!down && touchDownTime >= 0) {
            input.inject(motion(touchDownTime, MotionEvent.ACTION_UP, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
            touchDownTime = -1;
        }
    }

    /**
     * Scrolls by dragging a finger at the pointer. TV apps often ignore mouse-wheel events, but every
     * scrollable view understands a swipe. The finger pauses before lifting so it doesn't fling or click.
     * Positive v moves the content down (like scrolling up), positive h moves it right.
     */
    void scroll(float h, float v) {
        if (touchDownTime >= 0) return;
        float distX = h * STEP_PX, distY = v * STEP_PX;
        float startX = Math.max(MARGIN, Math.min(width - MARGIN, x));
        float startY = Math.max(MARGIN, Math.min(height - MARGIN, y));
        // Keep the whole swipe on screen.
        startY = Math.max(MARGIN, Math.min(height - MARGIN, startY + distY)) - distY;
        startX = Math.max(MARGIN, Math.min(width - MARGIN, startX + distX)) - distX;
        float saveX = x, saveY = y;
        long down = SystemClock.uptimeMillis();
        x = startX;
        y = startY;
        input.inject(motion(down, MotionEvent.ACTION_DOWN, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        for (int i = 1; i <= 5; i++) {
            SystemClock.sleep(8);
            x = startX + distX * i / 5f;
            y = startY + distY * i / 5f;
            input.inject(motion(down, MotionEvent.ACTION_MOVE, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        }
        SystemClock.sleep(60);
        input.inject(motion(down, MotionEvent.ACTION_MOVE, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        input.inject(motion(down, MotionEvent.ACTION_UP, InputDevice.SOURCE_TOUCHSCREEN, 0, 0));
        x = saveX;
        y = saveY;
    }

    private static final float STEP_PX = 110, MARGIN = 60;

    private MotionEvent motion(long downTime, int action, int source, float vscroll, float hscroll) {
        MotionEvent.PointerProperties props = new MotionEvent.PointerProperties();
        props.id = 0;
        props.toolType = source == InputDevice.SOURCE_MOUSE ? MotionEvent.TOOL_TYPE_MOUSE : MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.x = x;
        coords.y = y;
        coords.pressure = action == MotionEvent.ACTION_UP ? 0f : 1f;
        coords.size = 1f;
        coords.setAxisValue(MotionEvent.AXIS_VSCROLL, vscroll);
        coords.setAxisValue(MotionEvent.AXIS_HSCROLL, hscroll);
        return MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 1,
                new MotionEvent.PointerProperties[]{props}, new MotionEvent.PointerCoords[]{coords},
                0, 0, 1f, 1f, 0, 0, source, 0);
    }
}
