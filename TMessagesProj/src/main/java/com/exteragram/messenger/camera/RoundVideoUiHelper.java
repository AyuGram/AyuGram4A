/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.camera;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.exteragram.messenger.CameraType;
import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.VideoMessagesCamera;
import com.exteragram.messenger.debug.DebugConfig;
import com.exteragram.messenger.debug.DebugOverlayView;
import com.exteragram.messenger.utils.system.SystemUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Stories.recorder.DualCameraView;
import org.telegram.ui.Stories.recorder.FlashViews;
import org.telegram.ui.Stories.recorder.SliderView;
import org.telegram.utils.recorder.round.RoundVideoSession;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicReference;

public final class RoundVideoUiHelper {

    private static final AtomicReference<Bitmap> frontCameraThumb = new AtomicReference<>();
    private static final AtomicReference<Bitmap> backCameraThumb = new AtomicReference<>();
    private static volatile boolean frontThumbLoaded;
    private static volatile boolean backThumbLoaded;

    private RoundVideoUiHelper() {
    }

    public static void applySessionSettings(@NonNull RoundVideoSession.Builder builder, boolean requestedFrontface) {
        VideoMessagesCamera camera = ExteraConfig.getVideoMessagesCamera();
        boolean frontface = camera == VideoMessagesCamera.ASK ? requestedFrontface : camera == VideoMessagesCamera.FRONT;
        builder.setInitialFacing(frontface ? RoundVideoSession.CameraFacing.FRONT : RoundVideoSession.CameraFacing.BACK)
                .setFrameRate(ExteraConfig.getExtendedFramesPerSecond() ? RoundVideoSession.FrameRate.FPS_60 : RoundVideoSession.FrameRate.FPS_30)
                .setVideoBitrate(SystemUtils.getRoundVideoBitrate() * 1024)
                .setAudioBitrate(SystemUtils.getRoundAudioBitrate() * 1024)
                .setOutputSize(SystemUtils.getRoundVideoResolution())
                .setDualCameraEnabled(DualCameraView.roundDualAvailableStatic(ApplicationLoader.applicationContext))
                .setMaximumDurationMs(SystemUtils.getRoundVideoMaxDurationMs())
                .setCameraXEnabled(ExteraConfig.getCameraType() == CameraType.CAMERA_X);
    }

    public static void onActiveFacingChanged(@NonNull RoundVideoSession.CameraFacing facing) {
        if (ExteraConfig.getRememberLastUsedCamera() && ExteraConfig.getVideoMessagesCamera() != VideoMessagesCamera.ASK) {
            ExteraConfig.setVideoMessagesCamera(facing == RoundVideoSession.CameraFacing.FRONT ? VideoMessagesCamera.FRONT : VideoMessagesCamera.REAR);
        }
    }

    public static void preloadCameraThumbs() {
        preloadCameraThumb(RoundVideoSession.CameraFacing.FRONT);
        preloadCameraThumb(RoundVideoSession.CameraFacing.BACK);
    }

    private static void preloadCameraThumb(@NonNull RoundVideoSession.CameraFacing facing) {
        boolean front = facing == RoundVideoSession.CameraFacing.FRONT;
        if (front ? frontThumbLoaded : backThumbLoaded) {
            return;
        }
        File file = getCameraThumbFile(facing);
        Utilities.globalQueue.postRunnable(() -> {
            if (front ? frontThumbLoaded : backThumbLoaded) {
                return;
            }
            Bitmap decoded = null;
            try {
                if (file.isFile()) {
                    decoded = BitmapFactory.decodeFile(file.getAbsolutePath());
                }
            } catch (Throwable ignore) {
            }
            if (front) {
                frontCameraThumb.compareAndSet(null, decoded);
                frontThumbLoaded = true;
            } else {
                backCameraThumb.compareAndSet(null, decoded);
                backThumbLoaded = true;
            }
        });
    }

    @Nullable
    public static Bitmap getCameraThumb(@NonNull RoundVideoSession.CameraFacing facing) {
        boolean front = facing == RoundVideoSession.CameraFacing.FRONT;
        Bitmap thumb = (front ? frontCameraThumb : backCameraThumb).get();
        if (thumb == null && !(front ? frontThumbLoaded : backThumbLoaded)) {
            preloadCameraThumb(facing);
        }
        return thumb;
    }

    public static void storeCameraThumb(@NonNull RoundVideoSession.CameraFacing facing, @NonNull Bitmap thumb) {
        if (facing == RoundVideoSession.CameraFacing.FRONT) {
            frontCameraThumb.set(thumb);
            frontThumbLoaded = true;
        } else {
            backCameraThumb.set(thumb);
            backThumbLoaded = true;
        }
        writeThumbAsync(getCameraThumbFile(facing), thumb);
    }

    public static void writeThumbAsync(@NonNull File file, @NonNull Bitmap thumb) {
        Utilities.globalQueue.postRunnable(() -> {
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            boolean ok = false;
            try (FileOutputStream stream = new FileOutputStream(tmp)) {
                ok = thumb.compress(Bitmap.CompressFormat.JPEG, 87, stream);
            } catch (Throwable ignore) {
            }
            if (ok) {
                if (!tmp.renameTo(file)) {
                    tmp.delete();
                }
            } else {
                tmp.delete();
            }
        });
    }

    private static File getCameraThumbFile(@NonNull RoundVideoSession.CameraFacing facing) {
        return new File(ApplicationLoader.getFilesDirFixed(), facing == RoundVideoSession.CameraFacing.FRONT ? "icthumb_front.jpg" : "icthumb_back.jpg");
    }

    public static void applyFlashSettings(@NonNull FlashViews flashViews) {
        flashViews.setWarmth(ExteraConfig.getFlashWarmth());
        flashViews.setIntensity(ExteraConfig.getFlashIntensity());
    }

    public static float getFrontFlashLevel() {
        return Utilities.clamp(ExteraConfig.getFlashIntensity(), 1f, 0.1f);
    }

    public static void setFrontFlashLevel(float level) {
        ExteraConfig.setFlashIntensity(Utilities.clamp(level, 1f, 0.1f));
    }

    public static int getFrontFlashColor() {
        return FlashViews.getColor(ExteraConfig.getFlashWarmth());
    }

    public static float getFrontFlashOverlayAlpha(float level) {
        float clamped = Utilities.clamp(level, 1f, 0.1f);
        return 0.25f + 0.75f * clamped;
    }

    public static float getFrontFlashWindowBrightness(float level) {
        float clamped = Utilities.clamp(level, 1f, 0.1f);
        float frac = (clamped - 0.1f) / 0.9f;
        return 0.2f + 0.8f * frac * frac;
    }

    public static void addDebugOverlay(@NonNull ViewGroup parent, @NonNull DebugOverlayView.DataSource dataSource) {
        if (!DebugConfig.getDebugCameraMetrics()) {
            return;
        }
        DebugOverlayView overlayView = new DebugOverlayView(parent.getContext());
        overlayView.setDataSource(dataSource);
        parent.addView(overlayView, DebugOverlayView.createLayoutParams());
    }

    public static void populateDebugOverlay(
            @NonNull DebugOverlayView.ContentBuilder builder,
            @NonNull Context context,
            @Nullable RoundVideoSession session,
            @Nullable RoundVideoSession.StateInfo stateInfo,
            @Nullable RoundVideoSession.CameraCapabilities capabilities,
            @NonNull InstantCameraZoomSlider zoomSlider
    ) {
        builder.title("InstantCamera2");
        if (session == null) {
            builder.line("session=null");
            return;
        }
        builder.kv("output", session.getOutputResolution().getSize() + "p " + session.getVideoBitrate() / 1000 + "kbps");
        if (stateInfo != null) {
            builder.kv("state", stateInfo.getState())
                    .kv("recordedMs", stateInfo.getRecordedDurationMs() + "/" + stateInfo.getMaximumDurationMs())
                    .kv("flash", stateInfo.isFlashEnabled())
                    .kv("switching", stateInfo.isCameraSwitching());
        }
        builder.section("Camera2");
        if (capabilities == null) {
            builder.line("capabilities=null");
            return;
        }
        RoundVideoSession.FrameRate activeFrameRate = capabilities.getActiveFrameRate();
        builder.kv("id", capabilities.getActiveCameraId())
                .kv("facing", capabilities.getRequestedFacing() + "->" + capabilities.getActiveFacing())
                .kv("mode", capabilities.getRequestedResolution() + "->" + capabilities.getActiveResolution())
                .kv("fps", capabilities.getRequestedFrameRate().getValue() + "->" + (activeFrameRate == null ? "null" : activeFrameRate.getValue()))
                .kv("flashType", capabilities.getFlashType())
                .kv("stabilization", ExteraConfig.getCameraStabilization())
                .line("zoom=" + zoomSlider.getZoom() + " [" + zoomSlider.getMinimumZoom() + ".." + zoomSlider.getMaximumZoom() + "]")
                .line("zoom.stops=" + CameraDebugUtils.formatZoomStops(zoomSlider.getToggleStops()))
                .line("zoom.lenses=" + CameraDebugUtils.formatZoomStops(zoomSlider.getOpticalZoomRatios()))
                .line("c2.fpsRanges=" + CameraDebugUtils.getCamera2SupportedFpsRanges(context, capabilities.getActiveCameraId()))
                .line("ids=" + CameraDebugUtils.getCamera2CameraList(context));
    }

    public static ItemOptions showFlashOptions(
            @NonNull ViewGroup container,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            @NonNull View flashButton,
            @NonNull FlashViews flashViews,
            @Nullable Runnable onDismiss
    ) {
        return ItemOptions.makeOptions(container, resourcesProvider, flashButton)
                .addView(
                        new SliderView(container.getContext(), SliderView.TYPE_WARMTH)
                                .setValue(ExteraConfig.getFlashWarmth())
                                .setOnValueChange(v -> {
                                    ExteraConfig.setFlashWarmth(v);
                                    flashViews.setWarmth(v);
                                })
                )
                .addSpaceGap()
                .addView(
                        new SliderView(container.getContext(), SliderView.TYPE_INTENSITY)
                                .setMinMax(.5f, 1f)
                                .setValue(Utilities.clamp(ExteraConfig.getFlashIntensity(), 1f, .5f))
                                .setOnValueChange(v -> {
                                    ExteraConfig.setFlashIntensity(v);
                                    flashViews.setIntensity(v);
                                })
                )
                .setOnDismiss(onDismiss)
                .setDimAlpha(50)
                .setGravity(Gravity.RIGHT)
                .translate(dp(46), dp(4))
                .setBackgroundColor(0xbb1b1b1b)
                .show();
    }
}
