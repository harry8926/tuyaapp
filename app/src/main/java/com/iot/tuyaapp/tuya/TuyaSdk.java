package com.iot.tuyaapp.tuya;

import android.app.Application;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.iot.tuyaapp.BuildConfig;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.ui.LoginActivity;
import com.thingclips.smart.home.sdk.ThingHomeSdk;

/** Starts Tuya's SDK, if the app was built with keys. Without keys only the demo works. */
public final class TuyaSdk {
    private static final String TAG = "TuyaSdk";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Why Tuya cannot be used, for the user; null when it is ready. */
    private static String problem = "Tuya has not been started.";

    public static void init(Application app) {
        if (!hasKeys(app)) {
            problem = "This APK was built without Tuya keys (see README.md). Only the demo works.";
            return;
        }
        try {
            ThingHomeSdk.init(app);
            ThingHomeSdk.setDebugMode(BuildConfig.DEBUG);
            ThingHomeSdk.setOnNeedLoginListener(context -> onMain(() -> sessionExpired(app)));
            problem = null;
        } catch (Throwable e) { // UnsatisfiedLinkError on phones without ARM support is not an Exception
            Log.e(TAG, "Tuya SDK did not start", e);
            problem = "Tuya's SDK did not start on this phone: " + e.getClass().getSimpleName();
        }
    }

    private static boolean hasKeys(Application app) {
        try {
            Bundle meta = app.getPackageManager()
                    .getApplicationInfo(app.getPackageName(), PackageManager.GET_META_DATA).metaData;
            return meta != null && filled(meta.get("THING_SMART_APPKEY")) && filled(meta.get("THING_SMART_SECRET"));
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static boolean filled(Object v) {
        return v != null && !v.toString().trim().isEmpty();
    }

    public static boolean isReady() {
        return problem == null;
    }

    public static String problem() {
        return problem;
    }

    /** The SDK's answers arrive on different threads; the app's data belongs to the main thread. */
    static void onMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else MAIN.post(r);
    }

    static String text(String code, String message) {
        return message == null || message.isEmpty() ? "Error " + code : message;
    }

    /** Tuya ended the login (password changed, signed in elsewhere, ...). */
    private static void sessionExpired(Application app) {
        Session session = new Session(app);
        if (session.currentUser() == null || session.isDemo()) return;
        Controllers.reset();
        HomeRepository.get(app).close();
        session.end();
        app.startActivity(new Intent(app, LoginActivity.class)
                .putExtra(LoginActivity.EXTRA_MESSAGE, "Your Tuya login has expired. Please sign in again.")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private TuyaSdk() {
    }
}
