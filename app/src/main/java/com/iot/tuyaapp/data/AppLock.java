package com.iot.tuyaapp.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Base64;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * PIN lock of the app. Everything stays on this phone: no internet, no account. The PIN itself is not stored, only a
 * salted PBKDF2 hash. The app locks when it starts and after it was in the background for {@link #GRACE_MS}.
 */
public final class AppLock {
    public static final int MIN_DIGITS = 4;
    public static final int MAX_DIGITS = 8;
    /** Short trips to another app, e.g. the picture picker, do not lock. */
    static final long GRACE_MS = 30_000;
    private static final int FREE_TRIES = 5;
    private static final long WAIT_MS = 30_000;
    private static final int ROUNDS = 60_000;

    private static final String HASH = "hash", SALT = "salt", FINGERPRINT = "fingerprint", FAILED = "failed", WAIT_UNTIL = "wait_until";

    /** False again whenever Android starts the app anew. */
    private static boolean unlocked;
    private static long leftAt;

    private final SharedPreferences prefs;

    public AppLock(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("app_lock", Context.MODE_PRIVATE);
    }

    public boolean isOn() {
        return prefs.contains(HASH);
    }

    public boolean isLocked() {
        return isOn() && !unlocked;
    }

    public void unlock() {
        unlocked = true;
        prefs.edit().remove(FAILED).remove(WAIT_UNTIL).apply();
    }

    /** No screen of the app is visible any more. */
    public void onLeave() {
        leftAt = SystemClock.elapsedRealtime();
    }

    public void onReturn() {
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > GRACE_MS) unlocked = false;
        leftAt = 0;
    }

    public void setPin(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        prefs.edit().putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(HASH, Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP)).apply();
        unlock();
    }

    /** Turns the lock off and forgets the PIN. */
    public void clear() {
        prefs.edit().clear().apply();
        unlocked = false;
    }

    /** Wrong tries are counted, also over restarts; see {@link #waitMs()}. */
    public boolean check(String pin) {
        if (!isOn() || waitMs() > 0) return false;
        boolean ok = MessageDigest.isEqual(hash(pin, Base64.decode(prefs.getString(SALT, ""), Base64.NO_WRAP)),
                Base64.decode(prefs.getString(HASH, ""), Base64.NO_WRAP));
        if (ok) {
            prefs.edit().remove(FAILED).remove(WAIT_UNTIL).apply();
        } else {
            int failed = prefs.getInt(FAILED, 0) + 1;
            SharedPreferences.Editor e = prefs.edit().putInt(FAILED, failed);
            if (failed >= FREE_TRIES) e.putLong(WAIT_UNTIL, SystemClock.elapsedRealtime() + WAIT_MS);
            e.commit(); // before the answer is shown, so that closing the app does not save a try
        }
        return ok;
    }

    /** After 5 wrong PINs, every further try has to wait this long. */
    public long waitMs() {
        long left = prefs.getLong(WAIT_UNTIL, 0) - SystemClock.elapsedRealtime();
        return Math.max(0, Math.min(WAIT_MS, left)); // elapsedRealtime starts again after a reboot
    }

    public boolean useFingerprint() {
        return prefs.getBoolean(FINGERPRINT, false);
    }

    public void setUseFingerprint(boolean on) {
        prefs.edit().putBoolean(FINGERPRINT, on).apply();
    }

    private static byte[] hash(String pin, byte[] salt) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(pin.toCharArray(), salt, ROUNDS, 256)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e); // part of every Android version since 8
        }
    }
}
