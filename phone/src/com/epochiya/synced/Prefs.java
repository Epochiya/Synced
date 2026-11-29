package com.epochiya.synced;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Everything the user can customize. Every change bumps "rev" so open screens rebuild. */
final class Prefs {
    static final String ACCENT = "accent";
    static final String THEME = "theme";
    static final String POINTER_SPEED = "pointerSpeed";
    static final String SCROLL_SPEED = "scrollSpeed";
    static final String NATURAL_SCROLL = "naturalScroll";
    static final String VOLUME_KEYS = "volumeKeys";
    static final String HAPTICS = "haptics";
    static final String KEEP_AWAKE = "keepAwake";
    static final String MEDIA_ROW = "mediaRow";
    static final String LIVE_TYPING = "liveTyping";
    static final String POINTER_SIZE = "pointerSize";
    static final String POINTER_LOOK = "pointerLook";
    static final String WHEEL_SIDE = "wheelSide";
    static final String QUIET_KEYBOARD = "quietKeyboard";
    static final String[] POINTER_SIZE_NAMES = {"Small", "Medium", "Large", "Huge"};
    static final String[] POINTER_LOOK_NAMES = {"White arrow", "Black arrow", "Ring", "Dot"};
    static final String[] WHEEL_SIDE_NAMES = {"Right", "Left"};

    static final int[] ACCENT_COLORS = {0xFF2DD4BF, 0xFF60A5FA, 0xFFA78BFA, 0xFFFB7185, 0xFFFBBF24, 0xFFA3E635};
    static final String[] ACCENT_NAMES = {"Teal", "Blue", "Violet", "Rose", "Amber", "Lime"};
    static final String[] THEME_NAMES = {"Midnight", "AMOLED black"};
    static final float[] POINTER_SPEEDS = {0.75f, 1f, 1.5f, 2f, 3f};
    static final String[] POINTER_SPEED_NAMES = {"Slow", "Normal", "Fast", "Faster", "Fastest"};
    static final float[] SCROLL_SPEEDS = {0.5f, 1f, 2f};
    static final String[] SCROLL_SPEED_NAMES = {"Gentle", "Normal", "Quick"};
    static final String[] ON_OFF = {"Off", "On"};

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getSharedPreferences("synced", Context.MODE_PRIVATE);
    }

    int rev() {
        return sp.getInt("rev", 0);
    }

    int get(String key) {
        switch (key) {
            case POINTER_SPEED: return sp.getInt(key, 2);
            case SCROLL_SPEED: return sp.getInt(key, 1);
            case VOLUME_KEYS:
            case NATURAL_SCROLL:
            case HAPTICS:
            case MEDIA_ROW:
            case LIVE_TYPING:
            case POINTER_SIZE:
            case QUIET_KEYBOARD: return sp.getInt(key, 1);
            default: return sp.getInt(key, 0);
        }
    }

    boolean on(String key) {
        return get(key) == 1;
    }

    void set(String key, int value) {
        sp.edit().putInt(key, value).putInt("rev", rev() + 1).apply();
    }

    void cycle(String key, int count) {
        set(key, (get(key) + 1) % count);
    }

    int accent() {
        return ACCENT_COLORS[get(ACCENT) % ACCENT_COLORS.length];
    }

    float pointerSpeed() {
        return POINTER_SPEEDS[get(POINTER_SPEED) % POINTER_SPEEDS.length];
    }

    float scrollSpeed() {
        return SCROLL_SPEEDS[get(SCROLL_SPEED) % SCROLL_SPEEDS.length];
    }

    String host() {
        return sp.getString("host", null);
    }

    void setHost(String host) {
        sp.edit().putString("host", host).apply();
    }

    List<String> shortcuts() {
        String s = sp.getString("shortcuts", "");
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    void setShortcuts(List<String> components) {
        sp.edit().putString("shortcuts", TextUtils.join("\n", components)).putInt("rev", rev() + 1).apply();
    }
}
