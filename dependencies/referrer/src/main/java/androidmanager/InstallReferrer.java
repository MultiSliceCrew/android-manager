package androidmanager;

import android.content.Context;
import android.content.SharedPreferences;
import com.android.installreferrer.api.InstallReferrerClient;
import com.android.installreferrer.api.InstallReferrerStateListener;
import com.android.installreferrer.api.ReferrerDetails;
import org.json.JSONObject;

public class InstallReferrer {

    private static final String PREFS = "androidmanager_install_referrer";
    private static final String KEY = "details";

    private static volatile boolean busy = false;
    private static volatile String result = "";
    private static InstallReferrerClient client = null;

    public static boolean isAvailable() {
        return Utils.context() != null;
    }

    public static boolean isBusy() {
        return busy;
    }

    private static SharedPreferences prefs() {
        Context ctx = Utils.context();
        return ctx != null ? ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) : null;
    }

    public static String getCached() {
        SharedPreferences prefs = prefs();
        return prefs != null ? prefs.getString(KEY, "") : "";
    }

    public static void clearCache() {
        SharedPreferences prefs = prefs();
        if (prefs != null)
            prefs.edit().remove(KEY).apply();
    }

    public static String pollResult() {
        String value = result;
        result = "";
        return value;
    }

    private static void finish(JSONObject json) {
        busy = false;
        result = json.toString();
        InstallReferrerClient current = client;
        client = null;
        if (current != null) {
            try {
                current.endConnection();
            } catch (Throwable e) {
            }
        }
    }

    private static void fail(String error, int code) {
        try {
            JSONObject json = new JSONObject();
            json.put("ok", false);
            json.put("error", error);
            json.put("code", code);
            finish(json);
        } catch (Exception e) {
            busy = false;
        }
    }

    public static boolean fetch(boolean useCache) {
        if (busy)
            return true;

        if (useCache) {
            String cached = getCached();
            if (cached.length() > 0) {
                result = cached;
                return true;
            }
        }

        Context ctx = Utils.context();
        if (ctx == null)
            return false;

        busy = true;
        try {
            final InstallReferrerClient connection = InstallReferrerClient.newBuilder(ctx).build();
            client = connection;
            connection.startConnection(new InstallReferrerStateListener() {
                @Override
                public void onInstallReferrerSetupFinished(int code) {
                    if (code != InstallReferrerClient.InstallReferrerResponse.OK) {
                        String reason = code == InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED ? "not_supported" : code == InstallReferrerClient.InstallReferrerResponse.SERVICE_UNAVAILABLE ? "unavailable" : "error";
                        fail(reason, code);
                        return;
                    }

                    try {
                        ReferrerDetails details = connection.getInstallReferrer();
                        JSONObject json = new JSONObject();
                        json.put("ok", true);
                        json.put("error", "");
                        json.put("code", code);
                        json.put("referrer", details.getInstallReferrer() != null ? details.getInstallReferrer() : "");
                        json.put("clickTime", details.getReferrerClickTimestampSeconds());
                        json.put("installTime", details.getInstallBeginTimestampSeconds());
                        json.put("clickServerTime", details.getReferrerClickTimestampServerSeconds());
                        json.put("installServerTime", details.getInstallBeginTimestampServerSeconds());
                        json.put("instantExperience", details.getGooglePlayInstantParam());
                        json.put("installVersion", details.getInstallVersion() != null ? details.getInstallVersion() : "");

                        SharedPreferences prefs = prefs();
                        if (prefs != null)
                            prefs.edit().putString(KEY, json.toString()).apply();
                        finish(json);
                    } catch (Throwable e) {
                        fail(e.toString(), -1);
                    }
                }

                @Override
                public void onInstallReferrerServiceDisconnected() {
                    if (busy)
                        fail("disconnected", -1);
                }
            });
            return true;
        } catch (Throwable e) {
            fail(e.toString(), -1);
            return true;
        }
    }
}
