package com.iot.tuyaapp.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Who is signed in: a Tuya account, an account of this phone (no internet), or the demo. Passwords are never stored here. */
public final class Session {
    private static final String KEY_USER = "user";
    private static final String KEY_NAME = "name";
    private static final String KEY_HOME = "home_id";
    private static final String KEY_COUNTRY = "country_code";
    private static final String DEMO = "demo", LOCAL = "local_";

    private final SharedPreferences prefs;

    public Session(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("session", Context.MODE_PRIVATE);
    }

    /** Key of the signed-in user ("demo", "tuya_&lt;uid&gt;" or "local_&lt;name&gt;"), or null. */
    public String currentUser() {
        return prefs.getString(KEY_USER, null);
    }

    public boolean isDemo() {
        return DEMO.equals(currentUser());
    }

    /** An account that exists only on this phone, see {@link LocalAccounts}. */
    public boolean isLocal() {
        return currentUser() != null && currentUser().startsWith(LOCAL);
    }

    /** @param name only small letters, digits and . _ - */
    public void startLocal(String name) {
        // Files are named after the key, where a point is not allowed; no name has capitals.
        prefs.edit().putString(KEY_USER, LOCAL + name.replace(".", "DOT")).putString(KEY_NAME, name).apply();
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
