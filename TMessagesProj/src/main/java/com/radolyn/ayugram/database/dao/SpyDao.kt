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

package com.radolyn.ayugram.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.radolyn.ayugram.database.entities.SpyLastSeen
import com.radolyn.ayugram.database.entities.SpyMessageContentsRead
import com.radolyn.ayugram.database.entities.SpyMessageRead

@Dao
interface SpyDao {
    @Insert
    fun insert(spiedData: SpyMessageRead)

    @Insert
    fun insert(spiedData: SpyMessageContentsRead)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(spiedData: SpyLastSeen)

    @Query("SELECT COUNT(*) FROM spylastseen")
    fun getLastSeenCount(): Int

    @Query("SELECT * FROM spymessageread WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    fun getMessageRead(userId: Long, dialogId: Long, messageId: Int): SpyMessageRead?

    @Query("SELECT * FROM spymessagecontentsread WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    fun getMessageContentsRead(
        userId: Long,
        dialogId: Long,
        messageId: Int
    ): SpyMessageContentsRead?

    @Query("SELECT * FROM spylastseen WHERE userId = :userId")
    fun getLastSeen(userId: Long): SpyLastSeen?

    @Query("DELETE FROM spymessageread WHERE entityCreateDate < strftime('%s', 'now') - 604800")
    fun deleteOldReads()

    @Query("DELETE FROM spymessagecontentsread WHERE entityCreateDate < strftime('%s', 'now') - 604800")
    fun deleteOldContentsRead()

    @Query("DELETE FROM spylastseen WHERE lastSeenDate < strftime('%s', 'now') - 1209600")
    fun deleteOldLastSeen()

    @RawQuery
    fun vacuum(supportSQLiteQuery: SupportSQLiteQuery): Int
}
