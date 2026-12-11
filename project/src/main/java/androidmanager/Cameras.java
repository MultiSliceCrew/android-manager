package androidmanager;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.util.Size;

import org.json.JSONArray;
import org.json.JSONObject;

public class Cameras {

    private static CameraManager manager() {
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP)
            return null;
        try {
            return (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int getCount() {
        CameraManager cm = manager();
        if (cm == null)
            return 0;
        try {
            return cm.getCameraIdList().length;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static String listCameras() {
        JSONArray list = new JSONArray();
        CameraManager cm = manager();
        if (cm == null)
            return list.toString();
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                JSONObject o = new JSONObject();
                o.put("id", id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                o.put("facing", facing == null ? "unknown" : facing == CameraCharacteristics.LENS_FACING_FRONT ? "front" : facing == CameraCharacteristics.LENS_FACING_BACK ? "back" : "external");
                Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                o.put("flash", flash != null && flash);
                Integer orientation = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
                o.put("orientation", orientation == null ? 0 : orientation);
                float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                o.put("focalLength", focal != null && focal.length > 0 ? focal[0] : 0);
                Integer level = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
                o.put("hardwareLevel", level == null ? -1 : level);
                int maxW = 0, maxH = 0;
                StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map != null) {
                    Size[] sizes = map.getOutputSizes(ImageFormat.JPEG);
                    if (sizes != null)
                        for (Size s : sizes)
                            if ((long) s.getWidth() * s.getHeight() > (long) maxW * maxH) {
                                maxW = s.getWidth();
                                maxH = s.getHeight();
                            }
                }
                o.put("maxWidth", maxW);
                o.put("maxHeight", maxH);
                int torchLevels = 1;
                if (Build.VERSION.SDK_INT >= 33) {
                    Integer t = c.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
                    if (t != null)
                        torchLevels = t;
                }
                o.put("torchLevels", flash != null && flash ? torchLevels : 0);
                list.put(o);
            }
        } catch (Throwable ignored) {
        }
        return list.toString();
    }

    public static boolean setTorchStrength(String id, int level) {
        CameraManager cm = manager();
        if (cm == null || Build.VERSION.SDK_INT < 33)
            return false;
        try {
            if (level <= 0) {
                cm.setTorchMode(id, false);
                return true;
            }
            cm.turnOnTorchWithStrengthLevel(id, level);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
