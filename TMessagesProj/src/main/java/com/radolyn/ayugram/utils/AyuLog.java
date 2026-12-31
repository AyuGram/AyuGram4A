/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.utils;

import android.util.Log;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.time.FastDateFormat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.util.Locale;

public class AyuLog {
    private static final String TAG = "AyuGram";

    private static volatile AyuLog Instance;

    private OutputStreamWriter streamWriter;
    private FastDateFormat dateFormat;
    private DispatchQueue logQueue;
    private boolean initied;

    private static AyuLog getInstance() {
        AyuLog localInstance = Instance;
        if (localInstance == null) {
            synchronized (AyuLog.class) {
                localInstance = Instance;
                if (localInstance == null) {
                    Instance = localInstance = new AyuLog();
                }
            }
        }
        return localInstance;
    }

    private synchronized void init() {
        if (initied) {
            return;
        }
        dateFormat = FastDateFormat.getInstance("dd_MM_yyyy_HH_mm_ss.SSS", Locale.US);
        FastDateFormat fileDateFormat = FastDateFormat.getInstance("dd_MM_yyyy_HH_mm_ss", Locale.US);
        String date = fileDateFormat.format(System.currentTimeMillis());
        try {
            File dir = AndroidUtilities.getLogsDir();
            if (dir == null) {
                return;
            }
            File currentFile = new File(dir, date + "_ayugram.txt");
            logQueue = new DispatchQueue("ayuLogQueue");
            currentFile.createNewFile();
            streamWriter = new OutputStreamWriter(new FileOutputStream(currentFile));
            streamWriter.write("-----start log " + date + "-----\n");
            streamWriter.flush();
        } catch (Exception e) {
            e.printStackTrace();
        }
        initied = true;
    }

    private void ensureInitied() {
        init();
    }

    private void writeLine(String level, String message) {
        if (streamWriter == null || logQueue == null) {
            return;
        }
        final long time = System.currentTimeMillis();
        logQueue.postRunnable(() -> {
            try {
                streamWriter.write(dateFormat.format(time) + " " + level + "/" + TAG + ": " + message + "\n");
                streamWriter.flush();
            } catch (Exception ignored) {
            }
        });
    }

    private void writeThrowable(String message, Throwable throwable) {
        if (streamWriter == null || logQueue == null) {
            return;
        }
        if (throwable == null) {
            writeLine("E", message != null ? message : "null");
            return;
        }
        final long time = System.currentTimeMillis();
        logQueue.postRunnable(() -> {
            try {
                if (message != null) {
                    streamWriter.write(dateFormat.format(time) + " E/" + TAG + ": " + message + "\n");
                }
                streamWriter.write(dateFormat.format(time) + " E/" + TAG + ": " + throwable + "\n");
                for (StackTraceElement element : throwable.getStackTrace()) {
                    streamWriter.write(dateFormat.format(time) + " E/" + TAG + ": \tat " + element + "\n");
                }
                Throwable cause = throwable.getCause();
                if (cause != null) {
                    streamWriter.write(dateFormat.format(time) + " E/" + TAG + ": Caused by " + cause + "\n");
                    for (StackTraceElement element : cause.getStackTrace()) {
                        streamWriter.write(dateFormat.format(time) + " E/" + TAG + ": \tat " + element + "\n");
                    }
                }
                streamWriter.flush();
            } catch (Exception ignored) {
            }
        });
    }

    public static void d(String message) {
        if (!BuildVars.LOGS_ENABLED) {
            return;
        }
        Log.d(TAG, message);
        getInstance().ensureInitied();
        getInstance().writeLine("D", message);
    }

    public static void d(String tag, String message) {
        d(tag + ": " + message);
    }

    public static void i(String message) {
        if (!BuildVars.LOGS_ENABLED) {
            return;
        }
        Log.i(TAG, message);
        getInstance().ensureInitied();
        getInstance().writeLine("I", message);
    }

    public static void i(String tag, String message) {
        i(tag + ": " + message);
    }

    public static void w(String message) {
        if (!BuildVars.LOGS_ENABLED) {
            return;
        }
        Log.w(TAG, message);
        getInstance().ensureInitied();
        getInstance().writeLine("W", message);
    }

    public static void w(String tag, String message) {
        w(tag + ": " + message);
    }

    public static void e(String message) {
        if (!BuildVars.LOGS_ENABLED) {
            return;
        }
        Log.e(TAG, message);
        getInstance().ensureInitied();
        getInstance().writeLine("E", message);
    }

    public static void e(Throwable throwable) {
        e(null, throwable);
    }

    public static void e(String message, Throwable throwable) {
        if (!BuildVars.LOGS_ENABLED) {
            if (throwable != null) {
                throwable.printStackTrace();
            }
            return;
        }
        Log.e(TAG, message, throwable);
        getInstance().ensureInitied();
        getInstance().writeThrowable(message, throwable);
    }
}
