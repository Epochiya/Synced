package com.epochiya.synced.server;

import android.content.ClipData;
import android.os.IBinder;

import java.lang.reflect.Method;

/** Sets the TV clipboard through the hidden clipboard service, so text the keymap can't type can be pasted. */
final class Clipboard {
    private Clipboard() {
    }

    static boolean set(String text) {
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, "clipboard");
            Object service = Class.forName("android.content.IClipboard$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, binder);
            ClipData clip = ClipData.newPlainText(null, text);
            for (Method m : service.getClass().getMethods()) {
                if (!m.getName().equals("setPrimaryClip")) continue;
                // Signature grows across versions: (clip, pkg, userId), (clip, pkg, tag, userId), (clip, pkg, tag, userId, deviceId)
                Class<?>[] types = m.getParameterTypes();
                Object[] args = new Object[types.length];
                args[0] = clip;
                args[1] = "com.android.shell";
                for (int i = 2; i < types.length; i++) args[i] = types[i] == int.class ? 0 : null;
                m.invoke(service, args);
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return false;
    }
}
