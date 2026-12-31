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
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.radolyn.ayugram.database.entities.DeletedMessage
import com.radolyn.ayugram.database.entities.DeletedMessageFull
import com.radolyn.ayugram.database.entities.DeletedMessageReaction
import com.radolyn.ayugram.database.other.CleanUpUnion

@Dao
interface DeletedMessageDao {
    fun getHistoryPage(userId: Long, dialogId: Long, topicId: Long?, startId: Int, endId: Int,
                       startDate: Int, endDate: Int, byDate: Boolean, ascending: Boolean,
                       hasCursor: Boolean, cursorId: Int, cursorDate: Int, cursorFakeId: Long): List<DeletedMessageFull> {
        val args = mutableListOf<Any>(userId, dialogId)
        var scope = "userId = ? AND dialogId = ?"
        if (topicId != null) {
            scope += " AND topicId = ?"
            args.add(topicId)
        }
        val scopeArgs = args.toList()
        var range = "messageId BETWEEN ? AND ?"
        args.add(startId)
        args.add(endId)
        if (byDate) {
            range += " AND date BETWEEN ? AND ?"
            args.add(startDate)
            args.add(endDate)
        }
        val direction = if (ascending) "ASC" else "DESC"
        val order = (if (byDate) "date $direction, " else "") + "messageId $direction, fakeId DESC"
        val select = "SELECT fakeId, groupedId, messageId, date FROM deletedmessage WHERE $scope AND $range"
        val base: String
        if (hasCursor) {
            args.clear()
            val branches = mutableListOf<String>()
            val index = if (byDate) " INDEXED BY index_DeletedMessage_userId_dialogId_${if (topicId != null) "topicId_" else ""}date_messageId" else ""
            fun addPage(condition: String, values: List<Any>) {
                args.addAll(scopeArgs)
                args.addAll(values)
                branches.add("SELECT * FROM (SELECT fakeId, groupedId, messageId, date FROM deletedmessage$index " +
                    "WHERE $scope AND $condition ORDER BY $order LIMIT 120)")
            }
            val idStart = if (ascending) maxOf(startId.toLong(), cursorId.toLong() + 1) else startId.toLong()
            val idEnd = if (ascending) endId.toLong() else minOf(endId.toLong(), cursorId.toLong() - 1)
            if (!byDate || cursorDate in startDate..endDate) {
                val dateCondition = if (byDate) "date = ? AND " else ""
                val dateArgs = if (byDate) listOf<Any>(cursorDate) else emptyList()
                if (cursorId in startId..endId) {
                    addPage(dateCondition + "messageId = ? AND fakeId < ?", dateArgs + listOf(cursorId, cursorFakeId))
                }
                if (idStart <= idEnd) {
                    addPage(dateCondition + "messageId BETWEEN ? AND ?", dateArgs + listOf(idStart, idEnd))
                }
            }
            if (byDate) {
                val dateStart = if (ascending) maxOf(startDate.toLong(), cursorDate.toLong() + 1) else startDate.toLong()
                val dateEnd = if (ascending) endDate.toLong() else minOf(endDate.toLong(), cursorDate.toLong() - 1)
                if (dateStart <= dateEnd) {
                    addPage("messageId BETWEEN ? AND ? AND date BETWEEN ? AND ?", listOf(startId, endId, dateStart, dateEnd))
                }
            }
            if (branches.isEmpty()) return emptyList()
            base = branches.joinToString(" UNION ALL ") + " ORDER BY $order LIMIT 120"
            return queryHistoryPage(SimpleSQLiteQuery("SELECT dm.* FROM ($base) page JOIN deletedmessage dm ON dm.fakeId = page.fakeId ORDER BY " +
                (if (byDate) "dm.date $direction, " else "") + "dm.messageId $direction, dm.fakeId DESC", args.toTypedArray()))
        }
        base = "$select ORDER BY $order LIMIT 120"
        args.addAll(scopeArgs)
        args.add(startId)
        args.add(endId)
        val outside = if (byDate) {
            args.add(startDate)
            args.add(endDate)
            " OR date < ? OR date > ?"
        } else ""
        return queryHistoryPage(SimpleSQLiteQuery("""
            WITH base AS ($base), expanded AS (
                SELECT fakeId FROM base
                UNION
                SELECT fakeId FROM deletedmessage
                WHERE $scope AND groupedId != 0 AND groupedId IN (SELECT groupedId FROM base WHERE groupedId != 0)
                  AND (messageId < ? OR messageId > ?$outside)
            )
            SELECT dm.* FROM expanded JOIN deletedmessage dm ON dm.fakeId = expanded.fakeId
            ORDER BY ${if (byDate) "dm.date $direction, " else ""}dm.messageId $direction, dm.fakeId DESC
            LIMIT 130
        """, args.toTypedArray()))
    }

    @Transaction
    @RawQuery
    fun queryHistoryPage(query: SupportSQLiteQuery): List<DeletedMessageFull>

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId ORDER BY fakeId LIMIT 1")
    fun getMessage(userId: Long, dialogId: Long, messageId: Int): DeletedMessageFull?

    @Query("SELECT date FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId ORDER BY fakeId LIMIT 1")
    fun getMessageDate(userId: Long, dialogId: Long, messageId: Int): Int?

    @Query("SELECT entityCreateDate FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId ORDER BY fakeId LIMIT 1")
    fun getDeletionDate(userId: Long, dialogId: Long, messageId: Int): Int?

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId IN (:messageIds)")
    fun getMessagesByIds(userId: Long, dialogId: Long, messageIds: List<Int>): List<DeletedMessageFull>

    @Transaction
    @Query("""
        SELECT * FROM deletedmessage
        WHERE userId = :userId AND dialogId = :dialogId
          AND (:topicId IS NULL OR topicId = :topicId)
          AND messageId BETWEEN :startId AND :endId
          AND (documentType != 0 OR (textEntities IS NOT NULL AND length(textEntities) > 0))
        ORDER BY messageId DESC, fakeId DESC
    """)
    fun getMessagesForMedia(userId: Long, dialogId: Long, topicId: Long?, startId: Int, endId: Int): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            WITH base AS (
                SELECT dm.fakeId, dm.groupedId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.messageId BETWEEN :startId AND :endId
                ORDER BY dm.messageId DESC, dm.fakeId DESC
                LIMIT 120
            ),
            groups AS (
                SELECT DISTINCT groupedId
                FROM base
                WHERE groupedId <> 0
            ),
            ids AS (
                SELECT fakeId
                FROM base

                UNION

                SELECT dm.fakeId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.groupedId <> 0
                    AND dm.groupedId IN (SELECT groupedId FROM groups)
            )
            SELECT dm.*
            FROM deletedmessage dm
            JOIN ids ON ids.fakeId = dm.fakeId
            ORDER BY dm.messageId DESC, dm.fakeId DESC
        """
    )
    fun getMessagesTopicless(
        userId: Long,
        dialogId: Long,
        startId: Int,
        endId: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            WITH base AS (
                SELECT dm.fakeId, dm.groupedId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.topicId = :topicId
                    AND dm.messageId BETWEEN :startId AND :endId
                ORDER BY dm.messageId DESC, dm.fakeId DESC
                LIMIT 120
            ),
            groups AS (
                SELECT DISTINCT groupedId
                FROM base
                WHERE groupedId <> 0
            ),
            ids AS (
                SELECT fakeId
                FROM base

                UNION

                SELECT dm.fakeId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.topicId = :topicId
                    AND dm.groupedId <> 0
                    AND dm.groupedId IN (SELECT groupedId FROM groups)
            )
            SELECT dm.*
            FROM deletedmessage dm
            JOIN ids ON ids.fakeId = dm.fakeId
            ORDER BY dm.messageId DESC, dm.fakeId DESC
        """
    )
    fun getMessagesForTopic(
        userId: Long,
        dialogId: Long,
        topicId: Long,
        startId: Int,
        endId: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            WITH base AS (
                SELECT dm.fakeId, dm.groupedId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.date BETWEEN :startDate AND :endDate
                ORDER BY dm.date DESC, dm.messageId DESC, dm.fakeId DESC
                LIMIT 120
            ),
            groups AS (
                SELECT DISTINCT groupedId
                FROM base
                WHERE groupedId <> 0
            ),
            ids AS (
                SELECT fakeId
                FROM base

                UNION

                SELECT dm.fakeId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.groupedId <> 0
                    AND dm.groupedId IN (SELECT groupedId FROM groups)
            )
            SELECT dm.*
            FROM deletedmessage dm
            JOIN ids ON ids.fakeId = dm.fakeId
            ORDER BY dm.date DESC, dm.messageId DESC, dm.fakeId DESC
        """
    )
    fun getMessagesTopiclessByDate(
        userId: Long,
        dialogId: Long,
        startDate: Int,
        endDate: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            WITH base AS (
                SELECT dm.fakeId, dm.groupedId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.topicId = :topicId
                    AND dm.date BETWEEN :startDate AND :endDate
                ORDER BY dm.date DESC, dm.messageId DESC, dm.fakeId DESC
                LIMIT 120
            ),
            groups AS (
                SELECT DISTINCT groupedId
                FROM base
                WHERE groupedId <> 0
            ),
            ids AS (
                SELECT fakeId
                FROM base

                UNION

                SELECT dm.fakeId
                FROM deletedmessage dm
                WHERE dm.userId = :userId
                    AND dm.dialogId = :dialogId
                    AND dm.topicId = :topicId
                    AND dm.groupedId <> 0
                    AND dm.groupedId IN (SELECT groupedId FROM groups)
            )
            SELECT dm.*
            FROM deletedmessage dm
            JOIN ids ON ids.fakeId = dm.fakeId
            ORDER BY dm.date DESC, dm.messageId DESC, dm.fakeId DESC
        """
    )
    fun getMessagesForTopicByDate(
        userId: Long,
        dialogId: Long,
        topicId: Long,
        startDate: Int,
        endDate: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            WITH filtered AS (
              SELECT fakeId, groupedId
              FROM deletedmessage
              WHERE userId = :userId
                AND dialogId = :dialogId
                AND messageId < :beforeId
                AND (:fromId = 0 OR fromId = :fromId)
                AND (:query = '' OR text LIKE '%' || :query || '%')
              ORDER BY messageId DESC, fakeId DESC
              LIMIT :limit
            ),
            grouped AS (
              SELECT DISTINCT groupedId
              FROM filtered
              WHERE groupedId <> 0
            ),
            ids AS (
              SELECT fakeId
              FROM filtered

              UNION

              SELECT dm.fakeId
              FROM deletedmessage dm
              WHERE dm.userId = :userId
                AND dm.dialogId = :dialogId
                AND dm.groupedId <> 0
                AND dm.groupedId IN (SELECT groupedId FROM grouped)
                AND (:query = '' OR dm.text IS NULL OR dm.text = '' OR dm.text LIKE '%' || :query || '%')
            )
            SELECT dm.*
            FROM deletedmessage dm
            JOIN ids ON ids.fakeId = dm.fakeId
            ORDER BY dm.messageId DESC, dm.fakeId DESC
        """
    )
    fun getMessagesForScrollTopicless(
        userId: Long,
        dialogId: Long,
        query: String?,
        fromId: Long,
        beforeId: Int,
        limit: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            WITH filtered AS (
              SELECT fakeId, groupedId
              FROM deletedmessage
              WHERE userId = :userId
                AND dialogId = :dialogId
                AND topicId = :topicId
                AND messageId < :beforeId
                AND (:fromId = 0 OR fromId = :fromId)
                AND (:query = '' OR text LIKE '%' || :query || '%')
              ORDER BY messageId DESC, fakeId DESC
              LIMIT :limit
            ),
            grouped AS (
              SELECT DISTINCT groupedId
              FROM filtered
              WHERE groupedId <> 0
            ),
            ids AS (
              SELECT fakeId
              FROM filtered

              UNION

              SELECT dm.fakeId
              FROM deletedmessage dm
              WHERE dm.userId = :userId
                AND dm.dialogId = :dialogId
                AND dm.topicId = :topicId
                AND dm.groupedId <> 0
                AND dm.groupedId IN (SELECT groupedId FROM grouped)
                AND (:query = '' OR dm.text IS NULL OR dm.text = '' OR dm.text LIKE '%' || :query || '%')
            )
            SELECT dm.*
            FROM deletedmessage dm
            JOIN ids ON ids.fakeId = dm.fakeId
            ORDER BY dm.messageId DESC, dm.fakeId DESC
        """
    )
    fun getMessagesForScrollForTopic(
        userId: Long,
        dialogId: Long,
        topicId: Long,
        query: String?,
        fromId: Long,
        beforeId: Int,
        limit: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            SELECT dm.*
            FROM deletedmessage dm
            WHERE dm.userId = :userId
              AND dm.dialogId = :dialogId
              AND (:topicId = 0 OR dm.topicId = :topicId)
              AND dm.text LIKE '%' || :query || '%' ESCAPE '\'
              AND (dm.date < :beforeDate OR (dm.date = :beforeDate AND dm.messageId < :beforeId))
              AND dm.fakeId = (
                SELECT MAX(newest.fakeId)
                FROM deletedmessage newest
                WHERE newest.userId = dm.userId
                  AND newest.dialogId = dm.dialogId
                  AND newest.messageId = dm.messageId
                  AND (:topicId = 0 OR newest.topicId = :topicId)
                  AND newest.text LIKE '%' || :query || '%' ESCAPE '\'
              )
            ORDER BY dm.date DESC, dm.messageId DESC
            LIMIT :limit
        """
    )
    fun searchMessages(
        userId: Long,
        dialogId: Long,
        topicId: Long,
        query: String,
        beforeDate: Int,
        beforeId: Int,
        limit: Int
    ): List<DeletedMessageFull>

    @Query(
        """
            SELECT COUNT(DISTINCT messageId)
            FROM deletedmessage
            WHERE userId = :userId
              AND dialogId = :dialogId
              AND (:topicId = 0 OR topicId = :topicId)
              AND text LIKE '%' || :query || '%' ESCAPE '\'
        """
    )
    fun countSearchMessages(userId: Long, dialogId: Long, topicId: Long, query: String): Int

    @Query(
        """
            SELECT fakeId,
                   mediaPath,
                   entityCreateDate,
                   'deleted' AS msgType
            FROM deletedmessage
            WHERE mediaPath IS NOT NULL

            UNION ALL

            SELECT fakeId,
                   mediaPath,
                   entityCreateDate,
                   'edited' AS msgType
            FROM editedmessage
            WHERE mediaPath IS NOT NULL

            ORDER BY entityCreateDate
            LIMIT 20;
        """
    )
    fun getMessagesForCleanUp(): List<CleanUpUnion>

    @Query("SELECT EXISTS(SELECT 1 FROM deletedmessage WHERE mediaPath = :path OR hqThumbPath = :path UNION ALL SELECT 1 FROM editedmessage WHERE mediaPath = :path OR hqThumbPath = :path)")
    fun hasMediaReference(path: String): Boolean

    @Query("SELECT COUNT(*) FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND (:fromId = 0 OR fromId = :fromId) AND (:query = '' OR (text LIKE '%' || :query || '%')) AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (richMessageSerialized IS NOT NULL AND length(richMessageSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/'))")
    fun getDeletedCountTopicless(userId: Long, dialogId: Long, query: String?, fromId: Long): Int

    @Query("SELECT COUNT(*) FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND topicId = :topicId AND (:fromId = 0 OR fromId = :fromId) AND (:query = '' OR (text LIKE '%' || :query || '%')) AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (richMessageSerialized IS NOT NULL AND length(richMessageSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/'))")
    fun getDeletedCountForTopic(userId: Long, dialogId: Long, topicId: Long, query: String?, fromId: Long): Int

    @Query("SELECT COUNT(*) FROM deletedmessage")
    fun getDeletedCount(): Int

    @Query("SELECT COUNT(*) FROM deletedmessage WHERE userId = :userId AND (:fromId = 0 OR fromId = :fromId) AND (:query = '' OR text LIKE '%' || :query || '%' ESCAPE '\\') AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (richMessageSerialized IS NOT NULL AND length(richMessageSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/'))")
    fun getDeletedCountForAllDialogs(userId: Long, query: String, fromId: Long): Int

    // the most recent senders go first
    @Query("SELECT fromId FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND (:topicId = 0 OR topicId = :topicId) AND fromId != 0 AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (richMessageSerialized IS NOT NULL AND length(richMessageSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/')) GROUP BY fromId ORDER BY MAX(date) DESC")
    fun getSenders(userId: Long, dialogId: Long, topicId: Long): List<Long>

    @Query("SELECT fromId FROM deletedmessage WHERE userId = :userId AND fromId != 0 AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (richMessageSerialized IS NOT NULL AND length(richMessageSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/')) GROUP BY fromId ORDER BY MAX(date) DESC")
    fun getSendersForAllDialogs(userId: Long): List<Long>

    // secret chats use negative ids that decrease over time, so ids are compared by their absolute values
    @Transaction
    @Query(
        """
            SELECT *
            FROM deletedmessage
            WHERE fakeId IN (
              SELECT fakeId
              FROM deletedmessage
              WHERE userId = :userId
                AND (
                  date < :beforeDate
                  OR (date = :beforeDate AND dialogId < :beforeDialogId)
                  OR (date = :beforeDate AND dialogId = :beforeDialogId AND abs(messageId) < abs(:beforeId))
                )
                AND (:fromId = 0 OR fromId = :fromId)
                AND (:query = '' OR text LIKE '%' || :query || '%' ESCAPE '\')
              ORDER BY date DESC, dialogId DESC, abs(messageId) DESC, fakeId DESC
              LIMIT :limit
            )
            ORDER BY date DESC, dialogId DESC, abs(messageId) DESC, fakeId DESC
        """
    )
    fun getMessagesForFeed(
        userId: Long,
        query: String,
        fromId: Long,
        beforeDate: Int,
        beforeDialogId: Long,
        beforeId: Int,
        limit: Int
    ): List<DeletedMessageFull>

    @Transaction
    @Query(
        """
            SELECT t.*
            FROM deletedmessage t
            JOIN (
              SELECT dialogId, topicId,
                     CASE WHEN dialogId > 0 AND (dialogId & 4611686018427387904) != 0
                          THEN MIN(messageId) ELSE MAX(messageId) END AS max_messageId
              FROM deletedmessage
              WHERE userId = :userId
              GROUP BY dialogId, topicId
            ) m
            ON t.dialogId = m.dialogId AND t.topicId = m.topicId AND t.messageId = m.max_messageId AND t.userId = :userId;
        """
    )
    fun getLastMessages(userId: Long): List<DeletedMessageFull>

    @Insert
    fun insert(msg: DeletedMessage): Long

    @Insert
    fun insertReaction(reaction: DeletedMessageReaction)

    @Query("SELECT EXISTS(SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND topicId = :topicId AND messageId = :msgId)")
    fun exists(userId: Long, dialogId: Long, topicId: Long, msgId: Int): Boolean

    @Query("SELECT EXISTS(SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :msgId AND (mediaPath IS NULL OR mediaPath = '' OR mediaPath = '/'))")
    fun existsWithoutMedia(userId: Long, dialogId: Long, msgId: Int): Boolean

    @Query("DELETE FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :msgId")
    fun delete(userId: Long, dialogId: Long, msgId: Int)

    @Query("UPDATE deletedmessage SET mediaPath = NULL, documentType = CASE WHEN documentType = 2 THEN 2 ELSE 0 END WHERE fakeId = :fakeId")
    fun deleteMedia(fakeId: Long)

    @Query("UPDATE deletedmessage SET mediaPath = NULL, documentType = CASE WHEN documentType = 2 THEN 2 ELSE 0 END WHERE mediaPath = :path")
    fun deleteMediaByPath(path: String)

    @Query("UPDATE deletedmessage SET mediaPath = NULL, documentType = CASE WHEN documentType = 2 THEN 2 ELSE 0 END WHERE mediaPath IS NOT NULL")
    fun clearAllMediaPaths()

    @Query("UPDATE deletedmessage SET mediaPath = :path WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    fun updateMediaPath(userId: Long, dialogId: Long, messageId: Long, path: String?)

    @Query("SELECT mediaPath FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND (:topicId IS NULL OR topicId = :topicId) AND mediaPath IS NOT NULL")
    fun getMediaPathsForDialog(userId: Long, dialogId: Long, topicId: Long?): List<String>

    @Query("DELETE FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND (:topicId IS NULL OR topicId = :topicId)")
    fun clearForDialog(userId: Long, dialogId: Long, topicId: Long?)

    @Query("DELETE FROM deletedmessage")
    fun deleteAll()
}
