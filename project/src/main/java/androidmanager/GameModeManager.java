package androidmanager;

import android.app.GameManager;
import android.app.GameState;
import android.content.Context;
import android.os.Build;

public class GameModeManager {

    private static volatile boolean loading = false;
    private static volatile int lastState = 0;

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    public static boolean isStateSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    private static GameManager manager() {
        if (!isSupported())
            return null;
        Context ctx = Utils.context();
        if (ctx == null)
            return null;
        try {
            return ctx.getSystemService(GameManager.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int getGameMode() {
        GameManager manager = manager();
        if (manager == null)
            return 0;
        try {
            return manager.getGameMode();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static boolean setGameState(boolean isLoading, int mode) {
        if (!isStateSupported())
            return false;
        GameManager manager = manager();
        if (manager == null)
            return false;
        try {
            manager.setGameState(new GameState(isLoading, mode));
            loading = isLoading;
            lastState = mode;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isLoading() {
        return loading;
    }

    public static int lastState() {
        return lastState;
    }
}
