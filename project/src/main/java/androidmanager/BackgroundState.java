package androidmanager;

import android.app.ActivityManager;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

public class BackgroundState {

    public static boolean isIgnoringBatteryOptimizations() {
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            return true;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean openBatteryOptimizationSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            return false;
        return start(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }

    public static boolean openAppBatterySettings() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + ctx.getPackageName()));
        return start(intent);
    }

    public static boolean isBackgroundRestricted() {
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
            return false;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            return am != null && am.isBackgroundRestricted();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int getStandbyBucket() {
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
            return -1;
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            return usm != null ? usm.getAppStandbyBucket() : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public static boolean isLowRamDevice() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            return am != null && am.isLowRamDevice();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int getMemoryClass() {
        Context ctx = Utils.context();
        if (ctx == null)
            return 0;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            return am != null ? am.getLargeMemoryClass() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean start(Intent intent) {
        Context ctx = Utils.activity() != null ? Utils.activity() : Utils.context();
        if (ctx == null)
            return false;
        try {
            if (Utils.activity() == null)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
