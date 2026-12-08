package androidmanager;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import org.haxe.lime.HaxeObject;
import org.json.JSONArray;
import org.json.JSONObject;

public class FileManager {

    private static ContentResolver resolver() {
        Context ctx = Utils.context();
        return ctx != null ? ctx.getContentResolver() : null;
    }

    private static String[] splitMimeTypes(String mimeTypes) {
        if (mimeTypes == null || mimeTypes.trim().isEmpty())
            return new String[]{ "*/*" };

        String[] parts = mimeTypes.split(",");
        for (int i = 0; i < parts.length; i++)
            parts[i] = parts[i].trim();
        return parts;
    }

    public static boolean pickFile(int requestCode, String mimeTypes, boolean multiple) {
        String[] types = splitMimeTypes(mimeTypes);

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(types.length == 1 ? types[0] : "*/*");
        if (types.length > 1)
            intent.putExtra(Intent.EXTRA_MIME_TYPES, types);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        return Utils.startForResult(intent, requestCode);
    }

    public static boolean pickDirectory(int requestCode, String initialUri) {
        if (Build.VERSION.SDK_INT < 21)
            return false;

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);

        if (Build.VERSION.SDK_INT >= 26 && initialUri != null && !initialUri.isEmpty())
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(initialUri));

        return Utils.startForResult(intent, requestCode);
    }

    public static boolean createDocument(int requestCode, String fileName, String mimeType) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mimeType == null || mimeType.isEmpty() ? "application/octet-stream" : mimeType);
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        return Utils.startForResult(intent, requestCode);
    }

    public static boolean takePersistablePermission(String uri) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return false;

        try {
            cr.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            return true;
        } catch (Exception e) {
            try {
                cr.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    public static void releasePersistablePermission(String uri) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return;

        try {
            cr.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
        }
    }

    public static String getPersistedUris() {
        JSONArray array = new JSONArray();
        ContentResolver cr = resolver();
        if (cr == null)
            return array.toString();

        for (UriPermission permission : cr.getPersistedUriPermissions())
            array.put(permission.getUri().toString());

        return array.toString();
    }

    public static String getUriInfo(String uri) {
        JSONObject json = new JSONObject();
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return json.toString();

        Cursor cursor = null;
        try {
            Uri parsed = Uri.parse(uri);
            json.put("uri", uri);
            json.put("mimeType", cr.getType(parsed) != null ? cr.getType(parsed) : "");

            cursor = cr.query(parsed, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                int modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);

                json.put("name", nameIndex >= 0 ? cursor.getString(nameIndex) : parsed.getLastPathSegment());
                json.put("size", sizeIndex >= 0 && !cursor.isNull(sizeIndex) ? (double) cursor.getLong(sizeIndex) : -1);
                json.put("lastModified", modifiedIndex >= 0 && !cursor.isNull(modifiedIndex) ? (double) cursor.getLong(modifiedIndex) : -1);
            }
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
        } finally {
            if (cursor != null)
                cursor.close();
        }
        return json.toString();
    }

    private static long copyStream(InputStream in, OutputStream out) throws Exception {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            total += read;
        }
        out.flush();
        return total;
    }

    public static boolean copyUriToFile(String uri, String path) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null || path == null)
            return false;

        try {
            File target = new File(path);
            File parent = target.getParentFile();
            if (parent != null && !parent.exists())
                parent.mkdirs();

            try (InputStream in = cr.openInputStream(Uri.parse(uri)); OutputStream out = new FileOutputStream(target)) {
                if (in == null)
                    return false;
                copyStream(in, out);
            }
            return true;
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return false;
        }
    }

    public static boolean copyFileToUri(String path, String uri) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null || path == null)
            return false;

        try (InputStream in = new FileInputStream(path); OutputStream out = cr.openOutputStream(Uri.parse(uri), "wt")) {
            if (out == null)
                return false;
            copyStream(in, out);
            return true;
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return false;
        }
    }

    public static String readUriAsString(String uri) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return null;

        try (InputStream in = cr.openInputStream(Uri.parse(uri))) {
            if (in == null)
                return null;

            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            copyStream(in, out);
            return out.toString("UTF-8");
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return null;
        }
    }

    public static boolean writeStringToUri(String uri, String content) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return false;

        try (OutputStream out = cr.openOutputStream(Uri.parse(uri), "wt")) {
            if (out == null)
                return false;
            out.write((content == null ? "" : content).getBytes("UTF-8"));
            out.flush();
            return true;
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return false;
        }
    }

    private static Uri documentUriFromTree(Uri treeUri) {
        String documentId = DocumentsContract.isDocumentUri(Utils.context(), treeUri)
            ? DocumentsContract.getDocumentId(treeUri)
            : DocumentsContract.getTreeDocumentId(treeUri);
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId);
    }

    private static JSONArray listChildren(Uri treeUri, Uri documentUri) throws Exception {
        JSONArray array = new JSONArray();
        ContentResolver cr = resolver();
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getDocumentId(documentUri));

        String[] projection = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };

        try (Cursor cursor = cr.query(childrenUri, projection, null, null, null)) {
            if (cursor == null)
                return array;

            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String mime = cursor.getString(2);
                JSONObject entry = new JSONObject();
                entry.put("name", cursor.getString(1));
                entry.put("uri", DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString());
                entry.put("mimeType", mime != null ? mime : "");
                entry.put("isDirectory", DocumentsContract.Document.MIME_TYPE_DIR.equals(mime));
                entry.put("size", cursor.isNull(3) ? -1 : (double) cursor.getLong(3));
                entry.put("lastModified", cursor.isNull(4) ? -1 : (double) cursor.getLong(4));
                array.put(entry);
            }
        }
        return array;
    }

    public static String listDirectory(String treeUri) {
        if (treeUri == null || Build.VERSION.SDK_INT < 21)
            return "[]";

        try {
            Uri tree = Uri.parse(treeUri);
            return listChildren(tree, documentUriFromTree(tree)).toString();
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return "[]";
        }
    }

    private static int copyTree(Uri treeUri, Uri documentUri, File destination, HaxeObject progress, int[] counter) throws Exception {
        if (!destination.exists())
            destination.mkdirs();

        JSONArray children = listChildren(treeUri, documentUri);
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.getJSONObject(i);
            String name = child.getString("name");
            Uri childUri = Uri.parse(child.getString("uri"));
            File target = new File(destination, name);

            if (child.getBoolean("isDirectory")) {
                copyTree(treeUri, childUri, target, progress, counter);
                continue;
            }

            try (InputStream in = resolver().openInputStream(childUri); OutputStream out = new FileOutputStream(target)) {
                if (in != null)
                    copyStream(in, out);
            }

            counter[0]++;
            if (progress != null) {
                try {
                    progress.call("onProgress", new Object[]{ counter[0], target.getAbsolutePath() });
                } catch (Exception ignored) {
                }
            }
        }
        return counter[0];
    }

    public static int copyTreeToPath(String treeUri, String path) {
        if (treeUri == null || path == null || Build.VERSION.SDK_INT < 21)
            return -1;

        try {
            Uri tree = Uri.parse(treeUri);
            return copyTree(tree, documentUriFromTree(tree), new File(path), null, new int[]{ 0 });
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return -1;
        }
    }

    public static void copyTreeToPathAsync(final String treeUri, final String path, final HaxeObject listener) {
        new Thread(() -> {
            int count = -1;
            String error = "";
            try {
                Uri tree = Uri.parse(treeUri);
                count = copyTree(tree, documentUriFromTree(tree), new File(path), listener, new int[]{ 0 });
            } catch (Exception e) {
                error = e.toString();
                Log.e(Utils.LOG_TAG, error);
            }

            if (listener != null) {
                try {
                    listener.call("onComplete", new Object[]{ count, error });
                } catch (Exception ignored) {
                }
            }
        }, "AndroidManager-CopyTree").start();
    }

    private static final String SYNC_MANIFEST = ".am-sync.json";

    private static void collectTree(Uri treeUri, Uri documentUri, String prefix, JSONObject out) throws Exception {
        JSONArray children = listChildren(treeUri, documentUri);
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.getJSONObject(i);
            String name = child.getString("name");
            if (name.equals(SYNC_MANIFEST) || name.contains("/") || name.equals("..") || name.equals("."))
                continue;
            String relative = prefix.isEmpty() ? name : prefix + "/" + name;
            if (child.getBoolean("isDirectory"))
                collectTree(treeUri, Uri.parse(child.getString("uri")), relative, out);
            else
                out.put(relative, child);
        }
    }

    private static void collectLocal(File folder, String prefix, java.util.List<String> out) {
        File[] files = folder.listFiles();
        if (files == null)
            return;
        for (File file : files) {
            String relative = prefix.isEmpty() ? file.getName() : prefix + "/" + file.getName();
            if (file.isDirectory())
                collectLocal(file, relative, out);
            else if (!relative.equals(SYNC_MANIFEST))
                out.add(relative);
        }
    }

    private static void removeEmptyFolders(File folder, boolean keepRoot) {
        File[] files = folder.listFiles();
        if (files != null)
            for (File file : files)
                if (file.isDirectory())
                    removeEmptyFolders(file, false);
        String[] left = folder.list();
        if (!keepRoot && left != null && left.length == 0)
            folder.delete();
    }

    public static void syncTreeToPathAsync(final String treeUri, final String path, final boolean deleteMissing, final HaxeObject listener) {
        new Thread(() -> {
            JSONObject summary = new JSONObject();
            int copied = 0;
            int unchanged = 0;
            int deleted = 0;
            int failed = 0;
            String error = "";
            try {
                if (Build.VERSION.SDK_INT < 21)
                    throw new Exception("Needs Android 5 or newer");
                Uri tree = Uri.parse(treeUri);
                File root = new File(path);
                if (!root.exists())
                    root.mkdirs();

                JSONObject remote = new JSONObject();
                collectTree(tree, documentUriFromTree(tree), "", remote);

                File manifestFile = new File(root, SYNC_MANIFEST);
                JSONObject previous = new JSONObject();
                if (manifestFile.exists()) {
                    try (InputStream in = new FileInputStream(manifestFile)) {
                        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                        copyStream(in, bytes);
                        previous = new JSONObject(bytes.toString("UTF-8"));
                    } catch (Exception ignored) {
                        previous = new JSONObject();
                    }
                }

                JSONObject next = new JSONObject();
                java.util.Iterator<String> keys = remote.keys();
                int total = remote.length();
                int done = 0;
                while (keys.hasNext()) {
                    String relative = keys.next();
                    JSONObject entry = remote.getJSONObject(relative);
                    double size = entry.optDouble("size", -1);
                    double modified = entry.optDouble("lastModified", -1);
                    File target = new File(root, relative);
                    JSONObject known = previous.optJSONObject(relative);
                    boolean same = known != null && target.exists() && known.optDouble("size", -2) == size && known.optDouble("lastModified", -2) == modified && (size < 0 || target.length() == (long) size);
                    if (same) {
                        unchanged++;
                        next.put(relative, known);
                    } else {
                        try {
                            File parent = target.getParentFile();
                            if (parent != null && !parent.exists())
                                parent.mkdirs();
                            File temp = new File(target.getAbsolutePath() + ".am-part");
                            try (InputStream in = resolver().openInputStream(Uri.parse(entry.getString("uri"))); OutputStream out = new FileOutputStream(temp)) {
                                if (in == null)
                                    throw new Exception("Could not open " + relative);
                                copyStream(in, out);
                            }
                            if (target.exists())
                                target.delete();
                            if (!temp.renameTo(target))
                                throw new Exception("Could not move " + relative);
                            JSONObject stamp = new JSONObject();
                            stamp.put("size", size);
                            stamp.put("lastModified", modified);
                            next.put(relative, stamp);
                            copied++;
                        } catch (Exception e) {
                            failed++;
                            Log.w(Utils.LOG_TAG, "sync " + relative + ": " + e);
                        }
                    }
                    done++;
                    if (listener != null) {
                        try {
                            listener.call("onProgress", new Object[]{ done, total, relative });
                        } catch (Exception ignored) {
                        }
                    }
                }

                if (deleteMissing) {
                    java.util.List<String> local = new java.util.ArrayList<>();
                    collectLocal(root, "", local);
                    for (String relative : local) {
                        if (remote.has(relative))
                            continue;
                        if (new File(root, relative).delete())
                            deleted++;
                    }
                    removeEmptyFolders(root, true);
                }

                try (OutputStream out = new FileOutputStream(manifestFile)) {
                    out.write(next.toString().getBytes("UTF-8"));
                }
            } catch (Exception e) {
                error = e.toString();
                Log.e(Utils.LOG_TAG, error);
            }

            try {
                summary.put("copied", copied);
                summary.put("unchanged", unchanged);
                summary.put("deleted", deleted);
                summary.put("failed", failed);
                summary.put("error", error);
            } catch (Exception ignored) {
            }
            if (listener != null) {
                try {
                    listener.call("onComplete", new Object[]{ summary.toString() });
                } catch (Exception ignored) {
                }
            }
        }, "AndroidManager-SyncTree").start();
    }

    public static void extractZipFromUriAsync(final String uri, final String path, final boolean overwrite, final String stripPrefix, final HaxeObject listener) {
        new Thread(() -> {
            int count = -1;
            String error = "";
            ContentResolver cr = resolver();
            try {
                if (cr == null || uri == null || path == null)
                    throw new Exception("Missing context, uri or path");
                File root = new File(path).getCanonicalFile();
                if (!root.exists() && !root.mkdirs())
                    throw new Exception("Cannot create " + root.getAbsolutePath());
                long total = 0;
                try (Cursor cursor = cr.query(Uri.parse(uri), new String[]{ OpenableColumns.SIZE }, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0))
                        total = cursor.getLong(0);
                } catch (Exception ignored) {
                }
                String prefix = stripPrefix == null ? "" : stripPrefix;
                count = 0;
                byte[] buffer = new byte[64 * 1024];
                long lastReport = 0;
                try (InputStream raw = cr.openInputStream(Uri.parse(uri))) {
                    if (raw == null)
                        throw new Exception("Cannot open " + uri);
                    CountingStream counted = new CountingStream(raw);
                    try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(counted))) {
                        java.util.zip.ZipEntry entry;
                        while ((entry = zip.getNextEntry()) != null) {
                            String name = entry.getName().replace('\\', '/');
                            if (!prefix.isEmpty()) {
                                if (!name.startsWith(prefix))
                                    continue;
                                name = name.substring(prefix.length());
                            }
                            if (name.isEmpty() || name.startsWith("__MACOSX/"))
                                continue;
                            File target = new File(root, name).getCanonicalFile();
                            if (!target.getPath().equals(root.getPath()) && !target.getPath().startsWith(root.getPath() + File.separator))
                                throw new Exception("Blocked unsafe entry: " + entry.getName());
                            if (entry.isDirectory()) {
                                target.mkdirs();
                                continue;
                            }
                            if (target.exists() && !overwrite)
                                continue;
                            File parent = target.getParentFile();
                            if (parent != null)
                                parent.mkdirs();
                            try (OutputStream out = new FileOutputStream(target)) {
                                int read;
                                while ((read = zip.read(buffer)) > 0)
                                    out.write(buffer, 0, read);
                            }
                            count++;
                            long now = System.currentTimeMillis();
                            if (listener != null && now - lastReport >= 50) {
                                lastReport = now;
                                try {
                                    listener.call("onProgress", new Object[]{ (double) counted.count, (double) total, name });
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    }
                }
            } catch (Exception e) {
                error = e.toString();
                Log.e(Utils.LOG_TAG, error);
            }

            if (listener != null) {
                try {
                    listener.call("onComplete", new Object[]{ count, error });
                } catch (Exception ignored) {
                }
            }
        }, "AndroidManager-ExtractZip").start();
    }

    public static String listZipFromUri(String uri, int limit) {
        JSONArray result = new JSONArray();
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return result.toString();
        try (InputStream raw = cr.openInputStream(Uri.parse(uri))) {
            if (raw == null)
                return result.toString();
            try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new java.io.BufferedInputStream(raw))) {
                java.util.zip.ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null && (limit <= 0 || result.length() < limit))
                    result.put(entry.getName());
            }
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
        }
        return result.toString();
    }

    private static class CountingStream extends java.io.FilterInputStream {
        long count = 0;

        CountingStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws java.io.IOException {
            int value = super.read();
            if (value >= 0)
                count++;
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws java.io.IOException {
            int read = super.read(b, off, len);
            if (read > 0)
                count += read;
            return read;
        }

        @Override
        public long skip(long n) throws java.io.IOException {
            long skipped = super.skip(n);
            count += skipped;
            return skipped;
        }
    }

    public static boolean deleteDocument(String uri) {
        ContentResolver cr = resolver();
        if (cr == null || uri == null)
            return false;

        try {
            return DocumentsContract.deleteDocument(cr, Uri.parse(uri));
        } catch (Exception e) {
            Log.e(Utils.LOG_TAG, e.toString());
            return false;
        }
    }

    public static boolean openUri(String uri, String mimeType) {
        if (uri == null)
            return false;

        Intent intent = new Intent(Intent.ACTION_VIEW);
        Uri parsed = Uri.parse(uri);
        if (mimeType != null && !mimeType.isEmpty())
            intent.setDataAndType(parsed, mimeType);
        else
            intent.setData(parsed);

        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        return Utils.startActivity(intent);
    }

    public static void scanMedia(String path) {
        Context ctx = Utils.context();
        if (ctx == null || path == null)
            return;

        MediaScannerConnection.scanFile(ctx, new String[]{ path }, null, null);
    }
}
