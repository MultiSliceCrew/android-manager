package androidmanager;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

public class AppIntegrity {

    private static final String[] SU_PATHS = {
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/su", "/system/bin/.ext/.su",
        "/data/local/xbin/su", "/data/local/bin/su", "/data/local/su", "/su/bin/su", "/system/app/Superuser.apk"
    };

    public static String getSplits() {
        JSONArray list = new JSONArray();
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP)
            return list.toString();
        try {
            ApplicationInfo info = ctx.getApplicationInfo();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.splitNames != null) {
                for (String name : info.splitNames)
                    list.put(name);
            } else if (info.splitSourceDirs != null) {
                for (String dir : info.splitSourceDirs)
                    list.put(new File(dir).getName());
            }
        } catch (Throwable ignored) {
        }
        return list.toString();
    }

    public static boolean isMissingSplits() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        try {
            ApplicationInfo info = ctx.getPackageManager().getApplicationInfo(ctx.getPackageName(), PackageManager.GET_META_DATA);
            boolean requiresSplits = info.metaData != null && info.metaData.getBoolean("com.android.vending.splits.required", false);
            if (!requiresSplits)
                return false;
            return info.splitSourceDirs == null || info.splitSourceDirs.length == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isDebuggable() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        return (ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    public static boolean isEmulator() {
        String fp = Build.FINGERPRINT == null ? "" : Build.FINGERPRINT;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        String product = Build.PRODUCT == null ? "" : Build.PRODUCT;
        String hardware = Build.HARDWARE == null ? "" : Build.HARDWARE;
        return fp.startsWith("generic") || fp.startsWith("unknown") || fp.contains("emulator")
            || model.contains("google_sdk") || model.contains("Emulator") || model.contains("Android SDK built for")
            || product.contains("sdk_gphone") || product.contains("emulator") || product.contains("simulator")
            || hardware.contains("goldfish") || hardware.contains("ranchu") || hardware.contains("vbox");
    }

    public static boolean isRooted() {
        String tags = Build.TAGS;
        if (tags != null && tags.contains("test-keys"))
            return true;
        for (String path : SU_PATHS) {
            try {
                if (new File(path).exists())
                    return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static String getInstaller() {
        Context ctx = Utils.context();
        if (ctx == null)
            return "";
        try {
            PackageManager pm = ctx.getPackageManager();
            String installer;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                installer = pm.getInstallSourceInfo(ctx.getPackageName()).getInstallingPackageName();
            else
                installer = pm.getInstallerPackageName(ctx.getPackageName());
            return installer == null ? "" : installer;
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String getReport() {
        JSONObject o = new JSONObject();
        try {
            String installer = getInstaller();
            o.put("installer", installer);
            o.put("fromPlayStore", "com.android.vending".equals(installer));
            o.put("sideloaded", installer.length() == 0 || "com.google.android.packageinstaller".equals(installer) || "com.android.packageinstaller".equals(installer));
            o.put("splits", new JSONArray(getSplits()));
            o.put("missingSplits", isMissingSplits());
            o.put("debuggable", isDebuggable());
            o.put("emulator", isEmulator());
            o.put("rooted", isRooted());
        } catch (Throwable ignored) {
        }
        return o.toString();
    }
}
