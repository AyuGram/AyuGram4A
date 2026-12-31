/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.api.dto

import com.google.gson.annotations.SerializedName

data class SteamCheckDTO(
    @SerializedName("status")
    val status: String? = null,
    @SerializedName("steamId")
    val steamId: String? = null,
    @SerializedName("personaName")
    val personaName: String? = null,
    @SerializedName("gameName")
    val gameName: String? = null
)
