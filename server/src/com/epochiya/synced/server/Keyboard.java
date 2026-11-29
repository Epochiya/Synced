package com.epochiya.synced.server;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Swaps the TV's on-screen keyboard for Synced's quiet one while the phone is connected, so Gboard can't pop up,
 * and puts the previous keyboard back afterwards. The previous choice is kept in a file, so even if a session
 * ends abruptly the next one still knows which keyboard to restore. The quiet keyboard also hands back on its own
 * when the connection drops.
 */
final class Keyboard {
    static final String QUIET = "com.epochiya.synced.cursor/.QuietKeyboard";
    private static final File SAVED = new File("/data/local/tmp/synced-ime.prev");
    private String previous;

    void quiet(boolean on) {
        if (on) {
            String current = Shell.run("settings", "get", "secure", "default_input_method").trim();
            if (current.isEmpty() || current.equals("null") || current.equals(QUIET)) {
                previous = read();
            } else {
                previous = current;
                write(current);
            }
            Shell.run("ime", "enable", QUIET);
            Shell.run("ime", "set", QUIET);
        } else {
            restore();
        }
    }

    void restore() {
        String current = Shell.run("settings", "get", "secure", "default_input_method").trim();
        if (!current.equals(QUIET)) return;
        String back = previous != null ? previous : read();
        if (back != null && !back.isEmpty()) Shell.run("ime", "set", back);
        else Shell.run("ime", "reset");
    }

    private static String read() {
        try {
            return new String(Files.readAllBytes(SAVED.toPath()), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(String id) {
        try (FileOutputStream out = new FileOutputStream(SAVED)) {
            out.write(id.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }
}
