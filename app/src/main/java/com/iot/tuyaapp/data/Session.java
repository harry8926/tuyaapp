package com.iot.tuyaapp.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Who is signed in: a Tuya account, or the demo that needs no account and no internet. Passwords are never stored here. */
public final class Session {
    private static final String KEY_USER = "user";
    private static final String KEY_NAME = "name";
    private static final String KEY_HOME = "home_id";
    private static final String KEY_COUNTRY = "country_code";
    private static final String DEMO = "demo";

    private final SharedPreferences prefs;

    public Session(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("session", Context.MODE_PRIVATE);
    }

    /** Key of the signed-in user ("demo" or "tuya_&lt;uid&gt;"), or null. */
    public String currentUser() {
        return prefs.getString(KEY_USER, null);
    }

    public boolean isDemo() {
        return DEMO.equals(currentUser());
    }

    public String displayName() {
        return prefs.getString(KEY_NAME, "");
    }

    public void startDemo() {
        prefs.edit().putString(KEY_USER, DEMO).putString(KEY_NAME, "Demo").apply();
    }

    public void startTuya(String uid, String name) {
        prefs.edit().putString(KEY_USER, "tuya_" + uid).putString(KEY_NAME, name).remove(KEY_HOME).apply();
    }

    public void end() {
        prefs.edit().remove(KEY_USER).remove(KEY_NAME).remove(KEY_HOME).apply();
    }

    /** Id of the Tuya home used last, or 0. Needed to open the home from the SDK's cache without internet. */
    public long homeId() {
        return prefs.getLong(KEY_HOME, 0);
    }

    public void setHomeId(long id) {
        prefs.edit().putLong(KEY_HOME, id).apply();
    }

    public String countryCode() {
        return prefs.getString(KEY_COUNTRY, "");
    }

    public void setCountryCode(String code) {
        prefs.edit().putString(KEY_COUNTRY, code).apply();
    }
}
