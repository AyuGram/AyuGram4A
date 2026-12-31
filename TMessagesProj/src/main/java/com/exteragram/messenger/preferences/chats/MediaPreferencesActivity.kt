/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.chats

import android.view.View
import androidx.core.content.edit
import com.exteragram.messenger.*
import com.exteragram.messenger.camera.CameraXSession
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.SwitchGroup
import com.exteragram.messenger.utils.addIf
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Stories.recorder.DualCameraView
import java.util.ArrayList

class MediaPreferencesActivity : BasePreferencesActivity() {

    enum class MediaItem {
        CAMERA_TYPE,
        CAMERA_SETTINGS,
        DUAL_CAMERA,
        EXTENDED_FRAMES_PER_SECOND,
        CAMERA_STABILIZATION,
        CAMERA_MIRROR_MODE,
        START_WITH_WIDE_ANGLE_CAMERA,
        HIDE_CAMERA_TILE,
        VIDEO_MESSAGES_CAMERA,
        REMEMBER_LAST_USED_CAMERA,
        ZOOM_SLIDER,
        STATIC_ZOOM,
        ALWAYS_SEND_IN_HD,
        DOUBLE_TAP_SEEK_DURATION,
        PREFER_ORIGINAL_QUALITY,
        SWIPE_TO_PIP,
        UNMUTE_WITH_VOLUME_BUTTONS,
        PAUSE_ON_MINIMIZE,
        PAUSE_ON_MINIMIZE_VIDEO,
        PAUSE_ON_MINIMIZE_VOICE,
        PAUSE_ON_MINIMIZE_ROUND;

        val id: Int = ordinal + 1
    }

    private lateinit var videoMessagesCameraOptions: Array<CharSequence>
    private lateinit var doubleTapSeekDurationOptions: Array<CharSequence>

    private val cameraSettings =
        SwitchGroup(this, MediaItem.CAMERA_SETTINGS, R.string.ExtendedSettings, linkAlias = "cameraSettings").apply {
            addIf(
                { isSeamlessSwitchingAvailable() }, MediaItem.DUAL_CAMERA, R.string.SeamlessSwitching,
                { DualCameraView.roundDualAvailableStatic(context) },
                { checked ->
                    MessagesController.getGlobalMainSettings().edit {
                        putBoolean("rounddual_available", checked)
                    }
                },
                linkAlias = "dualCamera"
            )
            add(MediaItem.EXTENDED_FRAMES_PER_SECOND, R.string.ExtendedFramesPerSecond, ::extendedFramesPerSecond, linkAlias = "extendedFramesPerSecond")
            add(MediaItem.CAMERA_STABILIZATION, R.string.CameraStabilization, ::cameraStabilization, linkAlias = "cameraStabilization")
            addIf({ cameraType == CameraType.CAMERA_X }, MediaItem.CAMERA_MIRROR_MODE, R.string.CameraMirrorMode, ::cameraMirrorMode, linkAlias = "cameraMirrorMode")
            addIf({ cameraType == CameraType.CAMERA_X }, MediaItem.START_WITH_WIDE_ANGLE_CAMERA, R.string.StartWithWideAngleCamera, ::startWithWideAngleCamera, linkAlias = "startWithWideAngleCamera")
        }

    private val pauseOnMinimize =
        SwitchGroup(this, MediaItem.PAUSE_ON_MINIMIZE, R.string.PauseOnMinimize, linkAlias = "pauseOnMinimize").apply {
            add(MediaItem.PAUSE_ON_MINIMIZE_VIDEO, R.string.PauseOnMinimizeVideo, ::pauseOnMinimizeVideo, linkAlias = "pauseOnMinimizeVideo")
            add(MediaItem.PAUSE_ON_MINIMIZE_VOICE, R.string.PauseOnMinimizeVoice, ::pauseOnMinimizeVoice, linkAlias = "pauseOnMinimizeVoice")
            add(MediaItem.PAUSE_ON_MINIMIZE_ROUND, R.string.PauseOnMinimizeRound, ::pauseOnMinimizeRound, linkAlias = "pauseOnMinimizeRound")
        }

    override fun initializeOptionStrings() {
        videoMessagesCameraOptions = arrayOf(
            getString(R.string.VideoMessagesCameraFront),
            getString(R.string.VideoMessagesCameraRear),
            getString(R.string.VideoMessagesCameraAsk)
        )
        doubleTapSeekDurationOptions = arrayOf(
            LocaleController.formatPluralString("Seconds", 5),
            LocaleController.formatPluralString("Seconds", 10),
            LocaleController.formatPluralString("Seconds", 15),
            LocaleController.formatPluralString("Seconds", 30)
        )
    }

    override fun getTitle(): String = getString(R.string.SharedMediaTab2)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.ExportOptionVideoMessages)))
        items.add(uCheck(MediaItem.CAMERA_TYPE, getString(R.string.UseCameraX), cameraType == CameraType.CAMERA_X, getString(R.string.UseCameraXInfo), linkAlias = "cameraType"))
        cameraSettings.fill(items)
        items.add(uButton(MediaItem.VIDEO_MESSAGES_CAMERA, getString(R.string.VideoMessagesCamera), value = videoMessagesCameraOptions[videoMessagesCamera.ordinal], linkAlias = "videoMessagesCamera"))
        items.addIf(videoMessagesCamera != VideoMessagesCamera.ASK, uCheck(MediaItem.REMEMBER_LAST_USED_CAMERA, getString(R.string.RememberLastUsedCamera), rememberLastUsedCamera, getString(R.string.RememberLastUsedCameraInfo), linkAlias = "rememberLastUsedCamera"))
        items.add(uCheck(MediaItem.ZOOM_SLIDER, getString(R.string.ZoomSlider), zoomSlider, getString(R.string.ZoomSliderInfo), linkAlias = "zoomSlider"))
        items.add(uCheck(MediaItem.STATIC_ZOOM, getString(R.string.StaticZoom), staticZoom, linkAlias = "staticZoom"))
        items.add(UItem.asShadow(getString(R.string.StaticZoomInfo)))

        items.add(UItem.asHeader(getString(R.string.AutoDownloadPhotos)))
        items.add(uCheck(MediaItem.ALWAYS_SEND_IN_HD, getString(R.string.AlwaysSendInHD), alwaysSendInHD, linkAlias = "alwaysSendInHD"))
        items.add(uCheck(MediaItem.HIDE_CAMERA_TILE, getString(R.string.HideCameraTile), hideCameraTile, linkAlias = "hideCameraTile"))
        items.add(UItem.asShadow(getString(R.string.HideCameraTileInfo)))

        items.add(UItem.asHeader(getString(R.string.MediaPlayback)))
        items.add(uButton(MediaItem.DOUBLE_TAP_SEEK_DURATION, getString(R.string.DoubleTapSeekDuration), value = doubleTapSeekDurationOptions[doubleTapSeekDuration], linkAlias = "doubleTapSeekDuration"))
        items.add(uCheck(MediaItem.PREFER_ORIGINAL_QUALITY, getString(R.string.PreferOriginalQuality), preferOriginalQuality, linkAlias = "preferOriginalQuality"))
        items.add(uCheck(MediaItem.SWIPE_TO_PIP, getString(R.string.SwipeToPip), swipeToPip, linkAlias = "swipeToPip"))
        items.add(uCheck(MediaItem.UNMUTE_WITH_VOLUME_BUTTONS, getString(R.string.UnmuteWithVolumeButtons), unmuteWithVolumeButtons, getString(R.string.UnmuteWithVolumeButtonsInfo), linkAlias = "unmuteWithVolumeButtons"))
        pauseOnMinimize.fill(items)
        items.add(UItem.asShadow(getString(R.string.PauseOnMinimizeInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > MediaItem.entries.size) return
        when (MediaItem.entries[item.id - 1]) {
            MediaItem.CAMERA_TYPE -> toggleBooleanSettingAndRefresh(item) { cameraType = if (it) CameraType.CAMERA_X else CameraType.CAMERA_2 }
            MediaItem.CAMERA_SETTINGS, MediaItem.DUAL_CAMERA, MediaItem.EXTENDED_FRAMES_PER_SECOND, MediaItem.CAMERA_STABILIZATION,
            MediaItem.CAMERA_MIRROR_MODE, MediaItem.START_WITH_WIDE_ANGLE_CAMERA -> cameraSettings.onClick(item)
            MediaItem.HIDE_CAMERA_TILE -> toggleBooleanSettingAndRefresh(item) { hideCameraTile = it }
            MediaItem.VIDEO_MESSAGES_CAMERA -> showListDialog(item, videoMessagesCameraOptions, getString(R.string.VideoMessagesCamera), videoMessagesCamera.ordinal) { i -> videoMessagesCamera = VideoMessagesCamera.entries[i] }
            MediaItem.REMEMBER_LAST_USED_CAMERA -> toggleBooleanSettingAndRefresh(item) { rememberLastUsedCamera = it }
            MediaItem.ZOOM_SLIDER -> toggleBooleanSettingAndRefresh(item) { zoomSlider = it }
            MediaItem.STATIC_ZOOM -> toggleBooleanSettingAndRefresh(item) { staticZoom = it }
            MediaItem.ALWAYS_SEND_IN_HD -> toggleBooleanSettingAndRefresh(item) { alwaysSendInHD = it }
            MediaItem.DOUBLE_TAP_SEEK_DURATION -> showListDialog(item, doubleTapSeekDurationOptions, getString(R.string.DoubleTapSeekDuration), doubleTapSeekDuration) { doubleTapSeekDuration = it }
            MediaItem.PREFER_ORIGINAL_QUALITY -> toggleBooleanSettingAndRefresh(item) { preferOriginalQuality = it }
            MediaItem.SWIPE_TO_PIP -> toggleBooleanSettingAndRefresh(item) { swipeToPip = it }
            MediaItem.UNMUTE_WITH_VOLUME_BUTTONS -> toggleBooleanSettingAndRefresh(item) { unmuteWithVolumeButtons = it }
            MediaItem.PAUSE_ON_MINIMIZE, MediaItem.PAUSE_ON_MINIMIZE_VIDEO, MediaItem.PAUSE_ON_MINIMIZE_VOICE, MediaItem.PAUSE_ON_MINIMIZE_ROUND -> pauseOnMinimize.onClick(item)
        }
    }

    private fun isSeamlessSwitchingAvailable(): Boolean =
        if (cameraType == CameraType.CAMERA_X) CameraXSession.isSeamlessSwitchingAvailable(context)
        else DualCameraView.dualAvailableStatic(context)
}
