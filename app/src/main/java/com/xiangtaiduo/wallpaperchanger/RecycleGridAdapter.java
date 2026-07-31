/*
 * RecycleGridAdapter.java
 *
 * RecyclerView adapter for the recycle bin grid.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class RecycleGridAdapter extends RecyclerView.Adapter<RecycleGridAdapter.GridHolder> {

    public interface Callback {
        void onItemClick(int position);

        void onItemLongClick(int position);
    }

    private final List<Uri> items = new ArrayList<>();
    private final Set<Integer> selected = new HashSet<>();
    private final ThumbLoader loader;
    private final Callback callback;
    private boolean selectionMode;

    public RecycleGridAdapter(ThumbLoader loader, Callback callback) {
        this.loader = loader;
        this.callback = callback;
    }

    public void submit(List<Uri> uris) {
        items.clear();
        items.addAll(uris);
        selected.clear();
        notifyDataSetChanged();
    }

    public List<Uri> getItems() {
        return items;
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void setSelectionMode(boolean enabled) {
        if (enabled) {
            selectionMode = true;
        } else {
            selectionMode = false;
            selected.clear();
        }
        notifyDataSetChanged();
    }

    public void toggleSelection(int position) {
        if (selected.contains(position)) {
            selected.remove(position);
        } else {
            selected.add(position);
        }
        notifyItemChanged(position);
    }

    public int getSelectedCount() {
        return selected.size();
    }

    public List<Uri> getSelectedUris() {
        List<Uri> result = new ArrayList<>();
        for (Integer index : selected) {
            if (index >= 0 && index < items.size()) {
                result.add(items.get(index));
            }
        }
        return result;
    }

    @NonNull
    @Override
    public GridHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recycle_grid, parent, false);
        GridHolder holder = new GridHolder(view);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull GridHolder holder, int position) {
        Uri uri = items.get(position);
        loader.load(uri, holder.image);
        boolean isSelected = selectionMode && selected.contains(position);
        holder.overlay.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        holder.check.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        holder.itemView.setOnClickListener(v -> callback.onItemClick(holder.getBindingAdapterPosition()));
        holder.itemView.setOnLongClickListener(v -> {
            callback.onItemLongClick(holder.getBindingAdapterPosition());
            return true;
        });
    }

    @Override
    public int getItemCount() {
        int count = items.size();
        return count;
    }

    static final class GridHolder extends RecyclerView.ViewHolder {

        private final ImageView image;
        private final View overlay;
        private final View check;

        GridHolder(View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.imageGrid);
            overlay = itemView.findViewById(R.id.gridOverlay);
            check = itemView.findViewById(R.id.gridCheck);
        }
    }
}
