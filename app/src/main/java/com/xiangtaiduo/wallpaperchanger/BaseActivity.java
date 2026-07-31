/*
 * BaseActivity.java
 *
 * Common activity behaviors for the app:
 *  - Apply per-app locale via LocaleHelper.
 *  - Lock the screen to portrait on phones (smallest-width < 600dp).
 *    Tablets (>= 600dp) are allowed to rotate freely so users can
 *    flip between portrait and landscape on bigger devices.
 *
 * Author: Xiang Tai Duo
 * Created: 2026-07-31
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

public abstract class BaseActivity extends AppCompatActivity {

    /**
     * Threshold matching the "sw600dp" resource qualifier. Devices whose
     * current smallest-width is below this are considered phones; everything
     * else (small tablets, large tablets, foldables in unfolded state) is
     * considered "tablet-sized" and gets free rotation.
     */
    private static final int TABLET_SMALLEST_WIDTH_DP = 600;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyScreenOrientation();
    }

    private void applyScreenOrientation() {
        int smallestWidthDp = currentSmallestWidthDp();
        if (smallestWidthDp >= TABLET_SMALLEST_WIDTH_DP) {
            // Tablets and foldables: allow the system to rotate freely.
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        } else {
            // Phones: always portrait.
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
    }

    private int currentSmallestWidthDp() {
        Configuration cfg = getResources().getConfiguration();
        return cfg.smallestScreenWidthDp;
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Re-evaluate when the user unfolds a foldable or plugs an external display.
        applyScreenOrientation();
    }
}
