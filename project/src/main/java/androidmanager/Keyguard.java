package androidmanager;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;

public class Keyguard {

    private static volatile int lastDismissResult = 0;

    private static KeyguardManager manager() {
        Context ctx = Utils.context();
        if (ctx == null)
            return null;
        try {
            return (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isKeyguardLocked() {
        KeyguardManager manager = manager();
        return manager != null && manager.isKeyguardLocked();
    }

    public static boolean isKeyguardSecure() {
        KeyguardManager manager = manager();
        return manager != null && manager.isKeyguardSecure();
    }

    public static boolean isDeviceLocked() {
        KeyguardManager manager = manager();
        if (manager == null)
            return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1)
            return manager.isDeviceLocked();
        return manager.isKeyguardLocked();
    }

    public static boolean isDeviceSecure() {
        KeyguardManager manager = manager();
        if (manager == null)
            return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            return manager.isDeviceSecure();
        return manager.isKeyguardSecure();
    }

    public static boolean requestDismiss() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return false;
        final Activity activity = Utils.activity();
        final KeyguardManager manager = manager();
        if (activity == null || manager == null)
            return false;
        lastDismissResult = 0;
        Utils.runOnUi(new Runnable() {
            @Override
            public void run() {
                try {
                    manager.requestDismissKeyguard(activity, new KeyguardManager.KeyguardDismissCallback() {
                        @Override
                        public void onDismissSucceeded() {
                            lastDismissResult = 1;
                        }

                        @Override
                        public void onDismissCancelled() {
                            lastDismissResult = 2;
                        }

                        @Override
                        public void onDismissError() {
                            lastDismissResult = 3;
                        }
                    });
                } catch (Throwable ignored) {
                    lastDismissResult = 3;
                }
            }
        });
        return true;
    }

    public static int pollDismissResult() {
        int result = lastDismissResult;
        if (result != 0)
            lastDismissResult = 0;
        return result;
    }
}
