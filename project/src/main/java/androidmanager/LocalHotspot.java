package androidmanager;

import android.content.Context;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

public class LocalHotspot {

    private static final Object lock = new Object();
    private static WifiManager.LocalOnlyHotspotReservation reservation = null;
    private static String state = "off";
    private static String error = "";
    private static String name = "";
    private static String password = "";
    private static int request = 0;

    public static boolean isSupported() {
        Context ctx = Utils.context();
        return Build.VERSION.SDK_INT >= 26 && ctx != null && ctx.getPackageManager().hasSystemFeature("android.hardware.wifi");
    }

    public static String permission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.NEARBY_WIFI_DEVICES" : "android.permission.ACCESS_FINE_LOCATION";
    }

    private static String reasonName(int reason) {
        switch (reason) {
            case WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL: return "no channel available";
            case WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE: return "the hotspot of the device is already on";
            case WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED: return "not allowed on this device";
            default: return "unknown error";
        }
    }

    private static void fail(String message) {
        synchronized (lock) {
            state = "error";
            error = message;
            name = "";
            password = "";
        }
    }

    public static boolean start() {
        if (!isSupported()) {
            fail("not supported");
            return false;
        }
        Context ctx = Utils.context();
        final int current;
        synchronized (lock) {
            if (state.equals("on") || state.equals("starting"))
                return true;
            state = "starting";
            error = "";
            current = ++request;
        }
        try {
            WifiManager wifi = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            wifi.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                public void onStarted(WifiManager.LocalOnlyHotspotReservation result) {
                    synchronized (lock) {
                        if (current != request) {
                            result.close();
                            return;
                        }
                        reservation = result;
                        read(result);
                        state = "on";
                    }
                }

                @Override
                public void onStopped() {
                    synchronized (lock) {
                        if (current != request)
                            return;
                        reservation = null;
                        state = "off";
                        name = "";
                        password = "";
                    }
                }

                @Override
                public void onFailed(int reason) {
                    synchronized (lock) {
                        if (current != request)
                            return;
                    }
                    fail(reasonName(reason));
                }
            }, new Handler(Looper.getMainLooper()));
            return true;
        } catch (SecurityException e) {
            fail("missing permission " + permission());
        } catch (Throwable e) {
            Log.w(Utils.LOG_TAG, "LocalHotspot: " + e);
            fail(String.valueOf(e.getMessage()));
        }
        return false;
    }

    private static void read(WifiManager.LocalOnlyHotspotReservation result) {
        if (Build.VERSION.SDK_INT >= 30) {
            SoftApConfiguration config = result.getSoftApConfiguration();
            String ssid = Build.VERSION.SDK_INT >= 33 && config.getWifiSsid() != null ? config.getWifiSsid().toString() : config.getSsid();
            name = clean(ssid);
            password = config.getPassphrase() != null ? config.getPassphrase() : "";
            return;
        }
        WifiConfiguration config = result.getWifiConfiguration();
        if (config == null)
            return;
        name = clean(config.SSID);
        password = config.preSharedKey != null ? config.preSharedKey : "";
    }

    private static String clean(String ssid) {
        if (ssid == null)
            return "";
        return ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"") ? ssid.substring(1, ssid.length() - 1) : ssid;
    }

    public static void stop() {
        WifiManager.LocalOnlyHotspotReservation current;
        synchronized (lock) {
            request++;
            current = reservation;
            reservation = null;
            state = "off";
            error = "";
            name = "";
            password = "";
        }
        if (current == null)
            return;
        try {
            current.close();
        } catch (Throwable ignored) {
        }
    }

    public static String getStatus() {
        synchronized (lock) {
            try {
                JSONObject json = new JSONObject();
                json.put("state", state);
                json.put("error", error);
                json.put("name", name);
                json.put("password", password);
                return json.toString();
            } catch (Throwable e) {
                return "{}";
            }
        }
    }
}
