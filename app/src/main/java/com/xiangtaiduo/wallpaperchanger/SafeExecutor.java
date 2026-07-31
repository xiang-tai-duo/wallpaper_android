/*
 * SafeExecutor.java
 *
 * Utility for safely posting work to an ExecutorService whose owning
 * Activity/Service may be destroyed before the task runs. Aims to prevent
 * the common "Task ... rejected from ... [Terminated]" crash that occurs
 * when a background callback (e.g. one posted via runOnUiThread) tries to
 * re-enter an executor after onDestroy() has shut it down.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.app.Activity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

final class SafeExecutor {

    private SafeExecutor() {
    }

    static void submit(ExecutorService executor, Runnable task) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException ignored) {
        }
    }
}
