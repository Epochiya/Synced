package com.epochiya.synced.server;

import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Runs on the TV as the ADB shell user, started by the phone with
 * CLASSPATH=/data/local/tmp/synced-server.jar app_process / com.epochiya.synced.server.Server
 * stdin carries commands from the phone, stdout carries replies. Nothing else may print to stdout.
 */
public final class Server {
    public static final int PROTOCOL = 1;

    static final int KEY = 1;        // u8 action (0 down, 1 up, 2 press), i32 keycode, i32 meta
    static final int MOVE = 2;       // i16 dx, i16 dy
    static final int CLICK = 3;      // u8 button (0 primary, 1 secondary = back)
    static final int SCROLL = 4;     // i16 dx, i16 dy (wheel steps x10)
    static final int TEXT = 5;       // utf text
    static final int CURSOR = 6;     // bool visible
    static final int LONG_PRESS = 7;
    static final int TOUCH = 8;      // u8 action (0 down, 1 up) at the pointer, for drags
    static final int LAUNCH = 9;     // utf component
    static final int APPS = 10;      // reply: u16 count, then (utf component, utf label, bool banner, i32 len, png)
    static final int PING = 11;      // reply: PING
    static final int STYLE = 12;     // u8 pointer size step (0-3), u8 look (0 light arrow, 1 dark arrow, 2 ring, 3 dot)
    static final int QUIET = 13;     // bool: swap the TV's on-screen keyboard for the quiet one while connected

    public static void main(String[] args) throws IOException {
        if (Looper.myLooper() == null) Looper.prepareMainLooper();
        DataInputStream in = new DataInputStream(new BufferedInputStream(System.in, 4096));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out)));

        Input input;
        try {
            input = new Input();
        } catch (ReflectiveOperationException e) {
            out.writeUTF("ERROR input injection unavailable: " + e);
            out.flush();
            return;
        }
        int[] size = Shell.displaySize();
        Pointer pointer = new Pointer(input, size[0], size[1]);
        Keyboard keyboard = new Keyboard();
        // Approvals made with "Always allow" shouldn't lapse after a week without use.
        Shell.run("settings", "put", "global", "adb_allowed_connection_time", "0");
        // Hold the link to the pointer app for the whole session; the quiet keyboard uses it to know we're here.
        pointer.cursor.connectWithin(3000);
        out.writeUTF("SYNCED " + PROTOCOL + " " + size[0] + " " + size[1]);
        out.flush();

        try {
            while (true) {
                int cmd;
                try {
                    cmd = in.readUnsignedByte();
                } catch (EOFException e) {
                    break;
                }
                switch (cmd) {
                    case KEY: input.key(in.readUnsignedByte(), in.readInt(), in.readInt()); break;
                    case MOVE: pointer.move(in.readShort(), in.readShort()); break;
                    case CLICK: pointer.click(in.readUnsignedByte()); break;
                    case SCROLL: pointer.scroll(in.readShort() / 10f, in.readShort() / 10f); break;
                    case TEXT: input.text(in.readUTF()); break;
                    case CURSOR: pointer.setVisible(in.readBoolean()); break;
                    case LONG_PRESS: pointer.longPress(); break;
                    case TOUCH: pointer.touch(in.readUnsignedByte() == 0); break;
                    case LAUNCH: Shell.run("am", "start", "-n", in.readUTF()); break;
                    case APPS: Apps.write(out); out.flush(); break;
                    case PING: out.writeByte(PING); out.flush(); break;
                    case STYLE: pointer.cursor.style(in.readUnsignedByte(), in.readUnsignedByte()); break;
                    case QUIET: keyboard.quiet(in.readBoolean()); break;
                    default: return;
                }
            }
        } finally {
            keyboard.restore();
            pointer.setVisible(false);
            // Phone disconnected: don't leave the pointer overlay running in the background.
            Shell.run("am", "stopservice", "-n", "com.epochiya.synced.cursor/.CursorService");
            System.exit(0);
        }
    }
}
