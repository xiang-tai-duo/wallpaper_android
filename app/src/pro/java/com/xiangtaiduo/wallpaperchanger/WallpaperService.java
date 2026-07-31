/*
 * WallpaperService.java
 *
 * Foreground service that rotates wallpaper on unlock or on a timed interval (Pro edition).
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class WallpaperService extends Service {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private BroadcastReceiver unlockReceiver;
    private final Handler intervalHandler = new Handler(Looper.getMainLooper());
    private final Runnable intervalRunnable = new Runnable() {
        @Override
        public void run() {
            changeNowAsync();
            scheduleIntervalChange();
        }
    };

    public static void start(Context context) {
        Intent intent = new Intent(context, WallpaperService.class);
        intent.setAction(Constants.ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        Intent intent = new Intent(context, WallpaperService.class);
        intent.setAction(Constants.ACTION_STOP);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        registerUnlockReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int result = START_STICKY;
        String action = intent == null ? null : intent.getAction();
        if (Constants.ACTION_STOP.equals(action)) {
            stopSelf();
            result = START_NOT_STICKY;
        } else {
            startForegroundInternal();
            applyFrequencyMode();
            if (Constants.ACTION_CHANGE_NOW.equals(action)) {
                changeNowAsync();
            }
        }
        return result;
    }

    private void applyFrequencyMode() {
        intervalHandler.removeCallbacks(intervalRunnable);
        Prefs prefs = Prefs.with(this);
        if (prefs.getFreqMode() == Constants.FREQ_INTERVAL) {
            scheduleIntervalChange();
        }
    }

    private void scheduleIntervalChange() {
        long delay = Prefs.with(this).getIntervalMinutes() * Constants.MINUTE_IN_MILLIS;
        intervalHandler.postDelayed(intervalRunnable, delay);
    }

    @Override
    public void onDestroy() {
        intervalHandler.removeCallbacks(intervalRunnable);
        if (unlockReceiver != null) {
            unregisterReceiver(unlockReceiver);
            unlockReceiver = null;
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void registerUnlockReceiver() {
        unlockReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_USER_PRESENT.equals(intent.getAction())
                        && Prefs.with(context).getFreqMode() == Constants.FREQ_ON_UNLOCK) {
                    changeNowAsync();
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
        registerReceiver(unlockReceiver, filter);
    }

    private void changeNowAsync() {
        SafeExecutor.submit(executor, new Runnable() {
            @Override
            public void run() {
                WallpaperChanger.with(WallpaperService.this).changeOnce();
            }
        });
    }

    private void startForegroundInternal() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Constants.NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(Constants.NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification() {
        Intent launchIntent = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, launchIntent, flags);
        Notification notification = new NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
                .setContentTitle(getString(R.string.notification_title))
                .setContentText(getString(R.string.notification_text))
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
        return notification;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    Constants.NOTIFICATION_CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }
    }
}
