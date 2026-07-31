package com.xiangtaiduo.wallpaperchanger;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Catches uncaught exceptions, writes a stack-trace file under
 * {@code <files>/crash/} and then delegates to the previously installed
 * default handler (so the system still kills the process normally).
 *
 * Files are rotated to keep at most {@link #MAX_FILES} entries; the oldest
 * is deleted on overflow. Naming: {@code yyyyMMdd-HHmmss-SSS.txt}.
 */
public final class CrashHandler implements Thread.UncaughtExceptionHandler {

    private static final String TAG = "CrashHandler";
    private static final int MAX_FILES = 50;
    private static final String DIR_NAME = "crash";

    private final Context appContext;
    private final Thread.UncaughtExceptionHandler previous;

    private CrashHandler(Context context, Thread.UncaughtExceptionHandler previous) {
        this.appContext = context.getApplicationContext();
        this.previous = previous;
    }

    public static void install(Context context) {
        Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
        // Avoid double-install (e.g. activity recreation)
        if (current instanceof CrashHandler) {
            return;
        }
        Thread.setDefaultUncaughtExceptionHandler(new CrashHandler(context, current));
    }

    @Override
    public void uncaughtException(Thread thread, Throwable throwable) {
        try {
            writeCrash(thread, throwable);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to persist crash", t);
        } finally {
            if (previous != null) {
                previous.uncaughtException(thread, throwable);
            } else {
                // Last resort: ensure the process actually dies so we don't loop.
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        }
    }

    private void writeCrash(Thread thread, Throwable throwable) throws java.io.IOException {
        File dir = new File(appContext.getFilesDir(), DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            Log.e(TAG, "Cannot create crash dir: " + dir);
            return;
        }
        String name = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)
                .format(new Date()) + ".txt";
        File out = new File(dir, name);
        try (FileOutputStream fos = new FileOutputStream(out);
             OutputStreamWriter writer = new OutputStreamWriter(fos, StandardCharsets.UTF_8)) {
            writer.write("Time:    " + new Date().toString() + "\n");
            writer.write("Thread:  " + thread.getName() + "\n");
            writer.write("App:     " + appContext.getPackageName() + "\n");
            writer.write("Version: " + versionString() + "\n");
            writer.write("Device:  " + Build.MANUFACTURER + " " + Build.MODEL + "\n");
            writer.write("Android: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\n");
            writer.write("\n");
            StringWriter sw = new StringWriter();
            throwable.printStackTrace(new PrintWriter(sw));
            writer.write(sw.toString());
            writer.flush();
        }
        rotate(dir);
    }

    private String versionString() {
        try {
            return appContext.getPackageManager()
                    .getPackageInfo(appContext.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }

    private void rotate(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length <= MAX_FILES) {
            return;
        }
        Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        int toDelete = files.length - MAX_FILES;
        for (int i = 0; i < toDelete; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    public static File crashDir(Context context) {
        return new File(context.getFilesDir(), DIR_NAME);
    }

    public static List<File> listCrashFiles(Context context) {
        File dir = crashDir(context);
        File[] files = dir.listFiles();
        if (files == null) {
            return Collections.emptyList();
        }
        // Newest first
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return Arrays.asList(files);
    }

    public static void clearAll(Context context) {
        File dir = crashDir(context);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
