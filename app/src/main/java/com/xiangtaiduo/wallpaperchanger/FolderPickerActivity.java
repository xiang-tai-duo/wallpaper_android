/*
 * FolderPickerActivity.java
 *
 * Screen for browsing device folders and picking image sources. The user
 * may tap one or more folders; tapping the bottom "Add" button confirms
 * the selection and returns the whole list to the caller.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FolderPickerActivity extends AppCompatActivity {

    public static final String RESULT_BUCKET_IDS = "result_bucket_ids";
    public static final String RESULT_BUCKET_NAMES = "result_bucket_names";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private ThumbLoader loader;
    private RecyclerView recycler;
    private TextView textEmpty;
    private TextView buttonAdd;
    private FolderPickerAdapter adapter;
    private boolean scanning;
    private boolean alive = true;
    private AlertDialog scanDialog;
    private ProgressBar scanProgressBar;
    private TextView scanProgressText;

    private final ActivityResultLauncher<String> mediaPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), new ActivityResultCallback<Boolean>() {
                @Override
                public void onActivityResult(Boolean granted) {
                    if (granted) {
                        loadFolders();
                    } else {
                        finish();
                    }
                }
            });

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_folder_picker);

        loader = ThumbLoader.create(this);
        recycler = findViewById(R.id.recyclerFolders);
        textEmpty = findViewById(R.id.textEmpty);
        buttonAdd = findViewById(R.id.buttonAdd);
        recycler.setLayoutManager(new LinearLayoutManager(this));

        ImageButton buttonBack = findViewById(R.id.buttonBack);
        buttonBack.setOnClickListener(ClickGuard.wrap(v -> finish()));
        findViewById(R.id.buttonScanMedia).setOnClickListener(ClickGuard.wrap(v -> rescan()));
        buttonAdd.setOnClickListener(ClickGuard.wrap(v -> confirmSelection()));

        requestPermissionThenLoad();
    }

    @Override
    protected void onDestroy() {
        alive = false;
        dismissScanDialog();
        executor.shutdownNow();
        loader.shutdown();
        super.onDestroy();
    }

    private void requestPermissionThenLoad() {
        String permission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        boolean granted = ContextCompat.checkSelfPermission(this, permission)
                == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            loadFolders();
        } else {
            mediaPermission.launch(permission);
        }
    }

    private void loadFolders() {
        SafeExecutor.submit(executor, () -> {
            List<MediaFolder> folders = WallpaperChanger.with(FolderPickerActivity.this).listFolders();
            runOnUiThread(() -> {
                if (!alive) {
                    return;
                }
                showFolders(folders);
            });
        });
    }

    private void showFolders(List<MediaFolder> folders) {
        textEmpty.setVisibility(folders.isEmpty() ? View.VISIBLE : View.GONE);
        adapter = new FolderPickerAdapter(loader, folders, this::onSelectionChanged);
        recycler.setAdapter(adapter);
        updateAddButton();
    }

    private void onSelectionChanged() {
        updateAddButton();
    }

    private void updateAddButton() {
        if (adapter == null) {
            buttonAdd.setVisibility(View.GONE);
            return;
        }
        int count = adapter.getSelectedCount();
        if (count == 0) {
            buttonAdd.setVisibility(View.GONE);
        } else {
            buttonAdd.setVisibility(View.VISIBLE);
            buttonAdd.setText(getString(R.string.action_add_count, count));
        }
    }

    private void confirmSelection() {
        if (adapter == null) {
            return;
        }
        ArrayList<MediaFolder> selected = adapter.getSelected();
        if (selected.isEmpty()) {
            return;
        }
        ArrayList<String> ids = new ArrayList<>(selected.size());
        ArrayList<String> names = new ArrayList<>(selected.size());
        for (MediaFolder folder : selected) {
            ids.add(folder.bucketId);
            names.add(folder.name);
        }
        Intent data = new Intent();
        data.putStringArrayListExtra(RESULT_BUCKET_IDS, ids);
        data.putStringArrayListExtra(RESULT_BUCKET_NAMES, names);
        setResult(RESULT_OK, data);
        finish();
    }

    private void rescan() {
        if (scanning) {
            return;
        }
        scanning = true;
        showScanDialog();
        SafeExecutor.submit(executor, () -> {
            WallpaperChanger changer = WallpaperChanger.with(FolderPickerActivity.this);
            changer.rescanMediaStore(new WallpaperChanger.RescanCallback() {
                @Override
                public void onProgress(int done, int total) {
                    runOnUiThread(() -> {
                        if (!alive) {
                            return;
                        }
                        updateScanProgress(done, total);
                    });
                }

                @Override
                public void onDone() {
                    if (!alive) {
                        return;
                    }
                    List<MediaFolder> folders = changer.listFolders();
                    runOnUiThread(() -> {
                        if (!alive) {
                            return;
                        }
                        scanning = false;
                        dismissScanDialog();
                        showFolders(folders);
                    });
                }
            });
        });
    }

    private void showScanDialog() {
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);

        scanProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        scanProgressBar.setIndeterminate(true);
        container.addView(scanProgressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scanProgressText = new TextView(this);
        scanProgressText.setPadding(0, pad / 2, 0, 0);
        scanProgressText.setText("");
        container.addView(scanProgressText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scanDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.toast_scanning_media)
                .setView(container)
                .setCancelable(false)
                .create();
        scanDialog.setCanceledOnTouchOutside(false);
        scanDialog.show();
    }

    private void updateScanProgress(int done, int total) {
        if (scanProgressBar == null || scanProgressText == null) {
            return;
        }
        if (total <= 0) {
            return;
        }
        scanProgressBar.setIndeterminate(false);
        scanProgressBar.setMax(total);
        scanProgressBar.setProgress(done);
        scanProgressText.setText(getString(R.string.scan_progress, done, total));
    }

    private void dismissScanDialog() {
        if (scanDialog != null && scanDialog.isShowing()) {
            scanDialog.dismiss();
        }
        scanDialog = null;
        scanProgressBar = null;
        scanProgressText = null;
    }
}
