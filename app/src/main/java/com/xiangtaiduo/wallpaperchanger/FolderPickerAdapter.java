/*
 * FolderPickerAdapter.java
 *
 * RecyclerView adapter for the folder picker list.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public final class FolderPickerAdapter extends RecyclerView.Adapter<FolderPickerAdapter.FolderHolder> {

    public interface Callback {
        void onFolderClick(MediaFolder folder);
    }

    private final List<MediaFolder> items = new ArrayList<>();
    private final ThumbLoader loader;
    private final Callback callback;

    public FolderPickerAdapter(ThumbLoader loader, List<MediaFolder> folders, Callback callback) {
        this.loader = loader;
        this.callback = callback;
        this.items.addAll(folders);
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
        holder.itemView.setOnClickListener(v -> callback.onFolderClick(folder));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class FolderHolder extends RecyclerView.ViewHolder {
        private final ImageView cover;
        private final TextView name;
        private final TextView count;

        FolderHolder(View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.imageFolderCover);
            name = itemView.findViewById(R.id.textFolderName);
            count = itemView.findViewById(R.id.textFolderCount);
        }
    }
}
