package androidmanager;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.LocaleList;

public class AppLanguage {

    private static final String PREFS = "androidmanager_language";
    private static final String KEY = "tags";

    public static boolean isSystemSupported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    public static String get() {
        Context ctx = Utils.context();
        if (ctx == null)
            return "";
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                LocaleManager manager = ctx.getSystemService(LocaleManager.class);
                if (manager != null)
                    return manager.getApplicationLocales().toLanguageTags();
            } catch (Exception ignored) {
            }
        }
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getString(KEY, "");
    }

    public static boolean set(String tags) {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        String value = tags == null ? "" : tags.trim();
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value).apply();
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                LocaleManager manager = ctx.getSystemService(LocaleManager.class);
                if (manager != null) {
                    manager.setApplicationLocales(value.isEmpty() ? LocaleList.getEmptyLocaleList() : LocaleList.forLanguageTags(value));
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public static String systemLocales() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Context ctx = Utils.context();
                LocaleManager manager = ctx != null ? ctx.getSystemService(LocaleManager.class) : null;
                if (manager != null)
                    return manager.getSystemLocales().toLanguageTags();
            } catch (Exception ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= 24)
            return LocaleList.getDefault().toLanguageTags();
        return java.util.Locale.getDefault().toLanguageTag();
    }
}
