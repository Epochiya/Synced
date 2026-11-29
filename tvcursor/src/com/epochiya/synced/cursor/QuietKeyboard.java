package com.epochiya.synced.cursor;

import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;

/**
 * A keyboard that never appears. While Synced is connected it is the TV's keyboard, so the on-screen keyboard
 * (Gboard) can't pop up over what you're doing; you type on your phone instead. Keys and text from Synced pass
 * straight through to the app.
 *
 * It can never strand you without a keyboard: the moment Synced's connection goes away, it hands the TV back
 * to the keyboard you had before.
 */
public class QuietKeyboard extends InputMethodService {
    private static volatile QuietKeyboard active;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        active = this;
    }

    @Override
    public void onDestroy() {
        if (active == this) active = null;
        super.onDestroy();
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        return false;
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public View onCreateInputView() {
        return new View(this);
    }

    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        if (!CursorService.linked()) handBack();
    }

    /** Synced has gone: give the TV its normal keyboard back. */
    @SuppressWarnings("deprecation")
    private void handBack() {
        if (Build.VERSION.SDK_INT >= 28) {
            if (!switchToPreviousInputMethod()) switchToNextInputMethod(false);
        } else if (getWindow() != null && getWindow().getWindow() != null) {
            InputMethodManager imm = getSystemService(InputMethodManager.class);
            imm.switchToLastInputMethod(getWindow().getWindow().getAttributes().token);
        }
    }

    /** Called when Synced's connection drops without saying goodbye. */
    static void release() {
        QuietKeyboard k = active;
        if (k != null) k.main.post(k::handBack);
    }
}
