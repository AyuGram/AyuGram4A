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

data class NowPlayingDTO(
    @SerializedName("trackName")
    val trackName: String,
    @SerializedName("artists")
    val artists: List<String>?,
    @SerializedName("albumName")
    val albumName: String?,
    @SerializedName("coverUrl")
    val coverUrl: String?,
    @SerializedName("previewUrl")
    val previewUrl: String?,
    @SerializedName("songUrl")
    val songUrl: String?,
    @SerializedName("isPlaying")
    val isPlaying: Boolean,
    @SerializedName("deviceName")
    val deviceName: String?,
    @SerializedName("platform")
    val platform: String?,
    @SerializedName("duration")
    val duration: Long?,
    @SerializedName("service")
    val service: String? = null
)
