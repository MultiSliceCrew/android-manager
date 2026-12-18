package androidmanager;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Size;
import android.view.Surface;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

public class CameraCapture {

    private static final int MAX_EVENTS = 64;
    private static final Object lock = new Object();
    private static final Object frameLock = new Object();
    private static JSONArray pending = new JSONArray();

    private static HandlerThread thread = null;
    private static Handler handler = null;

    private static CameraDevice device = null;
    private static CameraCaptureSession session = null;
    private static ImageReader previewReader = null;
    private static ImageReader photoReader = null;
    private static CaptureRequest.Builder previewRequest = null;

    private static String cameraId = "";
    private static int sensorOrientation = 0;
    private static boolean front = false;
    private static boolean mirror = true;
    private static boolean rotate = true;
    private static boolean flashAvailable = false;
    private static Rect activeArray = null;
    private static float maxZoom = 1f;
    private static float zoom = 1f;
    private static boolean torch = false;

    private static volatile boolean opening = false;
    private static volatile boolean open = false;
    private static volatile boolean photoBusy = false;
    private static int photoId = 0;
    private static String photoPath = "";

    private static byte[] frame = null;
    private static int frameWidth = 0;
    private static int frameHeight = 0;
    private static long frameId = 0;
    private static byte[] back = null;
    private static byte[] planeY = null;
    private static byte[] planeU = null;
    private static byte[] planeV = null;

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

    private static CameraManager manager() {
        Context ctx = Utils.context();
        if (ctx == null || Build.VERSION.SDK_INT < 21)
            return null;
        try {
            return (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        } catch (Throwable e) {
            return null;
        }
    }

    public static boolean isSupported() {
        CameraManager cm = manager();
        if (cm == null)
            return false;
        try {
            return cm.getCameraIdList().length > 0;
        } catch (Throwable e) {
            return false;
        }
    }

    public static boolean hasPermission() {
        Context ctx = Utils.context();
        if (ctx == null)
            return false;
        if (Build.VERSION.SDK_INT < 23)
            return true;
        return ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isOpen() {
        return open;
    }

    public static boolean isOpening() {
        return opening;
    }

    public static boolean isPhotoBusy() {
        return photoBusy;
    }

    public static String getCameraId() {
        return cameraId;
    }

    public static boolean isFront() {
        return front;
    }

    public static float getMaxZoom() {
        return maxZoom;
    }

    public static float getZoom() {
        return zoom;
    }

    public static boolean hasFlash() {
        return flashAvailable;
    }

    public static double getFrameId() {
        synchronized (frameLock) {
            return frameId;
        }
    }

    public static int getFrameWidth() {
        synchronized (frameLock) {
            return frameWidth;
        }
    }

    public static int getFrameHeight() {
        synchronized (frameLock) {
            return frameHeight;
        }
    }

    public static String readFrame() {
        synchronized (frameLock) {
            if (frame == null)
                return "";
            return Base64.encodeToString(frame, Base64.NO_WRAP);
        }
    }

    private static Handler handler() {
        if (handler == null) {
            thread = new HandlerThread("AndroidManagerCamera");
            thread.start();
            handler = new Handler(thread.getLooper());
        }
        return handler;
    }

    private static String pickCamera(CameraManager cm, String wantedId, String facing) throws CameraAccessException {
        String[] ids = cm.getCameraIdList();
        if (wantedId != null && wantedId.length() > 0)
            for (String id : ids)
                if (id.equals(wantedId))
                    return id;

        int lens = "front".equals(facing) ? CameraCharacteristics.LENS_FACING_FRONT : "external".equals(facing) ? 2 : CameraCharacteristics.LENS_FACING_BACK;
        for (String id : ids) {
            Integer value = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (value != null && value == lens)
                return id;
        }
        return ids.length > 0 ? ids[0] : null;
    }

    private static Size pickSize(Size[] sizes, int width, int height) {
        if (sizes == null || sizes.length == 0)
            return null;

        long target = (long) width * height;
        double aspect = width > 0 && height > 0 ? (double) Math.max(width, height) / Math.min(width, height) : 4.0 / 3.0;
        Size best = null;
        double bestScore = Double.MAX_VALUE;
        for (Size size : sizes) {
            double sizeAspect = (double) Math.max(size.getWidth(), size.getHeight()) / Math.min(size.getWidth(), size.getHeight());
            double score = Math.abs((double) size.getWidth() * size.getHeight() - target) / Math.max(1, target) + Math.abs(sizeAspect - aspect) * 2;
            if (score < bestScore) {
                bestScore = score;
                best = size;
            }
        }
        return best;
    }

    private static Size largest(Size[] sizes, long limit) {
        Size best = null;
        if (sizes == null)
            return null;
        for (Size size : sizes) {
            long area = (long) size.getWidth() * size.getHeight();
            if (limit > 0 && area > limit)
                continue;
            if (best == null || area > (long) best.getWidth() * best.getHeight())
                best = size;
        }
        return best;
    }

    public static boolean open(final String json) {
        if (opening || open || manager() == null)
            return false;

        if (!hasPermission()) {
            queueError("Camera permission not granted");
            return false;
        }

        opening = true;
        handler().post(() -> begin(json));
        return true;
    }

    private static void begin(String json) {
        try {
            JSONObject options = json != null && json.length() > 0 ? new JSONObject(json) : new JSONObject();
            CameraManager cm = manager();
            if (cm == null)
                throw new IllegalStateException("No camera service");

            String id = pickCamera(cm, options.optString("cameraId", ""), options.optString("facing", "back"));
            if (id == null)
                throw new IllegalStateException("No camera found");

            CameraCharacteristics chars = cm.getCameraCharacteristics(id);
            StreamConfigurationMap map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null)
                throw new IllegalStateException("Camera has no stream configuration");

            Integer lens = chars.get(CameraCharacteristics.LENS_FACING);
            Integer orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION);
            Float digital = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);

            cameraId = id;
            front = lens != null && lens == CameraCharacteristics.LENS_FACING_FRONT;
            sensorOrientation = orientation != null ? orientation : 0;
            activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            maxZoom = digital != null && digital > 1f ? digital : 1f;
            flashAvailable = flash != null && flash;
            zoom = 1f;
            torch = false;
            mirror = options.optBoolean("mirror", true);
            rotate = options.optBoolean("rotate", true);

            Size preview = pickSize(map.getOutputSizes(ImageFormat.YUV_420_888), options.optInt("width", 640), options.optInt("height", 480));
            if (preview == null)
                throw new IllegalStateException("No preview size");

            previewReader = ImageReader.newInstance(preview.getWidth(), preview.getHeight(), ImageFormat.YUV_420_888, 2);
            previewReader.setOnImageAvailableListener(CameraCapture::onPreview, handler());

            if (options.optBoolean("photos", true)) {
                Size photo = largest(map.getOutputSizes(ImageFormat.JPEG), (long) options.optInt("photoMaxPixels", 0));
                if (photo != null) {
                    photoReader = ImageReader.newInstance(photo.getWidth(), photo.getHeight(), ImageFormat.JPEG, 2);
                    photoReader.setOnImageAvailableListener(CameraCapture::onPhoto, handler());
                }
            }

            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    device = camera;
                    createSession();
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    fail("Camera disconnected");
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    fail("Camera error " + error);
                }
            }, handler());
        } catch (SecurityException e) {
            fail("Camera permission not granted");
        } catch (Throwable e) {
            fail(e.toString());
        }
    }

    private static void createSession() {
        try {
            Surface previewSurface = previewReader.getSurface();
            java.util.List<Surface> surfaces = photoReader != null ? Arrays.asList(previewSurface, photoReader.getSurface()) : Arrays.asList(previewSurface);

            device.createCaptureSession(surfaces, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession configured) {
                    if (device == null) {
                        configured.close();
                        return;
                    }
                    session = configured;
                    try {
                        previewRequest = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        previewRequest.addTarget(previewReader.getSurface());
                        previewRequest.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                        previewRequest.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        repeat();

                        opening = false;
                        open = true;

                        JSONObject json = new JSONObject();
                        json.put("cameraId", cameraId);
                        json.put("front", front);
                        json.put("width", previewReader.getWidth());
                        json.put("height", previewReader.getHeight());
                        json.put("photoWidth", photoReader != null ? photoReader.getWidth() : 0);
                        json.put("photoHeight", photoReader != null ? photoReader.getHeight() : 0);
                        json.put("maxZoom", maxZoom);
                        json.put("flash", flashAvailable);
                        queue("opened", json);
                    } catch (Throwable e) {
                        fail(e.toString());
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession failed) {
                    fail("Camera session could not be configured");
                }
            }, handler());
        } catch (Throwable e) {
            fail(e.toString());
        }
    }

    private static void repeat() throws CameraAccessException {
        if (session == null || previewRequest == null)
            return;
        session.setRepeatingRequest(previewRequest.build(), null, handler());
    }

    private static int displayDegrees() {
        Activity activity = Utils.activity();
        if (activity == null)
            return 0;
        try {
            switch (activity.getWindowManager().getDefaultDisplay().getRotation()) {
                case Surface.ROTATION_90:
                    return 90;
                case Surface.ROTATION_180:
                    return 180;
                case Surface.ROTATION_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (Throwable e) {
            return 0;
        }
    }

    private static int frameRotation() {
        int degrees = displayDegrees();
        return front ? (sensorOrientation + degrees) % 360 : (sensorOrientation - degrees + 360) % 360;
    }

    private static byte[] copyPlane(Image.Plane plane, byte[] target) {
        ByteBuffer buffer = plane.getBuffer();
        int size = buffer.remaining();
        if (target == null || target.length < size)
            target = new byte[size];
        buffer.get(target, 0, size);
        return target;
    }

    private static void onPreview(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null)
                return;

            int width = image.getWidth();
            int height = image.getHeight();
            Image.Plane[] planes = image.getPlanes();
            planeY = copyPlane(planes[0], planeY);
            planeU = copyPlane(planes[1], planeU);
            planeV = copyPlane(planes[2], planeV);
            int yRow = planes[0].getRowStride();
            int yPixel = planes[0].getPixelStride();
            int uvRow = planes[1].getRowStride();
            int uvPixel = planes[1].getPixelStride();

            int rotation = rotate ? frameRotation() : 0;
            boolean flip = mirror && front;
            boolean swap = rotation == 90 || rotation == 270;
            int outWidth = swap ? height : width;
            int outHeight = swap ? width : height;
            int length = outWidth * outHeight * 4;

            byte[] out = back != null && back.length == length ? back : new byte[length];

            byte[] py = planeY;
            byte[] pu = planeU;
            byte[] pv = planeV;

            for (int y = 0; y < height; y++) {
                int yBase = y * yRow;
                int uvBase = (y >> 1) * uvRow;
                for (int x = 0; x < width; x++) {
                    int luma = py[yBase + x * yPixel] & 0xFF;
                    int uvIndex = uvBase + (x >> 1) * uvPixel;
                    int d = (pu[uvIndex] & 0xFF) - 128;
                    int e = (pv[uvIndex] & 0xFF) - 128;

                    int r = luma + ((1436 * e) >> 10);
                    int g = luma - ((352 * d + 731 * e) >> 10);
                    int b = luma + ((1815 * d) >> 10);
                    r = r < 0 ? 0 : (r > 255 ? 255 : r);
                    g = g < 0 ? 0 : (g > 255 ? 255 : g);
                    b = b < 0 ? 0 : (b > 255 ? 255 : b);

                    int dx;
                    int dy;
                    switch (rotation) {
                        case 90:
                            dx = height - 1 - y;
                            dy = x;
                            break;
                        case 180:
                            dx = width - 1 - x;
                            dy = height - 1 - y;
                            break;
                        case 270:
                            dx = y;
                            dy = width - 1 - x;
                            break;
                        default:
                            dx = x;
                            dy = y;
                    }
                    if (flip)
                        dx = outWidth - 1 - dx;

                    int index = (dy * outWidth + dx) << 2;
                    out[index] = (byte) r;
                    out[index + 1] = (byte) g;
                    out[index + 2] = (byte) b;
                    out[index + 3] = (byte) 0xFF;
                }
            }

            synchronized (frameLock) {
                back = frame;
                frame = out;
                frameWidth = outWidth;
                frameHeight = outHeight;
                frameId++;
            }
        } catch (Throwable e) {
            queueError(e.toString());
        } finally {
            if (image != null)
                image.close();
        }
    }

    public static boolean takePhoto(final int id, final String path, final int quality) {
        if (!open || photoBusy || photoReader == null || path == null || path.length() == 0)
            return false;

        photoBusy = true;
        handler().post(() -> {
            try {
                photoId = id;
                photoPath = path;
                CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                request.addTarget(photoReader.getSurface());
                request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                request.set(CaptureRequest.JPEG_ORIENTATION, frameRotation());
                request.set(CaptureRequest.JPEG_QUALITY, (byte) Math.max(1, Math.min(100, quality)));
                Rect crop = previewRequest != null ? previewRequest.get(CaptureRequest.SCALER_CROP_REGION) : null;
                if (crop != null)
                    request.set(CaptureRequest.SCALER_CROP_REGION, crop);
                if (torch)
                    request.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
                session.capture(request.build(), null, handler());
            } catch (Throwable e) {
                photoResult(false, 0, 0, e.toString());
            }
        });
        return true;
    }

    private static void onPhoto(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null)
                return;

            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);

            File file = new File(photoPath);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists())
                parent.mkdirs();

            FileOutputStream stream = new FileOutputStream(file);
            try {
                stream.write(bytes);
            } finally {
                stream.close();
            }

            int rotation = frameRotation();
            boolean swap = rotation == 90 || rotation == 270;
            photoResult(true, swap ? image.getHeight() : image.getWidth(), swap ? image.getWidth() : image.getHeight(), "");
        } catch (Throwable e) {
            photoResult(false, 0, 0, e.toString());
        } finally {
            if (image != null)
                image.close();
        }
    }

    private static void photoResult(boolean ok, int width, int height, String error) {
        photoBusy = false;
        try {
            JSONObject json = new JSONObject();
            json.put("id", photoId);
            json.put("ok", ok);
            json.put("path", ok ? photoPath : "");
            json.put("width", width);
            json.put("height", height);
            json.put("error", error != null ? error : "");
            queue("photo", json);
        } catch (Exception e) {
        }
    }

    public static boolean setZoom(final float value) {
        if (!open || activeArray == null)
            return false;

        handler().post(() -> {
            try {
                zoom = Math.max(1f, Math.min(maxZoom, value));
                int cropWidth = (int) (activeArray.width() / zoom);
                int cropHeight = (int) (activeArray.height() / zoom);
                int left = activeArray.left + (activeArray.width() - cropWidth) / 2;
                int top = activeArray.top + (activeArray.height() - cropHeight) / 2;
                previewRequest.set(CaptureRequest.SCALER_CROP_REGION, new Rect(left, top, left + cropWidth, top + cropHeight));
                repeat();
            } catch (Throwable e) {
                queueError(e.toString());
            }
        });
        return true;
    }

    public static boolean setTorch(final boolean value) {
        if (!open || !flashAvailable)
            return false;

        handler().post(() -> {
            try {
                torch = value;
                previewRequest.set(CaptureRequest.FLASH_MODE, value ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
                repeat();
            } catch (Throwable e) {
                queueError(e.toString());
            }
        });
        return true;
    }

    public static void close() {
        if (handler == null)
            return;
        handler.post(CameraCapture::release);
    }

    private static void fail(String message) {
        queueError(message);
        release();
    }

    private static void release() {
        boolean wasOpen = open;
        open = false;
        opening = false;
        if (photoBusy)
            photoResult(false, 0, 0, "Camera closed");

        try {
            if (session != null)
                session.close();
        } catch (Throwable e) {
        }
        try {
            if (device != null)
                device.close();
        } catch (Throwable e) {
        }
        try {
            if (previewReader != null)
                previewReader.close();
        } catch (Throwable e) {
        }
        try {
            if (photoReader != null)
                photoReader.close();
        } catch (Throwable e) {
        }

        session = null;
        device = null;
        previewReader = null;
        photoReader = null;
        previewRequest = null;
        torch = false;

        synchronized (frameLock) {
            frame = null;
            frameWidth = 0;
            frameHeight = 0;
            back = null;
        }

        if (wasOpen)
            queue("closed", null);
    }
}
