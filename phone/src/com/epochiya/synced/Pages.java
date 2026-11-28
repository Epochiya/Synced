package com.epochiya.synced;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the four pages. Each is plain views so the app stays small and starts instantly. */
final class Pages {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Context c;
    private final Ui ui;
    private final TvLink link;

    Pages(Context c, Ui ui, TvLink link) {
        this.c = c;
        this.ui = ui;
        this.link = link;
    }

    // ---------- Remote ----------

    View remote() {
        LinearLayout page = column();
        page.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12));

        LinearLayout top = row();
        ImageView power = ui.button(R.drawable.ic_power, "Power", ui.surface, 0xFFFB7185, 28);
        power.setOnClickListener(v -> {
            ui.haptic(v);
            link.press(KeyEvent.KEYCODE_POWER);
        });
        top.addView(power, square(52));
        top.addView(shortcuts(), new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
        page.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        FrameLayout padHolder = new FrameLayout(c);
        DpadView dpad = new DpadView(c, ui, link);
        padHolder.addView(dpad, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
        page.addView(padHolder, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout nav = row();
        nav.setGravity(Gravity.CENTER);
        nav.addView(keyButton(R.drawable.ic_back, "Back", KeyEvent.KEYCODE_BACK, false), roundLp(60, 14));
        nav.addView(keyButton(R.drawable.ic_home, "Home", KeyEvent.KEYCODE_HOME, false), roundLp(60, 14));
        nav.addView(keyButton(R.drawable.ic_menu, "Menu", KeyEvent.KEYCODE_MENU, false), roundLp(60, 14));
        page.addView(nav, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout volume = row();
        volume.setGravity(Gravity.CENTER);
        volume.setBackground(ui.shape(ui.surface, 30));
        volume.addView(keyButton(R.drawable.ic_vol_down, "Volume down", KeyEvent.KEYCODE_VOLUME_DOWN, true), flatLp());
        volume.addView(keyButton(R.drawable.ic_mute, "Mute", KeyEvent.KEYCODE_VOLUME_MUTE, false), flatLp());
        volume.addView(keyButton(R.drawable.ic_vol_up, "Volume up", KeyEvent.KEYCODE_VOLUME_UP, true), flatLp());
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(MATCH, ui.dp(56));
        vlp.topMargin = ui.dp(14);
        page.addView(volume, vlp);

        if (ui.prefs.on(Prefs.MEDIA_ROW)) {
            LinearLayout media = row();
            media.setGravity(Gravity.CENTER);
            media.setBackground(ui.shape(ui.surface, 30));
            media.addView(keyButton(R.drawable.ic_prev, "Previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS, false), flatLp());
            media.addView(keyButton(R.drawable.ic_rewind, "Rewind", KeyEvent.KEYCODE_MEDIA_REWIND, true), flatLp());
            ImageView play = keyButton(R.drawable.ic_play_pause, "Play or pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, false);
            play.setImageTintList(android.content.res.ColorStateList.valueOf(ui.accent));
            media.addView(play, flatLp());
            media.addView(keyButton(R.drawable.ic_forward, "Fast forward", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, true), flatLp());
            media.addView(keyButton(R.drawable.ic_next, "Next", KeyEvent.KEYCODE_MEDIA_NEXT, false), flatLp());
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(MATCH, ui.dp(56));
            mlp.topMargin = ui.dp(10);
            page.addView(media, mlp);
        }
        return page;
    }

    private View shortcuts() {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = row();
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(ui.dp(10), 0, 0, 0);
        Map<String, TvLink.TvApp> byComponent = new HashMap<>();
        for (TvLink.TvApp a : link.cachedApps()) byComponent.put(a.component, a);
        List<String> pinned = ui.prefs.shortcuts();
        if (pinned.isEmpty()) {
            TextView hint = ui.text(13, Ui.MUTED, false);
            hint.setText("Hold an app in Apps to pin it here");
            strip.addView(hint);
        }
        for (String component : pinned) {
            TvLink.TvApp app = byComponent.get(component);
            View tile = app != null && app.image != null ? appImage(app, 76, 44) : ui.chip(labelFor(component, app), ui.surface, Ui.TEXT);
            tile.setContentDescription("Open " + labelFor(component, app));
            tile.setOnClickListener(v -> {
                ui.haptic(v);
                link.launch(component);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.rightMargin = ui.dp(8);
            strip.addView(tile, lp);
        }
        scroll.addView(strip);
        return scroll;
    }

    private static String labelFor(String component, TvLink.TvApp app) {
        if (app != null) return app.label;
        String pkg = component.substring(0, Math.max(0, component.indexOf('/')));
        return pkg.substring(pkg.lastIndexOf('.') + 1);
    }

    private ImageView keyButton(int icon, String label, int keycode, boolean repeat) {
        ImageView b = ui.button(icon, label, ui.surface, Ui.TEXT, 30);
        if (repeat) ui.repeatOnHold(b, () -> link.press(keycode));
        else ui.holdKey(b, link, keycode);
        return b;
    }

    // ---------- Touchpad ----------

    View touchpad() {
        LinearLayout page = column();
        page.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(12));
        TouchpadView pad = new TouchpadView(c, ui, link);
        page.addView(pad, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, ui.dp(56));
        blp.topMargin = ui.dp(12);
        bar.setBackground(ui.shape(ui.surface, 30));
        ImageView click = ui.button(R.drawable.ic_mouse, "Click", 0, ui.accent, 28);
        click.setOnClickListener(v -> {
            ui.haptic(v);
            link.click();
        });
        bar.addView(keyButton(R.drawable.ic_back, "Back", KeyEvent.KEYCODE_BACK, false), flatLp());
        bar.addView(click, flatLp());
        bar.addView(keyButton(R.drawable.ic_home, "Home", KeyEvent.KEYCODE_HOME, false), flatLp());
        bar.addView(keyButton(R.drawable.ic_vol_down, "Volume down", KeyEvent.KEYCODE_VOLUME_DOWN, true), flatLp());
        bar.addView(keyButton(R.drawable.ic_vol_up, "Volume up", KeyEvent.KEYCODE_VOLUME_UP, true), flatLp());
        page.addView(bar, blp);
        return page;
    }

    // ---------- Keyboard ----------

    View keyboard() {
        LinearLayout page = column();
        page.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12));

        TextView title = ui.text(22, Ui.TEXT, false);
        title.setText("Type on your TV");
        page.addView(title);
        TextView sub = ui.text(14, Ui.MUTED, false);
        sub.setText(ui.prefs.on(Prefs.LIVE_TYPING)
                ? "Letters appear on the TV as you type. Works in any language."
                : "Type, then press Enter to send it to the TV.");
        sub.setPadding(0, ui.dp(4), 0, ui.dp(16));
        page.addView(sub);

        final EditText field = new EditText(c);
        field.setHint("Search, URL, password…");
        field.setHintTextColor(Ui.MUTED);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(18);
        field.setBackground(ui.shape(ui.surface, 20));
        field.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setSingleLine();
        final boolean live = ui.prefs.on(Prefs.LIVE_TYPING);
        final String[] sent = {""};
        if (live) {
            field.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int d) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int d) {
                }

                @Override
                public void afterTextChanged(Editable e) {
                    // Diff against what the TV already has: backspace the difference, type the rest.
                    String now = e.toString(), before = sent[0];
                    int common = 0;
                    while (common < now.length() && common < before.length() && now.charAt(common) == before.charAt(common)) common++;
                    for (int i = common; i < before.length(); i++) link.press(KeyEvent.KEYCODE_DEL);
                    link.text(now.substring(common));
                    sent[0] = now;
                }
            });
        }
        field.setOnEditorActionListener((v, actionId, event) -> {
            if (!live) link.text(field.getText().toString());
            link.press(KeyEvent.KEYCODE_ENTER);
            sent[0] = "";
            field.setText("");
            return true;
        });
        page.addView(field, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout keys = row();
        keys.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(MATCH, ui.dp(56));
        klp.topMargin = ui.dp(14);
        keys.setBackground(ui.shape(ui.surface, 30));
        keys.addView(keyButton(R.drawable.ic_left, "Cursor left", KeyEvent.KEYCODE_DPAD_LEFT, true), flatLp());
        keys.addView(keyButton(R.drawable.ic_right, "Cursor right", KeyEvent.KEYCODE_DPAD_RIGHT, true), flatLp());
        ImageView del = ui.button(R.drawable.ic_backspace, "Backspace", 0, Ui.TEXT, 28);
        ui.repeatOnHold(del, () -> {
            link.press(KeyEvent.KEYCODE_DEL);
            String s = field.getText().toString();
            if (!s.isEmpty() && live) {
                sent[0] = s.substring(0, s.length() - 1);
                field.setText(sent[0]);
                field.setSelection(sent[0].length());
            }
        });
        keys.addView(del, flatLp());
        ImageView paste = ui.button(R.drawable.ic_paste, "Paste phone clipboard on TV", 0, Ui.TEXT, 28);
        paste.setOnClickListener(v -> {
            ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                ui.haptic(v);
                link.text(String.valueOf(clip.getItemAt(0).coerceToText(c)));
            }
        });
        keys.addView(paste, flatLp());
        ImageView enter = ui.button(R.drawable.ic_enter, "Enter", 0, ui.accent, 28);
        enter.setOnClickListener(v -> {
            ui.haptic(v);
            if (!live) link.text(field.getText().toString());
            link.press(KeyEvent.KEYCODE_ENTER);
            sent[0] = "";
            field.setText("");
        });
        keys.addView(enter, flatLp());
        page.addView(keys, klp);

        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                field.requestFocus();
                field.postDelayed(() -> {
                    InputMethodManager imm = c.getSystemService(InputMethodManager.class);
                    if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
                }, 150);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                InputMethodManager imm = c.getSystemService(InputMethodManager.class);
                if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
            }
        });
        return page;
    }

    // ---------- Apps ----------

    View apps(Runnable onShortcutsChanged) {
        LinearLayout page = column();
        page.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.text(22, Ui.TEXT, false);
        title.setText("TV apps");
        header.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));
        ImageView refresh = ui.button(R.drawable.ic_refresh, "Refresh", ui.surface, Ui.TEXT, 24);
        header.addView(refresh, square(44));
        page.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView sub = ui.text(13, Ui.MUTED, false);
        sub.setText("Tap to open on the TV. Hold to pin to the remote.");
        sub.setPadding(0, ui.dp(2), 0, ui.dp(10));
        page.addView(sub);

        ScrollView scroll = new ScrollView(c);
        final LinearLayout grid = column();
        scroll.addView(grid);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        final TvLink.AppsListener fill = list -> fillGrid(grid, list, onShortcutsChanged);
        refresh.setOnClickListener(v -> {
            ui.haptic(v);
            link.requestApps(fill);
        });
        if (link.cachedApps().isEmpty()) {
            TextView loading = ui.text(14, Ui.MUTED, false);
            loading.setText(link.connected() ? "Loading apps…" : "Connect to a TV to see its apps.");
            grid.addView(loading);
            link.requestApps(fill);
        } else {
            fillGrid(grid, link.cachedApps(), onShortcutsChanged);
        }
        return page;
    }

    private void fillGrid(LinearLayout grid, List<TvLink.TvApp> list, Runnable onShortcutsChanged) {
        grid.removeAllViews();
        float widthDp = c.getResources().getConfiguration().screenWidthDp - 32;
        int columns = Math.max(2, (int) (widthDp / 170));
        int cell = (int) (widthDp / columns) - 10;
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % columns == 0) {
                row = row();
                grid.addView(row);
            }
            final TvLink.TvApp app = list.get(i);
            LinearLayout card = column();
            card.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(10));
            card.setBackground(ui.pressable(Color.TRANSPARENT, 16));
            card.setClickable(true);
            card.setContentDescription(app.label);
            View image = app.image != null ? appImage(app, cell, cell * 9 / 16) : placeholder(app, cell);
            card.addView(image);
            TextView label = ui.text(13, Ui.TEXT, false);
            label.setText((ui.prefs.shortcuts().contains(app.component) ? "★ " : "") + app.label);
            label.setSingleLine();
            label.setPadding(ui.dp(2), ui.dp(6), 0, 0);
            card.addView(label, new LinearLayout.LayoutParams(ui.dp(cell), WRAP));
            card.setOnClickListener(v -> {
                ui.haptic(v);
                link.launch(app.component);
            });
            card.setOnLongClickListener(v -> {
                ui.haptic(v);
                List<String> pins = new ArrayList<>(ui.prefs.shortcuts());
                if (!pins.remove(app.component)) pins.add(app.component);
                ui.prefs.setShortcuts(pins);
                fillGrid(grid, list, onShortcutsChanged);
                onShortcutsChanged.run();
                return true;
            });
            row.addView(card, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        for (int pad = list.size() % columns; pad != 0 && pad < columns; pad++) {
            row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    private View appImage(TvLink.TvApp app, int wDp, int hDp) {
        ImageView img = new ImageView(c);
        img.setImageBitmap(app.image);
        img.setScaleType(app.banner ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.CENTER_INSIDE);
        img.setBackground(ui.shape(ui.surface, 12));
        img.setClipToOutline(true);
        img.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(wDp), ui.dp(hDp)));
        img.setClickable(true);
        return img;
    }

    private View placeholder(TvLink.TvApp app, int wDp) {
        TextView t = ui.text(16, Ui.TEXT, true);
        t.setText(app.label);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ui.shape(ui.surfaceHigh, 12));
        t.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(wDp), ui.dp(wDp * 9 / 16)));
        return t;
    }

    // ---------- layout helpers ----------

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout.LayoutParams square(float dp) {
        return new LinearLayout.LayoutParams(ui.dp(dp), ui.dp(dp));
    }

    private LinearLayout.LayoutParams roundLp(float dp, float margin) {
        LinearLayout.LayoutParams lp = square(dp);
        lp.leftMargin = lp.rightMargin = ui.dp(margin);
        lp.topMargin = ui.dp(10);
        return lp;
    }

    private static LinearLayout.LayoutParams flatLp() {
        return new LinearLayout.LayoutParams(0, MATCH, 1f);
    }
}
