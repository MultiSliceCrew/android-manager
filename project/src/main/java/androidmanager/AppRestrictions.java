package androidmanager;

import android.app.ActivityManager;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONObject;

public class AppRestrictions {

    private static ActivityManager activityManager() {
        Context ctx = Utils.context();
        return ctx != null ? (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE) : null;
    }

    public static int getStandbyBucket() {
        if (Build.VERSION.SDK_INT < 28)
            return 10;
        Context ctx = Utils.context();
        if (ctx == null)
            return 10;
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            return usm != null ? usm.getAppStandbyBucket() : 10;
        } catch (Exception e) {
            return 10;
        }
    }

    public static boolean isBackgroundRestricted() {
        if (Build.VERSION.SDK_INT < 28)
            return false;
        ActivityManager am = activityManager();
        return am != null && am.isBackgroundRestricted();
    }

    public static int getDataSaverStatus() {
        if (Build.VERSION.SDK_INT < 24)
            return 1;
        Context ctx = Utils.context();
        if (ctx == null)
            return 1;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm != null ? cm.getRestrictBackgroundStatus() : 1;
        } catch (Exception e) {
            return 1;
        }
    }

    public static boolean isMeteredNetwork() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm != null && cm.isActiveNetworkMetered();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isLowRamDevice() {
        ActivityManager am = activityManager();
        return am != null && am.isLowRamDevice();
    }

    public static int getMemoryClass() {
        ActivityManager am = activityManager();
        return am != null ? am.getMemoryClass() : 0;
    }

    public static int getLargeMemoryClass() {
        ActivityManager am = activityManager();
        return am != null ? am.getLargeMemoryClass() : 0;
    }

    public static boolean isLargeHeap() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        return (ctx.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_LARGE_HEAP) != 0;
    }

    public static double getHeapLimit() {
        return (double) Runtime.getRuntime().maxMemory();
    }

    public static String getInfo() {
        try {
            JSONObject json = new JSONObject();
            json.put("standbyBucket", getStandbyBucket());
            json.put("backgroundRestricted", isBackgroundRestricted());
            json.put("dataSaver", getDataSaverStatus());
            json.put("metered", isMeteredNetwork());
            json.put("powerSave", Battery.isPowerSaveMode());
            json.put("batteryOptimized", !Battery.isIgnoringBatteryOptimizations());
            json.put("lowRam", isLowRamDevice());
            json.put("memoryClass", getMemoryClass());
            json.put("largeMemoryClass", getLargeMemoryClass());
            json.put("largeHeap", isLargeHeap());
            json.put("heapLimit", getHeapLimit());
            return json.toString();
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return "{}";
        }
    }

    public static boolean openDataSaverSettings() {
        if (Build.VERSION.SDK_INT < 24)
            return false;
        Intent intent = new Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS, Utils.packageUri());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return Utils.startActivity(intent);
    }

    public static boolean openBatterySettings() {
        Intent intent = new Intent(Build.VERSION.SDK_INT >= 23 ? Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS : Settings.ACTION_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return Utils.startActivity(intent);
    }

    public static boolean openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Utils.packageUri());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return Utils.startActivity(intent);
    }
}
