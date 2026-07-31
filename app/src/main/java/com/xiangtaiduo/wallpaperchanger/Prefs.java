/*
 * Prefs.java
 *
 * Typed wrapper around SharedPreferences for all persisted app settings.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

import java.util.ArrayList;
import java.util.List;

public final class Prefs {

    private final SharedPreferences preferences;

    private Prefs(Context context) {
        preferences = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static Prefs with(Context context) {
        Prefs prefs = new Prefs(context);
        return prefs;
    }

    public List<MediaFolder> getFolders() {
        List<MediaFolder> result = new ArrayList<>();
        String stored = preferences.getString(Constants.PREFS_KEY_FOLDERS, null);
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
        preferences.edit().putString(Constants.PREFS_KEY_FOLDERS, builder.toString()).apply();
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
        preferences.edit().remove(Constants.PREFS_KEY_FOLDERS).apply();
    }

    public String getLastUri() {
        String value = preferences.getString(Constants.PREFS_KEY_LAST_URI, null);
        return value;
    }

    public void setLastUri(String uri) {
        preferences.edit().putString(Constants.PREFS_KEY_LAST_URI, uri).apply();
    }

    public boolean isAutoEnabled() {
        boolean value = preferences.getBoolean(Constants.PREFS_KEY_AUTO_ENABLED, false);
        return value;
    }

    public boolean isInitialized() {
        boolean value = preferences.getBoolean(Constants.PREFS_KEY_INITIALIZED, false);
        return value;
    }

    public void setInitialized(boolean initialized) {
        preferences.edit().putBoolean(Constants.PREFS_KEY_INITIALIZED, initialized).apply();
    }

    public boolean isPrivacyAccepted() {
        return preferences.getBoolean(Constants.PREFS_KEY_PRIVACY_ACCEPTED, false);
    }

    public void setPrivacyAccepted(boolean accepted) {
        preferences.edit().putBoolean(Constants.PREFS_KEY_PRIVACY_ACCEPTED, accepted).apply();
    }

    public boolean isAutostartTipShown() {
        boolean value = preferences.getBoolean(Constants.PREFS_KEY_AUTOSTART_TIP_SHOWN, false);
        return value;
    }

    public void setAutostartTipShown(boolean shown) {
        preferences.edit().putBoolean(Constants.PREFS_KEY_AUTOSTART_TIP_SHOWN, shown).apply();
    }

    public int getThemeMode() {
        int value = preferences.getInt(Constants.PREFS_KEY_THEME_MODE,
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        return value;
    }

    public void setThemeMode(int mode) {
        preferences.edit().putInt(Constants.PREFS_KEY_THEME_MODE, mode).apply();
    }

    public String getLanguage() {
        String value = preferences.getString(Constants.PREFS_KEY_LANGUAGE, Constants.LANGUAGE_SYSTEM);
        return value;
    }

    public void setLanguage(String language) {
        preferences.edit().putString(Constants.PREFS_KEY_LANGUAGE, language).apply();
    }

    public int getChangeCount() {
        int value = preferences.getInt(Constants.PREFS_KEY_CHANGE_COUNT, 0);
        return value;
    }

    public void incrementChangeCount() {
        int next = getChangeCount() + 1;
        preferences.edit().putInt(Constants.PREFS_KEY_CHANGE_COUNT, next).apply();
    }

    public int getMode() {
        int value = preferences.getInt(Constants.PREFS_KEY_MODE, Constants.MODE_RANDOM);
        return value;
    }

    public void setMode(int mode) {
        preferences.edit().putInt(Constants.PREFS_KEY_MODE, mode).apply();
    }

    public int getFreqMode() {
        return preferences.getInt(Constants.PREFS_KEY_FREQ_MODE, Constants.FREQ_ON_UNLOCK);
    }

    public void setFreqMode(int mode) {
        preferences.edit().putInt(Constants.PREFS_KEY_FREQ_MODE, mode).apply();
    }

    public int getIntervalMinutes() {
        int value = preferences.getInt(Constants.PREFS_KEY_INTERVAL_MINUTES,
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
        preferences.edit().putInt(Constants.PREFS_KEY_INTERVAL_MINUTES, value).apply();
    }

    public int getCropMode() {
        return preferences.getInt(Constants.PREFS_KEY_CROP_MODE, Constants.CROP_FILL);
    }

    public void setCropMode(int mode) {
        preferences.edit().putInt(Constants.PREFS_KEY_CROP_MODE, mode).apply();
    }

    public void setAutoEnabled(boolean enabled) {
        preferences.edit().putBoolean(Constants.PREFS_KEY_AUTO_ENABLED, enabled).apply();
    }

    public int getScanTotal() {
        return preferences.getInt(Constants.PREFS_KEY_SCAN_TOTAL, 0);
    }

    public void setScanTotal(int total) {
        preferences.edit().putInt(Constants.PREFS_KEY_SCAN_TOTAL, total).apply();
    }

    public int getScanDone() {
        return preferences.getInt(Constants.PREFS_KEY_SCAN_DONE, 0);
    }

    public void setScanDone(int done) {
        preferences.edit().putInt(Constants.PREFS_KEY_SCAN_DONE, done).apply();
    }

    public boolean isScanComplete() {
        int total = getScanTotal();
        return total > 0 && getScanDone() >= total;
    }
}
