/*
 * MainActivity.java
 *
 * Main screen of the Lite edition, offering manual wallpaper change only (no background service).
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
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

import com.google.android.material.button.MaterialButton;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends AppCompatActivity {

    private static final int REQUEST_PREVIEW = 5001;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private TextView textCurrentFolder;
    private TextView textImageCount;
    private TextView textThemeValue;
    private TextView textModeValue;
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
    private ThumbLoader thumbLoader;
    private Prefs prefs;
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
        }
        bindViews();
        bindActions();
        recoverIfDatabaseCorrupt();
        maybeShowPrivacyConsent();
    }

    private void maybeShowPrivacyConsent() {
        if (prefs.isPrivacyAccepted()) {
            return;
        }
        setInteractiveEnabled(false);
        View contentRoot = findViewById(R.id.scrollRoot);
        if (contentRoot != null) {
            contentRoot.setAlpha(0.3f);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.privacy_consent_title)
                .setMessage(R.string.privacy_consent_message)
                .setCancelable(false)
                .setNeutralButton(R.string.privacy_consent_view_full, (d, w) -> {
                    openOpenSourceLink();
                    contentRoot.post(this::maybeShowPrivacyConsent);
                })
                .setNegativeButton(R.string.privacy_consent_disagree, (d, w) -> finishAffinity())
                .setPositiveButton(R.string.privacy_agree, (d, w) -> {
                    prefs.setPrivacyAccepted(true);
                    setInteractiveEnabled(true);
                    if (contentRoot != null) {
                        contentRoot.setAlpha(1f);
                    }
                    updateRecycleCount();
                })
                .show();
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
        textCurrentFolder = findViewById(R.id.textCurrentFolder);
        textImageCount = findViewById(R.id.textImageCount);
        textThemeValue = findViewById(R.id.textThemeValue);
        textModeValue = findViewById(R.id.textModeValue);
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

        findViewById(R.id.rowFolders).setOnClickListener(guarded(this::openFolderManager));
        buttonReload.setOnClickListener(guarded(() -> reloadDatabase(true)));
        buttonDeleteCurrent.setOnClickListener(guarded(this::confirmDeleteCurrent));
        findViewById(R.id.rowGallery).setOnClickListener(guarded(this::openGallery));
        buttonChangeOne.setOnClickListener(guarded(this::changeNow));
        imageCurrent.setOnClickListener(guarded(this::openCurrentPreview));
        findViewById(R.id.rowTheme).setOnClickListener(guarded(this::showThemeDialog));
        findViewById(R.id.rowMode).setOnClickListener(guarded(this::showModeDialog));
        findViewById(R.id.rowCrop).setOnClickListener(guarded(this::showCropDialog));
        findViewById(R.id.rowLanguage).setOnClickListener(guarded(this::showLanguageDialog));
        findViewById(R.id.rowRecycleBin).setOnClickListener(guarded(this::openRecycleBin));
        findViewById(R.id.rowFavorites).setOnClickListener(guarded(this::openFavorites));
        findViewById(R.id.rowHistory).setOnClickListener(guarded(this::openHistory));
        findViewById(R.id.rowCrashLogs).setOnClickListener(guarded(this::openCrashLogs));
        findViewById(R.id.buttonClearRecycle).setOnClickListener(guarded(this::confirmClearRecycle));
        findViewById(R.id.buttonClearFavorites).setOnClickListener(guarded(this::confirmClearFavorites));
        findViewById(R.id.rowPrivacy).setOnClickListener(guarded(this::openPrivacy));
        findViewById(R.id.textOpenSource).setOnClickListener(guarded(this::openOpenSourceLink));

        setViewEnabled(buttonChangeOne, prefs.hasBuckets());
        setViewEnabled(findViewById(R.id.buttonClearRecycle), false);

        updateThemeLabel();
        updateModeLabel();
        updateCropLabel();
        updateLanguageLabel();
        updateVersion();
        updateCrashCount();
        sortSettingsRows();
    }

    private void sortSettingsRows() {
        View card = findViewById(R.id.settingsCard);
        if (card instanceof android.widget.LinearLayout) {
            sortCardRows((android.widget.LinearLayout) card);
        }
    }

    private void sortCardRows(android.widget.LinearLayout card) {
        java.util.Set<View> consumed = new java.util.HashSet<>();
        List<List<View>> groups = new ArrayList<>();
        List<String> ordered = new ArrayList<>();
        int n = card.getChildCount();
        List<View> pendingTrailing = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            View child = card.getChildAt(i);
            int id = child.getId();
            if (id == R.id.buttonClearRecycle) {
                continue;
            }
            if (isDivider(child)) {
                pendingTrailing.add(child);
                continue;
            }
            List<View> group = new ArrayList<>();
            if (!groups.isEmpty()) {
                List<View> prev = groups.get(groups.size() - 1);
                for (View d : pendingTrailing) {
                    prev.add(d);
                    consumed.add(d);
                }
            }
            pendingTrailing.clear();

            if (id == R.id.rowRecycleBin) {
                group.add(child);
                consumed.add(child);
                if (i + 1 < n) {
                    View next = card.getChildAt(i + 1);
                    if (next.getId() == R.id.buttonClearRecycle) {
                        group.add(next);
                        consumed.add(next);
                    }
                }
                groups.add(group);
                ordered.add(recycleSectionTitle(card, i));
            } else if (id == R.id.rowMode || id == R.id.rowCrop || id == R.id.rowTheme
                    || id == R.id.rowLanguage || id == R.id.rowFavorites
                    || id == R.id.rowHistory || id == R.id.rowCrashLogs) {
                group.add(child);
                consumed.add(child);
                groups.add(group);
                ordered.add(firstLabel(child));
            } else {
                group.add(child);
                consumed.add(child);
                groups.add(group);
                ordered.add(firstLabel(child));
            }
        }
        if (!groups.isEmpty()) {
            List<View> last = groups.get(groups.size() - 1);
            for (View d : pendingTrailing) {
                last.add(d);
                consumed.add(d);
            }
        }
        pendingTrailing.clear();

        if (groups.size() <= 1) {
            return;
        }
        final Collator collator = Collator.getInstance(Locale.getDefault());
        collator.setStrength(Collator.PRIMARY);
        Integer[] idx = new Integer[groups.size()];
        for (int k = 0; k < idx.length; k++) idx[k] = k;
        java.util.Arrays.sort(idx, (a, b) -> {
            int c = collator.compare(ordered.get(a), ordered.get(b));
            if (c != 0) return c;
            return Integer.compare(a, b);
        });

        for (List<View> g : groups) {
            for (View v : g) {
                card.removeView(v);
            }
        }
        for (int k : idx) {
            for (View v : groups.get(k)) {
                android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
                card.addView(v, lp != null ? lp : generateDefaultLp());
            }
        }
    }

    private static android.view.ViewGroup.LayoutParams generateDefaultLp() {
        return new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static String recycleSectionTitle(android.widget.LinearLayout card, int rowIndex) {
        for (int j = rowIndex - 1; j >= 0; j--) {
            View prev = card.getChildAt(j);
            if (prev instanceof android.widget.LinearLayout) {
                return firstLabel(prev);
            }
        }
        return "Recycle bin";
    }

    private static boolean isDivider(View v) {
        return !(v instanceof android.widget.LinearLayout) && v.getId() == View.NO_ID;
    }

    private static String firstLabel(View row) {
        if (row instanceof android.widget.LinearLayout) {
            android.widget.LinearLayout ll = (android.widget.LinearLayout) row;
            for (int j = 0; j < ll.getChildCount(); j++) {
                View c = ll.getChildAt(j);
                if (c instanceof TextView) {
                    CharSequence t = ((TextView) c).getText();
                    if (t != null && t.length() > 0) {
                        return t.toString();
                    }
                }
            }
        }
        return "";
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

    private void openPrivacy() {
        startActivity(new Intent(this, PrivacyActivity.class));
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
                    int count = changer.imageCount();
                    changer.warmUpPrefetch();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            textImageCount.setText(getString(R.string.image_count, count));
                            refreshCurrentImage();
                            setViewEnabled(buttonChangeOne, count > 0);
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
        setViewEnabled(findViewById(R.id.rowFolders), enabled);
        setViewEnabled(findViewById(R.id.rowGallery), enabled);
        setViewEnabled(findViewById(R.id.rowRecycleBin), enabled);
        setViewEnabled(findViewById(R.id.rowFavorites), enabled);
        setViewEnabled(findViewById(R.id.rowHistory), enabled);
        setViewEnabled(findViewById(R.id.rowCrashLogs), enabled);
        setViewEnabled(findViewById(R.id.buttonClearRecycle), enabled);
        setViewEnabled(findViewById(R.id.rowMode), enabled);
        setViewEnabled(findViewById(R.id.rowCrop), enabled);
        setViewEnabled(findViewById(R.id.rowTheme), enabled);
        setViewEnabled(findViewById(R.id.rowLanguage), enabled);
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

    private void updateChangeCount() {
        textChangeCount.setText(String.valueOf(prefs.getChangeCount()));
    }

    private void updateRecycleCount() {
        submit(new Runnable() {
            @Override
            public void run() {
                int count = WallpaperChanger.with(MainActivity.this).countRecycled();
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

    private void updateCrashCount() {
        submit(() -> {
            final int count = CrashHandler.listCrashFiles(MainActivity.this).size();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                textCrashCount.setText(String.valueOf(count));
            });
        });
    }

    private void updateHistoryCount() {
        submit(() -> {
            int count = WallpaperChanger.with(MainActivity.this).countHistory();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                textHistoryValue.setText(String.valueOf(count));
            });
        });
    }

    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }

    private void openOpenSourceLink() {
        Intent intent = new Intent(Intent.ACTION_VIEW,
                Uri.parse(getString(R.string.opensource_url)));
        startActivitySafely(intent);
    }

    private void startActivitySafely(Intent primary) {
        try {
            startActivity(primary);
        } catch (Exception ignored) {
        }
    }
}
