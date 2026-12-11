package androidmanager;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.midi.MidiDevice;
import android.media.midi.MidiDeviceInfo;
import android.media.midi.MidiManager;
import android.media.midi.MidiOutputPort;
import android.media.midi.MidiReceiver;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public class MidiDevices {

    private static final int MAX_EVENTS = 512;
    private static final Object lock = new Object();
    private static JSONArray pending = new JSONArray();
    private static final Map<Integer, MidiDevice> devices = new HashMap<>();
    private static final Map<Integer, MidiOutputPort> ports = new HashMap<>();
    private static Object callback = null;

    private static MidiManager manager() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            return null;
        Context ctx = Utils.context();
        if (ctx == null || !ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_MIDI))
            return null;
        try {
            return (MidiManager) ctx.getSystemService(Context.MIDI_SERVICE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isSupported() {
        return manager() != null;
    }

    private static void push(JSONObject event) {
        synchronized (lock) {
            if (pending.length() >= MAX_EVENTS)
                pending.remove(0);
            pending.put(event);
        }
    }

    private static JSONObject describe(MidiDeviceInfo info) throws Exception {
        JSONObject json = new JSONObject();
        Bundle properties = info.getProperties();
        json.put("id", info.getId());
        json.put("name", properties.getString(MidiDeviceInfo.PROPERTY_NAME, ""));
        json.put("manufacturer", properties.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER, ""));
        json.put("product", properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT, ""));
        json.put("inputs", info.getInputPortCount());
        json.put("outputs", info.getOutputPortCount());
        String type = "virtual";
        if (info.getType() == MidiDeviceInfo.TYPE_USB)
            type = "usb";
        else if (info.getType() == MidiDeviceInfo.TYPE_BLUETOOTH)
            type = "bluetooth";
        json.put("type", type);
        synchronized (lock) {
            json.put("open", ports.containsKey(info.getId()));
        }
        return json;
    }

    public static String listDevices() {
        MidiManager manager = manager();
        JSONArray result = new JSONArray();
        if (manager == null)
            return result.toString();
        try {
            for (MidiDeviceInfo info : manager.getDevices())
                result.put(describe(info));
        } catch (Throwable ignored) {
        }
        return result.toString();
    }

    public static boolean startListening() {
        final MidiManager manager = manager();
        if (manager == null)
            return false;
        if (callback != null)
            return true;
        MidiManager.DeviceCallback deviceCallback = new MidiManager.DeviceCallback() {
            @Override
            public void onDeviceAdded(MidiDeviceInfo info) {
                deviceEvent("added", info);
            }

            @Override
            public void onDeviceRemoved(MidiDeviceInfo info) {
                close(info.getId());
                deviceEvent("removed", info);
            }
        };
        callback = deviceCallback;
        manager.registerDeviceCallback(deviceCallback, new Handler(Looper.getMainLooper()));
        return true;
    }

    public static void stopListening() {
        MidiManager manager = manager();
        if (manager != null && callback != null)
            manager.unregisterDeviceCallback((MidiManager.DeviceCallback) callback);
        callback = null;
    }

    private static void deviceEvent(String type, MidiDeviceInfo info) {
        try {
            JSONObject event = new JSONObject();
            event.put("type", type);
            event.put("device", describe(info));
            push(event);
        } catch (Throwable ignored) {
        }
    }

    public static boolean open(final int id) {
        final MidiManager manager = manager();
        if (manager == null)
            return false;
        synchronized (lock) {
            if (ports.containsKey(id))
                return true;
        }
        MidiDeviceInfo target = null;
        for (MidiDeviceInfo info : manager.getDevices())
            if (info.getId() == id)
                target = info;
        if (target == null || target.getOutputPortCount() == 0)
            return false;
        final MidiDeviceInfo found = target;
        manager.openDevice(found, new MidiManager.OnDeviceOpenedListener() {
            @Override
            public void onDeviceOpened(MidiDevice device) {
                if (device == null) {
                    deviceEvent("failed", found);
                    return;
                }
                MidiOutputPort port = device.openOutputPort(0);
                if (port == null) {
                    try {
                        device.close();
                    } catch (IOException ignored) {
                    }
                    deviceEvent("failed", found);
                    return;
                }
                port.connect(new Receiver(id));
                synchronized (lock) {
                    devices.put(id, device);
                    ports.put(id, port);
                }
                deviceEvent("opened", found);
            }
        }, new Handler(Looper.getMainLooper()));
        return true;
    }

    public static void close(int id) {
        MidiOutputPort port;
        MidiDevice device;
        synchronized (lock) {
            port = ports.remove(id);
            device = devices.remove(id);
        }
        try {
            if (port != null)
                port.close();
        } catch (IOException ignored) {
        }
        try {
            if (device != null)
                device.close();
        } catch (IOException ignored) {
        }
    }

    public static void closeAll() {
        Integer[] ids;
        synchronized (lock) {
            ids = ports.keySet().toArray(new Integer[0]);
        }
        for (Integer id : ids)
            close(id);
    }

    public static int openCount() {
        synchronized (lock) {
            return ports.size();
        }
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

    private static final class Receiver extends MidiReceiver {
        private final int device;
        private int running = 0;

        Receiver(int device) {
            this.device = device;
        }

        @Override
        public void onSend(byte[] data, int offset, int count, long timestamp) {
            int end = offset + count;
            int i = offset;
            while (i < end) {
                int value = data[i] & 0xFF;
                int status;
                if (value >= 0xF8) {
                    i++;
                    continue;
                }
                if (value >= 0x80) {
                    status = value;
                    if (value < 0xF0)
                        running = value;
                    i++;
                } else {
                    status = running;
                }
                if (status == 0 || status >= 0xF0) {
                    i++;
                    continue;
                }
                int kind = status & 0xF0;
                int length = kind == 0xC0 || kind == 0xD0 ? 1 : 2;
                if (i + length > end)
                    break;
                int first = data[i] & 0x7F;
                int second = length > 1 ? data[i + 1] & 0x7F : 0;
                i += length;
                try {
                    JSONObject event = new JSONObject();
                    String type;
                    if (kind == 0x90 && second > 0)
                        type = "noteOn";
                    else if (kind == 0x80 || kind == 0x90)
                        type = "noteOff";
                    else if (kind == 0xB0)
                        type = "control";
                    else if (kind == 0xE0)
                        type = "pitchBend";
                    else if (kind == 0xC0)
                        type = "program";
                    else
                        type = "pressure";
                    event.put("type", type);
                    event.put("device", device);
                    event.put("channel", status & 0x0F);
                    event.put("data1", first);
                    event.put("data2", kind == 0xE0 ? (second << 7 | first) - 8192 : second);
                    event.put("time", timestamp / 1000000.0);
                    push(event);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
