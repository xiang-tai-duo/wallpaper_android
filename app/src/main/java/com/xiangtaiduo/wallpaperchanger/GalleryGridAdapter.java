/*
 * GalleryGridAdapter.java
 *
 * RecyclerView adapter for the image gallery grid.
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

public final class GalleryGridAdapter extends RecyclerView.Adapter<GalleryGridAdapter.GridHolder> {

    public interface Callback {
        void onItemClick(int position);
    }

    private final List<Uri> items = new ArrayList<>();
    private final Set<String> favorites = new HashSet<>();
    private final ThumbLoader loader;
    private final Callback callback;
    private String currentUri;

    public GalleryGridAdapter(ThumbLoader loader, Callback callback) {
        this.loader = loader;
        this.callback = callback;
    }

    public void submit(List<Uri> uris, String currentUri) {
        submit(uris, currentUri, null);
    }

    public void submit(List<Uri> uris, String currentUri, Set<String> favoriteUris) {
        items.clear();
        items.addAll(uris);
        this.currentUri = currentUri;
        favorites.clear();
        if (favoriteUris != null) {
            favorites.addAll(favoriteUris);
        }
        notifyDataSetChanged();
    }

    public List<Uri> getItems() {
        return items;
    }

    @NonNull
    @Override
    public GridHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_gallery_grid, parent, false);
        return new GridHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull GridHolder holder, int position) {
        Uri uri = items.get(position);
        String key = uri.toString();
        holder.progress.setVisibility(View.VISIBLE);
        loader.load(uri, holder.image, () -> holder.progress.setVisibility(View.GONE));
        boolean isCurrent = currentUri != null && currentUri.equals(key);
        holder.highlight.setVisibility(isCurrent ? View.VISIBLE : View.GONE);
        holder.check.setVisibility(isCurrent ? View.VISIBLE : View.GONE);
        holder.heart.setVisibility(favorites.contains(key) ? View.VISIBLE : View.GONE);
        holder.itemView.setOnClickListener(v -> callback.onItemClick(holder.getBindingAdapterPosition()));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class GridHolder extends RecyclerView.ViewHolder {
        private final ImageView image;
        private final View highlight;
        private final ImageView check;
        private final ImageView heart;
        private final View progress;

        GridHolder(View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.imageGalleryThumb);
            highlight = itemView.findViewById(R.id.galleryCurrentHighlight);
            check = itemView.findViewById(R.id.galleryCurrentCheck);
            heart = itemView.findViewById(R.id.galleryFavoriteHeart);
            progress = itemView.findViewById(R.id.galleryThumbProgress);
        }
    }
}