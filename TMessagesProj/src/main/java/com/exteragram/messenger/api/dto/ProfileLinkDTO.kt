/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.api.dto

import android.net.Uri
import com.exteragram.messenger.api.model.ProfileLinkType
import com.google.gson.annotations.SerializedName
import java.util.Locale

data class ProfileLinkDTO(
    @SerializedName("type")
    val type: ProfileLinkType? = null,
    @SerializedName("url")
    val url: String,
    @SerializedName("title")
    val title: String? = null,
    @SerializedName("icon")
    val icon: String? = null
) {
    fun displayTitle(): String {
        val custom = title?.takeIf { it.isNotBlank() }
        if (custom != null) return custom
        val t = type
        if (t != null && t != ProfileLinkType.WEBSITE) return t.displayName
        val rawUrl: String? = url
        if (rawUrl.isNullOrBlank()) return ProfileLinkType.WEBSITE.displayName
        return Uri.parse(rawUrl).host?.removePrefix("www.") ?: ProfileLinkType.WEBSITE.displayName
    }

    fun displayHandle(): String {
        val rawUrl: String? = url
        if (rawUrl.isNullOrBlank()) return ""
        var result = rawUrl.trim()
        val lower = result.lowercase(Locale.ROOT)
        when {
            lower.startsWith("https://") -> result = result.substring(8)
            lower.startsWith("http://") -> result = result.substring(7)
        }
        if (result.lowercase(Locale.ROOT).startsWith("www.")) {
            result = result.substring(4)
        }
        return result.trimEnd('/')
    }
}
