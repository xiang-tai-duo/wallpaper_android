/*
 * ImageStore.java
 *
 * SQLite-backed store for scanned images, history, favorites, and recycle state.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

public final class ImageStore extends SQLiteOpenHelper {

    public static final class Record {
        public final String uri;
        public final String path;
        public final String hash;

        public Record(String uri, String path, String hash) {
            this.uri = uri;
            this.path = path;
            this.hash = hash;
        }
    }

    private static ImageStore instance;
    private final Context appContext;

    private ImageStore(Context context) {
        super(context.getApplicationContext(), Constants.DB_NAME, null, Constants.DB_VERSION);
        this.appContext = context.getApplicationContext();
    }

    public static synchronized ImageStore with(Context context) {
        if (instance == null) {
            instance = new ImageStore(context);
        }
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + Constants.DB_TABLE_IMAGES + " ("
                + Constants.DB_COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + Constants.DB_COLUMN_URI + " TEXT NOT NULL UNIQUE, "
                + Constants.DB_COLUMN_PATH + " TEXT, "
                + Constants.DB_COLUMN_HASH + " TEXT, "
                + Constants.DB_COLUMN_SHOWN + " INTEGER NOT NULL DEFAULT 0, "
                + Constants.DB_COLUMN_RAND_KEY + " REAL NOT NULL DEFAULT 0, "
                + Constants.DB_COLUMN_STATE + " INTEGER NOT NULL DEFAULT 0, "
                + Constants.DB_COLUMN_USED_AT + " INTEGER NOT NULL DEFAULT 0, "
                + Constants.DB_COLUMN_FAVORITE + " INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX idx_state_rand ON " + Constants.DB_TABLE_IMAGES
                + " (" + Constants.DB_COLUMN_STATE + ", " + Constants.DB_COLUMN_SHOWN
                + ", " + Constants.DB_COLUMN_RAND_KEY + ")");
        db.execSQL("CREATE INDEX idx_hash ON " + Constants.DB_TABLE_IMAGES
                + " (" + Constants.DB_COLUMN_HASH + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 3 && newVersion >= 4) {
            db.execSQL("ALTER TABLE " + Constants.DB_TABLE_IMAGES
                    + " ADD COLUMN " + Constants.DB_COLUMN_FAVORITE + " INTEGER NOT NULL DEFAULT 0");
        } else {
            db.execSQL("DROP TABLE IF EXISTS " + Constants.DB_TABLE_IMAGES);
            onCreate(db);
        }
    }

    private SQLiteDatabase safeWritable() {
        SQLiteDatabase db;
        try {
            db = getWritableDatabase();
        } catch (SQLiteException e) {
            recoverCorruptDatabase();
            db = getWritableDatabase();
        }
        return db;
    }

    private SQLiteDatabase safeReadable() {
        SQLiteDatabase db;
        try {
            db = getReadableDatabase();
        } catch (SQLiteException e) {
            recoverCorruptDatabase();
            db = getReadableDatabase();
        }
        return db;
    }

    private synchronized void recoverCorruptDatabase() {
        close();
        appContext.deleteDatabase(Constants.DB_NAME);
    }

    public boolean isHealthy() {
        boolean result = false;
        try {
            SQLiteDatabase db = getReadableDatabase();
            Cursor cursor = db.rawQuery("PRAGMA integrity_check", null);
            if (cursor != null) {
                if (cursor.moveToFirst()) {
                    String status = cursor.getString(0);
                    result = "ok".equalsIgnoreCase(status);
                }
                cursor.close();
            }
        } catch (SQLiteException e) {
            result = false;
        }
        return result;
    }

    public void clearAll() {
        SQLiteDatabase db = safeWritable();
        db.delete(Constants.DB_TABLE_IMAGES, null, null);
    }

    public void insert(Record record) {
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_URI, record.uri);
        values.put(Constants.DB_COLUMN_PATH, record.path);
        values.put(Constants.DB_COLUMN_HASH, record.hash);
        values.put(Constants.DB_COLUMN_SHOWN, 0);
        values.put(Constants.DB_COLUMN_RAND_KEY, Math.random());
        values.put(Constants.DB_COLUMN_STATE, Constants.STATE_VALID);
        db.insertWithOnConflict(Constants.DB_TABLE_IMAGES, null, values,
                SQLiteDatabase.CONFLICT_IGNORE);
    }

    public java.util.Set<String> existingUris() {
        java.util.Set<String> result = new java.util.HashSet<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    public java.util.Set<String> existingSignatures() {
        java.util.Set<String> result = new java.util.HashSet<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_HASH
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_HASH + " IS NOT NULL", null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    public int dedupe() {
        int removed = 0;
        SQLiteDatabase db = safeWritable();
        db.beginTransaction();
        try {
            Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_HASH
                    + " FROM " + Constants.DB_TABLE_IMAGES
                    + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                    + " AND " + Constants.DB_COLUMN_HASH + " IS NOT NULL"
                    + " GROUP BY " + Constants.DB_COLUMN_HASH
                    + " HAVING COUNT(*) > 1", null);
            List<String> dupHashes = new ArrayList<>();
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    dupHashes.add(cursor.getString(0));
                }
                cursor.close();
            }
            for (String hash : dupHashes) {
                Cursor keepCursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_ID
                        + " FROM " + Constants.DB_TABLE_IMAGES
                        + " WHERE " + Constants.DB_COLUMN_HASH + "=?"
                        + " AND " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                        + " ORDER BY RANDOM() LIMIT 1", new String[]{hash});
                long keepId = -1;
                if (keepCursor != null) {
                    if (keepCursor.moveToFirst()) {
                        keepId = keepCursor.getLong(0);
                    }
                    keepCursor.close();
                }
                if (keepId >= 0) {
                    ContentValues values = new ContentValues();
                    values.put(Constants.DB_COLUMN_STATE, Constants.STATE_DEDUP_REMOVED);
                    removed += db.update(Constants.DB_TABLE_IMAGES, values,
                            Constants.DB_COLUMN_HASH + "=? AND "
                                    + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                                    + " AND " + Constants.DB_COLUMN_ID + "<>?",
                            new String[]{hash, String.valueOf(keepId)});
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return removed;
    }

    public void setState(String uri, int state) {
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_STATE, state);
        db.update(Constants.DB_TABLE_IMAGES, values,
                Constants.DB_COLUMN_URI + "=?", new String[]{uri});
    }

    public void deleteByUri(String uri) {
        SQLiteDatabase db = safeWritable();
        db.delete(Constants.DB_TABLE_IMAGES, Constants.DB_COLUMN_URI + "=?", new String[]{uri});
    }

    public int countByState(int state) {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + state, null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0);
            }
            cursor.close();
        }
        return result;
    }

    public List<Uri> listUrisByState(int state) {
        List<Uri> result = new ArrayList<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + state
                + " ORDER BY " + Constants.DB_COLUMN_ID + " DESC", null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(Uri.parse(cursor.getString(0)));
            }
            cursor.close();
        }
        return result;
    }

    public int count() {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID, null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0);
            }
            cursor.close();
        }
        return result;
    }

    public List<Uri> listValidUris() {
        List<Uri> result = new ArrayList<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                + " ORDER BY " + Constants.DB_COLUMN_URI, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(Uri.parse(cursor.getString(0)));
            }
            cursor.close();
        }
        return result;
    }

    public Uri nextRandom() {
        Uri result = pickUnshown();
        if (result == null) {
            resetRound();
            result = pickUnshown();
        }
        if (result != null) {
            markShown(result);
        }
        return result;
    }

    public Uri nextSequential() {
        Uri result = pickFirstUnshownOrdered();
        if (result == null) {
            resetShownOnly();
            result = pickFirstUnshownOrdered();
        }
        if (result != null) {
            markShown(result);
        }
        return result;
    }

    private Uri pickUnshown() {
        Uri result = null;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_SHOWN + "=0"
                + " AND " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                + " ORDER BY " + Constants.DB_COLUMN_RAND_KEY + " LIMIT 1", null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = Uri.parse(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    private Uri pickFirstUnshownOrdered() {
        Uri result = null;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_SHOWN + "=0"
                + " AND " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                + " ORDER BY " + Constants.DB_COLUMN_URI + " LIMIT 1", null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = Uri.parse(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    private void resetRound() {
        SQLiteDatabase db = safeWritable();
        db.execSQL("UPDATE " + Constants.DB_TABLE_IMAGES
                + " SET " + Constants.DB_COLUMN_SHOWN + "=0, "
                + Constants.DB_COLUMN_RAND_KEY + "=ABS(RANDOM()) / 9223372036854775807.0"
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID);
    }

    private void resetShownOnly() {
        SQLiteDatabase db = safeWritable();
        db.execSQL("UPDATE " + Constants.DB_TABLE_IMAGES + " SET " + Constants.DB_COLUMN_SHOWN + "=0"
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID);
    }

    private void markShown(Uri uri) {
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_SHOWN, 1);
        db.update(Constants.DB_TABLE_IMAGES, values,
                Constants.DB_COLUMN_URI + "=?", new String[]{uri.toString()});
    }

    public void markUsed(Uri uri) {
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_USED_AT, System.currentTimeMillis());
        db.update(Constants.DB_TABLE_IMAGES, values,
                Constants.DB_COLUMN_URI + "=?", new String[]{uri.toString()});
    }

    public List<Uri> listHistory(int limit) {
        List<Uri> result = new ArrayList<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                + " AND " + Constants.DB_COLUMN_USED_AT + ">0"
                + " ORDER BY " + Constants.DB_COLUMN_USED_AT + " DESC LIMIT " + limit, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(Uri.parse(cursor.getString(0)));
            }
            cursor.close();
        }
        return result;
    }

    public boolean isFavorite(String uri) {
        boolean result = false;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_FAVORITE
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_URI + "=?", new String[]{uri});
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0) == 1;
            }
            cursor.close();
        }
        return result;
    }

    public void setFavorite(String uri, boolean favorite) {
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_FAVORITE, favorite ? 1 : 0);
        db.update(Constants.DB_TABLE_IMAGES, values,
                Constants.DB_COLUMN_URI + "=?", new String[]{uri});
    }

    public java.util.Set<String> favoriteUriSet() {
        java.util.Set<String> result = new java.util.HashSet<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_FAVORITE + "=1", null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    public List<Uri> listFavorites() {
        List<Uri> result = new ArrayList<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_FAVORITE + "=1"
                + " AND " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                + " ORDER BY " + Constants.DB_COLUMN_ID + " DESC", null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(Uri.parse(cursor.getString(0)));
            }
            cursor.close();
        }
        return result;
    }

    public int countFavorites() {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_FAVORITE + "=1"
                + " AND " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID, null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0);
            }
            cursor.close();
        }
        return result;
    }

    public int countHistory() {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.DB_TABLE_IMAGES
                + " WHERE " + Constants.DB_COLUMN_STATE + "=" + Constants.STATE_VALID
                + " AND " + Constants.DB_COLUMN_USED_AT + ">0", null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0);
            }
            cursor.close();
        }
        return result;
    }
}
