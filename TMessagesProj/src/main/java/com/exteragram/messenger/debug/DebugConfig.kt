/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

@file:JvmName("DebugConfig")
package com.exteragram.messenger.debug

import com.exteragram.messenger.config.BooleanPref
import com.exteragram.messenger.config.IntegerPref

private fun localBoolean(def: Boolean) = BooleanPref(def, backup = false)
private fun localInt(def: Int) = IntegerPref(def, backup = false)

var debugCameraMetrics by localBoolean(false)
var forceCompactSavedMusic by localBoolean(false)
var disableApiRequests by localBoolean(false)
var disableChatFadeWallpaperBlend by localBoolean(false)
var chatFadeUseWhiteBackground by localBoolean(false)
var forceNewsFeed by localBoolean(false)
var heapMonitorEnabled by localBoolean(false)
var heapMonitorLimitMb by localInt(256)
var loadMonitorEnabled by localBoolean(false)
var loadMonitorCpuPercent by localInt(5)
var freezeMonitorEnabled by localBoolean(false)
var freezeMonitorThresholdMs by localInt(700)
