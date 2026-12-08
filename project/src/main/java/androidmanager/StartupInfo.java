package androidmanager;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationStartInfo;
import android.content.Context;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

public class StartupInfo {

    private static boolean reported = false;

    public static double getProcessStartElapsed() {
        if (Build.VERSION.SDK_INT >= 24)
            return Process.getStartElapsedRealtime();
        return -1;
    }

    public static double getProcessUptime() {
        double start = getProcessStartElapsed();
        return start < 0 ? -1 : SystemClock.elapsedRealtime() - start;
    }

    public static double getElapsedRealtime() {
        return SystemClock.elapsedRealtime();
    }

    public static boolean isStartInfoSupported() {
        return Build.VERSION.SDK_INT >= 35;
    }

    public static String getStartInfos(int max) {
        JSONArray list = new JSONArray();
        if (Build.VERSION.SDK_INT < 35)
            return list.toString();
        try {
            Context ctx = Utils.context();
            ActivityManager am = ctx != null ? (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE) : null;
            if (am == null)
                return list.toString();
            List<ApplicationStartInfo> infos = am.getHistoricalProcessStartReasons(Math.max(1, max));
            for (ApplicationStartInfo info : infos) {
                JSONObject entry = new JSONObject();
                entry.put("startType", info.getStartType());
                entry.put("startupState", info.getStartupState());
                entry.put("reason", info.getReason());
                entry.put("launchMode", info.getLaunchMode());
                entry.put("wasForceStopped", info.wasForceStopped());
                entry.put("pid", info.getPid());
                JSONObject stamps = new JSONObject();
                Map<Integer, Long> timestamps = info.getStartupTimestamps();
                if (timestamps != null)
                    for (Map.Entry<Integer, Long> stamp : timestamps.entrySet())
                        stamps.put(String.valueOf(stamp.getKey()), stamp.getValue() / 1000000.0);
                entry.put("timestamps", stamps);
                list.put(entry);
            }
        } catch (Exception e) {
            Log.w("AndroidManager", "StartupInfo: " + e);
        }
        return list.toString();
    }

    public static boolean addTimestamp(int key) {
        if (Build.VERSION.SDK_INT < 35)
            return false;
        try {
            Context ctx = Utils.context();
            ActivityManager am = ctx != null ? (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE) : null;
            if (am == null)
                return false;
            am.addStartInfoTimestamp(key, SystemClock.elapsedRealtimeNanos());
            return true;
        } catch (Exception e) {
            Log.w("AndroidManager", "StartupInfo timestamp: " + e);
            return false;
        }
    }

    public static boolean reportFullyDrawn() {
        if (reported)
            return false;
        final Activity activity = Utils.activity();
        if (activity == null)
            return false;
        reported = true;
        activity.runOnUiThread(() -> {
            try {
                activity.reportFullyDrawn();
            } catch (Exception e) {
                Log.w("AndroidManager", "reportFullyDrawn: " + e);
            }
        });
        return true;
    }

    public static boolean wasReported() {
        return reported;
    }
}
