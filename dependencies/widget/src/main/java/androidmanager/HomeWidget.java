package androidmanager;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import androidmanager.homewidget.R;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

public class HomeWidget extends AppWidgetProvider {

    public static final String EXTRA_CLICK = "androidmanager.widget.click";

    private static final String PREFS = "androidmanager_home_widget";
    private static final String KEY = "state";
    private static final int MAX_EVENTS = 32;
    private static final int MAX_IMAGE = 192;

    private static final Object lock = new Object();
    private static JSONArray pending = new JSONArray();
    private static boolean listening = false;

    private static void queue(String type, String action) {
        try {
            JSONObject json = new JSONObject();
            json.put("type", type);
            json.put("action", action != null ? action : "");
            json.put("time", SystemClock.uptimeMillis());
            synchronized (lock) {
                if (pending.length() < MAX_EVENTS)
                    pending.put(json);
            }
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

    private static boolean readClick(Intent intent) {
        if (intent == null || !intent.hasExtra(EXTRA_CLICK))
            return false;

        String action = intent.getStringExtra(EXTRA_CLICK);
        intent.removeExtra(EXTRA_CLICK);
        queue("click", action);
        return true;
    }

    public static void listen() {
        Activity activity = Utils.activity();
        if (activity != null)
            readClick(activity.getIntent());

        if (listening)
            return;

        listening = true;
        AndroidManager.addListener(new AndroidManager.Listener() {
            @Override
            public void onNewIntent(Intent intent) {
                readClick(intent);
            }
        });
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONObject state(Context ctx) {
        try {
            return new JSONObject(prefs(ctx).getString(KEY, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static String getState() {
        Context ctx = Utils.context();
        return ctx != null ? state(ctx).toString() : "{}";
    }

    public static boolean set(String json, boolean replace) {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;

        try {
            JSONObject changes = json != null && json.length() > 0 ? new JSONObject(json) : new JSONObject();
            JSONObject current = replace ? new JSONObject() : state(ctx);
            JSONArray names = changes.names();
            if (names != null)
                for (int i = 0; i < names.length(); i++) {
                    String name = names.getString(i);
                    if (changes.isNull(name))
                        current.remove(name);
                    else
                        current.put(name, changes.get(name));
                }
            prefs(ctx).edit().putString(KEY, current.toString()).apply();
            refresh(ctx);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean refresh() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        refresh(ctx);
        return true;
    }

    private static void refresh(Context ctx) {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        if (manager == null)
            return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(ctx, HomeWidget.class));
        if (ids != null && ids.length > 0)
            render(ctx, manager, ids);
    }

    public static int getCount() {
        Context ctx = Utils.context();
        if (ctx == null)
            return 0;
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
            int[] ids = manager.getAppWidgetIds(new ComponentName(ctx, HomeWidget.class));
            return ids != null ? ids.length : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    public static boolean canPin() {
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < 26)
            return false;
        try {
            return AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported();
        } catch (Throwable e) {
            return false;
        }
    }

    public static boolean requestPin() {
        Context ctx = Utils.context();
        if (!canPin())
            return false;
        try {
            return AppWidgetManager.getInstance(ctx).requestPinAppWidget(new ComponentName(ctx, HomeWidget.class), null, null);
        } catch (Throwable e) {
            return false;
        }
    }

    private static int flags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private static PendingIntent click(Context ctx, String action, int code) {
        Intent intent = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
        if (intent == null)
            return null;
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(EXTRA_CLICK, action);
        intent.setData(android.net.Uri.parse("androidmanager-widget://" + action));
        return PendingIntent.getActivity(ctx, code, intent, flags());
    }

    private static Bitmap loadImage(String path) {
        if (path == null || path.length() == 0 || !new File(path).exists())
            return null;

        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);

            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= MAX_IMAGE && bounds.outHeight / (sample * 2) >= MAX_IMAGE)
                sample *= 2;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeFile(path, options);
            if (bitmap == null)
                return null;

            int largest = Math.max(bitmap.getWidth(), bitmap.getHeight());
            if (largest > MAX_IMAGE) {
                float ratio = (float) MAX_IMAGE / largest;
                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * ratio)), Math.max(1, Math.round(bitmap.getHeight() * ratio)), true);
                if (scaled != bitmap)
                    bitmap.recycle();
                bitmap = scaled;
            }
            return bitmap;
        } catch (Throwable e) {
            return null;
        }
    }

    private static void render(Context ctx, AppWidgetManager manager, int[] ids) {
        JSONObject state = state(ctx);
        RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.androidmanager_widget);

        String title = state.optString("title", "");
        if (title.length() == 0)
            title = String.valueOf(ctx.getApplicationInfo().loadLabel(ctx.getPackageManager()));
        views.setTextViewText(R.id.androidmanager_widget_title, title);

        String text = state.optString("text", "");
        views.setTextViewText(R.id.androidmanager_widget_text, text);
        views.setViewVisibility(R.id.androidmanager_widget_text, text.length() > 0 ? View.VISIBLE : View.GONE);

        int background = (int) state.optLong("background", 0xFF1E1B2EL);
        views.setInt(R.id.androidmanager_widget_bg, "setColorFilter", background | 0xFF000000);
        views.setInt(R.id.androidmanager_widget_bg, "setImageAlpha", (background >>> 24) & 0xFF);

        int textColor = (int) state.optLong("textColor", 0xFFFFFFFFL);
        views.setTextColor(R.id.androidmanager_widget_title, textColor);
        views.setTextColor(R.id.androidmanager_widget_text, (textColor & 0x00FFFFFF) | 0xD9000000);
        views.setTextColor(R.id.androidmanager_widget_button, textColor);

        Bitmap image = loadImage(state.optString("image", ""));
        if (image != null) {
            views.setImageViewBitmap(R.id.androidmanager_widget_image, image);
            views.setViewVisibility(R.id.androidmanager_widget_image, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.androidmanager_widget_image, View.GONE);
        }

        int max = state.optInt("max", 0);
        boolean indeterminate = state.optBoolean("indeterminate", false);
        if (max > 0 || indeterminate) {
            views.setProgressBar(R.id.androidmanager_widget_progress, Math.max(1, max), state.optInt("progress", 0), indeterminate);
            views.setViewVisibility(R.id.androidmanager_widget_progress, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.androidmanager_widget_progress, View.GONE);
        }

        PendingIntent open = click(ctx, state.optString("action", "open"), 0x4857);
        if (open != null)
            views.setOnClickPendingIntent(R.id.androidmanager_widget_root, open);

        String button = state.optString("button", "");
        if (button.length() > 0) {
            views.setTextViewText(R.id.androidmanager_widget_button, button);
            views.setViewVisibility(R.id.androidmanager_widget_button, View.VISIBLE);
            PendingIntent press = click(ctx, state.optString("buttonAction", "button"), 0x4858);
            if (press != null)
                views.setOnClickPendingIntent(R.id.androidmanager_widget_button, press);
        } else {
            views.setViewVisibility(R.id.androidmanager_widget_button, View.GONE);
        }

        for (int id : ids)
            manager.updateAppWidget(id, views);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        render(context, manager, ids);
    }

    @Override
    public void onEnabled(Context context) {
        queue("added", "");
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        queue("removed", "");
    }
}
