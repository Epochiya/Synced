package com.epochiya.synced;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Top bar (connection), the current page, and the bottom navigation. */
public class MainActivity extends Activity implements TvLink.Listener {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int REMOTE = 0, TOUCHPAD = 1, BROWSER = 2, APPS = 3;
    private static final int[] TAB_ICONS = {R.drawable.ic_remote, R.drawable.ic_mouse, R.drawable.ic_globe, R.drawable.ic_apps};
    private static final String[] TAB_NAMES = {"Remote", "Touchpad", "Browser", "Apps"};

    private Prefs prefs;
    private TvLink link;
    private Ui ui;
    private Pages pages;
    private FrameLayout content;
    private LinearLayout nav;
    private TextView status;
    private View statusDot;
    private TextView banner;
    private int tab = REMOTE;
    private int builtRev = -1;
    private boolean scanning;
    private View keyboardPanel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        link = TvLink.get(this);
        if (savedInstanceState != null) tab = savedInstanceState.getInt("tab", REMOTE);
        build();
        link.addListener(this);
        if (!link.connected() && link.state() != TvLink.State.CONNECTING) {
            String host = prefs.host();
            if (host != null) link.connect(host);
            else scan(true);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs.rev() != builtRev) build();
        if (prefs.on(Prefs.KEEP_AWAKE)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (link.state() == TvLink.State.FAILED || link.state() == TvLink.State.DISCONNECTED) {
            if (prefs.host() != null) link.connect(prefs.host());
        }
    }

    @Override
    protected void onDestroy() {
        link.removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        build();
    }

    /** Wide screens (tablets, foldables, landscape) show the remote and touchpad side by side. */
    private boolean wide() {
        Configuration c = getResources().getConfiguration();
        return c.screenWidthDp >= 720 || (c.screenWidthDp >= 600 && c.orientation == Configuration.ORIENTATION_LANDSCAPE);
    }

    private void build() {
        builtRev = prefs.rev();
        ui = new Ui(this, prefs);
        pages = new Pages(this, ui, link, this::toggleKeyboard);
        getWindow().setStatusBarColor(ui.background);
        getWindow().setNavigationBarColor(ui.background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.background);

        // Top bar: connection status (tap to manage) and settings.
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(8));
        LinearLayout device = new LinearLayout(this);
        device.setGravity(Gravity.CENTER_VERTICAL);
        device.setPadding(ui.dp(14), ui.dp(10), ui.dp(16), ui.dp(10));
        device.setBackground(ui.pressable(ui.surface, 22));
        device.setClickable(true);
        device.setOnClickListener(v -> showDevices());
        statusDot = new View(this);
        device.addView(statusDot, new LinearLayout.LayoutParams(ui.dp(10), ui.dp(10)));
        status = ui.text(15, Ui.TEXT, true);
        status.setPadding(ui.dp(10), 0, 0, 0);
        status.setSingleLine();
        device.addView(status);
        top.addView(device, new LinearLayout.LayoutParams(0, WRAP, 1f));
        ImageView settings = ui.button(R.drawable.ic_tune, "Settings", ui.surface, Ui.TEXT, 22);
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        slp.leftMargin = ui.dp(10);
        top.addView(settings, slp);
        root.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        banner = ui.text(14, Ui.INK, true);
        banner.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        banner.setBackground(ui.shape(ui.accent, 16));
        banner.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, WRAP);
        blp.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        root.addView(banner, blp);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        nav = new LinearLayout(this);
        nav.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(10));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            if (i == TOUCHPAD && wide()) continue;
            final int index = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, ui.dp(6), 0, ui.dp(6));
            item.setTag(index);
            item.setClickable(true);
            item.setContentDescription(TAB_NAMES[i]);
            item.setOnClickListener(v -> {
                ui.haptic(v);
                show(index);
            });
            ImageView icon = ui.icon(TAB_ICONS[i], Ui.MUTED, 36);
            icon.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
            item.addView(icon, new LinearLayout.LayoutParams(WRAP, ui.dp(32)));
            TextView label = ui.text(12, Ui.MUTED, true);
            label.setText(TAB_NAMES[i]);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, ui.dp(4), 0, 0);
            item.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));
            nav.addView(item, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        root.addView(nav, new LinearLayout.LayoutParams(MATCH, WRAP));

        setContentView(root);
        if (wide() && tab == TOUCHPAD) tab = REMOTE;
        show(tab);
        onLinkState(link.state(), "");
    }

    private void show(int index) {
        if (tab == TOUCHPAD && index != TOUCHPAD) link.cursor(false);
        tab = index;
        content.removeAllViews();
        keyboardPanel = null;
        VerseChannel.get(link).setListener(null);
        View page;
        switch (index) {
            case TOUCHPAD: page = pages.touchpad(); break;
            case BROWSER: page = pages.browser(VerseChannel.get(link)); break;
            case APPS: page = pages.apps(() -> builtRev = -1); break;
            default:
                if (wide()) {
                    LinearLayout both = new LinearLayout(this);
                    both.addView(pages.remote(), new LinearLayout.LayoutParams(0, MATCH, 1f));
                    both.addView(pages.touchpad(), new LinearLayout.LayoutParams(0, MATCH, 1.2f));
                    page = both;
                } else {
                    page = pages.remote();
                }
        }
        content.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (index == TOUCHPAD) link.cursor(true);
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) nav.getChildAt(i);
            boolean selected = (int) item.getTag() == index;
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView label = (TextView) item.getChildAt(1);
            icon.setBackground(selected ? ui.shape(ui.accent & 0x33FFFFFF, 16) : null);
            icon.setImageTintList(ColorStateList.valueOf(selected ? ui.accent : Ui.MUTED));
            label.setTextColor(selected ? Ui.TEXT : Ui.MUTED);
        }
    }

    @Override
    public void onLinkState(TvLink.State state, String detail) {
        if (status == null) return;
        int dot;
        String text;
        String message = null;
        switch (state) {
            case CONNECTED:
                dot = 0xFF34D399;
                text = "TV · " + link.host();
                prefs.setHost(link.host());
                break;
            case CONNECTING:
                dot = 0xFFFBBF24;
                text = detail.startsWith("Reconnecting") ? "Reconnecting…" : "Connecting…";
                break;
            case APPROVAL:
                dot = 0xFFFBBF24;
                text = "Waiting for TV…";
                message = "Look at your TV: tick \"Always allow\", then press OK.";
                break;
            case SEARCHING:
                dot = 0xFFFBBF24;
                text = "Looking for TVs…";
                break;
            case FAILED:
                dot = 0xFFFB7185;
                text = "Not connected";
                message = detail + "  Tap the status to retry or pick a TV.";
                break;
            default:
                dot = Ui.MUTED;
                text = "No TV · tap to connect";
        }
        statusDot.setBackground(ui.shape(dot, 5));
        status.setText(text);
        banner.setText(message);
        banner.setVisibility(message == null ? View.GONE : View.VISIBLE);
        if (state == TvLink.State.CONNECTED && tab == TOUCHPAD) link.cursor(true);
    }

    // ---------- keyboard panel ----------

    /** Slides the keyboard panel up over the current page (Remote, Touchpad or Browser), or closes it. */
    private void toggleKeyboard() {
        if (keyboardPanel != null) {
            hideKeyboard();
            return;
        }
        keyboardPanel = pages.keyboardPanel(this::hideKeyboard);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        lp.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(8));
        keyboardPanel.setElevation(ui.dp(12));
        content.addView(keyboardPanel, lp);
    }

    private void hideKeyboard() {
        if (keyboardPanel == null) return;
        content.removeView(keyboardPanel);
        keyboardPanel = null;
    }

    @Override
    public void onBackPressed() {
        if (keyboardPanel != null) hideKeyboard();
        else super.onBackPressed();
    }

    // ---------- devices ----------

    private void showDevices() {
        List<String> options = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        if (prefs.host() != null) {
            options.add(link.connected() ? "Reconnect to " + prefs.host() : "Connect to " + prefs.host());
            actions.add(() -> link.connect(prefs.host()));
        }
        options.add("Find TVs on this network");
        actions.add(() -> scan(false));
        options.add("Enter the TV's IP address");
        actions.add(this::enterIp);
        if (link.connected()) {
            options.add("Disconnect");
            actions.add(link::disconnect);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Your TV")
                .setItems(options.toArray(new String[0]), (d, w) -> actions.get(w).run())
                .show();
    }

    private void scan(boolean autoConnect) {
        if (scanning) return;
        scanning = true;
        final List<String> found = new ArrayList<>();
        link.setState(TvLink.State.SEARCHING, "");
        Discovery.scan(new Discovery.Callback() {
            @Override
            public void onFound(String host) {
                found.add(host);
            }

            @Override
            public void onDone() {
                scanning = false;
                if (found.size() == 1 && autoConnect) {
                    connectTo(found.get(0));
                    return;
                }
                link.setState(TvLink.State.DISCONNECTED, "");
                if (found.isEmpty()) {
                    new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("No TV found")
                            .setMessage("Make sure the TV is on, on the same Wi-Fi or your phone's hotspot, and that "
                                    + "network debugging is on in its Developer options.")
                            .setPositiveButton("Enter IP", (d, w) -> enterIp())
                            .setNegativeButton("Close", null)
                            .show();
                    return;
                }
                new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Pick your TV")
                        .setItems(found.toArray(new String[0]), (d, w) -> connectTo(found.get(w)))
                        .show();
            }
        });
    }

    private void connectTo(String host) {
        prefs.setHost(host);
        link.connect(host);
    }

    private void enterIp() {
        final EditText input = new EditText(this);
        input.setHint("192.168.1.50");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (prefs.host() != null) input.setText(prefs.host());
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("TV's IP address")
                .setMessage("On the TV: Settings → Network & Internet → your network.")
                .setView(wrap)
                .setPositiveButton("Connect", (d, w) -> {
                    String host = input.getText().toString().trim();
                    if (!host.isEmpty()) connectTo(host);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- phone volume buttons control the TV ----------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean volume = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN;
        if (volume && link.connected() && prefs.on(Prefs.VOLUME_KEYS)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) link.press(code);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
