/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.api.network

import com.exteragram.messenger.api.dto.BoostySubscriberDTO
import com.exteragram.messenger.api.dto.NowPlayingDTO
import com.exteragram.messenger.api.dto.ProfileDTO
import com.exteragram.messenger.api.dto.ProfileDetailsDTO
import com.exteragram.messenger.api.dto.ProfileExtrasDTO
import com.exteragram.messenger.api.dto.ProfilesV2Response
import com.exteragram.messenger.api.dto.SteamCheckDTO
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {

    @GET("v2/profiles")
    suspend fun getAllProfiles(@Header("If-None-Match") etag: String? = null): Response<ProfilesV2Response>

    @GET("v2/profiles/updates")
    suspend fun getUpdates(
        @Query("since") since: String,
        @Header("If-None-Match") etag: String? = null
    ): Response<ProfilesV2Response>

    @GET("v2/profiles/{userId}/extras")
    suspend fun getProfileExtras(@Path("userId") userId: Long): Response<ProfileExtrasDTO>

    @GET("v2/profiles/steam/check")
    suspend fun checkSteamProfile(@Query("identifier") identifier: String): Response<SteamCheckDTO>

    @GET("v1/profiles/{userId}")
    suspend fun getProfile(@Path("userId") userId: Long): Response<ProfileDTO>

    @GET("v1/profiles/{userId}")
    suspend fun getProfileDetails(@Path("userId") userId: Long): Response<ProfileDetailsDTO>

    @GET("v1/boosty-subscribers")
    suspend fun getBoostySubscribers(): Response<List<BoostySubscriberDTO>>
}