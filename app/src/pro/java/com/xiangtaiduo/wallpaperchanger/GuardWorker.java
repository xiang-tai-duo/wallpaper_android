/*
 * GuardWorker.java
 *
 * Periodic worker that restarts the wallpaper service if it was killed (Pro edition).
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public final class GuardWorker extends Worker {

    public GuardWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Result result;
        Prefs prefs = Prefs.with(getApplicationContext());
        if (prefs.isAutoEnabled()) {
            WallpaperService.start(getApplicationContext());
        }
        result = Result.success();
        return result;
    }
}
