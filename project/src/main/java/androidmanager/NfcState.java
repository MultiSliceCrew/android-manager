package androidmanager;

import android.content.Context;
import android.content.Intent;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.provider.Settings;

public class NfcState {

    private static NfcAdapter adapter() {
        Context ctx = Utils.context();
        if (ctx == null)
            return null;
        try {
            return NfcAdapter.getDefaultAdapter(ctx);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isAvailable() {
        return adapter() != null;
    }

    public static boolean isEnabled() {
        NfcAdapter adapter = adapter();
        try {
            return adapter != null && adapter.isEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean openSettings() {
        Context ctx = Utils.activity() != null ? Utils.activity() : Utils.context();
        if (ctx == null)
            return false;
        try {
            Intent intent = new Intent(Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN ? Settings.ACTION_NFC_SETTINGS : Settings.ACTION_WIRELESS_SETTINGS);
            if (Utils.activity() == null)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
