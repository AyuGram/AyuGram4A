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

package com.radolyn.ayugram.database;

import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import androidx.room.Room;
import androidx.sqlite.db.SimpleSQLiteQuery;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class AyuDatabaseMerger {

    public interface ProgressCallback {
        void onProgress(int done, int total);
    }

    private static final String SOURCE = "source";
    private static final String DELETED_MESSAGE = "DeletedMessage";
    private static final String EDITED_MESSAGE = "EditedMessage";
    private static final String DELETED_MESSAGE_REACTION = "DeletedMessageReaction";
    private static final String DELETED_CANDIDATES = "ayu_merge_deleted_candidates";
    private static final String DELETED_MAP = "ayu_merge_deleted_map";
    private static final String EDITED_CANDIDATES = "ayu_merge_edited_candidates";
    private static final String[] REPLACED_TABLES = {
            "DeletedDialog",
            "RegexFilter",
            "RegexFilterGlobalExclusion",
            "SpyMessageRead",
            "SpyMessageContentsRead",
            "SpyLastSeen"
    };

    public static int merge(File src, ProgressCallback cb) throws Exception {
        return merge(src, cb, false);
    }

    static void mergeReplacing(File src) throws Exception {
        merge(src, null, true);
    }

    private static int merge(File src, ProgressCallback cb, boolean copyOtherTables) throws Exception {
        if (src == null || !src.exists()) {
            throw new IllegalArgumentException("Source database does not exist");
        }

        return AyuData.withClosedDatabase(() -> {
            var migrated = migrateSourceCopy(src);
            try {
                return mergeInto(AyuData.getDatabaseFile(), migrated, cb, copyOtherTables);
            } finally {
                deleteDatabaseFiles(migrated);
            }
        });
    }

    private static File migrateSourceCopy(File src) throws Exception {
        var name = "ayu-merge-source-" + System.currentTimeMillis() + ".sqlite";
        var dst = ApplicationLoader.applicationContext.getDatabasePath(name);

        deleteDatabaseFiles(dst);
        if (!AndroidUtilities.copyFile(src, dst)) {
            throw new IllegalStateException("Failed to copy source database");
        }

        try {
            if (sourceVersion(dst) < AyuMigrations.CURRENT_VERSION) {
                migrateOlderCopy(name);
            } else {
                checkpointCopy(dst);
            }
        } catch (Exception e) {
            deleteDatabaseFiles(dst);
            throw e;
        }

        return dst;
    }

    private static int sourceVersion(File file) {
        var db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            return db.getVersion();
        } finally {
            db.close();
        }
    }

    private static void migrateOlderCopy(String name) {
        AyuDatabase migrated = null;
        try {
            migrated = Room.databaseBuilder(ApplicationLoader.applicationContext, AyuDatabase.class, name)
                    .addMigrations(AyuMigrations.ALL)
                    .allowMainThreadQueries()
                    .build();

            try (var cursor = migrated.query(new SimpleSQLiteQuery("SELECT 1"))) {
                cursor.moveToFirst();
            }
            try (var cursor = migrated.query(new SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)"))) {
                cursor.moveToFirst();
            }
        } finally {
            if (migrated != null && migrated.isOpen()) {
                migrated.close();
            }
        }
    }

    private static void checkpointCopy(File file) {
        var db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
        try (var cursor = db.rawQuery("PRAGMA wal_checkpoint(FULL)", null)) {
            cursor.moveToFirst();
        } finally {
            db.close();
        }
    }

    private static int mergeInto(File target, File source, ProgressCallback cb, boolean copyOtherTables) {
        var db = SQLiteDatabase.openDatabase(target.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE, dbObj -> {
        });
        try {
            db.execSQL("ATTACH DATABASE " + DatabaseUtils.sqlEscapeString(source.getAbsolutePath()) + " AS " + SOURCE);
            if (copyOtherTables) {
                copyReplacedTables(db);
            }
            return mergeAttached(db, cb);
        } finally {
            try {
                db.execSQL("DETACH DATABASE " + SOURCE);
            } catch (Exception ignored) {
            }
            db.close();
        }
    }

    private static int mergeAttached(SQLiteDatabase db, ProgressCallback cb) {
        int deletedTotal = count(db, SOURCE, DELETED_MESSAGE);
        int editedTotal = count(db, SOURCE, EDITED_MESSAGE);
        int total = deletedTotal + editedTotal;
        emitProgress(cb, 0, total);

        if (total == 0) {
            return 0;
        }

        db.beginTransaction();
        try {
            int imported = 0;

            if (deletedTotal > 0) {
                imported += mergeDeletedMessages(db);
                emitProgress(cb, deletedTotal, total);
            }

            if (editedTotal > 0) {
                imported += mergeEditedMessages(db);
                emitProgress(cb, total, total);
            }

            dropTempTables(db);
            db.setTransactionSuccessful();
            return imported;
        } finally {
            db.endTransaction();
        }
    }

    private static void copyReplacedTables(SQLiteDatabase db) {
        db.beginTransaction();
        try {
            for (var table : REPLACED_TABLES) {
                var sourceColumns = columns(db, SOURCE, table, null);
                var common = new ArrayList<String>();
                for (var column : columns(db, "main", table, null)) {
                    if (sourceColumns.contains(column)) {
                        common.add(column);
                    }
                }
                if (common.isEmpty()) {
                    continue;
                }
                db.execSQL("INSERT INTO main.`" + table + "` (" + columnList(common) + ") SELECT " + columnList(common) + " FROM " + SOURCE + ".`" + table + "`");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static int mergeDeletedMessages(SQLiteDatabase db) {
        var messageColumns = columns(db, "main", DELETED_MESSAGE, "fakeId");
        if (messageColumns.isEmpty()) {
            return 0;
        }

        db.execSQL("DROP TABLE IF EXISTS temp." + DELETED_CANDIDATES);
        db.execSQL(
                "CREATE TEMP TABLE " + DELETED_CANDIDATES + " AS " +
                        "SELECT s.fakeId AS sourceFakeId, s.userId, s.dialogId, s.topicId, s.messageId" +
                        " FROM source." + DELETED_MESSAGE + " s" +
                        " WHERE NOT EXISTS (" +
                        "SELECT 1 FROM main." + DELETED_MESSAGE + " d" +
                        " WHERE d.userId = s.userId" +
                        " AND d.dialogId = s.dialogId" +
                        " AND d.topicId = s.topicId" +
                        " AND d.messageId = s.messageId" +
                        ")" +
                        " GROUP BY s.userId, s.dialogId, s.topicId, s.messageId"
        );

        int imported = count(db, "temp", DELETED_CANDIDATES);
        if (imported == 0) {
            return 0;
        }

        insertFromSource(db, DELETED_MESSAGE, DELETED_CANDIDATES, messageColumns);
        createDeletedIdMap(db);
        mergeDeletedMessageReactions(db);
        return imported;
    }

    private static void createDeletedIdMap(SQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS temp." + DELETED_MAP);
        db.execSQL(
                "CREATE TEMP TABLE " + DELETED_MAP + " AS " +
                        "SELECT c.sourceFakeId, d.fakeId AS targetFakeId" +
                        " FROM temp." + DELETED_CANDIDATES + " c" +
                        " JOIN main." + DELETED_MESSAGE + " d ON d.userId = c.userId" +
                        " AND d.dialogId = c.dialogId" +
                        " AND d.topicId = c.topicId" +
                        " AND d.messageId = c.messageId"
        );
    }

    private static void mergeDeletedMessageReactions(SQLiteDatabase db) {
        var reactionColumns = columns(db, "main", DELETED_MESSAGE_REACTION, "fakeReactionId");
        if (reactionColumns.isEmpty()) {
            return;
        }

        db.execSQL(
                "INSERT INTO main." + DELETED_MESSAGE_REACTION + " (" + columnList(reactionColumns) + ") " +
                        "SELECT " + reactionSelectList(reactionColumns) +
                        " FROM source." + DELETED_MESSAGE_REACTION + " r" +
                        " JOIN temp." + DELETED_MAP + " m ON m.sourceFakeId = r.deletedMessageId"
        );
    }

    private static int mergeEditedMessages(SQLiteDatabase db) {
        var messageColumns = columns(db, "main", EDITED_MESSAGE, "fakeId");
        if (messageColumns.isEmpty()) {
            return 0;
        }
        var sameRevision = new ArrayList<String>();
        var sameSourceRevision = new ArrayList<String>();
        for (var column : messageColumns) {
            sameRevision.add("e.`" + column + "` IS s.`" + column + "`");
            sameSourceRevision.add("p.`" + column + "` IS s.`" + column + "`");
        }

        db.execSQL("DROP TABLE IF EXISTS temp." + EDITED_CANDIDATES);
        db.execSQL(
                "CREATE TEMP TABLE " + EDITED_CANDIDATES + " AS " +
                        "SELECT s.fakeId AS sourceFakeId" +
                        " FROM source." + EDITED_MESSAGE + " s" +
                        " WHERE (" +
                        "SELECT COUNT(*) FROM main." + EDITED_MESSAGE + " e" +
                        " WHERE " + String.join(" AND ", sameRevision) +
                        ") < (SELECT COUNT(*) FROM source." + EDITED_MESSAGE + " p" +
                        " WHERE p.fakeId <= s.fakeId AND " + String.join(" AND ", sameSourceRevision) + ")" +
                        " ORDER BY s.fakeId"
        );

        int imported = count(db, "temp", EDITED_CANDIDATES);
        if (imported == 0) {
            return 0;
        }

        insertFromSource(db, EDITED_MESSAGE, EDITED_CANDIDATES, messageColumns);
        return imported;
    }

    private static void insertFromSource(SQLiteDatabase db, String targetTable, String tempTable, List<String> columns) {
        db.execSQL(
                "INSERT INTO main." + targetTable + " (" + columnList(columns) + ") " +
                        "SELECT " + prefixedColumnList("s", columns) +
                        " FROM temp." + tempTable + " c" +
                        " JOIN source." + targetTable + " s ON s.fakeId = c.sourceFakeId" +
                        " ORDER BY c.rowid"
        );
    }

    private static void dropTempTables(SQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS temp." + DELETED_CANDIDATES);
        db.execSQL("DROP TABLE IF EXISTS temp." + DELETED_MAP);
        db.execSQL("DROP TABLE IF EXISTS temp." + EDITED_CANDIDATES);
    }

    private static void emitProgress(ProgressCallback cb, int done, int total) {
        if (cb != null) {
            cb.onProgress(done, total);
        }
    }

    private static int count(SQLiteDatabase db, String schema, String table) {
        try (var cursor = db.rawQuery("SELECT COUNT(*) FROM " + schema + ".`" + table + "`", null)) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    private static List<String> columns(SQLiteDatabase db, String schema, String table, String skipColumn) {
        var result = new ArrayList<String>();
        try (var cursor = db.rawQuery("PRAGMA " + schema + ".table_info('" + table + "')", null)) {
            int nameIndex = cursor.getColumnIndex("name");
            while (cursor.moveToNext()) {
                var name = cursor.getString(nameIndex);
                if (!name.equals(skipColumn)) {
                    result.add(name);
                }
            }
        }
        return result;
    }

    private static String prefixedColumnList(String prefix, List<String> columns) {
        var result = new ArrayList<String>(columns.size());
        for (var column : columns) {
            result.add(prefix + ".`" + column + "`");
        }
        return String.join(", ", result);
    }

    private static String columnList(List<String> columns) {
        var result = new ArrayList<String>(columns.size());
        for (var column : columns) {
            result.add("`" + column + "`");
        }
        return String.join(", ", result);
    }

    private static String reactionSelectList(List<String> columns) {
        var result = new ArrayList<String>(columns.size());
        for (var column : columns) {
            result.add(column.equals("deletedMessageId") ? "m.targetFakeId" : "r.`" + column + "`");
        }
        return String.join(", ", result);
    }

    private static void deleteDatabaseFiles(File file) {
        ApplicationLoader.applicationContext.deleteDatabase(file.getName());
        new File(file.getAbsolutePath() + "-shm").delete();
        new File(file.getAbsolutePath() + "-wal").delete();
        file.delete();
    }
}
