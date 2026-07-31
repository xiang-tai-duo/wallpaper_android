/*
 * GalleryActivity.java
 *
 * Grid gallery of all images available for wallpaper rotation.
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

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class GalleryActivity extends AppCompatActivity {

    private static final int REQUEST_PREVIEW = 4001;
    private static final int GRID_SPAN = 3;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private GalleryGridAdapter adapter;
    private ThumbLoader loader;
    private RecyclerView recycler;
    private GridLayoutManager layoutManager;
    private TextView textEmpty;
    private Prefs prefs;
    private boolean scrolledToCurrent;
    private View scrollThumb;
    private boolean draggingThumb;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gallery);

        prefs = Prefs.with(this);
        textEmpty = findViewById(R.id.textEmpty);
        ImageButton buttonBack = findViewById(R.id.buttonBack);

        loader = ThumbLoader.create(this);
        adapter = new GalleryGridAdapter(loader, position -> onGridClick(position));
        recycler = findViewById(R.id.recyclerGrid);
        layoutManager = new GridLayoutManager(this, GRID_SPAN);
        recycler.setLayoutManager(layoutManager);
        recycler.setItemAnimator(null);
        recycler.setItemViewCacheSize(GRID_SPAN * Constants.GALLERY_VIEW_CACHE_ROWS);
        recycler.setAdapter(adapter);

        scrollThumb = findViewById(R.id.scrollThumb);
        setupScrollThumb();

        buttonBack.setOnClickListener(ClickGuard.wrap(v -> finish()));
    }

    private void setupScrollThumb() {
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (!draggingThumb) {
                    updateThumbPosition();
                }
            }
        });
        scrollThumb.setOnTouchListener((v, event) -> {
            boolean result;
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    draggingThumb = true;
                    result = true;
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    scrollByThumb(event.getRawY());
                    result = true;
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    draggingThumb = false;
                    result = true;
                    break;
                default:
                    result = false;
                    break;
            }
            return result;
        });
    }

    private void updateThumbPosition() {
        int range = recycler.computeVerticalScrollRange();
        int extent = recycler.computeVerticalScrollExtent();
        int offset = recycler.computeVerticalScrollOffset();
        int trackHeight = recycler.getHeight();
        if (range > extent && trackHeight > 0) {
            scrollThumb.setVisibility(View.VISIBLE);
            int thumbHeight = scrollThumb.getHeight();
            int maxThumbTop = trackHeight - thumbHeight;
            float ratio = (float) offset / (float) (range - extent);
            int thumbTop = Math.round(ratio * maxThumbTop);
            scrollThumb.setTranslationY(recycler.getTop() + thumbTop);
        } else {
            scrollThumb.setVisibility(View.GONE);
        }
    }

    private void scrollByThumb(float rawY) {
        int[] location = new int[2];
        recycler.getLocationOnScreen(location);
        int trackHeight = recycler.getHeight();
        int thumbHeight = scrollThumb.getHeight();
        float y = rawY - location[1] - thumbHeight / 2f;
        float ratio = y / (float) (trackHeight - thumbHeight);
        ratio = Math.max(0f, Math.min(1f, ratio));
        int itemCount = adapter.getItemCount();
        int targetRow = Math.round(ratio * (itemCount / GRID_SPAN));
        int targetPosition = Math.min(itemCount - 1, targetRow * GRID_SPAN);
        layoutManager.scrollToPositionWithOffset(targetPosition, 0);
        scrollThumb.setTranslationY(recycler.getTop() + ratio * (trackHeight - thumbHeight));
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
            List<Uri> images = ImageStore.with(GalleryActivity.this).listValidUris();
            String currentUri = prefs.getLastUri();
            java.util.Set<String> favorites = ImageStore.with(GalleryActivity.this).favoriteUriSet();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                adapter.submit(images, currentUri, favorites);
                textEmpty.setVisibility(images.isEmpty() ? View.VISIBLE : View.GONE);
                if (scrolledToCurrent) {
                    recycler.post(this::updateThumbPosition);
                } else {
                    scrolledToCurrent = true;
                    int target = indexOf(images, currentUri);
                    if (target >= 0) {
                        recycler.post(() -> {
                            int itemPx = Math.round(Constants.GALLERY_ITEM_SIZE_DP * getResources().getDisplayMetrics().density);
                            int offset = Math.max(0, recycler.getHeight() / 2 - itemPx / 2);
                            layoutManager.scrollToPositionWithOffset(target, offset);
                            recycler.post(this::updateThumbPosition);
                        });
                    }
                }
            });
        });
    }

    private int indexOf(List<Uri> images, String currentUri) {
        int result = -1;
        if (currentUri != null) {
            for (int i = 0; i < images.size(); i++) {
                if (currentUri.equals(images.get(i).toString())) {
                    result = i;
                    break;
                }
            }
        }
        return result;
    }

    private void onGridClick(int position) {
        if (position >= 0 && position < adapter.getItems().size()) {
            List<Uri> items = new ArrayList<>(adapter.getItems());
            PreviewActivity.open(this, items, position, false, REQUEST_PREVIEW);
        }
    }
}
