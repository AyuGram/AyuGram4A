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

import androidx.room.AutoMigration;
import androidx.room.Database;
import androidx.room.RoomDatabase;

import com.radolyn.ayugram.database.dao.DeletedDialogDao;
import com.radolyn.ayugram.database.dao.DeletedMessageDao;
import com.radolyn.ayugram.database.dao.EditedMessageDao;
import com.radolyn.ayugram.database.dao.RegexFilterDao;
import com.radolyn.ayugram.database.dao.SpyDao;
import com.radolyn.ayugram.database.entities.DeletedDialog;
import com.radolyn.ayugram.database.entities.DeletedMessage;
import com.radolyn.ayugram.database.entities.DeletedMessageReaction;
import com.radolyn.ayugram.database.entities.EditedMessage;
import com.radolyn.ayugram.database.entities.RegexFilter;
import com.radolyn.ayugram.database.entities.RegexFilterGlobalExclusion;
import com.radolyn.ayugram.database.entities.SpyLastSeen;
import com.radolyn.ayugram.database.entities.SpyMessageContentsRead;
import com.radolyn.ayugram.database.entities.SpyMessageRead;

@Database(entities = {
        EditedMessage.class,
        DeletedMessage.class,
        DeletedMessageReaction.class,
        DeletedDialog.class,
        RegexFilter.class,
        RegexFilterGlobalExclusion.class,
        SpyMessageRead.class,
        SpyMessageContentsRead.class,
        SpyLastSeen.class
}, autoMigrations = {
        @AutoMigration(from = 23, to = 24),
        @AutoMigration(from = 24, to = 25),
        @AutoMigration(from = 26, to = 27),
        @AutoMigration(from = 27, to = 28),
        @AutoMigration(from = 28, to = 29),
        @AutoMigration(from = 29, to = 30),
        @AutoMigration(from = 30, to = 31),
        @AutoMigration(from = 31, to = 32),
        @AutoMigration(from = 32, to = 33),
        @AutoMigration(from = 34, to = 35),
}, version = 40)
public abstract class AyuDatabase extends RoomDatabase {
    public abstract EditedMessageDao editedMessageDao();

    public abstract DeletedMessageDao deletedMessageDao();

    public abstract DeletedDialogDao deletedDialogDao();

    public abstract RegexFilterDao regexFilterDao();

    public abstract SpyDao spyDao();
}
