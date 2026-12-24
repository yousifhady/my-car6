package com.mycar.tracker;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.Manifest;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

public class SpeedMonitorService extends Service {
    public static final String PREFS_NAME = "mycar_speed_monitor";
    public static final String KEY_LIMIT = "speed_limit_kmh";
    public static final String ACTION_START = "com.mycar.tracker.action.START_SPEED_MONITOR";
    public static final String ACTION_UPDATE_LIMIT = "com.mycar.tracker.action.UPDATE_SPEED_LIMIT";
    public static final String ACTION_STOP = "com.mycar.tracker.action.STOP_SPEED_MONITOR";
    public static final String EXTRA_LIMIT = "extra_limit_kmh";

    private static final String CHANNEL_ID = "mycar_speed_monitor_channel";
    private static final int NOTIFICATION_ID = 6201;
    private LocationManager locationManager;
    private LocationListener locationListener;
    private ToneGenerator toneGenerator;
    private int speedLimitKmh = 60;
    private long lastBeepAt = 0L;
    private boolean monitoring = false;

    @Override public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        toneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, 85);
        createNotificationChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopMonitoring();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && intent.hasExtra(EXTRA_LIMIT)) {
            speedLimitKmh = clamp(intent.getIntExtra(EXTRA_LIMIT, 60));
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putInt(KEY_LIMIT, speedLimitKmh).apply();
        } else {
            speedLimitKmh = clamp(getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getInt(KEY_LIMIT, 60));
        }
        if (ACTION_UPDATE_LIMIT.equals(action)) {
            updateNotification("حد التنبيه: " + speedLimitKmh + " كم/س");
            return START_STICKY;
        }
        startAsForeground("مراقبة السرعة نشطة — الحد " + speedLimitKmh + " كم/س");
        startMonitoring();
        return START_STICKY;
    }

    private int clamp(int value) { return Math.max(10, Math.min(200, value)); }

    private void startAsForeground(String text) {
        Notification notification = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("My Car — مراقبة السرعة")
            .setContentText(text)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build();
    }

    private void updateNotification(String text) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(NOTIFICATION_ID, buildNotification(text));
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "مراقبة سرعة My Car", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("إشعار مستمر أثناء مراقبة سرعة السيارة في الخلفية");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private void startMonitoring() {
        if (monitoring) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            updateNotification("إذن الموقع غير متاح — افتح التطبيق واسمح بالموقع");
            stopSelf();
            return;
        }
        locationListener = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                if (location == null || !location.hasSpeed()) return;
                if (location.hasAccuracy() && location.getAccuracy() > 50f) return;
                float kmh = location.getSpeed() * 3.6f;
                if (kmh > speedLimitKmh) {
                    long now = System.currentTimeMillis();
                    if (now - lastBeepAt >= 1400L) {
                        try { toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 350); } catch (Exception ignored) {}
                        lastBeepAt = now;
                    }
                    updateNotification("تحذير: سرعتك " + Math.round(kmh) + " كم/س — الحد " + speedLimitKmh + " كم/س");
                } else {
                    updateNotification("سرعتك " + Math.round(kmh) + " كم/س — حد التنبيه " + speedLimitKmh + " كم/س");
                }
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { updateNotification("خدمة GPS متوقفة — تحقق من إعدادات الموقع"); }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        try {
            if (locationManager != null) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener, Looper.getMainLooper());
                monitoring = true;
            }
        } catch (SecurityException e) {
            updateNotification("لا يوجد إذن للموقع — افتح التطبيق واسمح بالموقع");
            stopSelf();
        } catch (Exception e) {
            updateNotification("تعذر تشغيل GPS في الخلفية");
            stopSelf();
        }
    }

    private void stopMonitoring() {
        if (locationManager != null && locationListener != null) {
            try { locationManager.removeUpdates(locationListener); } catch (Exception ignored) {}
        }
        locationListener = null;
        monitoring = false;
        if (toneGenerator != null) {
            try { toneGenerator.stopTone(); } catch (Exception ignored) {}
            toneGenerator.release();
            toneGenerator = null;
        }
    }

    @Override public void onDestroy() {
        stopMonitoring();
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
