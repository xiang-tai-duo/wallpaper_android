/*
 * DatabasePath.java
 *
 * Resolves the on-disk location of images.db. New installs place the
 * database under the public Documents directory so the data survives
 * uninstalls; on any failure we fall back to the app's internal storage.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-08-05
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import java.io.File;

final class DatabasePath {

    private static final String TAG = "DatabasePath";

    private DatabasePath() {
    }

    static File resolve(Context context) {
        File external = externalDbFile(context);
        if (external != null) {
            return external;
        }
        return context.getDatabasePath(Constants.DB_NAME);
    }

    static File ensureDir(Context context) {
        File external = externalDir(context);
        if (external != null) {
            if (!external.exists() && !external.mkdirs()) {
                Log.w(TAG, "Failed to create external db dir: " + external);
                return context.getDatabasePath(Constants.DB_NAME).getParentFile();
            }
            return external;
        }
        File internal = context.getDatabasePath(Constants.DB_NAME).getParentFile();
        if (internal != null && !internal.exists()) {
            internal.mkdirs();
        }
        return internal;
    }

    static File migrationFlagFile(Context context) {
        File dir = externalDir(context);
        if (dir == null) {
            return null;
        }
        return new File(dir, Constants.DB_MIGRATION_FLAG);
    }

    private static File externalDir(Context context) {
        File base = publicDocumentsDir();
        if (base == null) {
            return null;
        }
        File dir = new File(base, Constants.DB_EXTERNAL_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        return dir;
    }

    private static File externalDbFile(Context context) {
        File dir = externalDir(context);
        if (dir == null) {
            return null;
        }
        return new File(dir, Constants.DB_NAME);
    }

    private static File publicDocumentsDir() {
        @SuppressWarnings("deprecation")
        File documents = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOCUMENTS);
        if (documents == null) {
            Log.w(TAG, "getExternalStoragePublicDirectory returned null");
            return null;
        }
        Log.i(TAG, "Raw public Documents path: " + documents.getAbsolutePath()
                + " exists=" + documents.exists());
        String abs = documents.getAbsolutePath();
        if (abs.endsWith("/Documents/Documents")) {
            documents = new File(abs.substring(0, abs.length() - "/Documents".length()));
            Log.i(TAG, "Detected MIUI double-Documents; resolved to " + documents);
        }
        if (!documents.exists() && !documents.mkdirs()) {
            Log.w(TAG, "Failed to create " + documents);
            return null;
        }
        return documents;
    }

    static boolean isExternalStorageWritable() {
        return Environment.getExternalStorageState().equals(Environment.MEDIA_MOUNTED);
    }

    @SuppressWarnings("unused")
    static int apiLevel() {
        return Build.VERSION.SDK_INT;
    }
}
