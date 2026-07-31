/*
 * App.java
 *
 * Application entry point; initializes the app-wide theme and locale.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.app.Application;
import android.content.Context;

import androidx.appcompat.app.AppCompatDelegate;

public final class App extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        int mode = Prefs.with(this).getThemeMode();
        AppCompatDelegate.setDefaultNightMode(mode);
    }
}
