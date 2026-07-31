/*
 * HistoryActivity.java
 *
 * Screen that displays the history of previously used wallpapers.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class HistoryActivity extends AppCompatActivity {

    private static final int REQUEST_PREVIEW = 6001;
    private static final int GRID_SPAN = 3;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private GalleryGridAdapter adapter;
    private ThumbLoader loader;
    private TextView textEmpty;
    private Prefs prefs;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        prefs = Prefs.with(this);
        textEmpty = findViewById(R.id.textEmpty);
        ImageButton buttonBack = findViewById(R.id.buttonBack);

        loader = ThumbLoader.create(this);
        adapter = new GalleryGridAdapter(loader, position -> onGridClick(position));
        RecyclerView recycler = findViewById(R.id.recyclerGrid);
        recycler.setLayoutManager(new GridLayoutManager(this, GRID_SPAN));
        recycler.setItemAnimator(null);
        recycler.setItemViewCacheSize(GRID_SPAN * Constants.GALLERY_VIEW_CACHE_ROWS);
        recycler.setAdapter(adapter);

        buttonBack.setOnClickListener(ClickGuard.wrap(v -> finish()));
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

    private void reload() {
        SafeExecutor.submit(executor, () -> {
            List<Uri> images = WallpaperChanger.with(HistoryActivity.this).listHistory();
            String currentUri = prefs.getLastUri();
            java.util.Set<String> favorites = WallpaperChanger.with(HistoryActivity.this).favoriteUriSet();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                adapter.submit(images, currentUri, favorites);
                textEmpty.setVisibility(images.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void onGridClick(int position) {
        if (position >= 0 && position < adapter.getItems().size()) {
            List<Uri> items = new ArrayList<>(adapter.getItems());
            PreviewActivity.open(this, items, position, false, REQUEST_PREVIEW);
        }
    }
}
