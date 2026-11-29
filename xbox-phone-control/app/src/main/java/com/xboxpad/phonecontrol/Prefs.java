package com.xboxpad.phonecontrol;

import android.content.Context;
import android.content.SharedPreferences;

/** 설정값 저장소 (앱 화면에서 바꾸면 서비스가 바로 반영). */
final class Prefs {
    static final String KEY_SPEED = "speed";
    static final String KEY_SCROLL = "scroll";
    static final String KEY_DEADZONE = "deadzone";
    static final String KEY_SIZE = "size";
    static final String KEY_FADE = "fade2";

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static float speed(SharedPreferences p) { return p.getFloat(KEY_SPEED, 1.0f); }
    static float scroll(SharedPreferences p) { return p.getFloat(KEY_SCROLL, 1.0f); }
    static float deadzone(SharedPreferences p) {
        return Math.max(0.05f, Math.min(0.5f, p.getFloat(KEY_DEADZONE, 0.15f)));
    }
    static float size(SharedPreferences p) { return p.getFloat(KEY_SIZE, 1.0f); }
    static boolean fade(SharedPreferences p) { return p.getBoolean(KEY_FADE, false); }
}
