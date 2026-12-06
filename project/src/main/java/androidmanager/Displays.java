package androidmanager;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;

import org.haxe.lime.HaxeObject;
import org.json.JSONArray;
import org.json.JSONObject;

public class Displays {

    private static HaxeObject eventListener = null;
    private static DisplayManager.DisplayListener displayListener = null;

    private static DisplayManager manager() {
        Context ctx = Utils.context();
        return ctx != null ? (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE) : null;
    }

    private static String hdrName(int type) {
        switch (type) {
            case 1: return "dolby_vision";
            case 2: return "hdr10";
            case 3: return "hlg";
            case 4: return "hdr10_plus";
            default: return "unknown";
        }
    }

    @SuppressWarnings("deprecation")
    private static JSONObject describe(Display display) throws Exception {
        JSONObject json = new JSONObject();
        json.put("id", display.getDisplayId());
        json.put("name", display.getName());
        json.put("default", display.getDisplayId() == Display.DEFAULT_DISPLAY);
        json.put("valid", display.isValid());
        json.put("rotation", display.getRotation() * 90);
        json.put("refreshRate", (double) display.getRefreshRate());
        json.put("presentation", (display.getFlags() & Display.FLAG_PRESENTATION) != 0);
        json.put("secure", (display.getFlags() & Display.FLAG_SECURE) != 0);
        json.put("state", display.getState());
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        json.put("width", metrics.widthPixels);
        json.put("height", metrics.heightPixels);
        json.put("density", (double) metrics.density);
        json.put("dpi", metrics.densityDpi);
        json.put("xdpi", (double) metrics.xdpi);
        json.put("ydpi", (double) metrics.ydpi);
        JSONArray rates = new JSONArray();
        if (Build.VERSION.SDK_INT >= 23) {
            for (Display.Mode mode : display.getSupportedModes()) {
                double rate = Math.round(mode.getRefreshRate() * 100) / 100.0;
                boolean found = false;
                for (int i = 0; i < rates.length(); i++)
                    if (rates.getDouble(i) == rate)
                        found = true;
                if (!found)
                    rates.put(rate);
            }
        }
        json.put("refreshRates", rates);
        JSONArray hdr = new JSONArray();
        if (Build.VERSION.SDK_INT >= 24) {
            Display.HdrCapabilities caps = display.getHdrCapabilities();
            if (caps != null) {
                for (int type : caps.getSupportedHdrTypes())
                    hdr.put(hdrName(type));
                json.put("maxLuminance", (double) caps.getDesiredMaxLuminance());
            }
        }
        json.put("hdr", hdr);
        json.put("wideColorGamut", Build.VERSION.SDK_INT >= 26 && display.isWideColorGamut());
        json.put("hdrSdrRatio", Build.VERSION.SDK_INT >= 34 && display.isHdrSdrRatioAvailable() ? (double) display.getHdrSdrRatio() : 1.0);
        return json;
    }

    public static String getDisplays() {
        JSONArray list = new JSONArray();
        DisplayManager dm = manager();
        if (dm == null)
            return list.toString();
        try {
            for (Display display : dm.getDisplays())
                list.put(describe(display));
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
        }
        return list.toString();
    }

    public static String getDisplay(int id) {
        DisplayManager dm = manager();
        if (dm == null)
            return "";
        try {
            Display display = dm.getDisplay(id);
            return display != null ? describe(display).toString() : "";
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return "";
        }
    }

    public static int getPresentationCount() {
        DisplayManager dm = manager();
        if (dm == null)
            return 0;
        return dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).length;
    }

    private static void emit(String method, int id) {
        HaxeObject target = eventListener;
        if (target == null)
            return;
        try {
            target.call(method, new Object[] {id});
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
        }
    }

    public static void startListening(HaxeObject listener) {
        eventListener = listener;
        final DisplayManager dm = manager();
        if (dm == null || displayListener != null)
            return;
        displayListener = new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayAdded(int id) {
                emit("onDisplayAdded", id);
            }

            @Override
            public void onDisplayRemoved(int id) {
                emit("onDisplayRemoved", id);
            }

            @Override
            public void onDisplayChanged(int id) {
                emit("onDisplayChanged", id);
            }
        };
        dm.registerDisplayListener(displayListener, new Handler(Looper.getMainLooper()));
    }

    public static void stopListening() {
        DisplayManager dm = manager();
        if (dm != null && displayListener != null)
            dm.unregisterDisplayListener(displayListener);
        displayListener = null;
        eventListener = null;
    }
}
