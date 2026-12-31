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
import androidx.room.Query
import com.radolyn.ayugram.database.entities.EditedMessage

@Dao
interface EditedMessageDao {
    @Query(
        """
            SELECT *
            FROM editedmessage INDEXED BY index_EditedMessage_userId_dialogId_messageId_entityCreateDate
            WHERE userId = :userId
              AND dialogId = :dialogId
              AND messageId = :messageId
            ORDER BY entityCreateDate DESC, fakeId DESC
            LIMIT :limit
        """
    )
    fun getAllRevisions(
        userId: Long,
        dialogId: Long,
        messageId: Long,
        limit: Int
    ): List<EditedMessage>

    @Query(
        """
            SELECT *
            FROM editedmessage INDEXED BY index_EditedMessage_userId_dialogId_messageId_entityCreateDate
            WHERE userId = :userId
              AND dialogId = :dialogId
              AND messageId = :messageId
              AND entityCreateDate <= :beforeDate
              AND (entityCreateDate < :beforeDate OR (entityCreateDate = :beforeDate AND fakeId < :beforeFakeId))
            ORDER BY entityCreateDate DESC, fakeId DESC
            LIMIT :limit
        """
    )
    fun getAllRevisionsBefore(
        userId: Long,
        dialogId: Long,
        messageId: Long,
        beforeDate: Int,
        beforeFakeId: Long,
        limit: Int
    ): List<EditedMessage>

    @Query("UPDATE editedmessage SET mediaPath = :newPath WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId AND mediaPath = :oldPath")
    fun updateMediaPathForRevisionsBetweenDates(
        userId: Long,
        dialogId: Long,
        messageId: Long,
        oldPath: String?,
        newPath: String?
    )

    @Query("UPDATE editedmessage SET mediaPath = :newPath WHERE mediaPath = :oldPath")
    fun relocateMediaPath(oldPath: String, newPath: String)

    @Query("SELECT * FROM editedmessage INDEXED BY index_EditedMessage_userId_dialogId_messageId_entityCreateDate WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId ORDER BY entityCreateDate DESC, fakeId DESC LIMIT 1")
    fun getLastRevision(userId: Long, dialogId: Long, messageId: Long): EditedMessage?

    @Query("SELECT * FROM editedmessage WHERE userId = :userId AND dialogId = :dialogId AND fakeId = :fakeId LIMIT 1")
    fun getRevision(userId: Long, dialogId: Long, fakeId: Long): EditedMessage?

    @Query("SELECT EXISTS(SELECT * FROM editedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId)")
    fun hasAnyRevisions(userId: Long, dialogId: Long, messageId: Long): Boolean

    @Insert
    fun insert(revision: EditedMessage)

    @Query("DELETE FROM editedmessage WHERE userId = :userId AND dialogId = :dialogId AND fakeId = :fakeId")
    fun deleteRevision(userId: Long, dialogId: Long, fakeId: Long)

    @Query("UPDATE editedmessage SET mediaPath = NULL, documentType = 0 WHERE fakeId = :fakeId")
    fun deleteMedia(fakeId: Long)

    @Query("UPDATE editedmessage SET mediaPath = NULL, documentType = 0 WHERE mediaPath = :path")
    fun deleteMediaByPath(path: String)

    @Query("UPDATE editedmessage SET mediaPath = NULL, documentType = 0 WHERE mediaPath IS NOT NULL")
    fun clearAllMediaPaths()

    @Query("DELETE FROM editedmessage")
    fun deleteAll()
}
