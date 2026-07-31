/*
 * FolderPickerAdapter.java
 *
 * RecyclerView adapter for the folder picker list. Supports multi-select:
 * tapping a row toggles its selection, and the activity shows the
 * running selection count via a callback.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FolderPickerAdapter extends RecyclerView.Adapter<FolderPickerAdapter.FolderHolder> {

    public interface Callback {
        void onSelectionChanged();
    }

    private final List<MediaFolder> items = new ArrayList<>();
    private final Set<String> selectedIds = new HashSet<>();
    private final ThumbLoader loader;
    private final Callback callback;

    public FolderPickerAdapter(ThumbLoader loader, List<MediaFolder> folders, Callback callback) {
        this.loader = loader;
        this.callback = callback;
        this.items.addAll(folders);
    }

    public int getSelectedCount() {
        return selectedIds.size();
    }

    public ArrayList<MediaFolder> getSelected() {
        ArrayList<MediaFolder> result = new ArrayList<>(selectedIds.size());
        for (MediaFolder folder : items) {
            if (selectedIds.contains(folder.bucketId)) {
                result.add(folder);
            }
        }
        return result;
    }

    @NonNull
    @Override
    public FolderHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_folder_picker, parent, false);
        return new FolderHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FolderHolder holder, int position) {
        MediaFolder folder = items.get(position);
        holder.name.setText(folder.name);
        holder.count.setText(holder.itemView.getContext()
                .getString(R.string.folder_image_count, folder.count));
        loader.load(folder.coverUri, holder.cover);

        holder.checkbox.setOnCheckedChangeListener(null);
        boolean checked = selectedIds.contains(folder.bucketId);
        holder.checkbox.setChecked(checked);
        holder.itemView.setSelected(checked);

        holder.checkbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectedIds.add(folder.bucketId);
            } else {
                selectedIds.remove(folder.bucketId);
            }
            holder.itemView.setSelected(isChecked);
            callback.onSelectionChanged();
        });
        holder.itemView.setOnClickListener(v -> {
            boolean newState = !selectedIds.contains(folder.bucketId);
            if (newState) {
                selectedIds.add(folder.bucketId);
            } else {
                selectedIds.remove(folder.bucketId);
            }
            holder.checkbox.setOnCheckedChangeListener(null);
            holder.checkbox.setChecked(newState);
            holder.checkbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    selectedIds.add(folder.bucketId);
                } else {
                    selectedIds.remove(folder.bucketId);
                }
                holder.itemView.setSelected(isChecked);
                callback.onSelectionChanged();
            });
            holder.itemView.setSelected(newState);
            callback.onSelectionChanged();
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class FolderHolder extends RecyclerView.ViewHolder {
        private final ImageView cover;
        private final TextView name;
        private final TextView count;
        private final CheckBox checkbox;

        FolderHolder(View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.imageFolderCover);
            name = itemView.findViewById(R.id.textFolderName);
            count = itemView.findViewById(R.id.textFolderCount);
            checkbox = itemView.findViewById(R.id.checkboxFolder);
        }
    }
}
