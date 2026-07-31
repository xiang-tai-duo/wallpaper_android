/*
 * FolderManagerActivity.java
 *
 * Screen for managing the set of selected wallpaper folders.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FolderManagerActivity extends AppCompatActivity {

    public static final String RESULT_CHANGED = "result_changed";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private FolderListAdapter adapter;
    private ThumbLoader loader;
    private Prefs prefs;
    private TextView textEmpty;
    private TextView textTitle;
    private TextView buttonSelectAll;
    private TextView buttonReset;
    private TextView buttonAdd;
    private TextView buttonDone;
    private com.google.android.material.button.MaterialButton buttonDeleteSelected;
    private boolean changed;
    private boolean scanning;

    private final ActivityResultLauncher<Intent> folderPicker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String bucketId = result.getData().getStringExtra(FolderPickerActivity.RESULT_BUCKET_ID);
                    String bucketName = result.getData().getStringExtra(FolderPickerActivity.RESULT_BUCKET_NAME);
                    if (bucketId != null) {
                        addFolder(new MediaFolder(bucketId, bucketName, 0, null));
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
        setContentView(R.layout.activity_folder_manager);

        prefs = Prefs.with(this);
        loader = ThumbLoader.create(this);
        textEmpty = findViewById(R.id.textEmpty);
        textTitle = findViewById(R.id.textTitle);
        buttonSelectAll = findViewById(R.id.buttonSelectAll);
        buttonReset = findViewById(R.id.buttonReset);
        buttonAdd = findViewById(R.id.buttonAdd);
        buttonDone = findViewById(R.id.buttonDone);
        buttonDeleteSelected = findViewById(R.id.buttonDeleteSelected);
        ImageButton buttonBack = findViewById(R.id.buttonBack);

        adapter = new FolderListAdapter(loader, new FolderListAdapter.Callback() {
            @Override
            public void onEnterEditMode() {
                enterEditMode();
            }

            @Override
            public void onSelectionChanged() {
                updateEditBar();
            }

            @Override
            public void onDeleteSingle(MediaFolder folder) {
                deleteSingle(folder);
            }
        });
        RecyclerView recycler = findViewById(R.id.recyclerFolders);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(adapter);

        buttonBack.setOnClickListener(ClickGuard.wrap(v -> onBackPressed()));
        buttonAdd.setOnClickListener(ClickGuard.wrap(v -> requestFolder()));
        buttonReset.setOnClickListener(ClickGuard.wrap(v -> confirmReset()));
        buttonSelectAll.setOnClickListener(ClickGuard.wrap(v -> adapter.selectAll()));
        buttonDone.setOnClickListener(ClickGuard.wrap(v -> exitEditMode()));
        buttonDeleteSelected.setOnClickListener(ClickGuard.wrap(v -> deleteSelected()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        loader.shutdown();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (adapter.isEditMode()) {
            exitEditMode();
        } else {
            finishWithResult();
        }
    }

    private void finishWithResult() {
        if (changed) {
            android.content.Intent data = new android.content.Intent();
            data.putExtra(RESULT_CHANGED, true);
            setResult(RESULT_OK, data);
        }
        finish();
    }

    private void reload() {
        executor.execute(() -> {
            List<MediaFolder> folders = WallpaperChanger.with(FolderManagerActivity.this).listSelectedFolders();
            runOnUiThread(() -> {
                adapter.submit(folders);
                textEmpty.setVisibility(folders.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void enterEditMode() {
        adapter.setEditMode(true);
        textTitle.setText(R.string.folder_manager_edit_title);
        buttonSelectAll.setVisibility(View.VISIBLE);
        buttonDone.setVisibility(View.VISIBLE);
        buttonAdd.setVisibility(View.GONE);
        buttonReset.setVisibility(View.GONE);
        updateEditBar();
    }

    private void exitEditMode() {
        adapter.setEditMode(false);
        textTitle.setText(R.string.folder_manager_title);
        buttonSelectAll.setVisibility(View.GONE);
        buttonDone.setVisibility(View.GONE);
        buttonAdd.setVisibility(View.VISIBLE);
        buttonReset.setVisibility(View.VISIBLE);
        buttonDeleteSelected.setVisibility(View.GONE);
    }

    private void updateEditBar() {
        int selectedCount = adapter.getSelectedCount();
        buttonDeleteSelected.setVisibility(selectedCount > 0 ? View.VISIBLE : View.GONE);
        buttonDeleteSelected.setText(getString(R.string.folder_delete_count, selectedCount));
        buttonSelectAll.setText(adapter.isAllSelected()
                ? R.string.action_deselect_all : R.string.action_select_all);
    }

    private void requestFolder() {
        folderPicker.launch(new Intent(this, FolderPickerActivity.class));
    }

    private void addFolder(MediaFolder folder) {
        if (!scanning) {
            scanning = true;
            executor.execute(() -> {
                WallpaperChanger.with(FolderManagerActivity.this)
                        .addFolder(folder.bucketId, folder.name, null);
                runOnUiThread(() -> {
                    scanning = false;
                    changed = true;
                    Toast.makeText(FolderManagerActivity.this, R.string.toast_folder_added, Toast.LENGTH_SHORT).show();
                    reload();
                });
            });
        }
    }

    private void deleteSingle(MediaFolder folder) {
        List<String> ids = new ArrayList<>();
        ids.add(folder.bucketId);
        removeFolders(ids);
    }

    private void deleteSelected() {
        List<String> ids = adapter.getSelectedIds();
        if (!ids.isEmpty()) {
            removeFolders(ids);
            exitEditMode();
        }
    }

    private void removeFolders(List<String> ids) {
        executor.execute(() -> {
            WallpaperChanger.with(FolderManagerActivity.this).removeFolders(ids);
            runOnUiThread(() -> {
                changed = true;
                reload();
            });
        });
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.folder_reset_title)
                .setMessage(R.string.folder_reset_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_ok, (dialog, which) -> doReset())
                .show();
    }

    private void doReset() {
        executor.execute(() -> {
            WallpaperChanger.with(FolderManagerActivity.this).reset();
            ThumbLoader.clearDiskCache(FolderManagerActivity.this);
            runOnUiThread(() -> {
                changed = true;
                Toast.makeText(FolderManagerActivity.this, R.string.toast_reset_done, Toast.LENGTH_SHORT).show();
                reload();
            });
        });
    }
}
