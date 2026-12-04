package com.nodeframe.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import java.util.Locale;

/** The UI language is independent of project data and the device language. */
final class AppLanguage {
    private static final String PREFERENCES = "interface_preferences";
    private static final String LANGUAGE = "language";
    private static final Locale RUSSIAN = Locale.forLanguageTag("ru");
    private static volatile Locale locale = Locale.ENGLISH;

    private AppLanguage() { }

    static void initialize(Context context) {
        locale = "ru".equals(preferences(context).getString(LANGUAGE, "en")) ? RUSSIAN : Locale.ENGLISH;
    }

    static Locale locale() { return locale; }

    static boolean isRussian() { return RUSSIAN.equals(locale); }

    static String tr(String english, String russian) { return isRussian() ? russian : english; }

    static void setRussian(Context context, boolean enabled) {
        locale = enabled ? RUSSIAN : Locale.ENGLISH;
        preferences(context).edit().putString(LANGUAGE, locale.getLanguage()).apply();
    }

    static Context wrap(Context base) {
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale());
        return base.createConfigurationContext(configuration);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
