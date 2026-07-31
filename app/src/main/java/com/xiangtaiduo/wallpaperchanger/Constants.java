/*
 * Constants.java
 *
 * Centralized application-wide constant definitions.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

public final class Constants {
    public static final String ACTION_CHANGE_NOW = "com.xiangtaiduo.wallpaperchanger.action.CHANGE_NOW";
    public static final String ACTION_START = "com.xiangtaiduo.wallpaperchanger.action.START";
    public static final String ACTION_STOP = "com.xiangtaiduo.wallpaperchanger.action.STOP";
    public static final int BITMAP_MAX_DIMENSION = 4096;
    public static final long CLICK_MIN_INTERVAL_MS = 600L;
    public static final int COPY_BUFFER_SIZE = 8192;
    public static final String EMPTY_STRING = "";
    public static final String FOLDER_NAME_SEPARATOR = "、";
    public static final String FOLDER_RECORD_SEPARATOR = "\u001f";
    public static final String FOLDER_FIELD_SEPARATOR = "\u001e";
    public static final String DEFAULT_DOWNLOAD_MIME = "image/jpeg";
    public static final String DOWNLOAD_NAME_PREFIX = "wallpaper_";
    public static final String DOC_ID_SEPARATOR = "/";
    public static final String DOC_VOLUME_SEPARATOR = ":";
    public static final String DOC_VOLUME_PRIMARY = "primary";
    public static final String DB_NAME = "images.db";
    public static final int DB_VERSION = 4;
    public static final int DB_SCHEMA_VERSION = 6;
    public static final String DB_TABLE_IMAGES = "images";
    public static final String DB_TABLE_FAVORITES = "favorites";
    public static final String DB_TABLE_RECYCLE = "recycle_bin";
    public static final String DB_COLUMN_ID = "id";
    public static final String DB_COLUMN_URI = "uri";
    public static final String DB_COLUMN_PATH = "path";
    public static final String DB_COLUMN_HASH = "hash";
    public static final String DB_COLUMN_SHOWN = "shown";
    public static final String DB_COLUMN_RAND_KEY = "rand_key";
    public static final String DB_COLUMN_USED_AT = "used_at";
    public static final String DB_COLUMN_ADDED_AT = "added_at";
    public static final String DB_TABLE_KV = "kv";
    public static final String DB_COLUMN_KV_KEY = "keyName";
    public static final String DB_COLUMN_KV_VALUE = "keyValue";
    public static final String DB_EXTERNAL_DIR = "WallpaperChanger";
    public static final String DB_MIGRATION_FLAG = "kv-migrated.flag";
    public static final int HISTORY_LIMIT = 100;
    public static final int SCAN_PROGRESS_SAVE_INTERVAL = 20;
    public static final String SIGNATURE_SEPARATOR = "|";
    public static final int GALLERY_ITEM_SIZE_DP = 120;
    public static final int GALLERY_VIEW_CACHE_ROWS = 6;
    public static final int HASH_EDGE_BYTES = 32 * 1024;
    public static final String HEX_BYTE_FORMAT = "%02x";
    public static final String INTENT_PACKAGE_PREFIX = "package:";
    public static final String MIUI_AUTOSTART_PACKAGE = "com.miui.securitycenter";
    public static final String MIUI_AUTOSTART_CLASS = "com.miui.permcenter.autostart.AutoStartManagementActivity";
    public static final String LANGUAGE_EN = "en";
    public static final String LANGUAGE_JA = "ja";
    public static final String LANGUAGE_SYSTEM = "system";
    public static final String LANGUAGE_ZH = "zh";
    public static final String MD5_ALGORITHM = "MD5";
    public static final String MIME_PREFIX_IMAGE = "image/";
    public static final int MODE_RANDOM = 0;
    public static final int MODE_SEQUENTIAL = 1;
    public static final int FREQ_ON_UNLOCK = 0;
    public static final int FREQ_INTERVAL = 1;
    public static final int INTERVAL_MIN_MINUTES = 1;
    public static final int INTERVAL_MAX_MINUTES = 7 * 24 * 60;
    public static final int INTERVAL_DEFAULT_MINUTES = 60;
    public static final long MINUTE_IN_MILLIS = 60_000L;
    public static final int CROP_FIT_CENTER = 0;
    public static final int CROP_FILL = 1;
    public static final String RECYCLE_DIR_NAME = ".recycle";
    public static final int RESTORE_MODE_OVERWRITE = 0;
    public static final int RESTORE_MODE_KEEP_BOTH = 1;
    public static final String RESTORE_DUPLICATE_SUFFIX_FORMAT = " (%d)";
    public static final String FILE_EXTENSION_SEPARATOR = ".";
    public static final int NOTIFICATION_ID = 1001;
    public static final String NOTIFICATION_CHANNEL_ID = "wallpaper_changer_channel";
    public static final String PREFS_KEY_AUTO_ENABLED = "auto_enabled";
    public static final String PREFS_KEY_AUTOSTART_TIP_SHOWN = "autostart_tip_shown";
    public static final String PREFS_KEY_FOLDERS = "folders";
    public static final String PREFS_KEY_CHANGE_COUNT = "change_count";
    public static final String PREFS_KEY_INITIALIZED = "initialized";
    public static final String PREFS_KEY_PRIVACY_ACCEPTED = "privacy_accepted";
    public static final String PREFS_KEY_LANGUAGE = "language";
    public static final String PREFS_KEY_LAST_URI = "last_uri";
    public static final String PREFS_KEY_MODE = "change_mode";
    public static final String PREFS_KEY_FREQ_MODE = "freq_mode";
    public static final String PREFS_KEY_INTERVAL_MINUTES = "interval_minutes";
    public static final String PREFS_KEY_CROP_MODE = "crop_mode";
    public static final String PREFS_KEY_THEME_MODE = "theme_mode";
    public static final String PREFS_KEY_SCAN_TOTAL = "scan_total";
    public static final String PREFS_KEY_SCAN_DONE = "scan_done";
    public static final String PREFS_NAME = "wallpaper_prefs";
    public static final String THUMB_CACHE_DIR_NAME = "thumbs";
    public static final String WORK_NAME_GUARD = "wallpaper_service_guard";
    public static final long WORK_GUARD_INTERVAL_MINUTES = 15L;
    public static final float ZOOM_DOUBLE_TAP_RESET_RATIO = 1.1f;
    public static final float ZOOM_DOUBLE_TAP_SCALE = 3.0f;
    public static final float ZOOM_MAX_SCALE = 5.0f;
    public static final float ZOOM_THRESHOLD_RATIO = 1.05f;
    private Constants() {
    }
}
