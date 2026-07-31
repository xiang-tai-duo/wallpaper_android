/*
 * ImageStore.java
 *
 * SQLite-backed store for scanned images, history, favorites, and recycle
 * state. The scanned image index lives in the `images` table; user-level
 * bookkeeping is split into dedicated `favorites` and `recycle_bin` tables
 * so reloads never wipe the user's marked items.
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
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    private static final String TAG = "ImageStore";

    private static ImageStore instance;
    private final Context appContext;

    private ImageStore(Context context) {
        super(safeAppContext(context),
                DatabasePath.resolve(context).getAbsolutePath(),
                null,
                Constants.DB_SCHEMA_VERSION);
        this.appContext = safeAppContext(context);
    }

    private static Context safeAppContext(Context context) {
        if (context == null) return null;
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    public static synchronized ImageStore with(Context context) {
        if (instance == null) {
            DatabasePath.ensureDir(context);
            copyInternalDatabaseIfPresent(context);
            if (!isSchemaCompatible(context)) {
                resetDatabaseFile(context);
            }
            instance = new ImageStore(context);
        }
        return instance;
    }

    private static boolean isSchemaCompatible(Context context) {
        int current = readSchemaVersionFromFile(context);
        return current == Constants.DB_SCHEMA_VERSION;
    }

    private static void resetDatabaseFile(Context context) {
        File dbFile = DatabasePath.resolve(context);
        if (dbFile != null && dbFile.exists() && !dbFile.delete()) {
            Log.w(TAG, "Failed to delete incompatible database: " + dbFile);
        }
        File[] siblings = dbFile != null && dbFile.getParentFile() != null
                ? dbFile.getParentFile().listFiles() : null;
        if (siblings != null) {
            for (File s : siblings) {
                if (s.getName().startsWith(Constants.DB_NAME)) {
                    // ignore failures; the main file already gone
                    // noinspection ResultOfMethodCallIgnored
                    s.delete();
                }
            }
        }
    }

    private static SQLiteDatabase safeOpen(Context context, boolean writable) {
        if (context == null) {
            throw new SQLiteException("No context; cannot open database");
        }
        ImageStore store = with(context);
        try {
            return writable ? store.getWritableDatabase() : store.getReadableDatabase();
        } catch (SQLiteException e) {
            store.recoverCorruptDatabase();
            return writable ? store.getWritableDatabase() : store.getReadableDatabase();
        }
    }

    private static void copyInternalDatabaseIfPresent(Context context) {
        File external = DatabasePath.resolve(context);
        File legacy = context.getDatabasePath(Constants.DB_NAME);
        if (external.equals(legacy) || external.exists() || !legacy.exists()) {
            return;
        }
        try (InputStream in = new FileInputStream(legacy);
             OutputStream out = new FileOutputStream(external)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            Log.i(TAG, "Migrated legacy internal database to " + external);
        } catch (IOException e) {
            Log.w(TAG, "Failed to migrate legacy internal database", e);
            return;
        }
        if (!legacy.delete()) {
            File[] siblings = legacy.getParentFile().listFiles();
            if (siblings != null) {
                for (File s : siblings) {
                    if (s.getName().startsWith(Constants.DB_NAME)) {
                        s.delete();
                    }
                }
            }
        }
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("PRAGMA user_version = " + Constants.DB_SCHEMA_VERSION);
        createImagesSchema(db);
        createKvSchema(db);
        createFavoritesSchema(db);
        createRecycleSchema(db);
    }

    private void createImagesSchema(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + Constants.DB_TABLE_IMAGES + " ("
                + Constants.DB_COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + Constants.DB_COLUMN_URI + " TEXT NOT NULL UNIQUE, "
                + Constants.DB_COLUMN_PATH + " TEXT, "
                + Constants.DB_COLUMN_HASH + " TEXT, "
                + Constants.DB_COLUMN_SHOWN + " INTEGER NOT NULL DEFAULT 0, "
                + Constants.DB_COLUMN_RAND_KEY + " REAL NOT NULL DEFAULT 0, "
                + Constants.DB_COLUMN_USED_AT + " INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX idx_rand ON " + Constants.DB_TABLE_IMAGES
                + " (" + Constants.DB_COLUMN_SHOWN
                + ", " + Constants.DB_COLUMN_RAND_KEY + ")");
        db.execSQL("CREATE INDEX idx_hash ON " + Constants.DB_TABLE_IMAGES
                + " (" + Constants.DB_COLUMN_HASH + ")");
    }

    private void createKvSchema(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + Constants.DB_TABLE_KV + " ("
                + Constants.DB_COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + Constants.DB_COLUMN_KV_KEY + " TEXT NOT NULL UNIQUE, "
                + Constants.DB_COLUMN_KV_VALUE + " TEXT)");
        db.execSQL("CREATE INDEX idx_kv_key ON " + Constants.DB_TABLE_KV
                + " (" + Constants.DB_COLUMN_KV_KEY + ")");
    }

    private void createFavoritesSchema(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + Constants.DB_TABLE_FAVORITES + " ("
                + Constants.DB_COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + Constants.DB_COLUMN_URI + " TEXT NOT NULL UNIQUE, "
                + Constants.DB_COLUMN_ADDED_AT + " INTEGER NOT NULL DEFAULT 0)");
    }

    private void createRecycleSchema(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + Constants.DB_TABLE_RECYCLE + " ("
                + Constants.DB_COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + Constants.DB_COLUMN_URI + " TEXT NOT NULL UNIQUE, "
                + Constants.DB_COLUMN_ADDED_AT + " INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX idx_recycle_added ON " + Constants.DB_TABLE_RECYCLE
                + " (" + Constants.DB_COLUMN_ADDED_AT + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // No compatibility migration is performed. The caller is expected
        // to drop the database file before opening the helper when the
        // stored schema version does not match the current build.
        throw new SQLiteException("Unsupported DB upgrade from " + oldVersion
                + " to " + newVersion + "; caller must reset the database");
    }

    @Override
    public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new SQLiteException("Unsupported DB downgrade from " + oldVersion
                + " to " + newVersion + "; caller must reset the database");
    }

    private static boolean tableExists(SQLiteDatabase db, String name) {
        Cursor c = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                new String[]{name});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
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
        File dbFile = DatabasePath.resolve(appContext);
        if (dbFile != null && dbFile.exists()) {
            dbFile.delete();
        }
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
        db.insertWithOnConflict(Constants.DB_TABLE_IMAGES, null, values,
                SQLiteDatabase.CONFLICT_IGNORE);
    }

    public Set<String> existingUris() {
        Set<String> result = new HashSet<>();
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

    public Set<String> existingSignatures() {
        Set<String> result = new HashSet<>();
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
                    + " WHERE " + Constants.DB_COLUMN_HASH + " IS NOT NULL"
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
                        + " ORDER BY RANDOM() LIMIT 1", new String[]{hash});
                long keepId = -1;
                if (keepCursor != null) {
                    if (keepCursor.moveToFirst()) {
                        keepId = keepCursor.getLong(0);
                    }
                    keepCursor.close();
                }
                if (keepId >= 0) {
                    Set<String> removedUris = new HashSet<>();
                    Cursor keepUris = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                            + " FROM " + Constants.DB_TABLE_IMAGES
                            + " WHERE " + Constants.DB_COLUMN_HASH + "=?"
                            + " AND " + Constants.DB_COLUMN_ID + "<>?",
                            new String[]{hash, String.valueOf(keepId)});
                    if (keepUris != null) {
                        while (keepUris.moveToNext()) {
                            removedUris.add(keepUris.getString(0));
                        }
                        keepUris.close();
                    }
                    removed += db.delete(Constants.DB_TABLE_IMAGES,
                            Constants.DB_COLUMN_HASH + "=? AND "
                                    + Constants.DB_COLUMN_ID + "<>?",
                            new String[]{hash, String.valueOf(keepId)});
                    removeUrisFromMarkedTables(db, removedUris);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return removed;
    }

    public void deleteByUri(String uri) {
        SQLiteDatabase db = safeWritable();
        db.beginTransaction();
        try {
            db.delete(Constants.DB_TABLE_IMAGES, Constants.DB_COLUMN_URI + "=?",
                    new String[]{uri});
            db.delete(Constants.DB_TABLE_FAVORITES, Constants.DB_COLUMN_URI + "=?",
                    new String[]{uri});
            db.delete(Constants.DB_TABLE_RECYCLE, Constants.DB_COLUMN_URI + "=?",
                    new String[]{uri});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public int count() {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.DB_TABLE_IMAGES
                + " i WHERE NOT EXISTS (SELECT 1 FROM " + Constants.DB_TABLE_RECYCLE
                + " r WHERE r." + Constants.DB_COLUMN_URI + "=i." + Constants.DB_COLUMN_URI + ")", null);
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
        Cursor cursor = db.rawQuery("SELECT i." + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES + " i"
                + " WHERE NOT EXISTS (SELECT 1 FROM " + Constants.DB_TABLE_RECYCLE
                + " r WHERE r." + Constants.DB_COLUMN_URI + "=i." + Constants.DB_COLUMN_URI + ")"
                + " ORDER BY i." + Constants.DB_COLUMN_URI, null);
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
        Cursor cursor = db.rawQuery("SELECT i." + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES + " i"
                + " WHERE i." + Constants.DB_COLUMN_SHOWN + "=0"
                + " AND NOT EXISTS (SELECT 1 FROM " + Constants.DB_TABLE_RECYCLE
                + " r WHERE r." + Constants.DB_COLUMN_URI + "=i." + Constants.DB_COLUMN_URI + ")"
                + " ORDER BY i." + Constants.DB_COLUMN_RAND_KEY + " LIMIT 1", null);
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
        Cursor cursor = db.rawQuery("SELECT i." + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES + " i"
                + " WHERE i." + Constants.DB_COLUMN_SHOWN + "=0"
                + " AND NOT EXISTS (SELECT 1 FROM " + Constants.DB_TABLE_RECYCLE
                + " r WHERE r." + Constants.DB_COLUMN_URI + "=i." + Constants.DB_COLUMN_URI + ")"
                + " ORDER BY i." + Constants.DB_COLUMN_URI + " LIMIT 1", null);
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
                + Constants.DB_COLUMN_RAND_KEY + "=ABS(RANDOM()) / 9223372036854775807.0");
    }

    private void resetShownOnly() {
        SQLiteDatabase db = safeWritable();
        db.execSQL("UPDATE " + Constants.DB_TABLE_IMAGES + " SET " + Constants.DB_COLUMN_SHOWN + "=0");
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
        Cursor cursor = db.rawQuery("SELECT i." + Constants.DB_COLUMN_URI
                + " FROM " + Constants.DB_TABLE_IMAGES + " i"
                + " WHERE i." + Constants.DB_COLUMN_USED_AT + ">0"
                + " AND NOT EXISTS (SELECT 1 FROM " + Constants.DB_TABLE_RECYCLE
                + " r WHERE r." + Constants.DB_COLUMN_URI + "=i." + Constants.DB_COLUMN_URI + ")"
                + " ORDER BY i." + Constants.DB_COLUMN_USED_AT + " DESC LIMIT " + limit, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(Uri.parse(cursor.getString(0)));
            }
            cursor.close();
        }
        return result;
    }

    public int countHistory() {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.DB_TABLE_IMAGES
                + " i WHERE i." + Constants.DB_COLUMN_USED_AT + ">0"
                + " AND NOT EXISTS (SELECT 1 FROM " + Constants.DB_TABLE_RECYCLE
                + " r WHERE r." + Constants.DB_COLUMN_URI + "=i." + Constants.DB_COLUMN_URI + ")", null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0);
            }
            cursor.close();
        }
        return result;
    }

    // ----- Favorites -----

    public boolean isFavorite(String uri) {
        return uri != null && containsUri(Constants.DB_TABLE_FAVORITES, uri);
    }

    public void setFavorite(String uri, boolean favorite) {
        if (uri == null) return;
        SQLiteDatabase db = safeWritable();
        if (favorite) {
            ContentValues values = new ContentValues();
            values.put(Constants.DB_COLUMN_URI, uri);
            values.put(Constants.DB_COLUMN_ADDED_AT, System.currentTimeMillis());
            db.insertWithOnConflict(Constants.DB_TABLE_FAVORITES, null, values,
                    SQLiteDatabase.CONFLICT_REPLACE);
        } else {
            db.delete(Constants.DB_TABLE_FAVORITES, Constants.DB_COLUMN_URI + "=?",
                    new String[]{uri});
        }
    }

    public Set<String> favoriteUriSet() {
        return uriSetFromTable(Constants.DB_TABLE_FAVORITES);
    }

    public List<Uri> listFavorites() {
        return listUrisFromTable(Constants.DB_TABLE_FAVORITES, Constants.DB_COLUMN_ADDED_AT + " DESC");
    }

    public int countFavorites() {
        return countFromTable(Constants.DB_TABLE_FAVORITES);
    }

    public int clearFavorites() {
        SQLiteDatabase db = safeWritable();
        int removed = db.delete(Constants.DB_TABLE_FAVORITES, null, null);
        return removed;
    }

    // ----- Recycle bin -----

    public void addToRecycle(String uri) {
        if (uri == null) return;
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_URI, uri);
        values.put(Constants.DB_COLUMN_ADDED_AT, System.currentTimeMillis());
        db.insertWithOnConflict(Constants.DB_TABLE_RECYCLE, null, values,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void removeFromRecycle(String uri) {
        if (uri == null) return;
        SQLiteDatabase db = safeWritable();
        db.delete(Constants.DB_TABLE_RECYCLE, Constants.DB_COLUMN_URI + "=?",
                new String[]{uri});
    }

    public boolean isRecycled(String uri) {
        return uri != null && containsUri(Constants.DB_TABLE_RECYCLE, uri);
    }

    public List<Uri> listRecycled() {
        return listUrisFromTable(Constants.DB_TABLE_RECYCLE, Constants.DB_COLUMN_ADDED_AT + " DESC");
    }

    public int countRecycled() {
        return countFromTable(Constants.DB_TABLE_RECYCLE);
    }

    public int clearRecycle() {
        SQLiteDatabase db = safeWritable();
        int removed = db.delete(Constants.DB_TABLE_RECYCLE, null, null);
        return removed;
    }

    // ----- KV table (used by Prefs / KvStore) -----

    public String getKv(String key) {
        if (key == null) return null;
        String value = null;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_KV_VALUE
                + " FROM " + Constants.DB_TABLE_KV
                + " WHERE " + Constants.DB_COLUMN_KV_KEY + "=?",
                new String[]{key});
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                value = cursor.isNull(0) ? null : cursor.getString(0);
            }
            cursor.close();
        }
        return value;
    }

    public void putKv(String key, String value) {
        if (key == null) return;
        SQLiteDatabase db = safeWritable();
        ContentValues values = new ContentValues();
        values.put(Constants.DB_COLUMN_KV_KEY, key);
        values.put(Constants.DB_COLUMN_KV_VALUE, value);
        db.insertWithOnConflict(Constants.DB_TABLE_KV, null, values,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void removeKv(String key) {
        if (key == null) return;
        SQLiteDatabase db = safeWritable();
        db.delete(Constants.DB_TABLE_KV,
                Constants.DB_COLUMN_KV_KEY + "=?",
                new String[]{key});
    }

    // ----- Helpers -----

    private boolean containsUri(String table, String uri) {
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT 1 FROM " + table
                + " WHERE " + Constants.DB_COLUMN_URI + "=? LIMIT 1",
                new String[]{uri});
        boolean result = false;
        if (cursor != null) {
            result = cursor.moveToFirst();
            cursor.close();
        }
        return result;
    }

    private Set<String> uriSetFromTable(String table) {
        Set<String> result = new HashSet<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + table, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    private List<Uri> listUrisFromTable(String table, String orderBy) {
        List<Uri> result = new ArrayList<>();
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT " + Constants.DB_COLUMN_URI
                + " FROM " + table + " ORDER BY " + orderBy, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                result.add(Uri.parse(cursor.getString(0)));
            }
            cursor.close();
        }
        return result;
    }

    private int countFromTable(String table) {
        int result = 0;
        SQLiteDatabase db = safeReadable();
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + table, null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                result = cursor.getInt(0);
            }
            cursor.close();
        }
        return result;
    }

    private void removeUrisFromMarkedTables(SQLiteDatabase db, Set<String> uris) {
        if (uris == null || uris.isEmpty()) return;
        for (String uri : uris) {
            db.delete(Constants.DB_TABLE_FAVORITES, Constants.DB_COLUMN_URI + "=?",
                    new String[]{uri});
            db.delete(Constants.DB_TABLE_RECYCLE, Constants.DB_COLUMN_URI + "=?",
                    new String[]{uri});
        }
    }

    public static int readSchemaVersionFromFile(Context context) {
        File dbFile = DatabasePath.resolve(context);
        if (dbFile == null || !dbFile.exists()) {
            return 0;
        }
        android.database.sqlite.SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = android.database.sqlite.SQLiteDatabase.openDatabase(
                    dbFile.getAbsolutePath(),
                    null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READONLY);
            c = db.rawQuery("PRAGMA user_version", null);
            if (c != null && c.moveToFirst()) {
                return c.getInt(0);
            }
            return 0;
        } catch (android.database.sqlite.SQLiteException e) {
            return 0;
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
    }
}
