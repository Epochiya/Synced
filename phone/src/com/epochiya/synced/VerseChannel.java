package com.epochiya.synced;

import android.os.Handler;
import android.os.Looper;

import com.epochiya.synced.adb.AdbConnection;
import com.epochiya.synced.adb.AdbStream;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Talks to the Verse browser on the TV. Verse listens on 127.0.0.1:38300 (unreachable from the network);
 * Synced reaches it through its existing ADB connection, after handing Verse a one-time token that only the
 * ADB shell is allowed to deliver.
 */
final class VerseChannel {
    enum State { IDLE, NOT_INSTALLED, OPENING, INSTALLING, READY, FAILED }

    interface Listener {
        void onVerse(State state, JSONObject browser, String message);
    }

    static final String PACKAGE = "com.epochiya.verse";
    private static final int PORT = 38300;
    private static final String DOWNLOAD = "https://github.com/Epochiya/Verse/releases/latest/download/Verse.apk";

    private static VerseChannel instance;

    static synchronized VerseChannel get(TvLink link) {
        if (instance == null) instance = new VerseChannel(link);
        return instance;
    }

    private final TvLink link;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newCachedThreadPool();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private Listener listener;
    private volatile State state = State.IDLE;
    private volatile JSONObject browser;
    private volatile String message = "";
    private volatile OutputStream out;
    private volatile AdbStream stream;
    private volatile int generation;

    private VerseChannel(TvLink link) {
        this.link = link;
    }

    void setListener(Listener l) {
        listener = l;
        if (l != null) l.onVerse(state, browser, message);
    }

    State state() {
        return state;
    }

    private void set(State s, String msg) {
        state = s;
        message = msg == null ? "" : msg;
        main.post(() -> {
            if (listener != null) listener.onVerse(state, browser, message);
        });
    }

    /** Opens Verse on the TV (starting it if needed) and connects to its control port. */
    void open() {
        if (state == State.OPENING || state == State.INSTALLING) return;
        if (state == State.READY && stream != null && !stream.isClosed()) {
            send(msg("state"));
            return;
        }
        final int gen = ++generation;
        set(State.OPENING, "");
        io.execute(() -> connect(gen));
    }

    void close() {
        ++generation;
        AdbStream s = stream;
        stream = null;
        out = null;
        if (s != null) s.close();
        state = State.IDLE;
    }

    private void connect(int gen) {
        try {
            AdbConnection c = link.adb();
            if (c == null) {
                set(State.FAILED, "Connect to your TV first.");
                return;
            }
            if (!c.run("pm path " + PACKAGE).contains("package:")) {
                set(State.NOT_INSTALLED, "");
                return;
            }
            byte[] random = new byte[24];
            new SecureRandom().nextBytes(random);
            StringBuilder token = new StringBuilder();
            for (byte b : random) token.append(String.format("%02x", b));
            c.run("am broadcast -n " + PACKAGE + "/.RemoteAuthReceiver --es token " + token);
            c.run("am start -n " + PACKAGE + "/.BrowserActivity");
            AdbStream s = null;
            for (int i = 0; i < 24 && s == null; i++) {
                try {
                    s = c.open("tcp:" + PORT);
                } catch (IOException e) {
                    Thread.sleep(250); // Verse still starting up
                }
            }
            if (s == null) throw new IOException("Verse didn't answer on the TV.");
            OutputStream o = s.getOutputStream();
            o.write(("{\"t\":\"auth\",\"token\":\"" + token + "\"}\n").getBytes(StandardCharsets.UTF_8));
            if (gen != generation) {
                s.close();
                return;
            }
            stream = s;
            out = o;
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = in.readLine()) != null) {
                try {
                    browser = new JSONObject(line);
                    if (gen == generation) set(State.READY, "");
                } catch (JSONException ignored) {
                }
            }
            if (gen == generation) set(State.IDLE, "Verse was closed on the TV.");
        } catch (IOException | InterruptedException e) {
            if (gen == generation) set(State.FAILED, e.getMessage() == null ? "Couldn't reach Verse." : e.getMessage());
        } finally {
            if (gen == generation) {
                out = null;
                stream = null;
            }
        }
    }

    /** Downloads the latest Verse release from GitHub on the phone and installs it on the TV. */
    void install() {
        if (state == State.INSTALLING) return;
        set(State.INSTALLING, "Downloading Verse…");
        io.execute(() -> {
            HttpURLConnection h = null;
            try {
                AdbConnection c = link.adb();
                if (c == null) throw new IOException("Connect to your TV first.");
                h = (HttpURLConnection) new URL(DOWNLOAD).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                if (h.getResponseCode() != 200) throw new IOException("Couldn't download Verse (" + h.getResponseCode() + ").");
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] b = new byte[16384];
                    int n;
                    while ((n = in.read(b)) > 0 && buf.size() < 8 * 1024 * 1024) buf.write(b, 0, n);
                }
                set(State.INSTALLING, "Installing Verse on the TV…");
                String tmp = "/data/local/tmp/verse.apk";
                c.push(buf.toByteArray(), tmp);
                String result = c.run("pm install -r " + tmp);
                c.run("rm " + tmp);
                if (!result.contains("Success")) throw new IOException("The TV wouldn't install Verse.");
                state = State.IDLE;
                open();
            } catch (IOException e) {
                set(State.FAILED, e.getMessage());
            } finally {
                if (h != null) h.disconnect();
            }
        });
    }

    // ---------- commands ----------

    private static JSONObject msg(String type) {
        JSONObject o = new JSONObject();
        try {
            o.put("t", type);
        } catch (JSONException ignored) {
        }
        return o;
    }

    private void send(JSONObject o) {
        OutputStream target = out;
        if (target == null) return;
        byte[] line = (o.toString() + "\n").getBytes(StandardCharsets.UTF_8);
        writer.execute(() -> {
            try {
                target.write(line);
            } catch (IOException ignored) {
            }
        });
    }

    void go(String input) {
        try {
            send(msg("go").put("q", input));
        } catch (JSONException ignored) {
        }
    }

    void nav(String action) {
        try {
            send(msg("nav").put("a", action));
        } catch (JSONException ignored) {
        }
    }

    void tab(int index) {
        try {
            send(msg("tab").put("i", index));
        } catch (JSONException ignored) {
        }
    }

    void closeTab(int index) {
        try {
            send(msg("close").put("i", index));
        } catch (JSONException ignored) {
        }
    }
}
