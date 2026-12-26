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
 * Accounts that exist only on this phone: a user name and a password, no internet. Only a salted hash of the password is
 * stored. The methods with a password are slow on purpose: not on the main thread.
 */
public final class LocalAccounts {
    /** The password also protects the key backup, which somebody could try to open on a fast computer. */
    public static final int MIN_PASSWORD = 8;
    private static final int ROUNDS = 200_000;
    private static final int FREE_TRIES = 5;
    private static final long WAIT_MS = 30_000;
    private static final String HASH = "hash_", SALT = "salt_", FAILED = "failed_", WAIT_UNTIL = "wait_";

    private final SharedPreferences prefs;

    public LocalAccounts(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("local_accounts", Context.MODE_PRIVATE);
    }

    /** @return a message for the user, or null when the account was created */
    public synchronized String create(String name, String password) {
        if (prefs.contains(HASH + name)) return "This phone already has an account with this name. Sign in instead.";
        if (password.length() < MIN_PASSWORD) return "Choose a password with at least " + MIN_PASSWORD + " characters.";
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        prefs.edit().putString(SALT + name, text(salt)).putString(HASH + name, text(hash(password, salt))).commit();
        return null;
    }

    /** @return a message for the user, or null when name and password are right */
    public synchronized String check(String name, String password) {
        String wrong = "Wrong user name or password.";
        if (!prefs.contains(HASH + name)) return wrong + " Accounts without internet exist only on the phone where they were created.";
        long wait = Math.min(WAIT_MS, prefs.getLong(WAIT_UNTIL + name, 0) - SystemClock.elapsedRealtime());
        if (wait > 0) return "Too many wrong passwords. Try again in " + (wait / 1000 + 1) + " seconds.";
        byte[] salt = Base64.decode(prefs.getString(SALT + name, ""), Base64.NO_WRAP);
        boolean ok = MessageDigest.isEqual(hash(password, salt), Base64.decode(prefs.getString(HASH + name, ""), Base64.NO_WRAP));
        SharedPreferences.Editor e = prefs.edit();
        if (ok) {
            e.remove(FAILED + name).remove(WAIT_UNTIL + name);
        } else {
            int failed = prefs.getInt(FAILED + name, 0) + 1;
            e.putInt(FAILED + name, failed);
            if (failed >= FREE_TRIES) e.putLong(WAIT_UNTIL + name, SystemClock.elapsedRealtime() + WAIT_MS);
        }
        e.commit();
        return ok ? null : wrong;
    }

    private static String text(byte[] b) {
        return Base64.encodeToString(b, Base64.NO_WRAP);
    }

    private static byte[] hash(String password, byte[] salt) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e); // part of every Android version since 8
        }
    }
}
