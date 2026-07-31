/*
 * FolderManagerActivity.java
 *
 * Screen for managing the set of selected wallpaper folders.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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
    private ArrayList<MediaFolder> pendingAdds = new ArrayList<>();
    private volatile boolean addingFolders;
    private AlertDialog loadingDialog;
    private ProgressBar loadingProgressBar;
    private TextView loadingProgressText;

    private final ActivityResultLauncher<Intent> folderPicker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    ArrayList<String> ids = data.getStringArrayListExtra(FolderPickerActivity.RESULT_BUCKET_IDS);
                    ArrayList<String> names = data.getStringArrayListExtra(FolderPickerActivity.RESULT_BUCKET_NAMES);
                    if (ids != null && !ids.isEmpty()) {
                        ArrayList<MediaFolder> picked = new ArrayList<>(ids.size());
                        for (int i = 0; i < ids.size(); i++) {
                            String id = ids.get(i);
                            String name = i < names.size() ? names.get(i) : id;
                            picked.add(new MediaFolder(id, name, 0, null));
                        }
                        addFolders(picked);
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

        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
    }

    @Override
    protected void onDestroy() {
        dismissLoadingDialog();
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
        SafeExecutor.submit(executor, () -> {
            List<MediaFolder> folders = WallpaperChanger.with(FolderManagerActivity.this).listSelectedFolders();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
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

    private void addFolders(ArrayList<MediaFolder> batch) {
        if (batch == null || batch.isEmpty()) {
            return;
        }
        pendingAdds.addAll(batch);
        scheduleAdd();
    }

    private void scheduleAdd() {
        if (addingFolders) {
            return;
        }
        if (pendingAdds.isEmpty()) {
            return;
        }
        ArrayList<MediaFolder> batch = new ArrayList<>(pendingAdds);
        pendingAdds.clear();
        addingFolders = true;
        showLoadingDialog(batch.size());
        SafeExecutor.submit(executor, () -> {
            WallpaperChanger changer = WallpaperChanger.with(FolderManagerActivity.this);
            int added = changer.addFolders(batch, (done, total) -> {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    updateLoadingProgress(done, total);
                });
            });
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    addingFolders = false;
                    dismissLoadingDialog();
                    return;
                }
                addingFolders = false;
                dismissLoadingDialog();
                if (added > 0) {
                    changed = true;
                    int messageRes = added == 1
                            ? R.string.toast_folder_added
                            : R.string.toast_folders_added;
                    Toast.makeText(FolderManagerActivity.this,
                                    getString(messageRes, added),
                                    Toast.LENGTH_SHORT)
                            .show();
                    reload();
                }
                if (!pendingAdds.isEmpty()) {
                    scheduleAdd();
                }
            });
        });
    }

    private void showLoadingDialog(int folderCount) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        dismissLoadingDialog();
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(getString(R.string.loading_folders, folderCount));
        title.setTextColor(getResources().getColor(R.color.text_primary, getTheme()));
        title.setTextSize(15);
        container.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        loadingProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        loadingProgressBar.setIndeterminate(true);
        container.addView(loadingProgressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        loadingProgressText = new TextView(this);
        loadingProgressText.setPadding(0, pad / 2, 0, 0);
        loadingProgressText.setText("");
        loadingProgressText.setTextColor(getResources().getColor(R.color.text_secondary, getTheme()));
        container.addView(loadingProgressText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        loadingDialog = new AlertDialog.Builder(this)
                .setView(container)
                .setCancelable(false)
                .create();
        loadingDialog.setCanceledOnTouchOutside(false);
        loadingDialog.show();
    }

    private void updateLoadingProgress(int done, int total) {
        if (loadingProgressBar == null || loadingProgressText == null) {
            return;
        }
        if (total <= 0) {
            return;
        }
        loadingProgressBar.setIndeterminate(false);
        loadingProgressBar.setMax(total);
        loadingProgressBar.setProgress(done);
        loadingProgressText.setText(getString(R.string.scan_progress, done, total));
    }

    private void dismissLoadingDialog() {
        if (loadingDialog != null && loadingDialog.isShowing()) {
            loadingDialog.dismiss();
        }
        loadingDialog = null;
        loadingProgressBar = null;
        loadingProgressText = null;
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
        SafeExecutor.submit(executor, () -> {
            WallpaperChanger.with(FolderManagerActivity.this).removeFolders(ids);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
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
        SafeExecutor.submit(executor, () -> {
            WallpaperChanger.with(FolderManagerActivity.this).reset();
            ThumbLoader.clearDiskCache(FolderManagerActivity.this);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                changed = true;
                Toast.makeText(FolderManagerActivity.this, R.string.toast_reset_done, Toast.LENGTH_SHORT).show();
                reload();
            });
        });
    }
}
