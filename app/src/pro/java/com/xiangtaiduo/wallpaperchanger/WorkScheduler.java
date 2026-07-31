/*
 * WorkScheduler.java
 *
 * Schedules the periodic WorkManager guard that keeps the service alive (Pro edition).
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

public final class WorkScheduler {

    private WorkScheduler() {
    }

    public static void schedule(Context context) {
        Constraints constraints = new Constraints.Builder().build();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                GuardWorker.class,
                Constants.WORK_GUARD_INTERVAL_MINUTES,
                TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                Constants.WORK_NAME_GUARD,
                ExistingPeriodicWorkPolicy.UPDATE,
                request);
    }

    public static void cancel(Context context) {
        WorkManager.getInstance(context).cancelUniqueWork(Constants.WORK_NAME_GUARD);
    }
}
