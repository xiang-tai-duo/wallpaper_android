/*
 * LocaleHelper.java
 *
 * Utility for applying the user-selected language to a Context.
 *
 * Author: Xiang Tai Duo <dev@xiangtaiduo.com>
 * Created: 2026-07-30
 */

package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

public final class LocaleHelper {

    private LocaleHelper() {
    }

    public static Context wrap(Context context) {
        Context result = context;
        String language = readLanguage(context);
        if (language != null && !Constants.LANGUAGE_SYSTEM.equals(language)) {
            Locale locale = new Locale(language);
            Locale.setDefault(locale);
            Configuration configuration = new Configuration(context.getResources().getConfiguration());
            configuration.setLocale(locale);
            result = context.createConfigurationContext(configuration);
        }
        return result;
    }

    private static String readLanguage(Context context) {
        try {
            return Prefs.with(context).getLanguage();
        } catch (Throwable t) {
            try {
                android.content.SharedPreferences sp = context.getSharedPreferences(
                        Constants.PREFS_NAME, Context.MODE_PRIVATE);
                return sp.getString(Constants.PREFS_KEY_LANGUAGE,
                        Constants.LANGUAGE_SYSTEM);
            } catch (Throwable ignored) {
                return Constants.LANGUAGE_SYSTEM;
            }
        }
    }
}
