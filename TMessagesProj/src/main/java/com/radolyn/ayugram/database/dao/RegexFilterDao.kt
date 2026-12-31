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
import androidx.room.Update
import com.radolyn.ayugram.database.entities.RegexFilter
import com.radolyn.ayugram.database.entities.RegexFilterGlobalExclusion
import java.util.UUID

@Dao
interface RegexFilterDao {
    @Query("SELECT * FROM regexfilter")
    fun getAll(): List<RegexFilter>

    @Query("SELECT * FROM regexfilter WHERE id = :id")
    fun getById(id: UUID): RegexFilter?

    @Query("SELECT * FROM regexfilter WHERE dialogId IS null")
    fun getShared(): List<RegexFilter>

    @Query("SELECT * FROM regexfilter WHERE dialogId = :dialogId")
    fun getByDialogId(dialogId: Long): List<RegexFilter>

    @Query("SELECT * FROM regexfilterglobalexclusion")
    fun getAllExclusions(): List<RegexFilterGlobalExclusion>

    @Query("SELECT * FROM regexfilter WHERE id IN (SELECT filterId FROM regexfilterglobalexclusion WHERE dialogId = :dialogId)")
    fun getExcludedByDialogId(dialogId: Long): List<RegexFilter>

    @Query("SELECT COUNT(*) FROM regexfilter")
    fun getCount(): Int

    @Insert
    fun insert(filter: RegexFilter)

    @Insert
    fun insertExclusion(exclusion: RegexFilterGlobalExclusion)

    @Update
    fun update(filter: RegexFilter)

    @Query("DELETE FROM regexfilter WHERE id = :id")
    fun delete(id: UUID)

    @Query("DELETE FROM regexfilterglobalexclusion WHERE filterId = :filterId")
    fun deleteExclusionsByFilterId(filterId: UUID)

    @Query("DELETE FROM regexfilterglobalexclusion WHERE dialogId = :dialogId AND filterId = :filterId")
    fun deleteExclusion(dialogId: Long, filterId: UUID)

    @Query("DELETE FROM regexfilter")
    fun deleteAllFilters()

    @Query("DELETE FROM regexfilterglobalexclusion")
    fun deleteAllExclusions()
}
