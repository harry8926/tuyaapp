package com.iot.tuyaapp.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.iot.tuyaapp.R;

/** Font size, colour theme, language of voice commands and running in the background, the same for every user of this phone. */
public final class AppSettings {
    public static final float[] FONT_SCALES = {0.85f, 1f, 1.15f, 1.3f};
    public static final String[] THEME_NAMES = {"Orange", "Blue", "Green", "Purple", "Pink", "White"};
    private static final int[] THEMES = {R.style.Theme_SmartHome, R.style.Theme_SmartHome_Blue, R.style.Theme_SmartHome_Green,
            R.style.Theme_SmartHome_Purple, R.style.Theme_SmartHome_Pink, R.style.Theme_SmartHome_White};

    private static final String KEY_FONT = "font";
    private static final String KEY_THEME = "theme";
    private static final String KEY_BACKGROUND = "background";
    private static final String KEY_VOICE = "voice_language";

    private final SharedPreferences prefs;

    public AppSettings(Context context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Index in {@link #FONT_SCALES}. */
    public int font() {
        return Math.max(0, Math.min(FONT_SCALES.length - 1, prefs.getInt(KEY_FONT, 1)));
    }

    public void setFont(int index) {
        prefs.edit().putInt(KEY_FONT, index).apply();
    }

    /** Index in {@link #THEME_NAMES}. */
    public int theme() {
        return Math.max(0, Math.min(THEMES.length - 1, prefs.getInt(KEY_THEME, 0)));
    }

    public void setTheme(int index) {
        prefs.edit().putInt(KEY_THEME, index).apply();
    }

    /** Code of the language the user speaks, or "" when not chosen yet. */
    public String voiceLanguage() {
        return prefs.getString(KEY_VOICE, "");
    }

    public void setVoiceLanguage(String code) {
        prefs.edit().putString(KEY_VOICE, code).apply();
    }

    /** The service watches the devices and shows alarms while no screen is open. */
    public boolean background() {
        return prefs.getBoolean(KEY_BACKGROUND, true);
    }

    public void setBackground(boolean on) {
        prefs.edit().putBoolean(KEY_BACKGROUND, on).apply();
    }

    public static int style(int theme) {
        return THEMES[theme];
    }
}
