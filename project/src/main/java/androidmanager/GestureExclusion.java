package androidmanager;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import java.util.ArrayList;
import java.util.List;

public class GestureExclusion {

    private static final int MAX_BAND_DP = 200;
    private static final int MIN_WIDTH_DP = 40;

    private static boolean left = false;
    private static boolean right = false;
    private static float center = 0.75f;
    private static View attached = null;
    private static View.OnLayoutChangeListener listener = null;

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 29;
    }

    public static boolean isActive() {
        return left || right;
    }

    public static void setEdges(final boolean excludeLeft, final boolean excludeRight, final float centerY) {
        left = excludeLeft;
        right = excludeRight;
        center = Math.max(0f, Math.min(1f, centerY));
        Utils.runOnUi(GestureExclusion::apply);
    }

    public static void clear() {
        setEdges(false, false, center);
    }

    @android.annotation.TargetApi(29)
    public static String getEdgeInsets() {
        if (Build.VERSION.SDK_INT < 29)
            return "0,0,0,0";
        Activity activity = Utils.activity();
        if (activity == null || activity.getWindow() == null)
            return "0,0,0,0";
        WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
        if (insets == null)
            return "0,0,0,0";
        android.graphics.Insets gesture = insets.getSystemGestureInsets();
        return gesture.left + "," + gesture.top + "," + gesture.right + "," + gesture.bottom;
    }

    @android.annotation.TargetApi(29)
    private static void apply() {
        if (Build.VERSION.SDK_INT < 29)
            return;
        Activity activity = Utils.activity();
        if (activity == null || activity.getWindow() == null)
            return;
        View view = activity.getWindow().getDecorView();
        if (attached != view) {
            if (attached != null && listener != null)
                attached.removeOnLayoutChangeListener(listener);
            listener = (changed, l, t, r, b, oldL, oldT, oldR, oldB) -> update(changed);
            view.addOnLayoutChangeListener(listener);
            attached = view;
        }
        update(view);
    }

    @android.annotation.TargetApi(29)
    private static void update(View view) {
        if (Build.VERSION.SDK_INT < 29 || view == null)
            return;
        List<Rect> rects = new ArrayList<>();
        int width = view.getWidth();
        int height = view.getHeight();
        if ((left || right) && width > 0 && height > 0) {
            float density = view.getResources().getDisplayMetrics().density;
            int band = Math.min(height, Math.round(MAX_BAND_DP * density));
            int minimum = Math.round(MIN_WIDTH_DP * density);
            int leftWidth = minimum;
            int rightWidth = minimum;
            WindowInsets insets = view.getRootWindowInsets();
            if (insets != null) {
                android.graphics.Insets gesture = insets.getSystemGestureInsets();
                leftWidth = Math.max(minimum, gesture.left);
                rightWidth = Math.max(minimum, gesture.right);
            }
            int top = Math.round(height * center) - band / 2;
            top = Math.max(0, Math.min(height - band, top));
            if (left)
                rects.add(new Rect(0, top, leftWidth, top + band));
            if (right)
                rects.add(new Rect(width - rightWidth, top, width, top + band));
        }
        view.setSystemGestureExclusionRects(rects);
    }
}
