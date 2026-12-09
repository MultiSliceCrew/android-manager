package androidmanager;

import android.os.Process;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class Logcat {

    private static List<String> run(String[] command) {
        List<String> lines = new ArrayList<>();
        java.lang.Process process = null;
        try {
            process = Runtime.getRuntime().exec(command);
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null)
                lines.add(line);
            reader.close();
            process.waitFor();
        } catch (Exception ignored) {
        } finally {
            if (process != null)
                process.destroy();
        }
        return lines;
    }

    private static String[] command(int lines, String level, boolean ownProcessOnly) {
        List<String> args = new ArrayList<>();
        args.add("logcat");
        args.add("-d");
        args.add("-v");
        args.add("threadtime");
        if (lines > 0) {
            args.add("-t");
            args.add(String.valueOf(lines));
        }
        if (ownProcessOnly && android.os.Build.VERSION.SDK_INT >= 24) {
            args.add("--pid=" + Process.myPid());
        }
        if (level != null && !level.isEmpty()) {
            args.add("*:" + level.substring(0, 1).toUpperCase());
        }
        return args.toArray(new String[0]);
    }

    public static String read(int lines, String level, String contains, boolean ownProcessOnly) {
        List<String> all = run(command(lines, level, ownProcessOnly));
        StringBuilder builder = new StringBuilder();
        String needle = contains != null && !contains.isEmpty() ? contains.toLowerCase() : null;
        String pid = " " + Process.myPid() + " ";
        for (String line : all) {
            if (ownProcessOnly && android.os.Build.VERSION.SDK_INT < 24 && !line.contains(pid))
                continue;
            if (needle != null && !line.toLowerCase().contains(needle))
                continue;
            builder.append(line).append('\n');
        }
        return builder.toString();
    }

    public static boolean save(String path, int lines, String level, boolean ownProcessOnly) {
        try {
            File file = new File(path);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists())
                parent.mkdirs();
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8);
            writer.write(read(lines, level, null, ownProcessOnly));
            writer.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean clear() {
        java.lang.Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[] { "logcat", "-c" });
            return process.waitFor() == 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (process != null)
                process.destroy();
        }
    }

    public static void write(int priority, String tag, String message) {
        android.util.Log.println(priority, tag == null || tag.isEmpty() ? Utils.LOG_TAG : tag, message == null ? "" : message);
    }
}
