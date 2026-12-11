package androidmanager;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

public class UsbDevices {

    private static final int MAX_EVENTS = 64;
    private static final Object lock = new Object();
    private static JSONArray pending = new JSONArray();
    private static BroadcastReceiver receiver = null;

    private static UsbManager manager() {
        Context ctx = Utils.context();
        if (ctx == null)
            return null;
        try {
            return (UsbManager) ctx.getSystemService(Context.USB_SERVICE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String className(int value) {
        switch (value) {
            case UsbConstants.USB_CLASS_AUDIO: return "audio";
            case UsbConstants.USB_CLASS_HID: return "hid";
            case UsbConstants.USB_CLASS_MASS_STORAGE: return "storage";
            case UsbConstants.USB_CLASS_VIDEO: return "video";
            case UsbConstants.USB_CLASS_COMM: return "communication";
            case UsbConstants.USB_CLASS_HUB: return "hub";
            case UsbConstants.USB_CLASS_PRINTER: return "printer";
            case UsbConstants.USB_CLASS_VENDOR_SPEC: return "vendor";
            case UsbConstants.USB_CLASS_PER_INTERFACE: return "interface";
            default: return "other";
        }
    }

    private static JSONObject describe(UsbDevice device) throws Exception {
        JSONObject json = new JSONObject();
        json.put("id", device.getDeviceId());
        json.put("name", device.getDeviceName());
        json.put("vendorId", device.getVendorId());
        json.put("productId", device.getProductId());
        String product = "";
        String manufacturer = "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                product = device.getProductName() != null ? device.getProductName() : "";
                manufacturer = device.getManufacturerName() != null ? device.getManufacturerName() : "";
            } catch (Throwable ignored) {
            }
        }
        json.put("product", product);
        json.put("manufacturer", manufacturer);
        int deviceClass = device.getDeviceClass();
        if (deviceClass == UsbConstants.USB_CLASS_PER_INTERFACE && device.getInterfaceCount() > 0)
            deviceClass = device.getInterface(0).getInterfaceClass();
        json.put("kind", className(deviceClass));
        json.put("interfaces", device.getInterfaceCount());
        UsbManager manager = manager();
        json.put("permission", manager != null && manager.hasPermission(device));
        return json;
    }

    public static String listDevices() {
        JSONArray result = new JSONArray();
        UsbManager manager = manager();
        if (manager == null)
            return result.toString();
        try {
            for (UsbDevice device : manager.getDeviceList().values())
                result.put(describe(device));
        } catch (Throwable ignored) {
        }
        return result.toString();
    }

    public static int getCount() {
        UsbManager manager = manager();
        try {
            return manager != null ? manager.getDeviceList().size() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static boolean hasHost() {
        Context ctx = Utils.context();
        return ctx != null && ctx.getPackageManager().hasSystemFeature("android.hardware.usb.host");
    }

    public static boolean startListening() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        if (receiver != null)
            return true;
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                if (device == null)
                    return;
                try {
                    JSONObject event = new JSONObject();
                    event.put("type", UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction()) ? "attached" : "detached");
                    event.put("device", describe(device));
                    synchronized (lock) {
                        if (pending.length() >= MAX_EVENTS)
                            pending.remove(0);
                        pending.put(event);
                    }
                } catch (Throwable ignored) {
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        try {
            if (Build.VERSION.SDK_INT >= 33)
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            else
                ctx.registerReceiver(receiver, filter);
        } catch (Throwable ignored) {
            receiver = null;
            return false;
        }
        return true;
    }

    public static void stopListening() {
        Context ctx = Utils.context();
        if (ctx != null && receiver != null) {
            try {
                ctx.unregisterReceiver(receiver);
            } catch (Throwable ignored) {
            }
        }
        receiver = null;
    }

    public static String pollEvents() {
        synchronized (lock) {
            if (pending.length() == 0)
                return "";
            String content = pending.toString();
            pending = new JSONArray();
            return content;
        }
    }
}
