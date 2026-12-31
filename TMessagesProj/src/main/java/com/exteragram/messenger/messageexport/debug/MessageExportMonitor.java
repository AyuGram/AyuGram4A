/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.debug;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import com.exteragram.messenger.debug.DebugFilesKt;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Cells.ChatMessageCell;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.WeakHashMap;

public final class MessageExportMonitor {

    private static final long MAX_REPORT_SIZE = 512 * 1024;

    private static final WeakHashMap<MessageObject, Integer> checked = new WeakHashMap<>();
    private static boolean paused;

    private MessageExportMonitor() {
    }

    static void setPaused(boolean value) {
        paused = value;
    }

    public static void check(ViewGroup list, int cardWidth) {
        if (!BuildVars.DEBUG_VERSION || paused) {
            return;
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (!(child instanceof ChatMessageCell cell) || cell.getMessageObject() == null || cell.getMessageObject().deleted) {
                continue;
            }
            int key = cardWidth * 31 + cell.backgroundWidth;
            Integer last = checked.put(cell.getMessageObject(), key);
            if (last != null && last == key) {
                continue;
            }
            ArrayList<MessageExportCheck.Issue> issues = new ArrayList<>();
            MessageExportCheck.check(cell, cardWidth, issues);
            if (!issues.isEmpty()) {
                report(cell, cardWidth, issues);
            }
        }
    }

    private static void report(ChatMessageCell cell, int cardWidth, ArrayList<MessageExportCheck.Issue> issues) {
        try {
            JSONArray list = new JSONArray();
            for (int i = 0; i < issues.size(); i++) {
                list.put(issues.get(i).toJson());
            }
            JSONObject entry = new JSONObject()
                    .put("time", System.currentTimeMillis() / 1000)
                    .put("version", BuildVars.BUILD_VERSION_STRING)
                    .put("issues", list)
                    .put("message", MessageExportCheck.describe(cell, cardWidth));
            String line = entry.toString();
            FileLog.e("message export: " + line);
            Utilities.globalQueue.postRunnable(() -> append(line));
        } catch (JSONException e) {
            FileLog.e(e);
        }
    }

    private static void append(String line) {
        File file = getFile();
        File directory = file.getParentFile();
        if (file.length() > MAX_REPORT_SIZE || directory == null || !directory.exists() && !directory.mkdirs()) {
            return;
        }
        try (FileOutputStream stream = new FileOutputStream(file, true)) {
            stream.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    static File getDirectory() {
        return DebugFilesKt.debugFilesDir("message_export_check");
    }

    private static File getFile() {
        return new File(getDirectory(), "live.jsonl");
    }

    public static long getReportSize() {
        return getFile().length();
    }

    public static void shareReport(Activity activity) {
        DebugFilesKt.shareDebugFile(activity, getFile(), "text/plain", "Share message export issues");
    }

    public static void deleteReport(Runnable onDone) {
        Utilities.globalQueue.postRunnable(() -> {
            getFile().delete();
            AndroidUtilities.runOnUIThread(() -> {
                checked.clear();
                onDone.run();
            });
        });
    }
}
