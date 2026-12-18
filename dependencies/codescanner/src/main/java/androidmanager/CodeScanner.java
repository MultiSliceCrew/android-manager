package androidmanager;

import android.app.Activity;
import android.os.SystemClock;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import org.json.JSONArray;
import org.json.JSONObject;

public class CodeScanner {

    private static final int MAX_EVENTS = 32;
    private static final Object lock = new Object();
    private static JSONArray pending = new JSONArray();
    private static volatile boolean scanning = false;

    private static void queue(JSONObject json) {
        try {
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

    public static boolean isAvailable() {
        return Utils.context() != null;
    }

    public static boolean isScanning() {
        return scanning;
    }

    private static int formatOf(String name) {
        switch (name) {
            case "qr": return Barcode.FORMAT_QR_CODE;
            case "aztec": return Barcode.FORMAT_AZTEC;
            case "code128": return Barcode.FORMAT_CODE_128;
            case "code39": return Barcode.FORMAT_CODE_39;
            case "code93": return Barcode.FORMAT_CODE_93;
            case "codabar": return Barcode.FORMAT_CODABAR;
            case "dataMatrix": return Barcode.FORMAT_DATA_MATRIX;
            case "ean13": return Barcode.FORMAT_EAN_13;
            case "ean8": return Barcode.FORMAT_EAN_8;
            case "itf": return Barcode.FORMAT_ITF;
            case "pdf417": return Barcode.FORMAT_PDF417;
            case "upcA": return Barcode.FORMAT_UPC_A;
            case "upcE": return Barcode.FORMAT_UPC_E;
            default: return 0;
        }
    }

    private static String nameOf(int format) {
        switch (format) {
            case Barcode.FORMAT_QR_CODE: return "qr";
            case Barcode.FORMAT_AZTEC: return "aztec";
            case Barcode.FORMAT_CODE_128: return "code128";
            case Barcode.FORMAT_CODE_39: return "code39";
            case Barcode.FORMAT_CODE_93: return "code93";
            case Barcode.FORMAT_CODABAR: return "codabar";
            case Barcode.FORMAT_DATA_MATRIX: return "dataMatrix";
            case Barcode.FORMAT_EAN_13: return "ean13";
            case Barcode.FORMAT_EAN_8: return "ean8";
            case Barcode.FORMAT_ITF: return "itf";
            case Barcode.FORMAT_PDF417: return "pdf417";
            case Barcode.FORMAT_UPC_A: return "upcA";
            case Barcode.FORMAT_UPC_E: return "upcE";
            default: return "unknown";
        }
    }

    private static String kindOf(int type) {
        switch (type) {
            case Barcode.TYPE_URL: return "url";
            case Barcode.TYPE_TEXT: return "text";
            case Barcode.TYPE_WIFI: return "wifi";
            case Barcode.TYPE_EMAIL: return "email";
            case Barcode.TYPE_PHONE: return "phone";
            case Barcode.TYPE_SMS: return "sms";
            case Barcode.TYPE_GEO: return "geo";
            case Barcode.TYPE_CONTACT_INFO: return "contact";
            case Barcode.TYPE_CALENDAR_EVENT: return "calendar";
            case Barcode.TYPE_PRODUCT: return "product";
            case Barcode.TYPE_ISBN: return "isbn";
            case Barcode.TYPE_DRIVER_LICENSE: return "license";
            default: return "unknown";
        }
    }

    private static void result(boolean ok, boolean canceled, Barcode barcode, String error) {
        scanning = false;
        try {
            JSONObject json = new JSONObject();
            json.put("type", "scan");
            json.put("ok", ok);
            json.put("canceled", canceled);
            json.put("error", error != null ? error : "");
            if (barcode != null) {
                String raw = barcode.getRawValue();
                String display = barcode.getDisplayValue();
                json.put("value", raw != null ? raw : "");
                json.put("display", display != null ? display : "");
                json.put("format", nameOf(barcode.getFormat()));
                json.put("kind", kindOf(barcode.getValueType()));
                if (barcode.getUrl() != null && barcode.getUrl().getUrl() != null)
                    json.put("url", barcode.getUrl().getUrl());
                if (barcode.getWifi() != null) {
                    JSONObject wifi = new JSONObject();
                    wifi.put("ssid", barcode.getWifi().getSsid() != null ? barcode.getWifi().getSsid() : "");
                    wifi.put("password", barcode.getWifi().getPassword() != null ? barcode.getWifi().getPassword() : "");
                    wifi.put("encryption", barcode.getWifi().getEncryptionType());
                    json.put("wifi", wifi);
                }
            }
            queue(json);
        } catch (Exception e) {
        }
    }

    public static boolean scan(String formats, boolean autoZoom, boolean manualInput) {
        Activity activity = Utils.activity();
        if (activity == null || scanning)
            return false;

        try {
            GmsBarcodeScannerOptions.Builder builder = new GmsBarcodeScannerOptions.Builder();
            int first = 0;
            int[] more = new int[0];
            if (formats != null && formats.length() > 0) {
                JSONArray list = new JSONArray(formats);
                java.util.ArrayList<Integer> values = new java.util.ArrayList<>();
                for (int i = 0; i < list.length(); i++) {
                    int value = formatOf(list.optString(i, ""));
                    if (value != 0 && !values.contains(value))
                        values.add(value);
                }
                if (values.size() > 0) {
                    first = values.get(0);
                    more = new int[values.size() - 1];
                    for (int i = 1; i < values.size(); i++)
                        more[i - 1] = values.get(i);
                }
            }
            if (first != 0)
                builder.setBarcodeFormats(first, more);
            if (autoZoom)
                builder.enableAutoZoom();
            if (manualInput)
                builder.allowManualInput();

            final GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(activity, builder.build());
            scanning = true;
            Utils.runOnUi(() -> scanner.startScan()
                .addOnSuccessListener(barcode -> result(true, false, barcode, ""))
                .addOnCanceledListener(() -> result(false, true, null, ""))
                .addOnFailureListener(e -> {
                    boolean canceled = e instanceof MlKitException && ((MlKitException) e).getErrorCode() == MlKitException.CODE_SCANNER_CANCELLED;
                    result(false, canceled, null, e.toString());
                }));
            return true;
        } catch (Throwable e) {
            result(false, false, null, e.toString());
            return true;
        }
    }

    public static boolean prepare() {
        Activity activity = Utils.activity();
        if (activity == null)
            return false;

        try {
            ModuleInstallClient client = ModuleInstall.getClient(activity);
            ModuleInstallRequest request = ModuleInstallRequest.newBuilder().addApi(GmsBarcodeScanning.getClient(activity)).build();
            client.installModules(request)
                .addOnSuccessListener(response -> {
                    try {
                        JSONObject json = new JSONObject();
                        json.put("type", "ready");
                        json.put("ok", true);
                        json.put("error", "");
                        queue(json);
                    } catch (Exception e) {
                    }
                })
                .addOnFailureListener(e -> {
                    try {
                        JSONObject json = new JSONObject();
                        json.put("type", "ready");
                        json.put("ok", false);
                        json.put("error", e.toString());
                        queue(json);
                    } catch (Exception ignored) {
                    }
                });
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
