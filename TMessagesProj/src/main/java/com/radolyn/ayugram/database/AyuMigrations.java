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

import android.annotation.SuppressLint;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.room.migration.Migration;
import androidx.room.util.UUIDUtil;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.UUID;

public final class AyuMigrations {
    static final int CURRENT_VERSION = 40;

    private static final String DELETED_MESSAGE_DIALOG_GROUPED_INDEX_SQL = "CREATE INDEX IF NOT EXISTS `index_DeletedMessage_dialogId_groupedId` ON `DeletedMessage` (`dialogId`, `groupedId`)";
    private static final String DELETED_MESSAGE_DATE_INDEX_SQL = "CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_date` ON `DeletedMessage` (`userId`, `dialogId`, `date`)";
    private static final String DELETED_MESSAGE_TOPIC_GROUPED_MESSAGE_INDEX_SQL = "CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_topicId_groupedId_messageId` ON `DeletedMessage` (`userId`, `dialogId`, `topicId`, `groupedId`, `messageId`)";
    private static final String DELETED_MESSAGE_MESSAGE_FAKE_INDEX_SQL = "CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_messageId_fakeId` ON `DeletedMessage` (`userId`, `dialogId`, `messageId`, `fakeId`)";
    private static final String DELETED_MESSAGE_GROUPED_MESSAGE_INDEX_SQL = "CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_groupedId_messageId` ON `DeletedMessage` (`userId`, `dialogId`, `groupedId`, `messageId`)";
    private static final String DELETED_MESSAGE_REACTION_INDEX_SQL = "CREATE INDEX IF NOT EXISTS `index_DeletedMessageReaction_deletedMessageId` ON `DeletedMessageReaction` (`deletedMessageId`)";
    private static final String MESSAGE_COLUMNS_36 = "`fakeId`, `userId`, `dialogId`, `groupedId`, `peerId`, `fromId`, `topicId`, `messageId`, `date`, `flags`, `editDate`, `views`, `fwdFlags`, `fwdFromId`, `fwdName`, `fwdDate`, `fwdPostAuthor`, `postAuthor`, `replyFlags`, `replyMessageId`, `replyPeerId`, `replyTopId`, `replyForumTopic`, `replySerialized`, `replyMarkupSerialized`, `entityCreateDate`, `text`, `textEntities`, `mediaPath`, `hqThumbPath`, `documentType`, `documentSerialized`, `thumbsSerialized`, `documentAttributesSerialized`, `mimeType`";

    private AyuMigrations() {
    }

    static final Migration MIGRATION_17_18 = new Migration(17, 18) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `EditedMessage_new` (`fakeId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` INTEGER NOT NULL, `dialogId` INTEGER NOT NULL, `groupedId` INTEGER NOT NULL, `peerId` INTEGER NOT NULL, `fromId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `messageId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `flags` INTEGER NOT NULL, `editDate` INTEGER NOT NULL, `editHide` INTEGER NOT NULL, `out` INTEGER NOT NULL, `entityCreateDate` INTEGER NOT NULL, `text` TEXT, `textEntities` BLOB, `mediaPath` TEXT, `documentType` INTEGER NOT NULL, `documentSerialized` BLOB, `documentAttributesSerialized` BLOB)");
            database.execSQL("INSERT INTO `EditedMessage_new` (`fakeId`, `userId`, `dialogId`, `groupedId`, `peerId`, `fromId`, `topicId`, `messageId`, `date`, `flags`, `editDate`, `editHide`, `out`, `entityCreateDate`, `text`, `textEntities`, `mediaPath`, `documentType`, `documentSerialized`, `documentAttributesSerialized`) SELECT `fakeId`, `userId`, `dialogId`, 0, 0, 0, 0, `messageId`, `editedDate`, 0, `editedDate`, 0, 0, `editedDate`, `text`, `textEntities`, `mediaPath`, `documentType`, NULL, NULL FROM `EditedMessage`");
            database.execSQL("DROP TABLE `EditedMessage`");
            database.execSQL("ALTER TABLE `EditedMessage_new` RENAME TO `EditedMessage`");

            database.execSQL("CREATE TABLE IF NOT EXISTS `DeletedMessage_new` (`fakeId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` INTEGER NOT NULL, `dialogId` INTEGER NOT NULL, `groupedId` INTEGER NOT NULL, `peerId` INTEGER NOT NULL, `fromId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `messageId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `flags` INTEGER NOT NULL, `editDate` INTEGER NOT NULL, `editHide` INTEGER NOT NULL, `out` INTEGER NOT NULL, `entityCreateDate` INTEGER NOT NULL, `text` TEXT, `textEntities` BLOB, `mediaPath` TEXT, `documentType` INTEGER NOT NULL, `documentSerialized` BLOB, `documentAttributesSerialized` BLOB)");
            database.execSQL("INSERT INTO `DeletedMessage_new` (`fakeId`, `userId`, `dialogId`, `groupedId`, `peerId`, `fromId`, `topicId`, `messageId`, `date`, `flags`, `editDate`, `editHide`, `out`, `entityCreateDate`, `text`, `textEntities`, `mediaPath`, `documentType`, `documentSerialized`, `documentAttributesSerialized`) SELECT `fakeId`, `userId`, `dialogId`, `groupedId`, `peerId`, `fromId`, `topicId`, `messageId`, `date`, `flags`, `editDate`, `editHide`, `out`, `deletedDate`, `text`, `textEntities`, `mediaPath`, `documentType`, `documentSerialized`, NULL FROM `DeletedMessage`");
            database.execSQL("DROP TABLE `DeletedMessage`");
            database.execSQL("ALTER TABLE `DeletedMessage_new` RENAME TO `DeletedMessage`");
        }
    };

    static final Migration MIGRATION_18_19 = new Migration(18, 19) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `EditedMessage` ADD COLUMN `thumbsSerialized` BLOB");
            database.execSQL("ALTER TABLE `EditedMessage` ADD COLUMN `mimeType` TEXT");
            database.execSQL("ALTER TABLE `DeletedMessage` ADD COLUMN `thumbsSerialized` BLOB");
            database.execSQL("ALTER TABLE `DeletedMessage` ADD COLUMN `mimeType` TEXT");
        }
    };

    static final Migration MIGRATION_19_20 = new Migration(19, 20) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            rebuild19To20(database, "EditedMessage");
            rebuild19To20(database, "DeletedMessage");
        }
    };

    static final Migration MIGRATION_20_21 = new Migration(20, 21) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `EditedMessage` ADD COLUMN `hqThumbPath` TEXT");
            database.execSQL("ALTER TABLE `DeletedMessage` ADD COLUMN `hqThumbPath` TEXT");
        }
    };

    static final Migration MIGRATION_21_22 = new Migration(21, 22) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `DeletedDialog` (`fakeId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` INTEGER NOT NULL, `dialogId` INTEGER NOT NULL, `peerId` INTEGER NOT NULL, `topMessage` INTEGER NOT NULL, `lastMessageDate` INTEGER NOT NULL, `flags` INTEGER NOT NULL, `entityCreateDate` INTEGER NOT NULL)");
        }
    };

    static final Migration MIGRATION_22_23 = new Migration(22, 23) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
        }
    };

    static final Migration MIGRATION_25_26 = new Migration(25, 26) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS RegexFilter_new (id BLOB PRIMARY KEY NOT NULL, text TEXT, enabled INTEGER NOT NULL, caseInsensitive INTEGER NOT NULL, dialogId INTEGER)");

            try (Cursor cursor = database.query("SELECT fakeId, text, enabled, caseInsensitive, dialogId FROM RegexFilter")) {
                int textIndex = cursor.getColumnIndexOrThrow("text");
                int enabledIndex = cursor.getColumnIndexOrThrow("enabled");
                int caseInsensitiveIndex = cursor.getColumnIndexOrThrow("caseInsensitive");
                int dialogIdIndex = cursor.getColumnIndexOrThrow("dialogId");
                while (cursor.moveToNext()) {
                    String text = cursor.getString(textIndex);
                    boolean enabled = cursor.getInt(enabledIndex) != 0;
                    boolean caseInsensitive = cursor.getInt(caseInsensitiveIndex) != 0;
                    Long dialogId = cursor.isNull(dialogIdIndex) ? null : cursor.getLong(dialogIdIndex);

                    if (dialogId != null && dialogId == 0) {
                        dialogId = null;
                    }

                    UUID newId = UUID.randomUUID();
                    @SuppressLint("RestrictedApi") var id = UUIDUtil.convertUUIDToByte(newId);

                    database.execSQL("INSERT INTO RegexFilter_new (id, text, enabled, caseInsensitive, dialogId) VALUES (?, ?, ?, ?, ?)",
                            new Object[]{id, text, enabled, caseInsensitive, dialogId});
                }
            }

            database.execSQL("DROP TABLE RegexFilter");

            database.execSQL("ALTER TABLE RegexFilter_new RENAME TO RegexFilter");

            database.execSQL("CREATE TABLE IF NOT EXISTS RegexFilterGlobalExclusion (fakeId INTEGER PRIMARY KEY NOT NULL, dialogId INTEGER NOT NULL, filterId BLOB)");
        }
    };

    static final Migration MIGRATION_33_34 = new Migration(33, 34) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_groupedId`");
            database.execSQL(DELETED_MESSAGE_DIALOG_GROUPED_INDEX_SQL);
        }
    };

    static final Migration MIGRATION_35_36 = new Migration(35, 36) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(DELETED_MESSAGE_TOPIC_GROUPED_MESSAGE_INDEX_SQL);
            database.execSQL(DELETED_MESSAGE_MESSAGE_FAKE_INDEX_SQL);
            database.execSQL(DELETED_MESSAGE_GROUPED_MESSAGE_INDEX_SQL);
            database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_dialogId_groupedId`");
            database.execSQL("DROP INDEX IF EXISTS `index_EditedMessage_userId_dialogId_messageId_fakeId`");
            database.execSQL("DROP INDEX IF EXISTS `index_EditedMessage_userId_dialogId_messageId`");
        }
    };

    static final Migration MIGRATION_36_37 = new Migration(36, 37) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `EditedMessage` ADD COLUMN `richMessageSerialized` BLOB");
            database.execSQL("ALTER TABLE `DeletedMessage` ADD COLUMN `richMessageSerialized` BLOB");

            database.execSQL("CREATE TABLE IF NOT EXISTS `DeletedMessageReaction_new` (`fakeReactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deletedMessageId` INTEGER NOT NULL, `emoticon` TEXT, `documentId` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL, `isPaid` INTEGER NOT NULL DEFAULT false, `count` INTEGER NOT NULL, `selfSelected` INTEGER NOT NULL, FOREIGN KEY(`deletedMessageId`) REFERENCES `DeletedMessage`(`fakeId`) ON UPDATE NO ACTION ON DELETE CASCADE )");
            database.execSQL("INSERT INTO `DeletedMessageReaction_new` (`fakeReactionId`, `deletedMessageId`, `emoticon`, `documentId`, `isCustom`, `isPaid`, `count`, `selfSelected`) SELECT `fakeReactionId`, `deletedMessageId`, `emoticon`, `documentId`, `isCustom`, `isPaid`, `count`, `selfSelected` FROM `DeletedMessageReaction` WHERE `deletedMessageId` IN (SELECT `fakeId` FROM `DeletedMessage`)");
            database.execSQL("DROP TABLE `DeletedMessageReaction`");
            database.execSQL("ALTER TABLE `DeletedMessageReaction_new` RENAME TO `DeletedMessageReaction`");
            database.execSQL(DELETED_MESSAGE_REACTION_INDEX_SQL);
        }
    };

    static final Migration MIGRATION_37_38 = new Migration(37, 38) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(DELETED_MESSAGE_DATE_INDEX_SQL);
        }
    };

    static final Migration MIGRATION_38_39 = new Migration(38, 39) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_date_messageId` ON `DeletedMessage` (`userId`, `dialogId`, `date`, `messageId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_topicId_date_messageId` ON `DeletedMessage` (`userId`, `dialogId`, `topicId`, `date`, `messageId`)");
            database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_date`");
        }
    };

    static final Migration MIGRATION_39_40 = new Migration(39, 40) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_EditedMessage_mediaPath` ON `EditedMessage` (`mediaPath`)");
        }
    };

    static final Migration[] ALL = {
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20,
            MIGRATION_20_21,
            MIGRATION_21_22,
            MIGRATION_22_23,
            MIGRATION_25_26,
            MIGRATION_33_34,
            MIGRATION_35_36,
            MIGRATION_36_37,
            MIGRATION_37_38,
            MIGRATION_38_39,
            MIGRATION_39_40
    };

    private static void rebuild19To20(SupportSQLiteDatabase database, String table) {
        database.execSQL("CREATE TABLE IF NOT EXISTS `" + table + "_new` (`fakeId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` INTEGER NOT NULL, `dialogId` INTEGER NOT NULL, `groupedId` INTEGER NOT NULL, `peerId` INTEGER NOT NULL, `fromId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `messageId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `flags` INTEGER NOT NULL, `editDate` INTEGER NOT NULL, `views` INTEGER NOT NULL, `fwdFlags` INTEGER NOT NULL, `fwdFromId` INTEGER NOT NULL, `fwdName` TEXT, `fwdDate` INTEGER NOT NULL, `fwdPostAuthor` TEXT, `replyFlags` INTEGER NOT NULL, `replyMessageId` INTEGER NOT NULL, `replyPeerId` INTEGER NOT NULL, `replyTopId` INTEGER NOT NULL, `replyForumTopic` INTEGER NOT NULL, `entityCreateDate` INTEGER NOT NULL, `text` TEXT, `textEntities` BLOB, `mediaPath` TEXT, `documentType` INTEGER NOT NULL, `documentSerialized` BLOB, `thumbsSerialized` BLOB, `documentAttributesSerialized` BLOB, `mimeType` TEXT)");
        database.execSQL("INSERT INTO `" + table + "_new` (`fakeId`, `userId`, `dialogId`, `groupedId`, `peerId`, `fromId`, `topicId`, `messageId`, `date`, `flags`, `editDate`, `views`, `fwdFlags`, `fwdFromId`, `fwdName`, `fwdDate`, `fwdPostAuthor`, `replyFlags`, `replyMessageId`, `replyPeerId`, `replyTopId`, `replyForumTopic`, `entityCreateDate`, `text`, `textEntities`, `mediaPath`, `documentType`, `documentSerialized`, `thumbsSerialized`, `documentAttributesSerialized`, `mimeType`) SELECT `fakeId`, `userId`, `dialogId`, `groupedId`, `peerId`, `fromId`, `topicId`, `messageId`, `date`, `flags`, `editDate`, 0, 0, 0, NULL, 0, NULL, 0, 0, 0, 0, 0, `entityCreateDate`, `text`, `textEntities`, `mediaPath`, `documentType`, `documentSerialized`, `thumbsSerialized`, `documentAttributesSerialized`, `mimeType` FROM `" + table + "`");
        database.execSQL("DROP TABLE `" + table + "`");
        database.execSQL("ALTER TABLE `" + table + "_new` RENAME TO `" + table + "`");
    }

    static void downgradeExportCopy(SQLiteDatabase database, int targetVersion) {
        if (targetVersion >= CURRENT_VERSION) {
            return;
        }

        database.beginTransaction();
        try {
            for (int version = CURRENT_VERSION; version > targetVersion; version--) {
                switch (version) {
                    case 40 -> downgrade40to39(database);
                    case 39 -> downgrade39to38(database);
                    case 38 -> downgrade38to37(database);
                    case 37 -> downgrade37to36(database);
                    case 36 -> downgrade36to35(database);
                    case 35 -> downgrade35to34(database);
                    case 34 -> downgrade34to33(database);
                    case 33 -> downgrade33to32(database);
                    default -> throw new IllegalStateException("No export downgrade path from version " + version);
                }
            }
            database.setVersion(targetVersion);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    private static void downgrade40to39(SQLiteDatabase database) {
        database.execSQL("DROP INDEX IF EXISTS `index_EditedMessage_mediaPath`");
    }

    private static void downgrade39to38(SQLiteDatabase database) {
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_date_messageId`");
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_topicId_date_messageId`");
        database.execSQL(DELETED_MESSAGE_DATE_INDEX_SQL);
    }

    private static void downgrade38to37(SQLiteDatabase database) {
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_date`");
    }

    private static void downgrade37to36(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE IF NOT EXISTS `EditedMessage_new` (`fakeId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` INTEGER NOT NULL, `dialogId` INTEGER NOT NULL, `groupedId` INTEGER NOT NULL, `peerId` INTEGER NOT NULL, `fromId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `messageId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `flags` INTEGER NOT NULL, `editDate` INTEGER NOT NULL, `views` INTEGER NOT NULL, `fwdFlags` INTEGER NOT NULL, `fwdFromId` INTEGER NOT NULL, `fwdName` TEXT, `fwdDate` INTEGER NOT NULL, `fwdPostAuthor` TEXT, `postAuthor` TEXT, `replyFlags` INTEGER NOT NULL, `replyMessageId` INTEGER NOT NULL, `replyPeerId` INTEGER NOT NULL, `replyTopId` INTEGER NOT NULL, `replyForumTopic` INTEGER NOT NULL, `replySerialized` BLOB, `replyMarkupSerialized` BLOB, `entityCreateDate` INTEGER NOT NULL, `text` TEXT, `textEntities` BLOB, `mediaPath` TEXT, `hqThumbPath` TEXT, `documentType` INTEGER NOT NULL, `documentSerialized` BLOB, `thumbsSerialized` BLOB, `documentAttributesSerialized` BLOB, `mimeType` TEXT)");
        database.execSQL("INSERT INTO `EditedMessage_new` (" + MESSAGE_COLUMNS_36 + ") SELECT " + MESSAGE_COLUMNS_36 + " FROM `EditedMessage`");
        database.execSQL("DROP TABLE `EditedMessage`");
        database.execSQL("ALTER TABLE `EditedMessage_new` RENAME TO `EditedMessage`");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_EditedMessage_userId_dialogId_messageId_mediaPath` ON `EditedMessage` (`userId`, `dialogId`, `messageId`, `mediaPath`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_EditedMessage_userId_dialogId_messageId_entityCreateDate` ON `EditedMessage` (`userId`, `dialogId`, `messageId`, `entityCreateDate`)");

        database.execSQL("CREATE TABLE IF NOT EXISTS `DeletedMessage_new` (`fakeId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` INTEGER NOT NULL, `dialogId` INTEGER NOT NULL, `groupedId` INTEGER NOT NULL, `peerId` INTEGER NOT NULL, `fromId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `messageId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `flags` INTEGER NOT NULL, `editDate` INTEGER NOT NULL, `views` INTEGER NOT NULL, `fwdFlags` INTEGER NOT NULL, `fwdFromId` INTEGER NOT NULL, `fwdName` TEXT, `fwdDate` INTEGER NOT NULL, `fwdPostAuthor` TEXT, `postAuthor` TEXT, `replyFlags` INTEGER NOT NULL, `replyMessageId` INTEGER NOT NULL, `replyPeerId` INTEGER NOT NULL, `replyTopId` INTEGER NOT NULL, `replyForumTopic` INTEGER NOT NULL, `replySerialized` BLOB, `replyMarkupSerialized` BLOB, `entityCreateDate` INTEGER NOT NULL, `text` TEXT, `textEntities` BLOB, `mediaPath` TEXT, `hqThumbPath` TEXT, `documentType` INTEGER NOT NULL, `documentSerialized` BLOB, `thumbsSerialized` BLOB, `documentAttributesSerialized` BLOB, `mimeType` TEXT)");
        database.execSQL("INSERT INTO `DeletedMessage_new` (" + MESSAGE_COLUMNS_36 + ") SELECT " + MESSAGE_COLUMNS_36 + " FROM `DeletedMessage`");
        database.execSQL("DROP TABLE `DeletedMessage`");
        database.execSQL("ALTER TABLE `DeletedMessage_new` RENAME TO `DeletedMessage`");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_DeletedMessage_userId_dialogId_topicId_messageId` ON `DeletedMessage` (`userId`, `dialogId`, `topicId`, `messageId`)");
        database.execSQL(DELETED_MESSAGE_TOPIC_GROUPED_MESSAGE_INDEX_SQL);
        database.execSQL(DELETED_MESSAGE_MESSAGE_FAKE_INDEX_SQL);
        database.execSQL(DELETED_MESSAGE_GROUPED_MESSAGE_INDEX_SQL);

        database.execSQL("CREATE TABLE IF NOT EXISTS `DeletedMessageReaction_old` (`fakeReactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deletedMessageId` INTEGER NOT NULL, `emoticon` TEXT, `documentId` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL, `isPaid` INTEGER NOT NULL DEFAULT false, `count` INTEGER NOT NULL, `selfSelected` INTEGER NOT NULL)");
        database.execSQL("INSERT INTO `DeletedMessageReaction_old` (`fakeReactionId`, `deletedMessageId`, `emoticon`, `documentId`, `isCustom`, `isPaid`, `count`, `selfSelected`) SELECT `fakeReactionId`, `deletedMessageId`, `emoticon`, `documentId`, `isCustom`, `isPaid`, `count`, `selfSelected` FROM `DeletedMessageReaction`");
        database.execSQL("DROP TABLE `DeletedMessageReaction`");
        database.execSQL("ALTER TABLE `DeletedMessageReaction_old` RENAME TO `DeletedMessageReaction`");
        database.execSQL(DELETED_MESSAGE_REACTION_INDEX_SQL);
    }

    private static void downgrade36to35(SQLiteDatabase database) {
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_topicId_groupedId_messageId`");
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_messageId_fakeId`");
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_userId_dialogId_groupedId_messageId`");
        database.execSQL(DELETED_MESSAGE_DIALOG_GROUPED_INDEX_SQL);
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_EditedMessage_userId_dialogId_messageId` ON `EditedMessage` (`userId`, `dialogId`, `messageId`)");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_EditedMessage_userId_dialogId_messageId_fakeId` ON `EditedMessage` (`userId`, `dialogId`, `messageId`, `fakeId`)");
    }

    private static void downgrade35to34(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE IF NOT EXISTS `DeletedMessageReaction_old` (`fakeReactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deletedMessageId` INTEGER NOT NULL, `emoticon` TEXT, `documentId` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL, `count` INTEGER NOT NULL, `selfSelected` INTEGER NOT NULL)");
        database.execSQL("INSERT INTO `DeletedMessageReaction_old` (`fakeReactionId`, `deletedMessageId`, `emoticon`, `documentId`, `isCustom`, `count`, `selfSelected`) SELECT `fakeReactionId`, `deletedMessageId`, `emoticon`, `documentId`, `isCustom`, `count`, `selfSelected` FROM `DeletedMessageReaction`");
        database.execSQL("DROP TABLE `DeletedMessageReaction`");
        database.execSQL("ALTER TABLE `DeletedMessageReaction_old` RENAME TO `DeletedMessageReaction`");
        database.execSQL(DELETED_MESSAGE_REACTION_INDEX_SQL);
    }

    private static void downgrade34to33(SQLiteDatabase database) {
        database.execSQL("DROP INDEX IF EXISTS `index_DeletedMessage_dialogId_groupedId`");
        database.execSQL("CREATE INDEX IF NOT EXISTS `index_DeletedMessage_groupedId` ON `DeletedMessage` (`groupedId`)");
    }

    private static void downgrade33to32(SQLiteDatabase database) {
        database.execSQL("DROP TABLE IF EXISTS `SpyLastSeen`");
    }
}
