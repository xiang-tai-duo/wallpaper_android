/*
 * PreviewPagerAdapter.java
 *
 * ViewPager2 adapter backing the full-screen wallpaper preview.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public final class PreviewPagerAdapter extends RecyclerView.Adapter<PreviewPagerAdapter.PageHolder> {

    public interface OnSingleTapListener {
        void onSingleTap();
    }

    private final List<Uri> items = new ArrayList<>();
    private final ThumbLoader loader;
    private final OnSingleTapListener singleTapListener;

    public PreviewPagerAdapter(ThumbLoader loader, OnSingleTapListener singleTapListener) {
        this.loader = loader;
        this.singleTapListener = singleTapListener;
    }

    public void submit(List<Uri> uris) {
        items.clear();
        items.addAll(uris);
        notifyDataSetChanged();
    }

    public Uri getItem(int position) {
        Uri result = null;
        if (position >= 0 && position < items.size()) {
            result = items.get(position);
        }
        return result;
    }

    @NonNull
    @Override
    public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_preview_page, parent, false);
        PageHolder holder = new PageHolder(view);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull PageHolder holder, int position) {
        Uri uri = items.get(position);
        holder.image.setOnSingleTapListener(() -> singleTapListener.onSingleTap());
        loader.loadFull(uri, holder.image);
    }

    @Override
    public int getItemCount() {
        int count = items.size();
        return count;
    }

    static final class PageHolder extends RecyclerView.ViewHolder {

        private final ZoomableImageView image;

        PageHolder(View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.imagePreview);
        }
    }
}
