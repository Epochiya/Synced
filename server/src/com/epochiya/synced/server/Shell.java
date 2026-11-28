package com.epochiya.synced.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Shell {
    private Shell() {
    }

    /** Runs a command and returns its stdout (never our own stdout, which belongs to the phone). */
    static String run(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) {
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            }
            p.waitFor();
            return buf.toString("UTF-8");
        } catch (IOException | InterruptedException e) {
            return "";
        }
    }

    /** Uses the override size when one is set, otherwise the physical size. */
    static int[] displaySize() {
        Matcher m = Pattern.compile("(\\d+)x(\\d+)").matcher(run("wm", "size"));
        int w = 1920, h = 1080;
        while (m.find()) {
            w = Integer.parseInt(m.group(1));
            h = Integer.parseInt(m.group(2));
        }
        return new int[]{w, h};
    }
}
