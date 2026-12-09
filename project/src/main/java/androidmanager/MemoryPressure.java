package androidmanager;

import android.app.ActivityManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.res.Configuration;

import org.json.JSONObject;

public class MemoryPressure {

    private static volatile int lastLevel = 0;
    private static volatile int highestLevel = 0;
    private static volatile int events = 0;
    private static volatile long lastEventMillis = 0;
    private static volatile boolean lowMemory = false;
    private static boolean registered = false;

    private static final ComponentCallbacks2 callbacks = new ComponentCallbacks2() {
        @Override
        public void onTrimMemory(int level) {
            record(level);
        }

        @Override
        public void onConfigurationChanged(Configuration newConfig) {
        }

        @Override
        public void onLowMemory() {
            lowMemory = true;
            record(ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
        }
    };

    private static synchronized void record(int level) {
        lastLevel = level;
        if (level > highestLevel)
            highestLevel = level;
        events++;
        lastEventMillis = System.currentTimeMillis();
    }

    public static synchronized boolean start() {
        if (registered)
            return true;
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        ctx.getApplicationContext().registerComponentCallbacks(callbacks);
        registered = true;
        return true;
    }

    public static synchronized void stop() {
        if (!registered)
            return;
        Context ctx = Utils.context();
        if (ctx != null)
            ctx.getApplicationContext().unregisterComponentCallbacks(callbacks);
        registered = false;
    }

    public static synchronized String poll() {
        JSONObject object = new JSONObject();
        try {
            object.put("level", lastLevel);
            object.put("highest", highestLevel);
            object.put("events", events);
            object.put("lastEventMillis", lastEventMillis);
            object.put("lowMemory", lowMemory);
            object.put("running", registered);
        } catch (Exception ignored) {
        }
        highestLevel = 0;
        events = 0;
        lowMemory = false;
        return object.toString();
    }

    public static String state() {
        JSONObject object = new JSONObject();
        try {
            Context ctx = Utils.context();
            ActivityManager manager = ctx != null ? (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE) : null;
            if (manager != null) {
                ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                manager.getMemoryInfo(info);
                object.put("availableBytes", (double) info.availMem);
                object.put("totalBytes", (double) info.totalMem);
                object.put("thresholdBytes", (double) info.threshold);
                object.put("systemLow", info.lowMemory);
                object.put("lowRamDevice", manager.isLowRamDevice());
                object.put("memoryClass", manager.getMemoryClass());
                object.put("largeMemoryClass", manager.getLargeMemoryClass());
                ActivityManager.RunningAppProcessInfo own = new ActivityManager.RunningAppProcessInfo();
                ActivityManager.getMyMemoryState(own);
                object.put("importance", own.importance);
                object.put("trimLevel", own.lastTrimLevel);
            }
            Runtime runtime = Runtime.getRuntime();
            object.put("javaUsedBytes", (double) (runtime.totalMemory() - runtime.freeMemory()));
            object.put("javaMaxBytes", (double) runtime.maxMemory());
            object.put("nativeHeapBytes", (double) android.os.Debug.getNativeHeapAllocatedSize());
        } catch (Exception ignored) {
        }
        return object.toString();
    }
}
