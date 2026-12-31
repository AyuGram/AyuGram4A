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
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.radolyn.ayugram.database.entities.DeletedDialog

@Dao
interface DeletedDialogDao {
    @Insert
    fun insert(msg: DeletedDialog): Long

    @Query("SELECT * FROM deleteddialog WHERE userId = :userId")
    fun getAll(userId: Long): List<DeletedDialog>

    @Query("SELECT COUNT(*) FROM deleteddialog")
    fun getDeletedCount(): Int

    @Query("SELECT * FROM deleteddialog WHERE userId = :userId AND dialogId = :dialogId")
    fun get(userId: Long, dialogId: Long): DeletedDialog?

    @Query("UPDATE deleteddialog SET folderId = :folderId WHERE userId = :userId AND dialogId IN (:dialogIds)")
    fun updateDialogsFolder(userId: Long, dialogIds: List<Long>, folderId: Int)

    @Delete
    fun delete(existing: DeletedDialog)

    @Query("DELETE FROM deleteddialog WHERE dialogId = :dialogId and userId = :userId")
    fun delete(userId: Long, dialogId: Long)

    @Query("DELETE FROM deleteddialog WHERE userId = :userId AND dialogId IN (:dialogIds)")
    fun deleteExisting(userId: Long, dialogIds: List<Long>)

    @Query("DELETE FROM deleteddialog")
    fun deleteAll()
}
