/*
 * PreviewActivity.java
 *
 * Full-screen swipeable wallpaper preview with set/download/delete actions.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.viewpager2.widget.ViewPager2;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PreviewActivity extends AppCompatActivity {

    public static final String EXTRA_INDEX = "extra_index";
    public static final String EXTRA_RECYCLE = "extra_recycle";
    public static final String RESULT_CHANGED = "result_changed";

    private static List<Uri> pendingUris;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private ViewPager2 pager;
    private PreviewPagerAdapter adapter;
    private ThumbLoader loader;
    private final List<Uri> uris = new ArrayList<>();
    private boolean recycleMode;
    private boolean changed;
    private Uri pendingDelete;

    private ImageButton buttonSet;
    private ImageButton buttonDelete;
    private ImageButton buttonDownload;
    private ImageButton buttonFavorite;

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    new ActivityResultCallback<ActivityResult>() {
                        @Override
                        public void onActivityResult(ActivityResult result) {
                            onDeleteConfirmed(result.getResultCode() == RESULT_OK);
                        }
                    });

    public static void open(Activity activity, List<Uri> uris, int index, boolean recycle, int requestCode) {
        pendingUris = new ArrayList<>(uris);
        Intent intent = new Intent(activity, PreviewActivity.class);
        intent.putExtra(EXTRA_INDEX, index);
        intent.putExtra(EXTRA_RECYCLE, recycle);
        activity.startActivityForResult(intent, requestCode);
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_preview);
        recycleMode = getIntent().getBooleanExtra(EXTRA_RECYCLE, false);
        if (pendingUris != null) {
            uris.addAll(pendingUris);
        }
        int index = getIntent().getIntExtra(EXTRA_INDEX, 0);

        loader = ThumbLoader.create(this);
        pager = findViewById(R.id.previewPager);
        adapter = new PreviewPagerAdapter(loader, this::finishBack);
        pager.setAdapter(adapter);
        adapter.submit(uris);
        pager.setCurrentItem(index, false);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateSetButton();
                updateFavoriteButton();
            }
        });

        buttonSet = findViewById(R.id.buttonPreviewSet);
        buttonDelete = findViewById(R.id.buttonPreviewDelete);
        buttonDownload = findViewById(R.id.buttonPreviewDownload);
        buttonFavorite = findViewById(R.id.buttonPreviewFavorite);
        buttonDelete.setOnClickListener(ClickGuard.wrap(v -> onDeleteClicked()));
        buttonSet.setOnClickListener(ClickGuard.wrap(v -> onSetClicked()));
        buttonDownload.setOnClickListener(ClickGuard.wrap(v -> doDownload()));
        buttonFavorite.setOnClickListener(ClickGuard.wrap(v -> toggleFavorite()));

        if (recycleMode) {
            buttonSet.setImageResource(R.drawable.ic_restore);
            buttonSet.setContentDescription(getString(R.string.preview_restore));
            buttonDownload.setVisibility(View.GONE);
            buttonFavorite.setVisibility(View.GONE);
        }
        updateSetButton();
        updateFavoriteButton();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        loader.shutdown();
        super.onDestroy();
    }

    private Uri currentUri() {
        return adapter.getItem(pager.getCurrentItem());
    }

    private void updateSetButton() {
        if (!recycleMode) {
            buttonSet.setImageResource(R.drawable.ic_set_wallpaper);
        }
    }

    private void updateFavoriteButton() {
        if (recycleMode) {
            return;
        }
        Uri uri = currentUri();
        if (uri == null) {
            return;
        }
        SafeExecutor.submit(executor, () -> {
            boolean fav = WallpaperChanger.with(PreviewActivity.this).isFavorite(uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                buttonFavorite.setImageResource(
                        fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
            });
        });
    }

    private void toggleFavorite() {
        Uri uri = currentUri();
        if (uri == null) {
            return;
        }
        SafeExecutor.submit(executor, () -> {
            boolean now = WallpaperChanger.with(PreviewActivity.this).toggleFavorite(uri);
            changed = true;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                buttonFavorite.setImageResource(
                        now ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
                Toast.makeText(PreviewActivity.this,
                        now ? R.string.toast_favorited : R.string.toast_unfavorited,
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void onSetClicked() {
        if (recycleMode) {
            doRestore();
        } else {
            doSetWallpaper();
        }
    }

    private void onDeleteClicked() {
        if (recycleMode) {
            confirmDeleteForever();
        } else {
            confirmRecycle();
        }
    }

    private void confirmRecycle() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.preview_delete_title)
                .setMessage(R.string.preview_delete_message)
                .setNegativeButton(R.string.preview_delete_cancel, null)
                .setPositiveButton(R.string.preview_delete_ok, (dialog, which) -> doRecycle())
                .show();
    }

    private void confirmDeleteForever() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_forever_title)
                .setMessage(R.string.delete_forever_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_ok, (dialog, which) -> doDeleteForever())
                .show();
    }

    private void doRecycle() {
        Uri uri = currentUri();
        if (uri != null) {
            SafeExecutor.submit(executor, () -> {
                WallpaperChanger changer = WallpaperChanger.with(PreviewActivity.this);
                boolean isCurrent = uri.toString().equals(Prefs.with(PreviewActivity.this).getLastUri());
                boolean done = changer.recycle(uri);
                if (done && isCurrent) {
                    changer.changeOnce();
                }
                runOnUiThread(() -> afterItemRemoved(done, R.string.toast_deleted, R.string.toast_delete_failed));
            });
        }
    }

    private void doDeleteForever() {
        Uri uri = currentUri();
        if (uri != null) {
            pendingDelete = uri;
            List<Uri> single = new ArrayList<>();
            single.add(uri);
            IntentSender sender = WallpaperChanger.with(this).deleteRequest(single);
            if (sender != null) {
                IntentSenderRequest request = new IntentSenderRequest.Builder(sender).build();
                deleteLauncher.launch(request);
            } else {
                SafeExecutor.submit(executor, () -> {
                    boolean done = WallpaperChanger.with(PreviewActivity.this).deleteForever(uri);
                    runOnUiThread(() -> afterItemRemoved(done, R.string.toast_deleted_forever, R.string.toast_delete_failed));
                });
            }
        }
    }

    private void onDeleteConfirmed(boolean granted) {
        Uri uri = pendingDelete;
        pendingDelete = null;
        if (granted && uri != null) {
            SafeExecutor.submit(executor, () -> {
                WallpaperChanger.with(PreviewActivity.this).removeFromDb(uri);
                runOnUiThread(() -> afterItemRemoved(true, R.string.toast_deleted_forever, R.string.toast_delete_failed));
            });
        }
    }

    private void doRestore() {
        Uri uri = currentUri();
        if (uri != null) {
            SafeExecutor.submit(executor, () -> {
                boolean done = WallpaperChanger.with(PreviewActivity.this).restore(uri);
                runOnUiThread(() -> afterItemRemoved(done, R.string.toast_restored, R.string.toast_restore_failed));
            });
        }
    }

    private void afterItemRemoved(boolean done, int okRes, int failRes) {
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, done ? okRes : failRes, Toast.LENGTH_SHORT).show();
        if (done) {
            changed = true;
            int position = pager.getCurrentItem();
            if (position >= 0 && position < uris.size()) {
                uris.remove(position);
            }
            if (uris.isEmpty()) {
                finishBack();
            } else {
                adapter.submit(uris);
                int next = Math.min(position, uris.size() - 1);
                pager.setCurrentItem(next, false);
                updateSetButton();
            }
        }
    }

    private void doSetWallpaper() {
        Uri uri = currentUri();
        if (uri != null) {
            buttonSet.setEnabled(false);
            SafeExecutor.submit(executor, () -> {
                boolean applied = WallpaperChanger.with(PreviewActivity.this).applyUri(uri);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(PreviewActivity.this,
                            applied ? R.string.toast_set : R.string.toast_set_failed,
                            Toast.LENGTH_SHORT).show();
                    if (applied) {
                        changed = true;
                        updateSetButton();
                    }
                    buttonSet.setEnabled(true);
                });
            });
        }
    }

    private void doDownload() {
        Uri uri = currentUri();
        if (uri != null) {
            buttonDownload.setEnabled(false);
            SafeExecutor.submit(executor, () -> {
                boolean saved = WallpaperChanger.with(PreviewActivity.this).download(uri);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(PreviewActivity.this,
                            saved ? R.string.toast_downloaded : R.string.toast_download_failed,
                            Toast.LENGTH_SHORT).show();
                    buttonDownload.setEnabled(true);
                });
            });
        }
    }

    private void finishBack() {
        Intent data = new Intent();
        data.putExtra(RESULT_CHANGED, changed);
        setResult(Activity.RESULT_OK, data);
        finish();
    }

    @Override
    public void onBackPressed() {
        finishBack();
    }
}
