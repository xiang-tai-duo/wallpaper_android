/*
 * RecycleBinActivity.java
 *
 * Screen for viewing, restoring, and permanently deleting recycled images.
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
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RecycleBinActivity extends AppCompatActivity {

    private static final int REQUEST_PREVIEW = 3001;
    private static final int GRID_SPAN = 3;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private RecycleGridAdapter adapter;
    private ThumbLoader loader;
    private TextView textTitle;
    private TextView textEmpty;
    private TextView buttonDelete;
    private TextView buttonDone;
    private ImageButton buttonBack;
    private List<Uri> pendingDelete = new ArrayList<>();

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    new ActivityResultCallback<ActivityResult>() {
                        @Override
                        public void onActivityResult(ActivityResult result) {
                            onDeleteConfirmed(result.getResultCode() == RESULT_OK);
                        }
                    });

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recycle_bin);

        textTitle = findViewById(R.id.textTitle);
        textEmpty = findViewById(R.id.textEmpty);
        buttonDelete = findViewById(R.id.buttonDelete);
        buttonDone = findViewById(R.id.buttonDone);
        buttonBack = findViewById(R.id.buttonBack);

        loader = ThumbLoader.create(this);
        adapter = new RecycleGridAdapter(loader, new RecycleGridAdapter.Callback() {
            @Override
            public void onItemClick(int position) {
                onGridClick(position);
            }

            @Override
            public void onItemLongClick(int position) {
                onGridLongClick(position);
            }
        });
        RecyclerView recycler = findViewById(R.id.recyclerGrid);
        recycler.setLayoutManager(new GridLayoutManager(this, GRID_SPAN));
        recycler.setAdapter(adapter);

        buttonBack.setOnClickListener(ClickGuard.wrap(v -> onBackPressed()));
        buttonDone.setOnClickListener(ClickGuard.wrap(v -> exitSelectionMode()));
        buttonDelete.setOnClickListener(ClickGuard.wrap(v -> confirmDeleteSelected()));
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
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PREVIEW && resultCode == RESULT_OK) {
            reload();
        }
    }

    @Override
    public void onBackPressed() {
        if (adapter.isSelectionMode()) {
            exitSelectionMode();
        } else {
            super.onBackPressed();
        }
    }

    private void reload() {
        SafeExecutor.submit(executor, () -> {
            List<Uri> recycled = WallpaperChanger.with(RecycleBinActivity.this).listRecycled();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                adapter.submit(recycled);
                textEmpty.setVisibility(recycled.isEmpty() ? View.VISIBLE : View.GONE);
                if (adapter.isSelectionMode()) {
                    exitSelectionMode();
                }
            });
        });
    }

    private void onGridClick(int position) {
        if (position >= 0) {
            if (adapter.isSelectionMode()) {
                adapter.toggleSelection(position);
                updateSelectionTitle();
            } else {
                List<Uri> items = new ArrayList<>(adapter.getItems());
                PreviewActivity.open(this, items, position, true, REQUEST_PREVIEW);
            }
        }
    }

    private void onGridLongClick(int position) {
        if (position >= 0) {
            if (!adapter.isSelectionMode()) {
                enterSelectionMode();
            }
            adapter.toggleSelection(position);
            updateSelectionTitle();
        }
    }

    private void enterSelectionMode() {
        adapter.setSelectionMode(true);
        buttonDelete.setVisibility(View.VISIBLE);
        buttonDone.setVisibility(View.VISIBLE);
        buttonBack.setVisibility(View.GONE);
        updateSelectionTitle();
    }

    private void exitSelectionMode() {
        adapter.setSelectionMode(false);
        buttonDelete.setVisibility(View.GONE);
        buttonDone.setVisibility(View.GONE);
        buttonBack.setVisibility(View.VISIBLE);
        textTitle.setText(R.string.recycle_bin_title);
    }

    private void updateSelectionTitle() {
        int count = adapter.getSelectedCount();
        textTitle.setText(getString(R.string.selected_count, count));
    }

    private void confirmDeleteSelected() {
        int count = adapter.getSelectedCount();
        if (count > 0) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.delete_forever_title)
                    .setMessage(getString(R.string.delete_forever_multi, count))
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.dialog_ok, (dialog, which) -> deleteSelected())
                    .show();
        }
    }

    private void deleteSelected() {
        List<Uri> targets = adapter.getSelectedUris();
        pendingDelete = new ArrayList<>(targets);
        IntentSender sender = WallpaperChanger.with(this).deleteRequest(targets);
        if (sender != null) {
            IntentSenderRequest request = new IntentSenderRequest.Builder(sender).build();
            deleteLauncher.launch(request);
        } else {
            SafeExecutor.submit(executor, () -> {
                WallpaperChanger changer = WallpaperChanger.with(RecycleBinActivity.this);
                for (Uri uri : targets) {
                    changer.deleteForever(uri);
                }
                runOnUiThread(() -> afterDelete(true));
            });
        }
    }

    private void onDeleteConfirmed(boolean granted) {
        List<Uri> targets = new ArrayList<>(pendingDelete);
        pendingDelete = new ArrayList<>();
        if (granted) {
            SafeExecutor.submit(executor, () -> {
                WallpaperChanger changer = WallpaperChanger.with(RecycleBinActivity.this);
                for (Uri uri : targets) {
                    changer.removeFromDb(uri);
                }
                runOnUiThread(() -> afterDelete(true));
            });
        } else {
            afterDelete(false);
        }
    }

    private void afterDelete(boolean done) {
        if (isFinishing() || isDestroyed()) return;
        if (done) {
            Toast.makeText(this, R.string.toast_deleted_forever, Toast.LENGTH_SHORT).show();
        }
        exitSelectionMode();
        reload();
    }
}
