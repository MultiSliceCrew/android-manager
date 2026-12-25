package androidmanager;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class NetworkDiscovery {

    private static final int MAX_EVENTS = 128;
    private static final Object lock = new Object();
    private static JSONArray pending = new JSONArray();

    private static NsdManager.RegistrationListener registration = null;
    private static String registeredName = "";

    private static NsdManager.DiscoveryListener discovery = null;
    private static final ArrayDeque<NsdServiceInfo> waiting = new ArrayDeque<>();
    private static final Map<String, NsdManager.ServiceInfoCallback> watchers = new HashMap<>();
    private static boolean resolving = false;
    private static volatile int session = 0;
    private static Executor executor = null;

    private static NsdManager manager() {
        Context ctx = Utils.context();
        if (ctx == null)
            return null;
        try {
            return (NsdManager) ctx.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void push(String type, JSONObject service, String message) {
        try {
            JSONObject event = new JSONObject();
            event.put("type", type);
            if (service != null)
                event.put("service", service);
            if (message != null)
                event.put("message", message);
            synchronized (lock) {
                if (pending.length() >= MAX_EVENTS)
                    pending.remove(0);
                pending.put(event);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String errorName(int code) {
        switch (code) {
            case NsdManager.FAILURE_ALREADY_ACTIVE: return "already active";
            case NsdManager.FAILURE_MAX_LIMIT: return "too many requests";
            case NsdManager.FAILURE_INTERNAL_ERROR: return "internal error";
            default: return "error " + code;
        }
    }

    private static String cleanType(String type) {
        if (type == null)
            return "";
        while (type.startsWith("."))
            type = type.substring(1);
        while (type.endsWith("."))
            type = type.substring(0, type.length() - 1);
        return type;
    }

    private static List<InetAddress> hosts(NsdServiceInfo info) {
        List<InetAddress> result = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 34)
            result.addAll(info.getHostAddresses());
        else if (info.getHost() != null)
            result.add(info.getHost());
        return result;
    }

    private static JSONObject describe(NsdServiceInfo info) throws Exception {
        JSONObject json = new JSONObject();
        json.put("name", info.getServiceName() != null ? info.getServiceName() : "");
        json.put("type", cleanType(info.getServiceType()));
        json.put("port", info.getPort());
        json.put("own", !registeredName.isEmpty() && registeredName.equals(info.getServiceName()));

        JSONArray addresses = new JSONArray();
        String best = "";
        for (InetAddress address : hosts(info)) {
            String host = address.getHostAddress();
            if (host == null)
                continue;
            addresses.put(host);
            if (best.isEmpty() || (address instanceof Inet4Address && best.indexOf(':') >= 0))
                best = host;
        }
        json.put("address", best);
        json.put("addresses", addresses);

        JSONObject attributes = new JSONObject();
        Map<String, byte[]> values = info.getAttributes();
        if (values != null) {
            for (Map.Entry<String, byte[]> entry : values.entrySet())
                attributes.put(entry.getKey(), entry.getValue() != null ? new String(entry.getValue(), StandardCharsets.UTF_8) : "");
        }
        json.put("attributes", attributes);
        return json;
    }

    public static boolean register(String name, String type, int port, String attributes) {
        NsdManager manager = manager();
        if (manager == null || name == null || name.isEmpty() || port <= 0 || port > 65535)
            return false;
        unregister();
        try {
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName(name);
            info.setServiceType(type);
            info.setPort(port);
            if (attributes != null && !attributes.isEmpty()) {
                JSONObject json = new JSONObject(attributes);
                for (Iterator<String> keys = json.keys(); keys.hasNext();) {
                    String key = keys.next();
                    info.setAttribute(key, json.getString(key));
                }
            }
            NsdManager.RegistrationListener listener = new NsdManager.RegistrationListener() {
                @Override
                public void onServiceRegistered(NsdServiceInfo service) {
                    synchronized (lock) {
                        if (registration != this)
                            return;
                        registeredName = service.getServiceName();
                    }
                    push("registered", null, service.getServiceName());
                }

                @Override
                public void onRegistrationFailed(NsdServiceInfo service, int code) {
                    synchronized (lock) {
                        if (registration != this)
                            return;
                        registration = null;
                    }
                    push("error", null, "register: " + errorName(code));
                }

                @Override
                public void onServiceUnregistered(NsdServiceInfo service) {
                }

                @Override
                public void onUnregistrationFailed(NsdServiceInfo service, int code) {
                }
            };
            synchronized (lock) {
                registration = listener;
            }
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener);
            return true;
        } catch (Throwable e) {
            synchronized (lock) {
                registration = null;
            }
            Log.w(Utils.LOG_TAG, "Discovery register: " + e);
            return false;
        }
    }

    public static void unregister() {
        NsdManager.RegistrationListener listener;
        synchronized (lock) {
            listener = registration;
            registration = null;
            registeredName = "";
        }
        NsdManager manager = manager();
        if (listener == null || manager == null)
            return;
        try {
            manager.unregisterService(listener);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isRegistered() {
        synchronized (lock) {
            return registration != null && !registeredName.isEmpty();
        }
    }

    public static boolean start(String type) {
        final NsdManager manager = manager();
        if (manager == null)
            return false;
        stop();
        final int current;
        synchronized (lock) {
            current = ++session;
        }
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override
            public void onStartDiscoveryFailed(String serviceType, int code) {
                synchronized (lock) {
                    if (discovery == this)
                        discovery = null;
                }
                push("error", null, "discover: " + errorName(code));
            }

            @Override
            public void onStopDiscoveryFailed(String serviceType, int code) {
            }

            @Override
            public void onDiscoveryStarted(String serviceType) {
            }

            @Override
            public void onDiscoveryStopped(String serviceType) {
            }

            @Override
            public void onServiceFound(NsdServiceInfo service) {
                if (current != session)
                    return;
                if (Build.VERSION.SDK_INT >= 34)
                    watch(manager, service, current);
                else {
                    synchronized (lock) {
                        waiting.add(service);
                    }
                    resolveNext(manager, current);
                }
            }

            @Override
            public void onServiceLost(NsdServiceInfo service) {
                if (current != session)
                    return;
                unwatch(manager, service.getServiceName());
                synchronized (lock) {
                    for (Iterator<NsdServiceInfo> items = waiting.iterator(); items.hasNext();) {
                        if (service.getServiceName().equals(items.next().getServiceName()))
                            items.remove();
                    }
                }
                try {
                    push("lost", describe(service), null);
                } catch (Throwable ignored) {
                }
            }
        };
        try {
            synchronized (lock) {
                discovery = listener;
            }
            manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener);
            return true;
        } catch (Throwable e) {
            synchronized (lock) {
                discovery = null;
            }
            Log.w(Utils.LOG_TAG, "Discovery start: " + e);
            return false;
        }
    }

    private static void watch(NsdManager manager, final NsdServiceInfo service, final int current) {
        final String name = service.getServiceName();
        NsdManager.ServiceInfoCallback callback = new NsdManager.ServiceInfoCallback() {
            @Override
            public void onServiceInfoCallbackRegistrationFailed(int code) {
                synchronized (lock) {
                    if (watchers.get(name) == this)
                        watchers.remove(name);
                }
                push("error", null, "resolve: " + errorName(code));
            }

            @Override
            public void onServiceUpdated(NsdServiceInfo info) {
                synchronized (lock) {
                    if (current != session || watchers.get(name) != this)
                        return;
                }
                found(info);
            }

            @Override
            public void onServiceLost() {
            }

            @Override
            public void onServiceInfoCallbackUnregistered() {
            }
        };
        synchronized (lock) {
            if (watchers.containsKey(name))
                return;
            watchers.put(name, callback);
            if (executor == null)
                executor = Executors.newSingleThreadExecutor();
        }
        try {
            manager.registerServiceInfoCallback(service, executor, callback);
        } catch (Throwable e) {
            synchronized (lock) {
                watchers.remove(name);
            }
            Log.w(Utils.LOG_TAG, "Discovery resolve: " + e);
        }
    }

    private static void unwatch(NsdManager manager, String name) {
        if (Build.VERSION.SDK_INT < 34)
            return;
        NsdManager.ServiceInfoCallback callback;
        synchronized (lock) {
            callback = watchers.remove(name);
        }
        if (callback == null)
            return;
        try {
            manager.unregisterServiceInfoCallback(callback);
        } catch (Throwable ignored) {
        }
    }

    // Before Android 14 only one service can be resolved at a time
    private static void resolveNext(final NsdManager manager, final int current) {
        final NsdServiceInfo service;
        synchronized (lock) {
            if (resolving || current != session)
                return;
            service = waiting.poll();
            if (service == null)
                return;
            resolving = true;
        }
        NsdManager.ResolveListener listener = new NsdManager.ResolveListener() {
            @Override
            public void onResolveFailed(NsdServiceInfo info, int code) {
                if (current == session)
                    push("error", null, "resolve: " + errorName(code));
                next();
            }

            @Override
            public void onServiceResolved(NsdServiceInfo info) {
                if (current == session)
                    found(info);
                next();
            }

            private void next() {
                synchronized (lock) {
                    resolving = false;
                }
                resolveNext(manager, session);
            }
        };
        try {
            manager.resolveService(service, listener);
        } catch (Throwable e) {
            synchronized (lock) {
                resolving = false;
            }
            Log.w(Utils.LOG_TAG, "Discovery resolve: " + e);
        }
    }

    private static void found(NsdServiceInfo info) {
        try {
            JSONObject json = describe(info);
            if (json.getString("address").isEmpty())
                return;
            push("found", json, null);
        } catch (Throwable ignored) {
        }
    }

    public static void stop() {
        NsdManager.DiscoveryListener listener;
        List<String> names;
        synchronized (lock) {
            session++;
            listener = discovery;
            discovery = null;
            waiting.clear();
            names = new ArrayList<>(watchers.keySet());

            // What was found belongs to a search that is over
            JSONArray kept = new JSONArray();
            for (int i = 0; i < pending.length(); i++) {
                JSONObject event = pending.optJSONObject(i);
                if (event != null && !event.has("service"))
                    kept.put(event);
            }
            pending = kept;
        }
        NsdManager manager = manager();
        if (manager == null)
            return;
        for (String name : names)
            unwatch(manager, name);
        if (listener == null)
            return;
        try {
            manager.stopServiceDiscovery(listener);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isSearching() {
        synchronized (lock) {
            return discovery != null;
        }
    }

    public static String pollEvents() {
        synchronized (lock) {
            if (pending.length() == 0)
                return "";
            String result = pending.toString();
            pending = new JSONArray();
            return result;
        }
    }
}
