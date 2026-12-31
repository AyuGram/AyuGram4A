/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.api.dto

import com.exteragram.messenger.api.model.ProfileStatus
import com.exteragram.messenger.api.model.ProfileType
import com.google.gson.annotations.SerializedName

data class ProfilesV2Response(
    @SerializedName("defaults")
    val defaults: BadgeDefaultsV2? = null,
    @SerializedName("supporters")
    val supporters: CompactSupportersV2? = null,
    @SerializedName("profiles")
    val profiles: List<CompactProfileV2>? = null,
    @SerializedName("deleted")
    val deleted: List<Long>? = null
) {
    fun toProfileChanges(): Pair<List<Long>, List<ProfileDTO>> {
        val defaultSupporterBadge = defaults?.supporter?.let { BadgeDTO(it, null) }
        val defaultDeveloperBadge = defaults?.developer?.let { BadgeDTO(it, null) }

        val supporterIds = supporters?.ids
        val supporterNumbers = supporters?.numbers
        val supporterCount = if (supporterIds != null && supporterNumbers != null) {
            minOf(supporterIds.size, supporterNumbers.size)
        } else {
            0
        }
        val specialCount = profiles?.size ?: 0
        val profilesToInsert = ArrayList<ProfileDTO>(supporterCount + specialCount)

        if (supporterCount > 0 && supporterIds != null && supporterNumbers != null) {
            var prevId = 0L
            for (i in 0 until supporterCount) {
                prevId += supporterIds[i]
                profilesToInsert.add(
                    ProfileDTO(
                        id = prevId,
                        type = ProfileType.USER,
                        status = ProfileStatus.SUPPORTER,
                        badge = defaultSupporterBadge,
                        nowPlaying = null,
                        deleted = false,
                        canChangeBadge = false,
                        number = supporterNumbers[i]
                    )
                )
            }
        }

        if (profiles != null) {
            for (entry in profiles) {
                val type = if (entry.type == 1) ProfileType.CHAT else ProfileType.USER
                val status = when (entry.status) {
                    1 -> ProfileStatus.DEVELOPER
                    0 -> ProfileStatus.DEFAULT
                    else -> ProfileStatus.SUPPORTER
                }
                val defaultDocId = when (status) {
                    ProfileStatus.DEVELOPER -> defaults?.developer
                    ProfileStatus.SUPPORTER -> defaults?.supporter
                    ProfileStatus.DEFAULT -> null
                }
                val docId = entry.badgeDocumentId ?: defaultDocId
                val badge = if (docId == null) {
                    null
                } else if (entry.badgeText == null && docId == defaults?.supporter) {
                    defaultSupporterBadge
                } else if (entry.badgeText == null && docId == defaults?.developer) {
                    defaultDeveloperBadge
                } else {
                    BadgeDTO(docId, entry.badgeText)
                }
                profilesToInsert.add(
                    ProfileDTO(
                        id = entry.id,
                        type = type,
                        status = status,
                        badge = badge,
                        nowPlaying = null,
                        deleted = false,
                        canChangeBadge = entry.canChangeBadge == 1,
                        number = entry.number
                    )
                )
            }
        }

        return deleted.orEmpty() to profilesToInsert
    }
}

data class BadgeDefaultsV2(
    @SerializedName("supporter")
    val supporter: Long? = null,
    @SerializedName("developer")
    val developer: Long? = null
)

data class CompactSupportersV2(
    @SerializedName("ids")
    val ids: List<Long>? = null,
    @SerializedName("numbers")
    val numbers: List<Int>? = null
)

data class CompactProfileV2(
    @SerializedName("id")
    val id: Long = 0L,
    @SerializedName("t")
    val type: Int? = null,
    @SerializedName("s")
    val status: Int? = null,
    @SerializedName("n")
    val number: Int? = null,
    @SerializedName("c")
    val canChangeBadge: Int? = null,
    @SerializedName("b")
    val badgeDocumentId: Long? = null,
    @SerializedName("x")
    val badgeText: String? = null
)
