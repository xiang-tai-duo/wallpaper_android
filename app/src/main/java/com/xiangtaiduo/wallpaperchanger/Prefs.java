/*
 * Prefs.java
 *
 * Typed wrapper around persisted user settings.
 *
 * Backed by the kv table inside images.db (via KvStore) so settings live
 * in the same external Documents directory as the database and survive
 * an uninstall. The first time this class is used on a build that
 * previously wrote to SharedPreferences, the legacy XML file is
 * migrated into the kv table and then removed.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;

import java.util.ArrayList;
import java.util.List;

public final class Prefs {

    private static final String TAG = "Prefs";
    private static final String MIGRATED_KEY = "_migrated_from_shared_preferences";

    private final SharedPreferences legacy;
    private final KvStore kv;

    private Prefs(Context context) {
        this.legacy = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        this.kv = new KvStore(context, "prefs");
        migrateFromLegacyIfNeeded();
    }

    public static Prefs with(Context context) {
        return new Prefs(context);
    }

    private void migrateFromLegacyIfNeeded() {
        if (kv.getBoolean(MIGRATED_KEY, false)) {
            return;
        }
        if (legacy.getAll().isEmpty()) {
            kv.putBoolean(MIGRATED_KEY, true);
            return;
        }
        Log.i(TAG, "Migrating SharedPreferences into kv table");
        for (String key : legacy.getAll().keySet()) {
            Object value = legacy.getAll().get(key);
            if (value == null) {
                continue;
            }
            if (value instanceof String) {
                kv.putString(key, (String) value);
            } else if (value instanceof Integer) {
                kv.putInt(key, (Integer) value);
            } else if (value instanceof Long) {
                kv.putLong(key, (Long) value);
            } else if (value instanceof Boolean) {
                kv.putBoolean(key, (Boolean) value);
            } else if (value instanceof Float) {
                kv.putString(key, ((Float) value).toString());
            } else {
                kv.putString(key, value.toString());
            }
        }
        kv.putBoolean(MIGRATED_KEY, true);
        legacy.edit().clear().apply();
    }

    private String getString(String key, String def) {
        String v = kv.getString(key, null);
        if (v != null) return v;
        return legacy.getString(key, def);
    }

    private void putString(String key, String value) {
        kv.putString(key, value);
    }

    private int getInt(String key, int def) {
        if (kv.getString(key, null) != null) {
            return kv.getInt(key, def);
        }
        return legacy.getInt(key, def);
    }

    private void putInt(String key, int value) {
        kv.putInt(key, value);
    }

    private boolean getBoolean(String key, boolean def) {
        if (kv.getString(key, null) != null) {
            return kv.getBoolean(key, def);
        }
        return legacy.getBoolean(key, def);
    }

    private void putBoolean(String key, boolean value) {
        kv.putBoolean(key, value);
    }

    public List<MediaFolder> getFolders() {
        List<MediaFolder> result = new ArrayList<>();
        String stored = getString(Constants.PREFS_KEY_FOLDERS, null);
        if (stored != null && !stored.isEmpty()) {
            String[] records = stored.split(Constants.FOLDER_RECORD_SEPARATOR, -1);
            for (String record : records) {
                if (!record.isEmpty()) {
                    String[] fields = record.split(Constants.FOLDER_FIELD_SEPARATOR, -1);
                    if (fields.length >= 2) {
                        result.add(new MediaFolder(fields[0], fields[1], 0, null));
                    }
                }
            }
        }
        return result;
    }

    public void setFolders(List<MediaFolder> folders) {
        StringBuilder builder = new StringBuilder();
        for (MediaFolder folder : folders) {
            if (builder.length() > 0) {
                builder.append(Constants.FOLDER_RECORD_SEPARATOR);
            }
            builder.append(folder.bucketId)
                    .append(Constants.FOLDER_FIELD_SEPARATOR)
                    .append(folder.name);
        }
        putString(Constants.PREFS_KEY_FOLDERS, builder.toString());
    }

    public List<String> getBucketIds() {
        List<String> result = new ArrayList<>();
        for (MediaFolder folder : getFolders()) {
            result.add(folder.bucketId);
        }
        return result;
    }

    public List<String> getBucketNames() {
        List<String> result = new ArrayList<>();
        for (MediaFolder folder : getFolders()) {
            result.add(folder.name);
        }
        return result;
    }

    public boolean hasBuckets() {
        return !getFolders().isEmpty();
    }

    public void clearBuckets() {
        kv.remove(Constants.PREFS_KEY_FOLDERS);
        legacy.edit().remove(Constants.PREFS_KEY_FOLDERS).apply();
    }

    public String getLastUri() {
        return getString(Constants.PREFS_KEY_LAST_URI, null);
    }

    public void setLastUri(String uri) {
        putString(Constants.PREFS_KEY_LAST_URI, uri);
    }

    public boolean isAutoEnabled() {
        return getBoolean(Constants.PREFS_KEY_AUTO_ENABLED, false);
    }

    public boolean isInitialized() {
        return getBoolean(Constants.PREFS_KEY_INITIALIZED, false);
    }

    public void setInitialized(boolean initialized) {
        putBoolean(Constants.PREFS_KEY_INITIALIZED, initialized);
    }

    public boolean isPrivacyAccepted() {
        return getBoolean(Constants.PREFS_KEY_PRIVACY_ACCEPTED, false);
    }

    public void setPrivacyAccepted(boolean accepted) {
        putBoolean(Constants.PREFS_KEY_PRIVACY_ACCEPTED, accepted);
    }

    public boolean isAutostartTipShown() {
        return getBoolean(Constants.PREFS_KEY_AUTOSTART_TIP_SHOWN, false);
    }

    public void setAutostartTipShown(boolean shown) {
        putBoolean(Constants.PREFS_KEY_AUTOSTART_TIP_SHOWN, shown);
    }

    public int getThemeMode() {
        return getInt(Constants.PREFS_KEY_THEME_MODE,
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }

    public void setThemeMode(int mode) {
        putInt(Constants.PREFS_KEY_THEME_MODE, mode);
    }

    public String getLanguage() {
        return getString(Constants.PREFS_KEY_LANGUAGE, Constants.LANGUAGE_SYSTEM);
    }

    public void setLanguage(String language) {
        putString(Constants.PREFS_KEY_LANGUAGE, language);
    }

    public int getChangeCount() {
        return getInt(Constants.PREFS_KEY_CHANGE_COUNT, 0);
    }

    public void incrementChangeCount() {
        putInt(Constants.PREFS_KEY_CHANGE_COUNT, getChangeCount() + 1);
    }

    public int getMode() {
        return getInt(Constants.PREFS_KEY_MODE, Constants.MODE_RANDOM);
    }

    public void setMode(int mode) {
        putInt(Constants.PREFS_KEY_MODE, mode);
    }

    public int getFreqMode() {
        return getInt(Constants.PREFS_KEY_FREQ_MODE, Constants.FREQ_ON_UNLOCK);
    }

    public void setFreqMode(int mode) {
        putInt(Constants.PREFS_KEY_FREQ_MODE, mode);
    }

    public int getIntervalMinutes() {
        int value = getInt(Constants.PREFS_KEY_INTERVAL_MINUTES,
                Constants.INTERVAL_DEFAULT_MINUTES);
        if (value < Constants.INTERVAL_MIN_MINUTES) {
            value = Constants.INTERVAL_MIN_MINUTES;
        } else if (value > Constants.INTERVAL_MAX_MINUTES) {
            value = Constants.INTERVAL_MAX_MINUTES;
        }
        return value;
    }

    public void setIntervalMinutes(int minutes) {
        int value = minutes;
        if (value < Constants.INTERVAL_MIN_MINUTES) {
            value = Constants.INTERVAL_MIN_MINUTES;
        } else if (value > Constants.INTERVAL_MAX_MINUTES) {
            value = Constants.INTERVAL_MAX_MINUTES;
        }
        putInt(Constants.PREFS_KEY_INTERVAL_MINUTES, value);
    }

    public int getCropMode() {
        return getInt(Constants.PREFS_KEY_CROP_MODE, Constants.CROP_FILL);
    }

    public void setCropMode(int mode) {
        putInt(Constants.PREFS_KEY_CROP_MODE, mode);
    }

    public void setAutoEnabled(boolean enabled) {
        putBoolean(Constants.PREFS_KEY_AUTO_ENABLED, enabled);
    }

    public int getScanTotal() {
        return getInt(Constants.PREFS_KEY_SCAN_TOTAL, 0);
    }

    public void setScanTotal(int total) {
        putInt(Constants.PREFS_KEY_SCAN_TOTAL, total);
    }

    public int getScanDone() {
        return getInt(Constants.PREFS_KEY_SCAN_DONE, 0);
    }

    public void setScanDone(int done) {
        putInt(Constants.PREFS_KEY_SCAN_DONE, done);
    }

    public boolean isScanComplete() {
        int total = getScanTotal();
        return total > 0 && getScanDone() >= total;
    }
}
