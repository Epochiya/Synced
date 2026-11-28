package com.epochiya.synced.server;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/** Injects real input events through the hidden InputManager API, which the shell user may call. */
final class Input {
    private static final int INJECT_ASYNC = 0;

    private final Object manager;
    private final Method inject;
    private final KeyCharacterMap charMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
    private final Map<Integer, Long> downTimes = new HashMap<>();

    Input() throws ReflectiveOperationException {
        Class<?> c = Class.forName("android.hardware.input.InputManager");
        manager = c.getDeclaredMethod("getInstance").invoke(null);
        inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
    }

    boolean inject(InputEvent event) {
        try {
            return (Boolean) inject.invoke(manager, event, INJECT_ASYNC);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** action: 0 down, 1 up, 2 full press. */
    void key(int action, int code, int meta) {
        long now = SystemClock.uptimeMillis();
        if (action == 0 || action == 2) {
            downTimes.put(code, now);
            send(now, now, KeyEvent.ACTION_DOWN, code, meta);
        }
        if (action == 1 || action == 2) {
            Long down = downTimes.remove(code);
            send(down == null ? now : down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, meta);
        }
    }

    private void send(long downTime, long eventTime, int action, int code, int meta) {
        boolean dpad = code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER;
        int source = dpad ? InputDevice.SOURCE_DPAD : InputDevice.SOURCE_KEYBOARD;
        inject(new KeyEvent(downTime, eventTime, action, code, 0, meta,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, source));
    }

    /** Types text: characters the virtual keyboard knows become key events, everything else is pasted. */
    void text(String text) {
        StringBuilder unmapped = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            KeyEvent[] events = charMap.getEvents(new char[]{c});
            if (events == null) {
                unmapped.append(c);
                continue;
            }
            flushPaste(unmapped);
            for (KeyEvent e : events) {
                long now = SystemClock.uptimeMillis();
                inject(KeyEvent.changeTimeRepeat(e, now, 0));
            }
        }
        flushPaste(unmapped);
    }

    private void flushPaste(StringBuilder pending) {
        if (pending.length() == 0) return;
        if (Clipboard.set(pending.toString())) key(2, KeyEvent.KEYCODE_PASTE, 0);
        pending.setLength(0);
    }
}
