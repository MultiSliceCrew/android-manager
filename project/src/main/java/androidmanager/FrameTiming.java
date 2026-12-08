package androidmanager;

import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;

import org.json.JSONObject;

import java.util.Arrays;

public class FrameTiming {

    private static final int CAPACITY = 600;

    private static final long[] intervals = new long[CAPACITY];
    private static int count = 0;
    private static int head = 0;
    private static long lastFrame = 0;
    private static long latestFrame = 0;
    private static long totalFrames = 0;
    private static long missedVsyncs = 0;
    private static volatile boolean running = false;
    private static long expectedNanos = 16666667L;

    private static final Choreographer.FrameCallback callback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running)
                return;
            synchronized (intervals) {
                if (lastFrame > 0) {
                    long interval = frameTimeNanos - lastFrame;
                    if (interval > 0) {
                        intervals[head] = interval;
                        head = (head + 1) % CAPACITY;
                        if (count < CAPACITY)
                            count++;
                        long expected = expectedNanos;
                        if (expected > 0 && interval > expected * 3 / 2)
                            missedVsyncs += Math.max(1, Math.round((double) interval / expected) - 1);
                    }
                }
                lastFrame = frameTimeNanos;
                latestFrame = frameTimeNanos;
                totalFrames++;
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public static void start() {
        if (running)
            return;
        running = true;
        refreshExpected();
        new Handler(Looper.getMainLooper()).post(() -> {
            synchronized (intervals) {
                lastFrame = 0;
            }
            Choreographer.getInstance().postFrameCallback(callback);
        });
    }

    public static void stop() {
        running = false;
        new Handler(Looper.getMainLooper()).post(() -> Choreographer.getInstance().removeFrameCallback(callback));
    }

    public static boolean isRunning() {
        return running;
    }

    public static void reset() {
        synchronized (intervals) {
            count = 0;
            head = 0;
            totalFrames = 0;
            missedVsyncs = 0;
            lastFrame = 0;
        }
        refreshExpected();
    }

    private static void refreshExpected() {
        try {
            android.app.Activity activity = AndroidManager.getActivity();
            if (activity == null)
                return;
            android.view.Display display = activity.getWindowManager().getDefaultDisplay();
            float rate = display.getRefreshRate();
            if (rate > 1)
                expectedNanos = (long) (1e9 / rate);
        } catch (Throwable ignored) {
        }
    }

    public static double getLatestVsyncNanos() {
        synchronized (intervals) {
            return latestFrame;
        }
    }

    public static double getNowNanos() {
        return System.nanoTime();
    }

    public static String getStats() {
        JSONObject result = new JSONObject();
        try {
            long[] copy;
            long frames;
            long missed;
            synchronized (intervals) {
                copy = new long[count];
                for (int i = 0; i < count; i++)
                    copy[i] = intervals[(head - count + i + CAPACITY) % CAPACITY];
                frames = totalFrames;
                missed = missedVsyncs;
            }
            refreshExpected();
            double expectedMs = expectedNanos / 1e6;
            result.put("running", running);
            result.put("samples", copy.length);
            result.put("frames", frames);
            result.put("missedVsyncs", missed);
            result.put("displayRefreshRate", expectedNanos > 0 ? 1e9 / expectedNanos : 0);
            result.put("expectedMs", expectedMs);
            if (copy.length == 0)
                return result.toString();
            long sum = 0;
            int janky = 0;
            for (long value : copy) {
                sum += value;
                if (value > expectedNanos * 3 / 2)
                    janky++;
            }
            long[] sorted = copy.clone();
            Arrays.sort(sorted);
            double average = sum / (double) copy.length / 1e6;
            result.put("averageMs", average);
            result.put("measuredRefreshRate", average > 0 ? 1000.0 / average : 0);
            result.put("medianMs", sorted[sorted.length / 2] / 1e6);
            result.put("p95Ms", sorted[Math.min(sorted.length - 1, (int) Math.floor(sorted.length * 0.95))] / 1e6);
            result.put("p99Ms", sorted[Math.min(sorted.length - 1, (int) Math.floor(sorted.length * 0.99))] / 1e6);
            result.put("maxMs", sorted[sorted.length - 1] / 1e6);
            result.put("jankyFrames", janky);
            result.put("jankPercent", janky * 100.0 / copy.length);
        } catch (Throwable ignored) {
        }
        return result.toString();
    }
}
