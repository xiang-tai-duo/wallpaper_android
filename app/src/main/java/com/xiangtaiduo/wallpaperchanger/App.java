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
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;

public final class App extends Application {

    private static final String TAG = "App";

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            DatabasePath.ensureDir(this);
            int onDiskVersion = ImageStore.readSchemaVersionFromFile(this);
            Log.i(TAG, "On-disk schema version: " + onDiskVersion
                    + " (target: " + Constants.DB_SCHEMA_VERSION + ")");
            ImageStore.with(this);
        } catch (Exception e) {
            Log.e(TAG, "Database bootstrap failed; falling back to legacy storage", e);
        }
        Prefs prefs = Prefs.with(this);
        AppCompatDelegate.setDefaultNightMode(prefs.getThemeMode());
    }
}
