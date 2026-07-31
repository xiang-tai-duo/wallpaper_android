/*
 * MediaFolder.java
 *
 * Immutable model describing a media folder (bucket) and its cover image.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.net.Uri;

public final class MediaFolder {

    public final String bucketId;
    public final String name;
    public final int count;
    public final Uri coverUri;

    public MediaFolder(String bucketId, String name, int count, Uri coverUri) {
        this.bucketId = bucketId;
        this.name = name;
        this.count = count;
        this.coverUri = coverUri;
    }
}
