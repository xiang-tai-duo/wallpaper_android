/*
 * MainActivity.java
 *
 * Main screen of the Pro edition, including automatic rotation and update-frequency controls.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends AppCompatActivity {

    private static final int REQUEST_PREVIEW = 5001;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private MaterialSwitch switchAuto;
    private TextView textCurrentFolder;
    private TextView textImageCount;
    private TextView textThemeValue;
    private TextView textModeValue;
    private TextView textFreqValue;
    private TextView textLanguageValue;
    private TextView textChangeCount;
    private TextView textCrashCount;
    private TextView textRecycleValue;
    private TextView textCropValue;
    private TextView textFavoriteValue;
    private TextView textHistoryValue;
    private TextView textVersion;
    private ImageView imageCurrent;
    private MaterialButton buttonChangeOne;
    private MaterialButton buttonReload;
    private MaterialButton buttonDeleteCurrent;
    private MaterialButton buttonBattery;
    private MaterialButton buttonAutostart;
    private ThumbLoader thumbLoader;
    private Prefs prefs;
    private boolean batteryTipShown;
    private volatile boolean scanning;
    private List<Uri> pendingClear = new ArrayList<>();

    private final ActivityResultLauncher<Intent> folderManager =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    new ActivityResultCallback<ActivityResult>() {
                        @Override
                        public void onActivityResult(ActivityResult result) {
                            boolean changed = result.getData() != null
                                    && result.getData().getBooleanExtra(FolderManagerActivity.RESULT_CHANGED, false);
                            if (changed) {
                                reloadDatabase(true);
                            }
                            refreshFolderInfo();
                        }
                    });

    private final ActivityResultLauncher<IntentSenderRequest> clearLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    new ActivityResultCallback<ActivityResult>() {
                        @Override
                        public void onActivityResult(ActivityResult result) {
                            onClearConfirmed(result.getResultCode() == RESULT_OK);
                        }
                    });

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), new ActivityResultCallback<Boolean>() {
                @Override
                public void onActivityResult(Boolean granted) {
                    enableAuto();
                }
            });

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashHandler.install(this);
        setContentView(R.layout.activity_main);
        prefs = Prefs.with(this);
        if (!prefs.isInitialized()) {
            prefs.setInitialized(true);
            prefs.setAutoEnabled(true);
        }
        bindViews();
        bindActions();
        recoverIfDatabaseCorrupt();
    }

    private void recoverIfDatabaseCorrupt() {
        if (prefs.hasBuckets() && !ImageStore.with(this).isHealthy()) {
            reloadDatabase(false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshFolderInfo();
        updateChangeCount();
        updateRecycleCount();
        updateFavoriteCount();
        updateHistoryCount();
        updateCrashCount();
        resumeScanIfInterrupted();
        boolean autoEnabled = prefs.isAutoEnabled();
        switchAuto.setChecked(autoEnabled);
        if (autoEnabled) {
            ensureNotificationPermission();
            WallpaperService.start(this);
            WorkScheduler.schedule(this);
        }
        maybeShowStartupTips();
    }

    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    private void maybeShowStartupTips() {
        boolean batteryShown = maybeShowBatteryTip();
        if (!batteryShown) {
            maybeShowAutostartTip();
        }
    }

    private boolean maybeShowBatteryTip() {
        boolean result = false;
        if (!batteryTipShown) {
            PowerManager powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean ignoring = powerManager != null
                    && powerManager.isIgnoringBatteryOptimizations(getPackageName());
            if (!ignoring) {
                batteryTipShown = true;
                result = true;
                new AlertDialog.Builder(this)
                        .setTitle(R.string.battery_tip_title)
                        .setMessage(R.string.battery_tip_message)
                        .setNegativeButton(R.string.battery_tip_cancel, null)
                        .setPositiveButton(R.string.battery_tip_ok, (dialog, which) -> openBatterySetting())
                        .show();
            }
        }
        return result;
    }

    private void maybeShowAutostartTip() {
        if (!prefs.isAutostartTipShown()) {
            prefs.setAutostartTipShown(true);
            new AlertDialog.Builder(this)
                    .setTitle(R.string.autostart_tip_title)
                    .setMessage(R.string.autostart_tip_message)
                    .setNegativeButton(R.string.battery_tip_cancel, null)
                    .setPositiveButton(R.string.battery_tip_ok, (dialog, which) -> openAutostartSetting())
                    .show();
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        thumbLoader.shutdown();
        super.onDestroy();
    }

    private void submit(Runnable task) {
        if (executor.isShutdown() || executor.isTerminated()) {
            return;
        }
        try {
            executor.execute(task);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    private void bindViews() {
        switchAuto = findViewById(R.id.switchAuto);
        textCurrentFolder = findViewById(R.id.textCurrentFolder);
        textImageCount = findViewById(R.id.textImageCount);
        textThemeValue = findViewById(R.id.textThemeValue);
        textModeValue = findViewById(R.id.textModeValue);
        textFreqValue = findViewById(R.id.textFreqValue);
        textLanguageValue = findViewById(R.id.textLanguageValue);
        textChangeCount = findViewById(R.id.textChangeCount);
        textCrashCount = findViewById(R.id.textCrashCount);
        textRecycleValue = findViewById(R.id.textRecycleValue);
        textCropValue = findViewById(R.id.textCropValue);
        textFavoriteValue = findViewById(R.id.textFavoriteValue);
        textHistoryValue = findViewById(R.id.textHistoryValue);
        textVersion = findViewById(R.id.textVersion);
        imageCurrent = findViewById(R.id.imageCurrent);
        thumbLoader = ThumbLoader.create(this);
    }

    private void bindActions() {
        buttonChangeOne = findViewById(R.id.buttonChangeOne);
        buttonReload = findViewById(R.id.buttonReload);
        buttonDeleteCurrent = findViewById(R.id.buttonDeleteCurrent);
        MaterialButton buttonBatteryLocal = findViewById(R.id.buttonBattery);
        MaterialButton buttonAutostartLocal = findViewById(R.id.buttonAutostart);
        buttonBattery = buttonBatteryLocal;
        buttonAutostart = buttonAutostartLocal;

        if (!Autostart.isSupported(this)) {
            buttonAutostart.setVisibility(View.GONE);
        }

        findViewById(R.id.rowFolders).setOnClickListener(guarded(this::openFolderManager));
        buttonReload.setOnClickListener(guarded(() -> reloadDatabase(true)));
        buttonDeleteCurrent.setOnClickListener(guarded(this::confirmDeleteCurrent));
        findViewById(R.id.rowGallery).setOnClickListener(guarded(this::openGallery));
        buttonChangeOne.setOnClickListener(guarded(this::changeNow));
        imageCurrent.setOnClickListener(guarded(this::openCurrentPreview));
        buttonBattery.setOnClickListener(ClickGuard.wrap(v -> openBatterySetting()));
        buttonAutostart.setOnClickListener(ClickGuard.wrap(v -> openAutostartSetting()));
        findViewById(R.id.rowTheme).setOnClickListener(guarded(this::showThemeDialog));
        findViewById(R.id.rowMode).setOnClickListener(guarded(this::showModeDialog));
        findViewById(R.id.rowFreq).setOnClickListener(guarded(this::showFreqDialog));
        findViewById(R.id.rowCrop).setOnClickListener(guarded(this::showCropDialog));
        findViewById(R.id.rowLanguage).setOnClickListener(guarded(this::showLanguageDialog));
        findViewById(R.id.rowRecycleBin).setOnClickListener(guarded(this::openRecycleBin));
        findViewById(R.id.rowFavorites).setOnClickListener(guarded(this::openFavorites));
        findViewById(R.id.rowHistory).setOnClickListener(guarded(this::openHistory));
        findViewById(R.id.rowCrashLogs).setOnClickListener(guarded(this::openCrashLogs));
        findViewById(R.id.buttonClearRecycle).setOnClickListener(guarded(this::confirmClearRecycle));
        findViewById(R.id.buttonClearFavorites).setOnClickListener(guarded(this::confirmClearFavorites));
        findViewById(R.id.textOpenSource).setOnClickListener(guarded(this::openOpenSourceLink));

        switchAuto.setOnClickListener(v -> onAutoToggled(switchAuto.isChecked()));

        updateThemeLabel();
        updateModeLabel();
        updateFreqLabel();
        updateCropLabel();
        updateLanguageLabel();
        updateVersion();
    }

    private void openGallery() {
        startActivity(new Intent(this, GalleryActivity.class));
    }

    private void openCurrentPreview() {
        String uri = prefs.getLastUri();
        if (uri != null) {
            submit(() -> {
                List<Uri> images = ImageStore.with(MainActivity.this).listValidUris();
                int index = indexOf(images, uri);
                if (index < 0) {
                    images = new ArrayList<>();
                    images.add(Uri.parse(uri));
                    index = 0;
                }
                List<Uri> finalImages = images;
                int finalIndex = index;
                runOnUiThread(() -> PreviewActivity.open(this, finalImages, finalIndex, false, REQUEST_PREVIEW));
            });
        }
    }

    private int indexOf(List<Uri> images, String uri) {
        int result = -1;
        for (int i = 0; i < images.size(); i++) {
            if (uri.equals(images.get(i).toString())) {
                result = i;
                break;
            }
        }
        return result;
    }

    private void openRecycleBin() {
        startActivity(new Intent(this, RecycleBinActivity.class));
    }

    private void openHistory() {
        startActivity(new Intent(this, HistoryActivity.class));
    }

    private void openCrashLogs() {
        startActivity(new Intent(this, CrashLogActivity.class));
    }

    private void openFavorites() {
        startActivity(new Intent(this, FavoritesActivity.class));
    }

    private void openFolderManager() {
        folderManager.launch(new Intent(this, FolderManagerActivity.class));
    }

    private void confirmClearRecycle() {
        if (WallpaperChanger.with(this).countRecycled() == 0) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_recycle_title)
                .setMessage(R.string.clear_recycle_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_ok, (dialog, which) -> doClearRecycle())
                .show();
    }

    private void doClearRecycle() {
        submit(new Runnable() {
            @Override
            public void run() {
                List<Uri> recycled = WallpaperChanger.with(MainActivity.this).listRecycled();
                runOnUiThread(() -> launchClear(recycled));
            }
        });
    }

    private void launchClear(List<Uri> recycled) {
        if (recycled.isEmpty()) {
            toast(R.string.toast_recycle_cleared);
        } else {
            pendingClear = new ArrayList<>(recycled);
            IntentSender sender = WallpaperChanger.with(this).deleteRequest(recycled);
            if (sender != null) {
                IntentSenderRequest request = new IntentSenderRequest.Builder(sender).build();
                clearLauncher.launch(request);
            } else {
                submit(() -> {
                    WallpaperChanger changer = WallpaperChanger.with(MainActivity.this);
                    for (Uri uri : recycled) {
                        changer.deleteForever(uri);
                    }
                    runOnUiThread(() -> afterClear());
                });
            }
        }
    }

    private void onClearConfirmed(boolean granted) {
        List<Uri> targets = new ArrayList<>(pendingClear);
        pendingClear = new ArrayList<>();
        if (granted) {
            submit(() -> {
                WallpaperChanger changer = WallpaperChanger.with(MainActivity.this);
                for (Uri uri : targets) {
                    changer.removeFromDb(uri);
                }
                runOnUiThread(() -> afterClear());
            });
        }
    }

    private void afterClear() {
        toast(R.string.toast_recycle_cleared);
        updateRecycleCount();
    }

    private void confirmClearFavorites() {
        if (WallpaperChanger.with(this).countFavorites() == 0) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_favorites_title)
                .setMessage(R.string.clear_favorites_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_ok, (dialog, which) -> doClearFavorites())
                .show();
    }

    private void doClearFavorites() {
        submit(() -> {
            WallpaperChanger.with(MainActivity.this).clearFavorites();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                toast(R.string.toast_favorites_cleared);
                updateFavoriteCount();
            });
        });
    }

    private void showThemeDialog() {
        int current = indexOfMode(prefs.getThemeMode());
        String[] labels = new String[]{
                getString(R.string.theme_light),
                getString(R.string.theme_dark),
                getString(R.string.theme_system)
        };
        int[] modes = new int[]{
                AppCompatDelegate.MODE_NIGHT_NO,
                AppCompatDelegate.MODE_NIGHT_YES,
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.theme_dialog_title)
                .setSingleChoiceItems(labels, current, (dialog, which) -> {
                    applyThemeMode(modes[which]);
                    dialog.dismiss();
                })
                .show();
    }

    private void showModeDialog() {
        int current = prefs.getMode() == Constants.MODE_RANDOM ? 0 : 1;
        String[] labels = new String[]{
                getString(R.string.mode_random),
                getString(R.string.mode_sequential)
        };
        int[] modes = new int[]{Constants.MODE_RANDOM, Constants.MODE_SEQUENTIAL};
        new AlertDialog.Builder(this)
                .setTitle(R.string.mode_dialog_title)
                .setSingleChoiceItems(labels, current, (dialog, which) -> {
                    prefs.setMode(modes[which]);
                    updateModeLabel();
                    dialog.dismiss();
                })
                .show();
    }

    private void showFreqDialog() {
        int current = prefs.getFreqMode() == Constants.FREQ_ON_UNLOCK ? 0 : 1;
        String[] labels = new String[]{
                getString(R.string.freq_on_unlock),
                getString(R.string.freq_interval)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.freq_dialog_title)
                .setSingleChoiceItems(labels, current, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == 0) {
                        prefs.setFreqMode(Constants.FREQ_ON_UNLOCK);
                        updateFreqLabel();
                        restartServiceIfAuto();
                    } else {
                        showIntervalDialog();
                    }
                })
                .show();
    }

    private void showIntervalDialog() {
        int total = prefs.getIntervalMinutes();
        int initialDays = total / (24 * 60);
        int remAfterDays = total % (24 * 60);
        int initialHours = remAfterDays / 60;
        int initialMinutes = remAfterDays % 60;

        NumberPicker dayPicker = new NumberPicker(this);
        dayPicker.setMinValue(0);
        dayPicker.setMaxValue(7);
        dayPicker.setValue(Math.min(initialDays, 7));
        dayPicker.setFormatter(value -> value + " " + getString(R.string.unit_day));

        NumberPicker hourPicker = new NumberPicker(this);
        hourPicker.setMinValue(0);
        hourPicker.setMaxValue(23);
        hourPicker.setValue(Math.min(initialHours, 23));
        hourPicker.setFormatter(value -> value + " " + getString(R.string.unit_hour));

        NumberPicker minutePicker = new NumberPicker(this);
        minutePicker.setMinValue(0);
        minutePicker.setMaxValue(59);
        minutePicker.setValue(Math.min(initialMinutes, 59));
        minutePicker.setFormatter(value -> value + " " + getString(R.string.unit_minute));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER);
        int pad = (int) (getResources().getDisplayMetrics().density * 12);
        row.setPadding(pad, pad, pad, pad);
        row.addView(dayPicker, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(hourPicker, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(minutePicker, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        new AlertDialog.Builder(this)
                .setTitle(R.string.freq_interval_dialog_title)
                .setView(row)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_ok, (dialog, which) -> {
                    int days = dayPicker.getValue();
                    int hours = hourPicker.getValue();
                    int minutes = minutePicker.getValue();
                    int totalMinutes = days * 24 * 60 + hours * 60 + minutes;
                    if (totalMinutes < Constants.INTERVAL_MIN_MINUTES
                            || totalMinutes > Constants.INTERVAL_MAX_MINUTES) {
                        toast(R.string.freq_interval_invalid);
                    } else {
                        prefs.setFreqMode(Constants.FREQ_INTERVAL);
                        prefs.setIntervalMinutes(totalMinutes);
                        updateFreqLabel();
                        restartServiceIfAuto();
                    }
                })
                .show();
    }

    private int parseMinutes(String text) {
        int result;
        try {
            result = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            result = -1;
        }
        return result;
    }

    private void restartServiceIfAuto() {
        if (prefs.isAutoEnabled()) {
            WallpaperService.start(this);
        }
    }

    private void showCropDialog() {
        int current = prefs.getCropMode() == Constants.CROP_FILL ? 0 : 1;
        String[] labels = new String[]{
                getString(R.string.crop_fill),
                getString(R.string.crop_fit_center)
        };
        int[] modes = new int[]{Constants.CROP_FILL, Constants.CROP_FIT_CENTER};
        new AlertDialog.Builder(this)
                .setTitle(R.string.crop_dialog_title)
                .setSingleChoiceItems(labels, current, (dialog, which) -> {
                    prefs.setCropMode(modes[which]);
                    updateCropLabel();
                    dialog.dismiss();
                })
                .show();
    }

    private void showLanguageDialog() {
        int current = indexOfLanguage(prefs.getLanguage());
        String[] labels = new String[]{
                getString(R.string.language_zh),
                getString(R.string.language_en),
                getString(R.string.language_ja),
                getString(R.string.language_system)
        };
        String[] codes = new String[]{
                Constants.LANGUAGE_ZH,
                Constants.LANGUAGE_EN,
                Constants.LANGUAGE_JA,
                Constants.LANGUAGE_SYSTEM
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.language_dialog_title)
                .setSingleChoiceItems(labels, current, (dialog, which) -> {
                    applyLanguage(codes[which]);
                    dialog.dismiss();
                })
                .show();
    }

    private void applyThemeMode(int mode) {
        AppCompatDelegate.setDefaultNightMode(mode);
        prefs.setThemeMode(mode);
        updateThemeLabel();
    }

    private void applyLanguage(String code) {
        prefs.setLanguage(code);
        recreate();
    }

    private void updateThemeLabel() {
        int mode = prefs.getThemeMode();
        String label;
        if (mode == AppCompatDelegate.MODE_NIGHT_YES) {
            label = getString(R.string.theme_dark);
        } else if (mode == AppCompatDelegate.MODE_NIGHT_NO) {
            label = getString(R.string.theme_light);
        } else {
            label = getString(R.string.theme_system);
        }
        textThemeValue.setText(label);
    }

    private void updateModeLabel() {
        boolean isRandom = prefs.getMode() == Constants.MODE_RANDOM;
        textModeValue.setText(isRandom ? R.string.mode_random : R.string.mode_sequential);
    }

    private void updateFreqLabel() {
        if (prefs.getFreqMode() == Constants.FREQ_ON_UNLOCK) {
            textFreqValue.setText(R.string.freq_on_unlock);
        } else {
            int minutes = prefs.getIntervalMinutes();
            String label;
            if (minutes % (24 * 60) == 0) {
                label = getString(R.string.freq_summary_days, minutes / (24 * 60));
            } else if (minutes % 60 == 0) {
                label = getString(R.string.freq_summary_hours, minutes / 60);
            } else {
                label = getString(R.string.freq_summary_minutes, minutes);
            }
            textFreqValue.setText(label);
        }
    }

    private void updateCropLabel() {
        boolean fill = prefs.getCropMode() == Constants.CROP_FILL;
        textCropValue.setText(fill ? R.string.crop_fill : R.string.crop_fit_center);
    }

    private void updateLanguageLabel() {
        String lang = prefs.getLanguage();
        String label;
        if (lang == null || lang.equals(Constants.LANGUAGE_SYSTEM)) {
            label = getString(R.string.language_system);
        } else if (lang.equals(Constants.LANGUAGE_ZH)) {
            label = getString(R.string.language_zh);
        } else if (lang.equals(Constants.LANGUAGE_EN)) {
            label = getString(R.string.language_en);
        } else {
            label = getString(R.string.language_ja);
        }
        textLanguageValue.setText(label);
    }

    private void updateVersion() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            textVersion.setText(getString(R.string.footer_line, v));
        } catch (Exception ignored) {
        }
    }

    private int indexOfMode(int mode) {
        int index;
        if (mode == AppCompatDelegate.MODE_NIGHT_YES) {
            index = 1;
        } else if (mode == AppCompatDelegate.MODE_NIGHT_NO) {
            index = 0;
        } else {
            index = 2;
        }
        return index;
    }

    private int indexOfLanguage(String lang) {
        int index;
        if (lang == null || lang.equals(Constants.LANGUAGE_SYSTEM)) {
            index = 3;
        } else if (lang.equals(Constants.LANGUAGE_ZH)) {
            index = 0;
        } else if (lang.equals(Constants.LANGUAGE_EN)) {
            index = 1;
        } else {
            index = 2;
        }
        return index;
    }

    private void onAutoToggled(boolean checked) {
        boolean needPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
        if (checked && needPermission) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else if (checked) {
            enableAuto();
        } else {
            disableAuto();
        }
    }

    private void enableAuto() {
        prefs.setAutoEnabled(true);
        WallpaperService.start(this);
        WorkScheduler.schedule(this);
        switchAuto.setChecked(true);
        toast(R.string.toast_service_started);
    }

    private void disableAuto() {
        prefs.setAutoEnabled(false);
        WallpaperService.stop(this);
        WorkScheduler.cancel(this);
        switchAuto.setChecked(false);
        toast(R.string.toast_service_stopped);
    }

    private void changeNow() {
        if (prefs.hasBuckets()) {
            buttonChangeOne.setEnabled(false);
            submit(new Runnable() {
                @Override
                public void run() {
                    boolean changed = WallpaperChanger.with(MainActivity.this).changeOnce();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            toast(changed ? R.string.toast_changed : R.string.toast_change_failed);
                            updateChangeCount();
                            refreshCurrentImage();
                            buttonChangeOne.setEnabled(true);
                        }
                    });
                }
            });
        } else {
            toast(R.string.toast_no_folder);
        }
    }

    private void refreshFolderInfo() {
        java.util.List<String> names = prefs.getBucketNames();
        if (!names.isEmpty()) {
            textCurrentFolder.setText(android.text.TextUtils.join(Constants.FOLDER_NAME_SEPARATOR, names));
            buttonReload.setVisibility(View.VISIBLE);
            buttonDeleteCurrent.setVisibility(View.VISIBLE);
            submit(new Runnable() {
                @Override
                public void run() {
                    WallpaperChanger changer = WallpaperChanger.with(MainActivity.this);
                    final int count = changer.imageCount();
                    changer.warmUpPrefetch();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            textImageCount.setText(getString(R.string.image_count, count));
                            refreshCurrentImage();
                            setViewEnabled(buttonChangeOne, count > 0);
                            setViewEnabled(imageCurrent, count > 0);
                        }
                    });
                }
            });
        } else {
            textCurrentFolder.setText(R.string.folder_not_selected);
            buttonReload.setVisibility(View.GONE);
            buttonDeleteCurrent.setVisibility(View.GONE);
            textImageCount.setText(R.string.folder_not_selected);
            imageCurrent.setVisibility(View.GONE);
            setViewEnabled(buttonChangeOne, false);
            setViewEnabled(imageCurrent, false);
        }
    }

    private void confirmDeleteCurrent() {
        if (prefs.getLastUri() != null) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.delete_current_wallpaper)
                    .setMessage(R.string.delete_current_wallpaper_message)
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.dialog_ok, (dialog, which) -> deleteCurrentWallpaper())
                    .show();
        } else {
            toast(R.string.toast_no_current_wallpaper);
        }
    }

    private void deleteCurrentWallpaper() {
        String lastUri = prefs.getLastUri();
        if (lastUri != null) {
            Uri uri = Uri.parse(lastUri);
            buttonDeleteCurrent.setEnabled(false);
            submit(new Runnable() {
                @Override
                public void run() {
                    WallpaperChanger changer = WallpaperChanger.with(MainActivity.this);
                    boolean done = changer.recycle(uri);
                    if (done) {
                        changer.changeOnce();
                    }
                    int count = changer.imageCount();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            buttonDeleteCurrent.setEnabled(true);
                            toast(done ? R.string.toast_deleted : R.string.toast_delete_failed);
                            textImageCount.setText(getString(R.string.image_count, count));
                            updateChangeCount();
                            updateRecycleCount();
                            refreshCurrentImage();
                        }
                    });
                }
            });
        }
    }

    private void reloadDatabase(boolean changeIfEmpty) {
        startScan(true, changeIfEmpty);
    }

    private void startScan(boolean fresh, boolean changeIfEmpty) {
        if (!scanning) {
            scanning = true;
            setInteractiveEnabled(false);
            submit(new Runnable() {
                @Override
                public void run() {
                    WallpaperChanger changer = WallpaperChanger.with(MainActivity.this);
                    if (fresh) {
                        ThumbLoader.clearDiskCache(MainActivity.this);
                    }
                    WallpaperChanger.ScanCallback cb = (done, total) -> runOnUiThread(() ->
                            textImageCount.setText(getString(R.string.scan_progress, done, total)));
                    int count = fresh ? changer.rebuildDatabase(cb) : changer.resumeScan(cb);
                    boolean noWallpaper = prefs.getLastUri() == null;
                    if (fresh && changeIfEmpty && count > 0) {
                        changer.changeOnce();
                    } else if (changeIfEmpty && noWallpaper && count > 0) {
                        changer.changeOnce();
                    } else {
                        changer.warmUpPrefetch();
                    }
                    final int finalCount = count;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            scanning = false;
                            setInteractiveEnabled(true);
                            textImageCount.setText(getString(R.string.image_count, finalCount));
                            updateChangeCount();
                            refreshCurrentImage();
                        }
                    });
                }
            });
        }
    }

    private View.OnClickListener guarded(Runnable action) {
        return ClickGuard.wrap(v -> {
            if (!scanning) {
                action.run();
            }
        });
    }

    private void setInteractiveEnabled(boolean enabled) {
        setViewEnabled(buttonChangeOne, enabled);
        setViewEnabled(buttonReload, enabled);
        setViewEnabled(buttonDeleteCurrent, enabled);
        setViewEnabled(imageCurrent, enabled);
        setViewEnabled(textCurrentFolder, enabled);
        setViewEnabled(switchAuto, enabled);
        setViewEnabled(buttonBattery, enabled);
        setViewEnabled(buttonAutostart, enabled);
        setViewEnabled(findViewById(R.id.rowFolders), enabled);
        setViewEnabled(findViewById(R.id.rowGallery), enabled);
        setViewEnabled(findViewById(R.id.rowRecycleBin), enabled);
        setViewEnabled(findViewById(R.id.rowFavorites), enabled);
        setViewEnabled(findViewById(R.id.rowHistory), enabled);
        setViewEnabled(findViewById(R.id.rowCrashLogs), enabled);
        setViewEnabled(findViewById(R.id.buttonClearRecycle), enabled);
        setViewEnabled(findViewById(R.id.buttonClearFavorites), enabled);
        setViewEnabled(findViewById(R.id.rowMode), enabled);
        setViewEnabled(findViewById(R.id.rowCrop), enabled);
        setViewEnabled(findViewById(R.id.rowTheme), enabled);
        setViewEnabled(findViewById(R.id.rowLanguage), enabled);
        setViewEnabled(findViewById(R.id.rowFreq), enabled);
    }

    private void setViewEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.4f);
    }

    private void resumeScanIfInterrupted() {
        if (prefs.hasBuckets() && !prefs.isScanComplete() && prefs.getScanTotal() > 0) {
            startScan(false, false);
        }
    }

    private void refreshCurrentImage() {
        String uri = prefs.getLastUri();
        if (uri != null) {
            imageCurrent.setVisibility(View.VISIBLE);
            final android.widget.ScrollView scrollRoot = findViewById(R.id.scrollRoot);
            final int savedY = scrollRoot.getScrollY();
            thumbLoader.loadFull(Uri.parse(uri), imageCurrent, true,
                    () -> imageCurrent.post(() -> scrollRoot.scrollTo(0, savedY)));
        } else {
            imageCurrent.setVisibility(View.GONE);
        }
    }

    private void openBatterySetting() {
        PowerManager powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean alreadyIgnored = powerManager != null
                && powerManager.isIgnoringBatteryOptimizations(getPackageName());
        if (alreadyIgnored) {
            toast(R.string.toast_battery_already);
        } else {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse(Constants.INTENT_PACKAGE_PREFIX + getPackageName()));
            startActivitySafely(intent, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        }
    }

    private void openAutostartSetting() {
        Intent intent = Autostart.resolveIntent(this);
        if (intent == null) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse(Constants.INTENT_PACKAGE_PREFIX + getPackageName())));
            } catch (ActivityNotFoundException ignored) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
            return;
        }
        startActivitySafely(intent, Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
    }

    private void openOpenSourceLink() {
        Intent intent = new Intent(Intent.ACTION_VIEW,
                Uri.parse(getString(R.string.opensource_url)));
        startActivitySafely(intent, Settings.ACTION_SETTINGS);
    }

    private void startActivitySafely(Intent primary, String fallbackAction) {
        try {
            startActivity(primary);
        } catch (ActivityNotFoundException ignored) {
            Intent fallback = new Intent(fallbackAction);
            fallback.setData(Uri.parse(Constants.INTENT_PACKAGE_PREFIX + getPackageName()));
            try {
                startActivity(fallback);
            } catch (ActivityNotFoundException error) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        }
    }

    private void updateChangeCount() {
        textChangeCount.setText(String.valueOf(prefs.getChangeCount()));
    }

    private void updateCrashCount() {
        submit(() -> {
            final int count = CrashHandler.listCrashFiles(MainActivity.this).size();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                textCrashCount.setText(String.valueOf(count));
            });
        });
    }

    private void updateRecycleCount() {
        submit(new Runnable() {
            @Override
            public void run() {
                final int count = WallpaperChanger.with(MainActivity.this).countRecycled();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        textRecycleValue.setText(String.valueOf(count));
                        setViewEnabled(findViewById(R.id.buttonClearRecycle), count > 0);
                    }
                });
            }
        });
    }

    private void updateFavoriteCount() {
        submit(() -> {
            int count = WallpaperChanger.with(MainActivity.this).countFavorites();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                textFavoriteValue.setText(String.valueOf(count));
                setViewEnabled(findViewById(R.id.buttonClearFavorites), count > 0);
            });
        });
    }

    private void updateHistoryCount() {
        submit(() -> {
            int count = WallpaperChanger.with(MainActivity.this).countHistory();
            runOnUiThread(() -> textHistoryValue.setText(String.valueOf(count)));
        });
    }

    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }
}
