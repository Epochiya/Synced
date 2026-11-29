package com.epochiya.synced;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Tap a row to step through its values; changes apply as soon as you go back. */
public class SettingsActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Prefs prefs;
    private LinearLayout list;
    private ScrollView scroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        setContentView(scroll);
        build();
    }

    private void build() {
        int y = scroll.getScrollY();
        Ui ui = new Ui(this, prefs);
        scroll.setBackgroundColor(ui.background);
        getWindow().setStatusBarColor(ui.background);
        getWindow().setNavigationBarColor(ui.background);
        list.removeAllViews();
        list.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(32));

        TextView title = ui.text(28, Ui.TEXT, false);
        title.setText("Settings");
        list.addView(title);

        section(ui, "Look");
        option(ui, "Accent color", Prefs.ACCENT, Prefs.ACCENT_NAMES);
        option(ui, "Theme", Prefs.THEME, Prefs.THEME_NAMES);
        option(ui, "Media controls on remote", Prefs.MEDIA_ROW, Prefs.ON_OFF);

        section(ui, "Touchpad");
        option(ui, "Pointer speed", Prefs.POINTER_SPEED, Prefs.POINTER_SPEED_NAMES);
        option(ui, "Scroll speed", Prefs.SCROLL_SPEED, Prefs.SCROLL_SPEED_NAMES);
        option(ui, "Natural scrolling", Prefs.NATURAL_SCROLL, Prefs.ON_OFF);
        option(ui, "Scroll wheel side", Prefs.WHEEL_SIDE, Prefs.WHEEL_SIDE_NAMES);

        section(ui, "TV pointer and keyboard");
        option(ui, "Pointer size", Prefs.POINTER_SIZE, Prefs.POINTER_SIZE_NAMES);
        option(ui, "Pointer look", Prefs.POINTER_LOOK, Prefs.POINTER_LOOK_NAMES);
        option(ui, "Hide the TV's keyboard while connected", Prefs.QUIET_KEYBOARD, Prefs.ON_OFF);

        section(ui, "Behavior");
        option(ui, "Phone volume buttons control TV", Prefs.VOLUME_KEYS, Prefs.ON_OFF);
        option(ui, "Live typing", Prefs.LIVE_TYPING, Prefs.ON_OFF);
        option(ui, "Vibrate on press", Prefs.HAPTICS, Prefs.ON_OFF);
        option(ui, "Keep phone screen on", Prefs.KEEP_AWAKE, Prefs.ON_OFF);

        section(ui, "About");
        TextView about = ui.text(14, Ui.MUTED, false);
        about.setText("Synced talks to your TV directly over your local network using Android's debugging "
                + "connection. Nothing goes through the internet, and nothing is collected.\n\n"
                + "To stop a phone from controlling the TV: TV Settings → Developer options → Revoke debugging authorizations.");
        about.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        list.addView(about);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void section(Ui ui, String name) {
        TextView t = ui.text(13, ui.accent, true);
        t.setText(name.toUpperCase());
        t.setLetterSpacing(0.1f);
        t.setPadding(ui.dp(4), ui.dp(24), 0, ui.dp(8));
        list.addView(t);
    }

    private void option(Ui ui, String name, String key, String[] values) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        row.setBackground(ui.pressable(ui.surface, 16));
        row.setClickable(true);
        String value = values[prefs.get(key) % values.length];
        row.setContentDescription(name + ": " + value);
        TextView label = ui.text(16, Ui.TEXT, false);
        label.setText(name);
        row.addView(label, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView current = ui.text(15, ui.accent, true);
        current.setText(value);
        row.addView(current);
        row.setOnClickListener(v -> {
            ui.haptic(v);
            prefs.cycle(key, values.length);
            TvLink.get(this).applyPrefs();
            build();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = ui.dp(8);
        list.addView(row, lp);
    }
}
