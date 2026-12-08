package androidmanager;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.RouteInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

public class LocalNetwork {

    private static WifiManager.MulticastLock multicastLock = null;
    private static WifiManager.WifiLock wifiLock = null;

    private static WifiManager wifi() {
        Context ctx = Utils.context();
        return ctx != null ? (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE) : null;
    }

    private static ConnectivityManager connectivity() {
        Context ctx = Utils.context();
        return ctx != null ? (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE) : null;
    }

    public static String getAddresses() {
        JSONArray list = new JSONArray();
        try {
            for (NetworkInterface iface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!iface.isUp() || iface.isLoopback())
                    continue;
                for (InetAddress address : Collections.list(iface.getInetAddresses())) {
                    if (address.isLoopbackAddress())
                        continue;
                    JSONObject entry = new JSONObject();
                    String host = address.getHostAddress();
                    int zone = host != null ? host.indexOf('%') : -1;
                    if (zone >= 0)
                        host = host.substring(0, zone);
                    entry.put("address", host);
                    entry.put("ipv6", address instanceof Inet6Address);
                    entry.put("linkLocal", address.isLinkLocalAddress());
                    entry.put("siteLocal", address.isSiteLocalAddress());
                    entry.put("interface", iface.getName());
                    entry.put("wifi", iface.getName().startsWith("wlan"));
                    entry.put("hotspot", iface.getName().startsWith("ap") || iface.getName().startsWith("swlan") || iface.getName().startsWith("wlan1"));
                    list.put(entry);
                }
            }
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork addresses: " + e);
        }
        return list.toString();
    }

    public static String getLocalAddress() {
        String fallback = "";
        try {
            for (NetworkInterface iface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!iface.isUp() || iface.isLoopback())
                    continue;
                for (InetAddress address : Collections.list(iface.getInetAddresses())) {
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress())
                        continue;
                    String host = address.getHostAddress();
                    if (iface.getName().startsWith("wlan") || iface.getName().startsWith("eth"))
                        return host;
                    if (address.isSiteLocalAddress() && fallback.isEmpty())
                        fallback = host;
                }
            }
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork local address: " + e);
        }
        return fallback;
    }

    @SuppressWarnings("deprecation")
    public static String getWifiInfo() {
        JSONObject result = new JSONObject();
        try {
            WifiManager wm = wifi();
            result.put("enabled", wm != null && wm.isWifiEnabled());
            result.put("connected", false);
            if (wm != null) {
                WifiInfo info = wm.getConnectionInfo();
                if (info != null && info.getNetworkId() != -1) {
                    result.put("connected", true);
                    result.put("rssi", info.getRssi());
                    result.put("signal", WifiManager.calculateSignalLevel(info.getRssi(), 5));
                    result.put("linkSpeed", info.getLinkSpeed());
                    result.put("frequency", Build.VERSION.SDK_INT >= 21 ? info.getFrequency() : 0);
                    result.put("band", Build.VERSION.SDK_INT >= 21 ? (info.getFrequency() >= 5900 ? "6GHz" : (info.getFrequency() >= 4900 ? "5GHz" : "2.4GHz")) : "");
                    if (Build.VERSION.SDK_INT >= 29) {
                        result.put("txSpeed", info.getTxLinkSpeedMbps());
                        result.put("rxSpeed", info.getRxLinkSpeedMbps());
                    }
                    if (Build.VERSION.SDK_INT >= 30)
                        result.put("standard", info.getWifiStandard());
                }
            }
            ConnectivityManager cm = connectivity();
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                android.net.Network active = cm.getActiveNetwork();
                LinkProperties props = active != null ? cm.getLinkProperties(active) : null;
                if (props != null) {
                    result.put("interface", props.getInterfaceName());
                    for (RouteInfo route : props.getRoutes()) {
                        if (route.isDefaultRoute() && route.getGateway() != null && route.getGateway() instanceof Inet4Address) {
                            result.put("gateway", route.getGateway().getHostAddress());
                            break;
                        }
                    }
                    JSONArray dns = new JSONArray();
                    for (InetAddress server : props.getDnsServers())
                        dns.put(server.getHostAddress());
                    result.put("dns", dns);
                    for (LinkAddress link : props.getLinkAddresses()) {
                        if (link.getAddress() instanceof Inet4Address) {
                            result.put("prefixLength", link.getPrefixLength());
                            break;
                        }
                    }
                }
            }
            result.put("address", getLocalAddress());
            result.put("multicastLocked", multicastLock != null && multicastLock.isHeld());
            result.put("wifiLocked", wifiLock != null && wifiLock.isHeld());
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork wifi info: " + e);
        }
        return result.toString();
    }

    public static boolean acquireMulticastLock() {
        try {
            WifiManager wm = wifi();
            if (wm == null)
                return false;
            if (multicastLock == null) {
                multicastLock = wm.createMulticastLock("androidmanager-multicast");
                multicastLock.setReferenceCounted(false);
            }
            if (!multicastLock.isHeld())
                multicastLock.acquire();
            return multicastLock.isHeld();
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork multicast lock: " + e);
            return false;
        }
    }

    public static void releaseMulticastLock() {
        try {
            if (multicastLock != null && multicastLock.isHeld())
                multicastLock.release();
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork multicast release: " + e);
        }
    }

    public static boolean isMulticastLocked() {
        return multicastLock != null && multicastLock.isHeld();
    }

    @SuppressWarnings("deprecation")
    public static boolean acquireWifiLock(boolean lowLatency) {
        try {
            WifiManager wm = wifi();
            if (wm == null)
                return false;
            if (wifiLock != null && wifiLock.isHeld())
                wifiLock.release();
            int mode = lowLatency && Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            wifiLock = wm.createWifiLock(mode, "androidmanager-wifi");
            wifiLock.setReferenceCounted(false);
            wifiLock.acquire();
            return wifiLock.isHeld();
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork wifi lock: " + e);
            return false;
        }
    }

    public static void releaseWifiLock() {
        try {
            if (wifiLock != null && wifiLock.isHeld())
                wifiLock.release();
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork wifi release: " + e);
        }
    }

    public static boolean isWifiLocked() {
        return wifiLock != null && wifiLock.isHeld();
    }

    public static String getBroadcastAddress() {
        try {
            for (NetworkInterface iface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!iface.isUp() || iface.isLoopback())
                    continue;
                for (java.net.InterfaceAddress address : iface.getInterfaceAddresses()) {
                    if (address.getBroadcast() != null && (iface.getName().startsWith("wlan") || iface.getName().startsWith("eth")))
                        return address.getBroadcast().getHostAddress();
                }
            }
        } catch (Exception e) {
            Log.w("AndroidManager", "LocalNetwork broadcast: " + e);
        }
        return "255.255.255.255";
    }
}
