/*
 * ClickGuard.java
 *
 * Debounce helper that wraps click listeners to prevent rapid double taps.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.os.SystemClock;
import android.view.View;

public final class ClickGuard {

    private ClickGuard() {
    }

    public static View.OnClickListener wrap(View.OnClickListener delegate) {
        return new View.OnClickListener() {
            private long lastClickTime;

            @Override
            public void onClick(View view) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastClickTime >= Constants.CLICK_MIN_INTERVAL_MS) {
                    lastClickTime = now;
                    delegate.onClick(view);
                }
            }
        };
    }
}
