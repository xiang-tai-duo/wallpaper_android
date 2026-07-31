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
        String language = Prefs.with(context).getLanguage();
        if (language != null && !Constants.LANGUAGE_SYSTEM.equals(language)) {
            Locale locale = new Locale(language);
            Locale.setDefault(locale);
            Configuration configuration = new Configuration(context.getResources().getConfiguration());
            configuration.setLocale(locale);
            result = context.createConfigurationContext(configuration);
        }
        return result;
    }
}
