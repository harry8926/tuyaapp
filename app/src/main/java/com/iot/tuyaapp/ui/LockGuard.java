package com.iot.tuyaapp.ui;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.iot.tuyaapp.data.AppLock;

/** Puts the lock screen in front of every screen of the app while it is locked. */
public final class LockGuard implements Application.ActivityLifecycleCallbacks {
    private final AppLock lock;
    private int visible;

    public LockGuard(Application app) {
        lock = new AppLock(app);
    }

    /** These show nothing of the home. */
    private static boolean isOpenToAll(Activity a) {
        return a instanceof LockActivity || a instanceof SplashActivity || a instanceof LoginActivity;
    }

    @Override
    public void onActivityStarted(@NonNull Activity a) {
        if (visible++ == 0) lock.onReturn();
        if (isOpenToAll(a)) return;
        hide(a, lock.isLocked());
        if (lock.isLocked()) {
            a.startActivity(LockActivity.unlock(a));
            a.overridePendingTransition(0, 0);
        }
    }

    @Override
    public void onActivityResumed(@NonNull Activity a) {
        if (!isOpenToAll(a)) hide(a, lock.isLocked());
    }

    @Override
    public void onActivityStopped(@NonNull Activity a) {
        if (--visible == 0) lock.onLeave();
    }

    /** So that the screen does not flash up before the lock screen covers it. */
    private static void hide(Activity a, boolean hidden) {
        a.getWindow().getDecorView().setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    }

    @Override
    public void onActivityCreated(@NonNull Activity a, @Nullable Bundle state) {
    }

    @Override
    public void onActivityPaused(@NonNull Activity a) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle state) {
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity a) {
    }
}
