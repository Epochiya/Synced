package com.epochiya.synced;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

import com.epochiya.synced.adb.AdbConnection;
import com.epochiya.synced.adb.AdbKey;
import com.epochiya.synced.adb.AdbStream;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The live connection to one TV. Connects over ADB, installs/starts the pointer overlay and the input
 * server, then streams commands. Pointer moves are merged while a write is in flight, which keeps the
 * cursor in sync with your finger instead of lagging behind a queue.
 */
final class TvLink {
    enum State { DISCONNECTED, SEARCHING, CONNECTING, APPROVAL, CONNECTED, FAILED }

    interface Listener {
        void onLinkState(State state, String detail);
    }

    interface AppsListener {
        void onApps(List<TvApp> apps);
    }

    static final class TvApp {
        final String component, label;
        final boolean banner;
        final Bitmap image;

        TvApp(String component, String label, boolean banner, Bitmap image) {
            this.component = component;
            this.label = label;
            this.banner = banner;
            this.image = image;
        }
    }

    private static final String SERVER_PATH = "/data/local/tmp/synced-server.jar";
    private static final String CURSOR_PKG = "com.epochiya.synced.cursor";
    private static final String CURSOR_STAMP = "/data/local/tmp/synced-cursor.sha";
    private static final int KEY = 1, MOVE = 2, CLICK = 3, SCROLL = 4, TEXT = 5, CURSOR = 6,
            LONG_PRESS = 7, TOUCH = 8, LAUNCH = 9, APPS = 10, STYLE = 12, QUIET = 13;

    private static TvLink instance;

    static synchronized TvLink get(Context c) {
        if (instance == null) instance = new TvLink(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    // A stale attempt may sit waiting for approval; it must not block a newer one, so each gets a thread.
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
    private final DataOutputStream pendingOut = new DataOutputStream(pending);

    private volatile State state = State.DISCONNECTED;
    private volatile String detail = "";
    private volatile String host;
    private volatile int generation;
    private AdbConnection connection;
    private AdbStream stream;
    private int moveX, moveY;
    private float carryX, carryY;
    private boolean wantReconnect;
    private AppsListener appsListener;
    private List<TvApp> apps = Collections.emptyList();

    private TvLink(Context context) {
        this.context = context;
    }

    // ---- state ----

    void addListener(Listener l) {
        listeners.add(l);
        l.onLinkState(state, detail);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    State state() {
        return state;
    }

    String host() {
        return host;
    }

    boolean connected() {
        return state == State.CONNECTED;
    }

    /** The live ADB connection, for extra channels such as the Verse browser. */
    AdbConnection adb() {
        return connected() ? connection : null;
    }

    List<TvApp> cachedApps() {
        return apps;
    }

    void setState(State s, String d) {
        state = s;
        detail = d == null ? "" : d;
        main.post(() -> {
            for (Listener l : listeners) l.onLinkState(state, detail);
        });
    }

    // ---- connection ----

    void connect(String target) {
        final int gen = ++generation;
        teardown();
        host = target;
        wantReconnect = true;
        setState(State.CONNECTING, target);
        io.execute(() -> open(gen, target));
    }

    void disconnect() {
        ++generation;
        wantReconnect = false;
        teardown();
        setState(State.DISCONNECTED, "");
    }

    private void open(int gen, String target) {
        AdbConnection c = null;
        try {
            AdbKey key = AdbKey.loadOrCreate(context.getFilesDir());
            String name = "Synced on " + Build.MODEL;
            c = AdbConnection.connect(target, 5555, key, name, () -> {
                if (gen == generation) setState(State.APPROVAL, target);
            });
            if (gen != generation) throw new IOException("cancelled");
            deploy(c);
            AdbStream s = c.open("exec:CLASSPATH=" + SERVER_PATH + " app_process / com.epochiya.synced.server.Server");
            DataInputStream in = new DataInputStream(s.getInputStream());
            String hello = in.readUTF();
            if (!hello.startsWith("SYNCED ")) throw new IOException(hello);
            synchronized (lock) {
                if (gen != generation) throw new IOException("cancelled");
                connection = c;
                stream = s;
                pending.reset();
                moveX = moveY = 0;
            }
            startSender(gen, s);
            startReader(gen, in);
            setState(State.CONNECTED, target);
            applyPrefs();
        } catch (IOException e) {
            if (c != null) c.close();
            if (gen != generation) return;
            setState(State.FAILED, explain(e));
        }
    }

    /** Puts the pointer overlay (only when changed) and the input server on the TV. */
    private void deploy(AdbConnection c) throws IOException {
        byte[] cursor = asset("synced-cursor.apk");
        String sha = sha256(cursor);
        String stamp = c.run("cat " + CURSOR_STAMP + " 2>/dev/null").trim();
        boolean installed = c.run("pm path " + CURSOR_PKG).contains("package:");
        if (!installed || !stamp.equals(sha)) {
            String tmp = "/data/local/tmp/synced-cursor.apk";
            c.push(cursor, tmp);
            String result = c.run("pm install -r " + tmp);
            if (!result.contains("Success") && installed) {
                // An older helper signed with another key, or with a higher version number (for example a test
                // build), blocks the update. It holds no data, so replace it outright.
                c.run("pm uninstall " + CURSOR_PKG);
                result = c.run("pm install " + tmp);
            }
            c.run("rm " + tmp);
            if (!result.contains("Success")) {
                String reason = result.replaceAll("(?s).*(INSTALL_FAILED_[A-Z_]+).*", "$1").trim();
                throw new IOException("The TV wouldn't install the pointer helper"
                        + (reason.startsWith("INSTALL_FAILED_") ? " (" + reason + ")" : ""));
            }
            c.run("echo " + sha + " > " + CURSOR_STAMP);
        }
        c.run("appops set " + CURSOR_PKG + " SYSTEM_ALERT_WINDOW allow");
        c.run("am start-foreground-service -n " + CURSOR_PKG + "/.CursorService");
        c.push(asset("synced-server.jar"), SERVER_PATH);
    }

    private void startSender(int gen, AdbStream s) {
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    byte[] batch;
                    synchronized (lock) {
                        while (gen == generation && pending.size() == 0 && moveX == 0 && moveY == 0) lock.wait();
                        if (gen != generation) return;
                        flushMoveLocked();
                        batch = pending.toByteArray();
                        pending.reset();
                    }
                    s.write(batch, 0, batch.length);
                }
            } catch (IOException | InterruptedException e) {
                lost(gen);
            }
        }, "synced-sender");
        t.setDaemon(true);
        t.start();
    }

    private void startReader(int gen, DataInputStream in) {
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    int type = in.readUnsignedByte();
                    if (type == APPS) readApps(in);
                }
            } catch (IOException e) {
                lost(gen);
            }
        }, "synced-reader");
        t.setDaemon(true);
        t.start();
    }

    private void readApps(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        List<TvApp> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String component = in.readUTF();
            String label = in.readUTF();
            boolean banner = in.readBoolean();
            byte[] png = new byte[in.readInt()];
            in.readFully(png);
            Bitmap image = png.length == 0 ? null : BitmapFactory.decodeByteArray(png, 0, png.length);
            list.add(new TvApp(component, label, banner, image));
        }
        Collections.sort(list, (a, b) -> a.label.compareToIgnoreCase(b.label));
        apps = list;
        main.post(() -> {
            if (appsListener != null) appsListener.onApps(apps);
        });
    }

    /** Connection dropped on its own (TV asleep, Wi-Fi blip): try again a few times. */
    private void lost(int gen) {
        if (gen != generation) return;
        teardown();
        if (!wantReconnect || host == null) {
            setState(State.DISCONNECTED, "");
            return;
        }
        setState(State.CONNECTING, "Reconnecting to " + host);
        final String target = host;
        main.postDelayed(() -> {
            if (gen == generation) connect(target);
        }, 1500);
    }

    private void teardown() {
        AdbConnection c;
        synchronized (lock) {
            c = connection;
            connection = null;
            stream = null;
            pending.reset();
            moveX = moveY = 0;
            lock.notifyAll();
        }
        if (c != null) c.close();
    }

    // ---- commands ----

    void keyDown(int code) {
        key(0, code);
    }

    void keyUp(int code) {
        key(1, code);
    }

    void press(int code) {
        key(2, code);
    }

    private void key(int action, int code) {
        send(out -> {
            out.writeByte(KEY);
            out.writeByte(action);
            out.writeInt(code);
            out.writeInt(0);
        });
    }

    void move(float dx, float dy) {
        synchronized (lock) {
            if (stream == null) return;
            carryX += dx;
            carryY += dy;
            int ix = (int) carryX, iy = (int) carryY;
            carryX -= ix;
            carryY -= iy;
            if (ix == 0 && iy == 0) return;
            moveX += ix;
            moveY += iy;
            lock.notifyAll();
        }
    }

    void click() {
        send(out -> {
            out.writeByte(CLICK);
            out.writeByte(0);
        });
    }

    void back() {
        press(KeyEvent.KEYCODE_BACK);
    }

    void scroll(float horizontal, float vertical) {
        send(out -> {
            out.writeByte(SCROLL);
            out.writeShort(Math.round(horizontal * 10));
            out.writeShort(Math.round(vertical * 10));
        });
    }

    void text(String s) {
        if (s.isEmpty()) return;
        send(out -> {
            out.writeByte(TEXT);
            out.writeUTF(s);
        });
    }

    void cursor(boolean visible) {
        send(out -> {
            out.writeByte(CURSOR);
            out.writeBoolean(visible);
        });
    }

    void longPress() {
        send(out -> out.writeByte(LONG_PRESS));
    }

    void touch(boolean down) {
        send(out -> {
            out.writeByte(TOUCH);
            out.writeByte(down ? 0 : 1);
        });
    }

    void launch(String component) {
        send(out -> {
            out.writeByte(LAUNCH);
            out.writeUTF(component);
        });
    }

    /** Sends the pointer's size and look, and whether the TV's own keyboard should stay hidden. */
    void applyPrefs() {
        Prefs p = new Prefs(context);
        send(out -> {
            out.writeByte(STYLE);
            out.writeByte(p.get(Prefs.POINTER_SIZE) % Prefs.POINTER_SIZE_NAMES.length);
            out.writeByte(p.get(Prefs.POINTER_LOOK) % Prefs.POINTER_LOOK_NAMES.length);
            out.writeByte(QUIET);
            out.writeBoolean(p.on(Prefs.QUIET_KEYBOARD));
        });
    }

    void requestApps(AppsListener listener) {
        appsListener = listener;
        send(out -> out.writeByte(APPS));
    }

    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private void send(Writer w) {
        synchronized (lock) {
            if (stream == null) return;
            flushMoveLocked();
            try {
                w.write(pendingOut);
            } catch (IOException ignored) {
                // ByteArrayOutputStream never throws
            }
            lock.notifyAll();
        }
    }

    /** Moves must reach the TV before a click that follows them. */
    private void flushMoveLocked() {
        while (moveX != 0 || moveY != 0) {
            int dx = Math.max(-30000, Math.min(30000, moveX));
            int dy = Math.max(-30000, Math.min(30000, moveY));
            moveX -= dx;
            moveY -= dy;
            try {
                pendingOut.writeByte(MOVE);
                pendingOut.writeShort(dx);
                pendingOut.writeShort(dy);
            } catch (IOException ignored) {
            }
        }
    }

    // ---- helpers ----

    private byte[] asset(String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            return buf.toByteArray();
        }
    }

    private static String sha256(byte[] data) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }

    private static String explain(IOException e) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (e instanceof java.net.ConnectException || m.contains("ECONNREFUSED")) {
            return "TV refused the connection. Is network debugging on?";
        }
        if (e instanceof java.net.SocketTimeoutException) {
            return m.contains("connect") ? "Can't reach the TV. Same Wi-Fi or hotspot?" : "No answer from the TV. Was the prompt accepted?";
        }
        if (e instanceof java.net.NoRouteToHostException) return "Can't reach the TV. Same Wi-Fi or hotspot?";
        return m.isEmpty() ? "Connection failed" : m;
    }
}
