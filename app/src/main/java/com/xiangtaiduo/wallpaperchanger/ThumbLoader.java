/*
 * ThumbLoader.java
 *
 * Asynchronous thumbnail loader with in-memory and disk caching.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ThumbLoader {

    public interface LoadCallback {
        void onLoaded();
    }

    private static final int BYTES_PER_KB = 1024;
    private static final int CACHE_FRACTION_DIVISOR = 8;
    private static final int CACHE_SIZE_KB = (int) (Runtime.getRuntime().maxMemory() / BYTES_PER_KB / CACHE_FRACTION_DIVISOR);
    private static final int TAG_KEY = R.id.thumb_loader_tag;
    private static final int THUMB_TARGET_PX = 256;
    private static final int FULL_TARGET_PX = 1440;
    private static final int THREAD_POOL_SIZE = 3;
    private static final int THUMB_JPEG_QUALITY = 85;
    private static final int SAMPLE_SIZE_STEP = 2;
    private static final String CACHE_KEY_SEPARATOR = "@";
    private static final String THUMB_FILE_NAME_SEPARATOR = "_";
    private static final String THUMB_FILE_SUFFIX = ".jpg";
    private static final String THUMB_KEY_SANITIZE_REGEX = "[^A-Za-z0-9._-]";
    private static final String THUMB_KEY_REPLACEMENT = "_";

    private final Context context;
    private final ExecutorService executor;
    private final Handler mainHandler;
    private final LruCache<String, Bitmap> cache;
    private final File thumbDir;

    private ThumbLoader(Context context) {
        this.context = context.getApplicationContext();
        this.executor = Executors.newFixedThreadPool(THREAD_POOL_SIZE);
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.cache = new LruCache<String, Bitmap>(CACHE_SIZE_KB) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / BYTES_PER_KB;
            }
        };
        this.thumbDir = new File(context.getExternalCacheDir(), Constants.THUMB_CACHE_DIR_NAME);
        thumbDir.mkdirs();
    }

    public static ThumbLoader create(Context context) {
        return new ThumbLoader(context);
    }

    public void load(Uri uri, ImageView target) {
        loadInternal(uri, target, THUMB_TARGET_PX, false, null);
    }

    public void load(Uri uri, ImageView target, LoadCallback callback) {
        loadInternal(uri, target, THUMB_TARGET_PX, false, callback);
    }

    public void loadFull(Uri uri, ImageView target) {
        loadInternal(uri, target, FULL_TARGET_PX, false, null);
    }

    public void loadFull(Uri uri, ImageView target, boolean keepPrevious) {
        loadInternal(uri, target, FULL_TARGET_PX, keepPrevious, null);
    }

    public void loadFull(Uri uri, ImageView target, boolean keepPrevious, LoadCallback callback) {
        loadInternal(uri, target, FULL_TARGET_PX, keepPrevious, callback);
    }

    private void loadInternal(Uri uri, ImageView target, int targetPx, boolean keepPrevious, LoadCallback callback) {
        String key = uri.toString() + CACHE_KEY_SEPARATOR + targetPx;
        target.setTag(TAG_KEY, key);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            target.setImageBitmap(cached);
            if (callback != null) {
                callback.onLoaded();
            }
        } else if (!executor.isShutdown()) {
            if (!keepPrevious) {
                target.setImageBitmap(null);
            }
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    Bitmap bitmap = decode(uri, targetPx);
                    if (bitmap != null) {
                        cache.put(key, bitmap);
                    }
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Object current = target.getTag(TAG_KEY);
                            if (key.equals(current)) {
                                if (bitmap != null) {
                                    target.setImageBitmap(bitmap);
                                }
                                if (callback != null) {
                                    callback.onLoaded();
                                }
                            }
                        }
                    });
                }
            });
        }
    }

    public void shutdown() {
        executor.shutdownNow();
        cache.evictAll();
    }

    private Bitmap decode(Uri uri, int targetPx) {
        Bitmap result;
        if (targetPx == THUMB_TARGET_PX) {
            result = decodeWithDiskCache(uri, targetPx);
        } else {
            result = decodeFromSource(uri, targetPx);
        }
        return result;
    }

    private Bitmap decodeWithDiskCache(Uri uri, int targetPx) {
        Bitmap result = null;
        File cacheFile = null;
        String key = cacheKey(uri);
        if (key != null) {
            cacheFile = new File(thumbDir, key + THUMB_FILE_NAME_SEPARATOR + targetPx + THUMB_FILE_SUFFIX);
            if (cacheFile.exists()) {
                Bitmap cached = BitmapFactory.decodeFile(cacheFile.getAbsolutePath());
                if (cached != null) {
                    result = cached;
                } else {
                    cacheFile.delete();
                }
            }
        }
        if (result == null) {
            Bitmap bitmap = decodeFromSource(uri, targetPx);
            if (bitmap != null && cacheFile != null) {
                writeCache(cacheFile, bitmap);
            }
            result = bitmap;
        }
        return result;
    }

    private void writeCache(File cacheFile, Bitmap bitmap) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(cacheFile);
            bitmap.compress(Bitmap.CompressFormat.JPEG, THUMB_JPEG_QUALITY, out);
        } catch (Exception ignored) {
            cacheFile.delete();
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private String cacheKey(Uri uri) {
        String result;
        String name = uri.getLastPathSegment();
        if (name != null) {
            int slash = name.lastIndexOf('/');
            if (slash >= 0) {
                name = name.substring(slash + 1);
            }
            result = name.replaceAll(THUMB_KEY_SANITIZE_REGEX, THUMB_KEY_REPLACEMENT);
        } else {
            result = null;
        }
        return result;
    }

    public static void clearDiskCache(Context context) {
        File dir = new File(context.getExternalCacheDir(), Constants.THUMB_CACHE_DIR_NAME);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
    }

    private Bitmap decodeFromSource(Uri uri, int targetPx) {
        Bitmap result = null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream boundsStream = openStream(uri);
        if (boundsStream != null) {
            BitmapFactory.decodeStream(boundsStream, null, bounds);
            closeQuietly(boundsStream);

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, targetPx);
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            InputStream decodeStream = openStream(uri);
            if (decodeStream != null) {
                result = BitmapFactory.decodeStream(decodeStream, null, options);
                closeQuietly(decodeStream);
            }
        }
        return result;
    }

    private int computeSampleSize(int width, int height, int targetPx) {
        int result = 1;
        int shortest = Math.min(width, height);
        while (shortest / (result * SAMPLE_SIZE_STEP) >= targetPx) {
            result = result * SAMPLE_SIZE_STEP;
        }
        return result;
    }

    private InputStream openStream(Uri uri) {
        InputStream result;
        try {
            result = context.getContentResolver().openInputStream(uri);
        } catch (Exception ignored) {
            result = null;
        }
        return result;
    }

    private void closeQuietly(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception ignored) {
            }
        }
    }
}
