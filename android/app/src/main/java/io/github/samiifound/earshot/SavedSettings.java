package io.github.samiifound.earshot;

import android.content.SharedPreferences;

/** Read older preferences without rewriting unknown values or resetting unrelated settings. */
final class SavedSettings {
    private final SharedPreferences prefs;

    SavedSettings(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    SharedPreferences.Editor edit() {
        return prefs.edit();
    }

    boolean contains(String key) {
        return prefs.contains(key);
    }

    String getString(String key, String fallback) {
        try {
            return prefs.getString(key, fallback);
        } catch (ClassCastException incompatible) {
            return fallback;
        }
    }

    boolean getBoolean(String key, boolean fallback) {
        try {
            return prefs.getBoolean(key, fallback);
        } catch (ClassCastException incompatible) {
            return fallback;
        }
    }

    int getInt(String key, int fallback) {
        try {
            return prefs.getInt(key, fallback);
        } catch (ClassCastException incompatible) {
            return fallback;
        }
    }

    long getLong(String key, long fallback) {
        try {
            return prefs.getLong(key, fallback);
        } catch (ClassCastException incompatible) {
            return fallback;
        }
    }

    float getFloat(String key, float fallback) {
        try {
            return prefs.getFloat(key, fallback);
        } catch (ClassCastException incompatible) {
            return fallback;
        }
    }
}
