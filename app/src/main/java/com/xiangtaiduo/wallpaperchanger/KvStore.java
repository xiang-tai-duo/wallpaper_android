/*
 * KvStore.java
 *
 * Typed wrapper around the kv table inside images.db. Provides
 * SharedPreferences-like get/put APIs backed by SQLite so user settings
 * can live in the same external file as the image store and survive an
 * uninstall.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-08-05
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

public final class KvStore {
    private final ImageStore store;
    private final String tag;
    public KvStore(Context context, String tag) {
        this(ImageStore.with(context), tag);
    }

    KvStore(ImageStore store, String tag) {
        this.store = store;
        this.tag = tag == null ? "" : tag;
    }

    private String key(String name) {
        return tag.isEmpty() ? name : (tag + "." + name);
    }

    public String getString(String name, String defaultValue) {
        String value = store.getKv(key(name));
        return value == null ? defaultValue : value;
    }

    public void putString(String name, String value) {
        store.putKv(key(name), value);
    }

    public int getInt(String name, int defaultValue) {
        String value = store.getKv(key(name));
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    public void putInt(String name, int value) {
        store.putKv(key(name), Integer.toString(value));
    }

    public long getLong(String name, long defaultValue) {
        String value = store.getKv(key(name));
        if (value == null) return defaultValue;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    public void putLong(String name, long value) {
        store.putKv(key(name), Long.toString(value));
    }

    public boolean getBoolean(String name, boolean defaultValue) {
        String value = store.getKv(key(name));
        if (value == null) return defaultValue;
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    public void putBoolean(String name, boolean value) {
        store.putKv(key(name), value ? "1" : "0");
    }

    public void remove(String name) {
        store.removeKv(key(name));
    }

    void putAll(Map<String, String> entries) {
        for (Map.Entry<String, String> e : entries.entrySet()) {
            store.putKv(key(e.getKey()), e.getValue());
        }
    }

    Map<String, String> snapshot() {
        return new HashMap<>();
    }
}
