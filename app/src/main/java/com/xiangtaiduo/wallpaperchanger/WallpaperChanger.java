/*
 * WallpaperChanger.java
 *
 * Core logic for scanning folders, picking images, and applying wallpapers.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.IntentSender;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WallpaperChanger {

    private static final Object PREFETCH_LOCK = new Object();
    private static String prefetchedUri;
    private static Bitmap prefetchedBitmap;

    private final Context context;
    private final Prefs prefs;

    private WallpaperChanger(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = Prefs.with(context);
    }

    public static WallpaperChanger with(Context context) {
        WallpaperChanger changer = new WallpaperChanger(context);
        return changer;
    }

    public interface ScanCallback {
        void onProgress(int done, int total);
    }

    public List<MediaFolder> listFolders() {
        Map<String, MediaFolder> folders = new LinkedHashMap<>();
        Uri collection = imageCollection();
        String[] projection = new String[]{
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.BUCKET_ID,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        };
        String sortOrder = MediaStore.Images.Media.DATE_MODIFIED + " DESC";
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(collection, projection, null, null, sortOrder);
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                int bucketIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID);
                int bucketNameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
                Map<String, Integer> counts = new HashMap<>();
                while (cursor.moveToNext()) {
                    String bucketId = cursor.getString(bucketIdColumn);
                    if (bucketId != null) {
                        Integer previous = counts.get(bucketId);
                        int next = previous != null ? previous + 1 : 1;
                        counts.put(bucketId, next);
                        if (previous == null) {
                            long id = cursor.getLong(idColumn);
                            String name = cursor.getString(bucketNameColumn);
                            Uri cover = ContentUris.withAppendedId(collection, id);
                            folders.put(bucketId, new MediaFolder(bucketId, name, 0, cover));
                        }
                    }
                }
                List<MediaFolder> ordered = new ArrayList<>();
                for (MediaFolder folder : folders.values()) {
                    Integer total = counts.get(folder.bucketId);
                    int count = total != null ? total : 0;
                    ordered.add(new MediaFolder(folder.bucketId, folder.name, count, folder.coverUri));
                }
                folders.clear();
                List<MediaFolder> result = ordered;
                return result;
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        List<MediaFolder> result = new ArrayList<>();
        return result;
    }

    public List<Uri> listImages() {
        List<Uri> result = new ArrayList<>();
        List<String> buckets = prefs.getBucketIds();
        for (String bucketId : buckets) {
            result.addAll(listImagesInBucket(bucketId));
        }
        return result;
    }

    private List<ScanItem> listItemsInBucket(String bucketId) {
        List<ScanItem> result = new ArrayList<>();
        Uri collection = imageCollection();
        String[] projection = new String[]{
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.SIZE
        };
        String selection = MediaStore.Images.Media.BUCKET_ID + "=?";
        String[] args = new String[]{bucketId};
        String sortOrder = MediaStore.Images.Media.DISPLAY_NAME;
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(collection, projection, selection, args, sortOrder);
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE);
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idColumn);
                    String name = cursor.getString(nameColumn);
                    long size = cursor.getLong(sizeColumn);
                    Uri uri = ContentUris.withAppendedId(collection, id);
                    String signature = name + Constants.SIGNATURE_SEPARATOR + size;
                    result.add(new ScanItem(uri, signature));
                }
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return result;
    }

    private List<Uri> listImagesInBucket(String bucketId) {
        List<Uri> result = new ArrayList<>();
        for (ScanItem item : listItemsInBucket(bucketId)) {
            result.add(item.uri);
        }
        return result;
    }

    private Uri imageCollection() {
        Uri result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            result = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        } else {
            result = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        }
        return result;
    }

    public interface RescanCallback {
        void onProgress(int done, int total);

        void onDone();
    }

    public void rescanMediaStore(RescanCallback callback) {
        List<String> paths = new ArrayList<>();
        File[] roots = new File[]{
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        };
        for (File root : roots) {
            if (root != null && root.isDirectory()) {
                walkImages(root, paths);
            }
        }
        int total = paths.size();
        if (total == 0) {
            callback.onProgress(0, 0);
            callback.onDone();
            return;
        }
        callback.onProgress(0, total);
        String[] result = paths.toArray(new String[0]);
        String[] mimeTypes = new String[]{"image/*"};
        final int[] done = {0};
        MediaScannerConnection.scanFile(context, result, mimeTypes, (path, uri) -> {
            synchronized (done) {
                done[0]++;
                callback.onProgress(done[0], total);
                if (done[0] >= total) {
                    callback.onDone();
                }
            }
        });
    }

    private void walkImages(File dir, List<String> paths) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                walkImages(file, paths);
            } else {
                String name = file.getName().toLowerCase();
                if (name.endsWith(".jpg") || name.endsWith(".jpeg")
                        || name.endsWith(".png") || name.endsWith(".gif")
                        || name.endsWith(".webp") || name.endsWith(".bmp")) {
                    paths.add(file.getAbsolutePath());
                }
            }
        }
    }

    public int addFolder(String bucketId, String bucketName, ScanCallback callback) {
        List<MediaFolder> folders = prefs.getFolders();
        boolean exists = false;
        for (MediaFolder folder : folders) {
            if (folder.bucketId.equals(bucketId)) {
                exists = true;
            }
        }
        if (!exists) {
            folders.add(new MediaFolder(bucketId, bucketName, 0, null));
            prefs.setFolders(folders);
        }

        ImageStore store = ImageStore.with(context);
        List<ScanItem> items = listItemsInBucket(bucketId);
        Set<String> existingUris = store.existingUris();
        Set<String> existingSignatures = store.existingSignatures();
        int total = items.size();
        for (int i = 0; i < total; i++) {
            ScanItem item = items.get(i);
            int done = i + 1;
            boolean duplicateUri = existingUris.contains(item.uri.toString());
            boolean duplicateContent = existingSignatures.contains(item.signature);
            if (!duplicateUri && !duplicateContent) {
                store.insert(new ImageStore.Record(item.uri.toString(),
                        item.uri.getLastPathSegment(), item.signature));
                existingUris.add(item.uri.toString());
                existingSignatures.add(item.signature);
            }
            if (callback != null) {
                callback.onProgress(done, total);
            }
        }
        int result = store.count();
        return result;
    }

    public int addFolders(List<MediaFolder> toAdd, ScanCallback callback) {
        if (toAdd == null || toAdd.isEmpty()) {
            return 0;
        }
        List<MediaFolder> folders = prefs.getFolders();
        Set<String> existingIds = new HashSet<>();
        for (MediaFolder folder : folders) {
            existingIds.add(folder.bucketId);
        }
        int added = 0;
        for (MediaFolder folder : toAdd) {
            if (!existingIds.contains(folder.bucketId)) {
                folders.add(new MediaFolder(folder.bucketId, folder.name, 0, null));
                existingIds.add(folder.bucketId);
                added++;
            }
        }
        if (added > 0) {
            prefs.setFolders(folders);
        }

        ImageStore store = ImageStore.with(context);
        Set<String> existingUris = store.existingUris();
        Set<String> existingSignatures = store.existingSignatures();

        int totalFolders = toAdd.size();
        int totalImages = 0;
        List<List<ScanItem>> perFolderItems = new ArrayList<>(totalFolders);
        for (MediaFolder folder : toAdd) {
            List<ScanItem> items = listItemsInBucket(folder.bucketId);
            perFolderItems.add(items);
            totalImages += items.size();
        }

        int doneImages = 0;
        for (int fi = 0; fi < totalFolders; fi++) {
            List<ScanItem> items = perFolderItems.get(fi);
            int folderSize = items.size();
            for (int ii = 0; ii < folderSize; ii++) {
                ScanItem item = items.get(ii);
                doneImages++;
                boolean duplicateUri = existingUris.contains(item.uri.toString());
                boolean duplicateContent = existingSignatures.contains(item.signature);
                if (!duplicateUri && !duplicateContent) {
                    store.insert(new ImageStore.Record(item.uri.toString(),
                            item.uri.getLastPathSegment(), item.signature));
                    existingUris.add(item.uri.toString());
                    existingSignatures.add(item.signature);
                }
                if (callback != null && totalImages > 0) {
                    callback.onProgress(doneImages, totalImages);
                }
            }
        }
        return added;
    }

    public void reset() {
        ImageStore.with(context).clearAll();
        prefs.clearBuckets();
        prefs.setScanTotal(0);
        prefs.setScanDone(0);
        prefs.setLastUri(null);
    }

    public List<MediaFolder> listSelectedFolders() {
        List<MediaFolder> result = new ArrayList<>();
        for (MediaFolder folder : prefs.getFolders()) {
            List<ScanItem> items = listItemsInBucket(folder.bucketId);
            int count = items.size();
            Uri cover = items.isEmpty() ? null : items.get(0).uri;
            result.add(new MediaFolder(folder.bucketId, folder.name, count, cover));
        }
        return result;
    }

    public void removeFolders(List<String> bucketIds) {
        List<MediaFolder> folders = prefs.getFolders();
        List<MediaFolder> remaining = new ArrayList<>();
        for (MediaFolder folder : folders) {
            if (!bucketIds.contains(folder.bucketId)) {
                remaining.add(folder);
            }
        }
        prefs.setFolders(remaining);
    }

    public int rebuildDatabase(ScanCallback callback) {
        return scanDatabase(callback, true);
    }

    public int resumeScan(ScanCallback callback) {
        return scanDatabase(callback, false);
    }

    private int scanDatabase(ScanCallback callback, boolean fresh) {
        int result;
        List<String> buckets = prefs.getBucketIds();
        ImageStore store = ImageStore.with(context);
        if (!buckets.isEmpty()) {
            if (fresh) {
                store.clearAll();
                prefs.setScanDone(0);
                prefs.setScanTotal(0);
            }
            List<ScanItem> items = new ArrayList<>();
            for (String bucketId : buckets) {
                items.addAll(listItemsInBucket(bucketId));
            }
            int total = items.size();
            prefs.setScanTotal(total);

            Set<String> existingUris = fresh ? new HashSet<>() : store.existingUris();
            Set<String> existingSignatures = fresh ? new HashSet<>() : store.existingSignatures();
            for (int i = 0; i < total; i++) {
                ScanItem item = items.get(i);
                int done = i + 1;
                boolean duplicateUri = existingUris.contains(item.uri.toString());
                boolean duplicateContent = existingSignatures.contains(item.signature);
                if (!duplicateUri && !duplicateContent) {
                    store.insert(new ImageStore.Record(item.uri.toString(),
                            item.uri.getLastPathSegment(), item.signature));
                    existingUris.add(item.uri.toString());
                    existingSignatures.add(item.signature);
                }
                if (done % Constants.SCAN_PROGRESS_SAVE_INTERVAL == 0 || done == total) {
                    prefs.setScanDone(done);
                }
                if (callback != null) {
                    callback.onProgress(done, total);
                }
            }
            prefs.setScanDone(total);
            result = store.count();
        } else {
            store.clearAll();
            prefs.setScanTotal(0);
            prefs.setScanDone(0);
            result = 0;
        }
        return result;
    }

    private static final class ScanItem {
        private final Uri uri;
        private final String signature;

        private ScanItem(Uri uri, String signature) {
            this.uri = uri;
            this.signature = signature;
        }
    }

    public int imageCount() {
        int result = ImageStore.with(context).count();
        return result;
    }

    public boolean recycle(Uri uri) {
        ImageStore.with(context).addToRecycle(uri.toString());
        String lastUri = prefs.getLastUri();
        if (uri.toString().equals(lastUri)) {
            prefs.setLastUri(null);
        }
        return true;
    }

    public List<Uri> listRecycled() {
        return ImageStore.with(context).listRecycled();
    }

    public List<Uri> listHistory() {
        return ImageStore.with(context).listHistory(Constants.HISTORY_LIMIT);
    }

    public int countHistory() {
        return Math.min(ImageStore.with(context).countHistory(), Constants.HISTORY_LIMIT);
    }

    public boolean isFavorite(Uri uri) {
        return ImageStore.with(context).isFavorite(uri.toString());
    }

    public void setFavorite(Uri uri, boolean favorite) {
        ImageStore.with(context).setFavorite(uri.toString(), favorite);
    }

    public boolean toggleFavorite(Uri uri) {
        boolean next = !isFavorite(uri);
        setFavorite(uri, next);
        return next;
    }

    public java.util.Set<String> favoriteUriSet() {
        return ImageStore.with(context).favoriteUriSet();
    }

    public List<Uri> listFavorites() {
        return ImageStore.with(context).listFavorites();
    }

    public int countFavorites() {
        return ImageStore.with(context).countFavorites();
    }

    public int clearFavorites() {
        return ImageStore.with(context).clearFavorites();
    }

    public int countRecycled() {
        return ImageStore.with(context).countRecycled();
    }

    public boolean restore(Uri uri) {
        ImageStore.with(context).removeFromRecycle(uri.toString());
        return true;
    }

    public IntentSender deleteRequest(List<Uri> uris) {
        IntentSender result = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            PendingIntent pending = MediaStore.createDeleteRequest(context.getContentResolver(), uris);
            result = pending.getIntentSender();
        }
        return result;
    }

    public boolean deleteForever(Uri uri) {
        boolean result;
        try {
            int rows = context.getContentResolver().delete(uri, null, null);
            result = rows > 0;
        } catch (Exception ignored) {
            result = false;
        }
        ImageStore.with(context).deleteByUri(uri.toString());
        return result;
    }

    public void removeFromDb(Uri uri) {
        ImageStore.with(context).deleteByUri(uri.toString());
    }

    private boolean copy(Uri from, Uri to) {
        boolean result = false;
        InputStream input = openStream(from);
        OutputStream output = openOutput(to);
        if (input != null && output != null) {
            try {
                byte[] buffer = new byte[Constants.COPY_BUFFER_SIZE];
                int read = input.read(buffer);
                while (read != -1) {
                    output.write(buffer, 0, read);
                    read = input.read(buffer);
                }
                output.flush();
                result = true;
            } catch (Exception ignored) {
                result = false;
            }
        }
        closeQuietly(input);
        closeQuietly(output);
        return result;
    }

    public boolean changeOnce() {
        boolean result = false;

        Bitmap readyBitmap = null;
        String readyUri = null;
        synchronized (PREFETCH_LOCK) {
            if (prefetchedBitmap != null && prefetchedUri != null) {
                readyBitmap = prefetchedBitmap;
                readyUri = prefetchedUri;
                prefetchedBitmap = null;
                prefetchedUri = null;
            }
        }

        if (readyBitmap != null) {
            boolean applied = apply(readyBitmap);
            if (applied) {
                prefs.setLastUri(readyUri);
                ImageStore.with(context).markUsed(Uri.parse(readyUri));
                prefs.incrementChangeCount();
                result = true;
            }
            readyBitmap.recycle();
        } else {
            Uri picked = pickNext();
            if (picked != null) {
                Bitmap bitmap = decode(picked);
                if (bitmap != null) {
                    Bitmap cropped = cropToScreen(bitmap);
                    boolean applied = apply(cropped);
                    if (applied) {
                        prefs.setLastUri(picked.toString());
                        ImageStore.with(context).markUsed(picked);
                        prefs.incrementChangeCount();
                        result = true;
                    }
                    if (cropped != bitmap) {
                        cropped.recycle();
                    }
                    bitmap.recycle();
                }
            }
        }

        if (result) {
            prefetchNext();
        }
        return result;
    }

    private Uri pickNext() {
        Uri result;
        if (prefs.getMode() == Constants.MODE_SEQUENTIAL) {
            result = ImageStore.with(context).nextSequential();
        } else {
            result = ImageStore.with(context).nextRandom();
        }
        return result;
    }

    private void prefetchNext() {
        Uri next = pickNext();
        if (next != null) {
            Bitmap bitmap = decode(next);
            if (bitmap != null) {
                Bitmap cropped = cropToScreen(bitmap);
                if (cropped != bitmap) {
                    bitmap.recycle();
                }
                synchronized (PREFETCH_LOCK) {
                    if (prefetchedBitmap != null) {
                        prefetchedBitmap.recycle();
                    }
                    prefetchedBitmap = cropped;
                    prefetchedUri = next.toString();
                }
            }
        }
    }

    public void warmUpPrefetch() {
        boolean needPrefetch;
        synchronized (PREFETCH_LOCK) {
            needPrefetch = prefetchedBitmap == null;
        }
        if (needPrefetch) {
            prefetchNext();
        }
    }

    public boolean applyUri(Uri uri) {
        boolean result = false;
        Bitmap bitmap = decode(uri);
        if (bitmap != null) {
            Bitmap cropped = cropToScreen(bitmap);
            boolean applied = apply(cropped);
            if (applied) {
                prefs.setLastUri(uri.toString());
                ImageStore.with(context).markUsed(uri);
                prefs.incrementChangeCount();
                result = true;
            }
            if (cropped != bitmap) {
                cropped.recycle();
            }
            bitmap.recycle();
        }
        return result;
    }

    public boolean download(Uri uri) {
        boolean result = false;
        String name = null;
        String type = context.getContentResolver().getType(uri);
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri,
                    new String[]{MediaStore.Images.Media.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
            }
        } catch (Exception ignored) {
            name = null;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        if (name == null) {
            name = Constants.DOWNLOAD_NAME_PREFIX + System.currentTimeMillis();
        }
        if (type == null) {
            type = Constants.DEFAULT_DOWNLOAD_MIME;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            result = downloadViaMediaStore(uri, name, type);
        } else {
            result = downloadViaFile(uri, name);
        }
        return result;
    }

    private boolean downloadViaMediaStore(Uri uri, String name, String type) {
        boolean result = false;
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, type);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri target = context.getContentResolver().insert(collection, values);
        if (target != null) {
            boolean copied = copy(uri, target);
            if (copied) {
                result = true;
            } else {
                context.getContentResolver().delete(target, null, null);
            }
        }
        return result;
    }

    private boolean downloadViaFile(Uri uri, String name) {
        boolean result = false;
        File downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (downloadDir.exists() || downloadDir.mkdirs()) {
            File target = new File(downloadDir, name);
            InputStream input = openStream(uri);
            OutputStream output = openFileOutput(target);
            if (input != null && output != null) {
                try {
                    byte[] buffer = new byte[Constants.COPY_BUFFER_SIZE];
                    int read = input.read(buffer);
                    while (read != -1) {
                        output.write(buffer, 0, read);
                        read = input.read(buffer);
                    }
                    output.flush();
                    result = true;
                } catch (Exception ignored) {
                    result = false;
                }
            }
            closeQuietly(input);
            closeQuietly(output);
        }
        return result;
    }

    private OutputStream openFileOutput(File file) {
        OutputStream result;
        try {
            result = new FileOutputStream(file);
        } catch (Exception ignored) {
            result = null;
        }
        return result;
    }

    private Bitmap decode(Uri uri) {
        Bitmap result = null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream boundsStream = openStream(uri);
        if (boundsStream != null) {
            BitmapFactory.decodeStream(boundsStream, null, bounds);
            closeQuietly(boundsStream);

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight);
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            InputStream decodeStream = openStream(uri);
            if (decodeStream != null) {
                result = BitmapFactory.decodeStream(decodeStream, null, options);
                closeQuietly(decodeStream);
            }
        }
        return result;
    }

    private int computeSampleSize(int width, int height) {
        int result = 1;
        int longest = Math.max(width, height);
        while (longest / result > Constants.BITMAP_MAX_DIMENSION) {
            result = result * 2;
        }
        return result;
    }

    private Bitmap cropToScreen(Bitmap source) {
        Bitmap result;
        WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics metrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(metrics);
        int screenWidth = metrics.widthPixels;
        int screenHeight = metrics.heightPixels;
        int srcWidth = source.getWidth();
        int srcHeight = source.getHeight();
        if (screenWidth <= 0 || screenHeight <= 0 || srcWidth <= 0 || srcHeight <= 0) {
            result = source;
        } else if (prefs.getCropMode() == Constants.CROP_FILL) {
            result = fillCrop(source, screenWidth, screenHeight, srcWidth, srcHeight);
        } else {
            result = fitCenter(source, screenWidth, screenHeight, srcWidth, srcHeight);
        }
        return result;
    }

    private Bitmap fillCrop(Bitmap source, int screenWidth, int screenHeight, int srcWidth, int srcHeight) {
        float screenRatio = (float) screenWidth / (float) screenHeight;
        float srcRatio = (float) srcWidth / (float) srcHeight;
        int cropWidth;
        int cropHeight;
        if (srcRatio > screenRatio) {
            cropHeight = srcHeight;
            cropWidth = Math.round(srcHeight * screenRatio);
        } else {
            cropWidth = srcWidth;
            cropHeight = Math.round(srcWidth / screenRatio);
        }
        int left = (srcWidth - cropWidth) / 2;
        int top = (srcHeight - cropHeight) / 2;
        Rect srcRect = new Rect(left, top, left + cropWidth, top + cropHeight);
        Rect dstRect = new Rect(0, 0, screenWidth, screenHeight);
        Bitmap result = Bitmap.createBitmap(screenWidth, screenHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.drawBitmap(source, srcRect, dstRect, null);
        return result;
    }

    private Bitmap fitCenter(Bitmap source, int screenWidth, int screenHeight, int srcWidth, int srcHeight) {
        float scale = Math.min((float) screenWidth / (float) srcWidth,
                (float) screenHeight / (float) srcHeight);
        int drawWidth = Math.round(srcWidth * scale);
        int drawHeight = Math.round(srcHeight * scale);
        int left = (screenWidth - drawWidth) / 2;
        int top = (screenHeight - drawHeight) / 2;
        Rect srcRect = new Rect(0, 0, srcWidth, srcHeight);
        Rect dstRect = new Rect(left, top, left + drawWidth, top + drawHeight);
        Bitmap result = Bitmap.createBitmap(screenWidth, screenHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.drawColor(android.graphics.Color.BLACK);
        canvas.drawBitmap(source, srcRect, dstRect, null);
        return result;
    }

    private boolean apply(Bitmap bitmap) {
        boolean result = false;
        WallpaperManager manager = WallpaperManager.getInstance(context);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                int both = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
                manager.setBitmap(bitmap, null, true, both);
            } else {
                manager.setBitmap(bitmap);
            }
            result = true;
        } catch (Exception ignored) {
            result = false;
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

    private OutputStream openOutput(Uri uri) {
        OutputStream result;
        try {
            result = context.getContentResolver().openOutputStream(uri);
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

    private void closeQuietly(OutputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception ignored) {
            }
        }
    }
}
