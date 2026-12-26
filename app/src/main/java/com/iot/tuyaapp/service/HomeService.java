package com.iot.tuyaapp.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.data.AppSettings;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.tuya.TuyaAccount;
import com.iot.tuyaapp.util.NotificationHelper;

/**
 * Keeps the app connected to the devices while no screen is open, and shows their alarms. It runs while somebody is
 * signed in, from the start of the phone on, unless it is turned off in the settings. Android demands that such a
 * service shows a permanent notification.
 */
public final class HomeService extends Service implements HomeRepository.Listener {
    private static final String ACTION_ACKNOWLEDGE = "acknowledge", EXTRA_ALARM = "alarm";
    /** Loads the home again, e.g. when there was no internet before. */
    private static final long REFRESH_MS = 15 * 60_000;

    /** Starts or stops the service as the settings and the session demand. Call it when one of them changed. */
    public static void update(Context c) {
        Intent service = new Intent(c, HomeService.class);
        if (new AppSettings(c).background() && isSignedIn(c)) c.startForegroundService(service);
        else c.stopService(service);
    }

    /** The button "OK" of an alarm. */
    public static Intent acknowledge(Context c, String alarmId) {
        return new Intent(c, HomeService.class).setAction(ACTION_ACKNOWLEDGE).putExtra(EXTRA_ALARM, alarmId);
    }

    private static boolean isSignedIn(Context c) {
        Session session = new Session(c);
        return session.currentUser() != null && (session.isDemo() || session.isLocal() || TuyaAccount.isSignedIn());
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private HomeRepository repo;
    private DeviceController watched;
    private String text = "";
    private int newAlarms;

    @Override
    public void onCreate() {
        super.onCreate();
        repo = HomeRepository.get(this);
        text = "Starting…";
        startForeground(NotificationHelper.SERVICE_ID, NotificationHelper.service(this, text));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Again on every start: when a screen starts it, Android then allows Bluetooth searches in the background.
        startForeground(NotificationHelper.SERVICE_ID, NotificationHelper.service(this, text));
        if (!isSignedIn(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        Session session = new Session(this);
        repo.open(session.currentUser(), session.isDemo());
        if (intent != null && ACTION_ACKNOWLEDGE.equals(intent.getAction())) {
            repo.acknowledge(intent.getStringExtra(EXTRA_ALARM));
            NotificationHelper.removeOldAlarms(this, repo);
        }
        if (!new AppSettings(this).background()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        repo.setAlarmListener((alarm, device) -> NotificationHelper.showAlarm(getApplicationContext(), alarm));
        repo.addListener(this);
        DeviceController controller = Controllers.get(this);
        if (controller != watched) {
            watched = controller;
            controller.watch(true);
            main.removeCallbacks(refresh);
            main.postDelayed(refresh, REFRESH_MS);
        }
        onHomeChanged();
        return START_STICKY; // Android starts it again when it had to stop it for lack of memory
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            watched.refresh(null);
            main.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    public void onHomeChanged() {
        if (!repo.isOpen() || watched == null) return;
        int n = repo.unacknowledgedCount();
        if (n < newAlarms) NotificationHelper.removeOldAlarms(this, repo); // confirmed in the app
        newAlarms = n;
        String now = watched.status() + (n == 0 ? " · no new alarms" : n == 1 ? " · 1 new alarm" : " · " + n + " new alarms");
        if (now.equals(text)) return;
        text = now;
        NotificationHelper.updateService(this, text);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        main.removeCallbacks(refresh);
        repo.removeListener(this);
        if (watched != null) watched.watch(false);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
