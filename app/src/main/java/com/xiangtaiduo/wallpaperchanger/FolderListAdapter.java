/*
 * FolderListAdapter.java
 *
 * RecyclerView adapter for the selected-folders list.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FolderListAdapter extends RecyclerView.Adapter<FolderListAdapter.FolderHolder> {

    public interface Callback {
        void onEnterEditMode();

        void onSelectionChanged();

        void onDeleteSingle(MediaFolder folder);
    }

    private static final float SWIPE_REVEAL_DP = 88f;

    private final List<MediaFolder> items = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private final ThumbLoader loader;
    private final Callback callback;
    private boolean editMode;

    public FolderListAdapter(ThumbLoader loader, Callback callback) {
        this.loader = loader;
        this.callback = callback;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void submit(List<MediaFolder> folders) {
        items.clear();
        items.addAll(folders);
        selected.clear();
        notifyDataSetChanged();
    }

    public boolean isEditMode() {
        return editMode;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setEditMode(boolean enabled) {
        editMode = enabled;
        selected.clear();
        notifyDataSetChanged();
    }

    public int getSelectedCount() {
        return selected.size();
    }

    @SuppressLint("NotifyDataSetChanged")
    public void selectAll() {
        selected.clear();
        for (MediaFolder folder : items) {
            selected.add(folder.bucketId);
        }
        notifyDataSetChanged();
        callback.onSelectionChanged();
    }

    public boolean isAllSelected() {
        return !items.isEmpty() && selected.size() == items.size();
    }

    public List<String> getSelectedIds() {
        return new ArrayList<>(selected);
    }

    @NonNull
    @Override
    public FolderHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_folder_manager, parent, false);
        return new FolderHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FolderHolder holder, int position) {
        MediaFolder folder = items.get(position);
        holder.bind(folder);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    final class FolderHolder extends RecyclerView.ViewHolder {
        private final View foreground;
        private final View swipeDelete;
        private final ImageView cover;
        private final ImageView check;
        private final TextView name;
        private final TextView count;
        private float revealPx;
        private boolean revealed;
        private float downX;
        private float startTranslation;
        private boolean dragging;

        FolderHolder(View itemView) {
            super(itemView);
            foreground = itemView.findViewById(R.id.foreground);
            swipeDelete = itemView.findViewById(R.id.buttonSwipeDelete);
            cover = itemView.findViewById(R.id.imageFolderCover);
            check = itemView.findViewById(R.id.checkSelect);
            name = itemView.findViewById(R.id.textFolderName);
            count = itemView.findViewById(R.id.textFolderCount);
            revealPx = SWIPE_REVEAL_DP * itemView.getResources().getDisplayMetrics().density;
        }

        @SuppressLint("ClickableViewAccessibility")
        void bind(MediaFolder folder) {
            name.setText(folder.name);
            count.setText(itemView.getContext().getString(R.string.folder_image_count, folder.count));
            loader.load(folder.coverUri, cover);
            foreground.setTranslationX(0f);
            revealed = false;

            boolean isSelected = selected.contains(folder.bucketId);
            check.setVisibility(editMode ? View.VISIBLE : View.GONE);
            check.setAlpha(isSelected ? 1f : 0.3f);

            foreground.setOnClickListener(v -> {
                if (editMode) {
                    toggle(folder);
                } else if (revealed) {
                    animateTo(0f);
                    revealed = false;
                }
            });

            foreground.setOnLongClickListener(v -> {
                boolean handled = false;
                if (!editMode && !dragging) {
                    callback.onEnterEditMode();
                    handled = true;
                }
                return handled;
            });

            swipeDelete.setOnClickListener(v -> callback.onDeleteSingle(folder));

            foreground.setOnTouchListener((v, event) -> handleTouch(event));
        }

        private boolean handleTouch(MotionEvent event) {
            boolean consumed = false;
            if (!editMode) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        startTranslation = foreground.getTranslationX();
                        dragging = false;
                        break;
                    case MotionEvent.ACTION_MOVE: {
                        float delta = event.getRawX() - downX;
                        float target = startTranslation + delta;
                        if (target < -revealPx) {
                            target = -revealPx;
                        }
                        if (target > 0f) {
                            target = 0f;
                        }
                        if (Math.abs(delta) > 10f) {
                            dragging = true;
                            foreground.cancelLongPress();
                        }
                        foreground.setTranslationX(target);
                        if (dragging) {
                            consumed = true;
                        }
                        break;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float current = foreground.getTranslationX();
                        if (current < -revealPx / 2f) {
                            animateTo(-revealPx);
                            revealed = true;
                        } else {
                            animateTo(0f);
                            revealed = false;
                        }
                        if (dragging) {
                            consumed = true;
                        }
                        break;
                    }
                    default:
                        break;
                }
            }
            return consumed;
        }

        private void animateTo(float target) {
            foreground.animate().translationX(target).setDuration(150).start();
        }

        private void toggle(MediaFolder folder) {
            if (selected.contains(folder.bucketId)) {
                selected.remove(folder.bucketId);
                check.setAlpha(0.3f);
            } else {
                selected.add(folder.bucketId);
                check.setAlpha(1f);
            }
            callback.onSelectionChanged();
        }
    }
}
