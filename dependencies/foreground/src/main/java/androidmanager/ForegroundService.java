package androidmanager;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;

public class ForegroundService extends Service {

    public static final String ACTION_START = "androidmanager.action.FOREGROUND_START";
    public static final String ACTION_USER_STOP = "androidmanager.action.FOREGROUND_USER_STOP";
    public static final String ACTION_USER_BUTTON = "androidmanager.action.FOREGROUND_USER_BUTTON";

    private static final int NOTIFICATION_ID = 0x4653;
    private static final int TYPE_DATA_SYNC = 1;
    private static final int TYPE_MEDIA_PLAYBACK = 2;
    private static final int TYPE_SHORT_SERVICE = 2048;
    private static final int MAX_EVENTS = 64;

    private static final Object lock = new Object();
    private static JSONArray pending = new JSONArray();
    private static JSONObject config = new JSONObject();
    private static volatile ForegroundService instance = null;
    private static volatile boolean starting = false;
    private static volatile String stopReason = "stopped";

    private PowerManager.WakeLock wakeLock = null;
    private long startedAt = 0;

    private static void queue(String type, JSONObject extra) {
        try {
            JSONObject json = extra != null ? extra : new JSONObject();
            json.put("type", type);
            json.put("time", SystemClock.uptimeMillis());
            synchronized (lock) {
                if (pending.length() < MAX_EVENTS)
                    pending.put(json);
            }
        } catch (Exception e) {
        }
    }

    private static void queueError(String message) {
        try {
            JSONObject json = new JSONObject();
            json.put("error", message != null ? message : "");
            queue("error", json);
        } catch (Exception e) {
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

    public static boolean isSupported() {
        return Utils.context() != null;
    }

    public static boolean isRunning() {
        return instance != null || starting;
    }

    public static double getUptime() {
        ForegroundService service = instance;
        return service != null && service.startedAt > 0 ? SystemClock.elapsedRealtime() - service.startedAt : 0;
    }

    public static boolean start(String json) {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;

        try {
            JSONObject next = json != null && json.length() > 0 ? new JSONObject(json) : new JSONObject();
            synchronized (lock) {
                config = next;
            }

            Intent intent = new Intent(ctx, ForegroundService.class);
            intent.setAction(ACTION_START);
            starting = true;
            if (Build.VERSION.SDK_INT >= 26)
                ctx.startForegroundService(intent);
            else
                ctx.startService(intent);
            return true;
        } catch (Throwable e) {
            starting = false;
            queueError(e.toString());
            return false;
        }
    }

    public static boolean update(String json) {
        try {
            JSONObject changes = json != null && json.length() > 0 ? new JSONObject(json) : new JSONObject();
            synchronized (lock) {
                JSONArray names = changes.names();
                if (names != null)
                    for (int i = 0; i < names.length(); i++)
                        config.put(names.getString(i), changes.get(names.getString(i)));
            }
        } catch (Exception e) {
            queueError(e.toString());
            return false;
        }

        ForegroundService service = instance;
        if (service == null)
            return false;

        service.refresh();
        return true;
    }

    public static void stop() {
        Context ctx = Utils.context();
        if (ctx == null)
            return;

        stopReason = "stopped";
        starting = false;
        try {
            ctx.stopService(new Intent(ctx, ForegroundService.class));
        } catch (Throwable e) {
            queueError(e.toString());
        }
    }

    private static JSONObject snapshot() {
        synchronized (lock) {
            try {
                return new JSONObject(config.toString());
            } catch (Exception e) {
                return new JSONObject();
            }
        }
    }

    private static int typeOf(String name) {
        if ("dataSync".equals(name))
            return TYPE_DATA_SYNC;
        if ("shortService".equals(name))
            return TYPE_SHORT_SERVICE;
        return TYPE_MEDIA_PLAYBACK;
    }

    private static int smallIcon(Context ctx, String name) {
        int icon = 0;
        if (name != null && name.length() > 0)
            icon = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        if (icon == 0)
            icon = ctx.getResources().getIdentifier("icon", "drawable", ctx.getPackageName());
        if (icon == 0)
            icon = ctx.getApplicationInfo().icon;
        if (icon == 0)
            icon = android.R.drawable.ic_media_play;
        return icon;
    }

    private static int immutable() {
        return Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
    }

    private Notification build(JSONObject options) {
        String channelId = options.optString("channelId", "androidmanager_service");
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

        if (Build.VERSION.SDK_INT >= 26 && manager != null && manager.getNotificationChannel(channelId) == null) {
            NotificationChannel channel = new NotificationChannel(channelId, options.optString("channelName", "Background"), NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, channelId) : new Notification.Builder(this);
        builder.setSmallIcon(smallIcon(this, options.optString("icon", "")));
        builder.setContentTitle(options.optString("title", ""));
        builder.setContentText(options.optString("text", ""));
        builder.setOngoing(true);
        builder.setOnlyAlertOnce(true);
        builder.setShowWhen(false);

        if (options.has("subText"))
            builder.setSubText(options.optString("subText", ""));

        if (options.has("color") && Build.VERSION.SDK_INT >= 21)
            builder.setColor((int) options.optLong("color", 0));

        int max = options.optInt("max", 0);
        boolean indeterminate = options.optBoolean("indeterminate", false);
        if (max > 0 || indeterminate)
            builder.setProgress(max, options.optInt("progress", 0), indeterminate);

        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            launch.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            builder.setContentIntent(PendingIntent.getActivity(this, NOTIFICATION_ID, launch, PendingIntent.FLAG_UPDATE_CURRENT | immutable()));
        }

        String button = options.optString("button", "");
        if (button.length() > 0) {
            Intent action = new Intent(this, ForegroundService.class).setAction(ACTION_USER_BUTTON);
            builder.addAction(new Notification.Action.Builder(0, button, PendingIntent.getService(this, NOTIFICATION_ID + 2, action, PendingIntent.FLAG_UPDATE_CURRENT | immutable())).build());
        }

        String stopButton = options.optString("stopButton", "");
        if (stopButton.length() > 0) {
            Intent action = new Intent(this, ForegroundService.class).setAction(ACTION_USER_STOP);
            builder.addAction(new Notification.Action.Builder(0, stopButton, PendingIntent.getService(this, NOTIFICATION_ID + 1, action, PendingIntent.FLAG_UPDATE_CURRENT | immutable())).build());
        }

        if (Build.VERSION.SDK_INT >= 31)
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);

        return builder.build();
    }

    private void refresh() {
        try {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null)
                manager.notify(NOTIFICATION_ID, build(snapshot()));
        } catch (Throwable e) {
            queueError(e.toString());
        }
    }

    private void holdWakeLock(boolean hold) {
        if (hold && wakeLock == null) {
            try {
                PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (power != null) {
                    wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "androidmanager:foreground");
                    wakeLock.setReferenceCounted(false);
                    wakeLock.acquire();
                }
            } catch (Throwable e) {
                wakeLock = null;
                queueError(e.toString());
            }
        } else if (!hold && wakeLock != null) {
            try {
                if (wakeLock.isHeld())
                    wakeLock.release();
            } catch (Throwable e) {
            }
            wakeLock = null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_USER_STOP.equals(action)) {
            stopReason = "user";
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_USER_BUTTON.equals(action)) {
            queue("button", null);
            return START_NOT_STICKY;
        }

        JSONObject options = snapshot();
        try {
            Notification notification = build(options);
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(NOTIFICATION_ID, notification, typeOf(options.optString("serviceType", "mediaPlayback")));
            else
                startForeground(NOTIFICATION_ID, notification);
        } catch (Throwable e) {
            starting = false;
            queueError(e.toString());
            stopReason = "error";
            stopSelf();
            return START_NOT_STICKY;
        }

        boolean first = instance == null;
        instance = this;
        starting = false;
        stopReason = "system";
        if (first)
            startedAt = SystemClock.elapsedRealtime();
        holdWakeLock(options.optBoolean("wakeLock", false));

        if (first)
            queue("started", null);
        return START_NOT_STICKY;
    }

    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= 24)
                stopForeground(Service.STOP_FOREGROUND_REMOVE);
            else
                stopForeground(true);
        } catch (Throwable e) {
        }
    }

    public void onTimeout(int startId) {
        stopReason = "timeout";
        stopForegroundCompat();
        stopSelf();
    }

    public void onTimeout(int startId, int fgsType) {
        onTimeout(startId);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (snapshot().optBoolean("stopWithTask", true)) {
            stopReason = "task";
            stopForegroundCompat();
            stopSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        holdWakeLock(false);
        boolean wasRunning = instance == this;
        if (wasRunning)
            instance = null;
        starting = false;
        if (wasRunning) {
            try {
                JSONObject json = new JSONObject();
                json.put("reason", stopReason);
                json.put("uptime", startedAt > 0 ? SystemClock.elapsedRealtime() - startedAt : 0);
                queue("stopped", json);
            } catch (Exception e) {
                Log.e(Utils.LOG_TAG, e.toString());
            }
        }
        stopReason = "stopped";
        super.onDestroy();
    }
}
