package com.epochiya.synced.server;

import android.os.SystemClock;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Streams the pointer position to the cursor overlay app. SELinux stops the shell user from reaching an
 * app's local socket, so this uses loopback TCP, which never leaves the TV. Failures are silent.
 */
final class CursorLink {
    static final int PORT = 38251;
    private static final long RETRY_MS = 2000;

    private Socket socket;
    private DataOutputStream out;
    private long lastAttempt = -RETRY_MS;

    private int styleSize = 1, styleLook = 0;

    /** Waits up to {@code ms} for the pointer app to accept the connection; true once connected. */
    boolean connectWithin(long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (out == null && SystemClock.uptimeMillis() < end) {
            lastAttempt = -RETRY_MS;
            if (!connect()) SystemClock.sleep(150);
        }
        return out != null;
    }

    /** Pointer size step and look; remembered and re-sent after a reconnect. */
    void style(int size, int look) {
        styleSize = size;
        styleLook = look;
        if (out == null && !connect()) return;
        sendStyle();
    }

    private void sendStyle() {
        try {
            out.writeInt(Integer.MIN_VALUE);
            out.writeInt(styleSize);
            out.writeInt(styleLook);
            out.flush();
        } catch (IOException e) {
            close();
        }
    }

    void update(float x, float y, boolean visible) {
        if (out == null && !connect()) return;
        try {
            out.writeInt(Math.round(x));
            out.writeInt(Math.round(y));
            out.writeInt(visible ? 1 : 0);
            out.flush();
        } catch (IOException e) {
            close();
        }
    }

    private boolean connect() {
        long now = SystemClock.uptimeMillis();
        if (now - lastAttempt < RETRY_MS) return false;
        lastAttempt = now;
        try {
            socket = new Socket();
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 300);
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), 64));
            sendStyle();
            return out != null;
        } catch (IOException e) {
            close();
            return false;
        }
    }

    private void close() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
        socket = null;
        out = null;
    }
}
