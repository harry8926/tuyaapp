package com.iot.tuyaapp.util;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.service.notification.StatusBarNotification;

import androidx.core.app.NotificationCompat;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Alarm;
import com.iot.tuyaapp.model.Room;
import com.iot.tuyaapp.service.HomeService;
import com.iot.tuyaapp.ui.LoginActivity;
import com.iot.tuyaapp.ui.MainActivity;

import java.util.HashSet;
import java.util.Set;

/** Alarms, and the permanent notification of the service. */
public final class NotificationHelper {
    public static final int SERVICE_ID = 1;
    private static final int SIGN_IN_ID = 2;
    private static final String ALARMS = "alarms", SERVICE = "service";
    /** Alarm notifications have this tag and the hash of the alarm's id. */
    private static final String ALARM_TAG = "alarm";

    private static NotificationManager manager(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(ALARMS, "Device alarms", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel service = new NotificationChannel(SERVICE, "Running in the background", NotificationManager.IMPORTANCE_LOW);
        service.setShowBadge(false);
        nm.createNotificationChannel(service);
        return nm;
    }

    private static PendingIntent open(Context c, int tab) {
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, tab, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ------------------------------------------------------------------ alarms

    public static void showAlarm(Context c, Alarm alarm) {
        int id = alarm.id.hashCode();
        Room room = HomeRepository.get(c).getRoom(alarm.roomId);
        PendingIntent ok = PendingIntent.getForegroundService(c, id, HomeService.acknowledge(c, alarm.id),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager(c).notify(ALARM_TAG, id, new NotificationCompat.Builder(c, ALARMS)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(alarm.message)
                .setContentText(room == null ? c.getString(R.string.app_name) : room.name)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setWhen(alarm.time).setShowWhen(true)
                .setAutoCancel(true)
                .setContentIntent(open(c, MainActivity.TAB_ALARMS))
                .addAction(R.drawable.ic_check, "OK", ok)
                .build());
    }

    /** Takes away the notifications of alarms that the user has confirmed or deleted. */
    public static void removeOldAlarms(Context c, HomeRepository repo) {
        Set<Integer> open = new HashSet<>();
        for (Alarm a : repo.getAlarms()) if (!a.acknowledged) open.add(a.id.hashCode());
        NotificationManager nm = manager(c);
        for (StatusBarNotification n : nm.getActiveNotifications()) {
            if (ALARM_TAG.equals(n.getTag()) && !open.contains(n.getId())) nm.cancel(ALARM_TAG, n.getId());
        }
    }

    /** After signing out. */
    public static void removeAll(Context c) {
        manager(c).cancelAll();
    }

    // ------------------------------------------------------------------ service

    public static Notification service(Context c, String text) {
        manager(c);
        return new NotificationCompat.Builder(c, SERVICE)
                .setSmallIcon(R.drawable.ic_rooms)
                .setContentTitle(c.getString(R.string.app_name) + " is watching your devices")
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true)
                .setContentIntent(open(c, MainActivity.TAB_HOME))
                .build();
    }

    public static void updateService(Context c, String text) {
        manager(c).notify(SERVICE_ID, service(c, text));
    }

    /** Without this nobody would notice that no more alarms come. */
    public static void showSignIn(Context c, String message) {
        PendingIntent open = PendingIntent.getActivity(c, SIGN_IN_ID, new Intent(c, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager(c).notify(SIGN_IN_ID, new NotificationCompat.Builder(c, ALARMS)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle("No more alarms")
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build());
    }

    private NotificationHelper() {
    }
}
