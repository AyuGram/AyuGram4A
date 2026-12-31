/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.camera;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;


import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimationProperties;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.recorder.round.RoundVideoSession;


@SuppressLint("ViewConstructor")
public class InstantCameraZoomSlider extends CameraZoomSliderView {

    public interface OnCameraZoomChangeListener {
        void onCameraZoomChanged(float zoom, boolean fromSlider);
    }

    private enum Backend {
        NONE,
        ROUND_VIDEO
    }

    private static final int BIND_RETRY_LIMIT = 25;
    private static final long BIND_RETRY_DELAY_MS = 100L;
    private static final long APPEAR_DURATION_MS = 180L;
    private static final float APPEAR_SCALE_FROM = 0.9f;
    private static final int FALLBACK_FRAME_RATE = 30;
    private static final float CIRCLE_GAP_DP = 16.0f;
    private static final float BAR_BLOCK_DP = 64.0f;
    private static final long RESET_ZOOM_DURATION_MS = 350L;
    private static final long STEP_ZOOM_DURATION_MS = 175L;
    private static final double STEP_ZOOM_COEFFICIENT = 1.75;
    private static final long LENS_INACTIVE_DELAY_MS = 700L;

    public static final AnimationProperties.FloatProperty<InstantCameraZoomSlider> OPEN_ALPHA =
            new AnimationProperties.FloatProperty<>("openAlpha") {
                @Override
                public void setValue(InstantCameraZoomSlider view, float value) {
                    view.setOpenAlpha(value);
                }

                @Override
                public Float get(InstantCameraZoomSlider view) {
                    return view.getOpenAlpha();
                }
            };

    private Backend backend = Backend.NONE;
    private RoundVideoSession roundVideoSession;
    private String roundVideoCameraId;
    private boolean roundVideoFront;
    private ValueAnimator resetZoomAnimator;
    private ValueAnimator stepZoomAnimator;
    private CameraLensStops.LensSet lensSet = CameraLensStops.LensSet.EMPTY;
    private String lensCameraId;
    private boolean lensInactivePending;
    private final CameraLensSwitcher lensSwitcher = new CameraLensSwitcher(this::sendRatioZoom);
    private final Runnable activeLensListener = this::onActiveLensChanged;
    private final Runnable lensInactiveRunnable = () -> {
        lensInactivePending = false;
        if (!lensSet.isExpectedLens(getZoom(), CameraActiveLens.get(lensCameraId))) {
            setSelectedLensInactive(true);
        }
    };
    private float defaultZoom = 1.0f;
    private float wideZoom = 1.0f;
    private float displayOneZoom = 1.0f;
    private OnCameraZoomChangeListener cameraZoomChangeListener;
    private int bindRetries;
    private int textureViewSize;
    private float baseTranslationY;
    private boolean hasAnchorBounds;
    private float anchorCircleBottom;
    private float anchorRowTop;
    private boolean animateNextConfiguration;
    private boolean switchingCamera;
    private float openAlpha;
    private float appearProgress;
    private ValueAnimator appearAnimator;
    private float pendingZoom = Float.NaN;
    private float lastAppliedZoom = Float.NaN;
    private long lastZoomAppliedAt;
    private boolean zoomFlushScheduled;

    private final Runnable bindRunnable = this::tryBind;
    private final Runnable zoomFlushRunnable = this::flushPendingZoom;

    private final Theme.ResourcesProvider resourcesProvider;
    private BlurredBackgroundDrawable blurBackground;
    private float blurCornerRadius = -1.0f;

    public InstantCameraZoomSlider(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setVisibility(GONE);
        applyAppearProgress();
        setOnZoomChangeListener(this::applyZoom);
        applyTelegramColors();
    }

    public float getOpenAlpha() {
        return openAlpha;
    }

    public void setOpenAlpha(float alpha) {
        if (openAlpha != alpha) {
            openAlpha = alpha;
            setAlpha(openAlpha * appearProgress);
        }
    }

    private void setAppearProgress(float progress) {
        if (appearProgress != progress) {
            appearProgress = progress;
            applyAppearProgress();
        }
    }

    private void applyAppearProgress() {
        setAlpha(openAlpha * appearProgress);
        float scale = APPEAR_SCALE_FROM + (1.0f - APPEAR_SCALE_FROM) * appearProgress;
        setScaleX(scale);
        setScaleY(scale);
    }

    private void showAnimated() {
        setEnabled(true);
        if (!ExteraConfig.getZoomSlider()) {
            hideImmediately();
            return;
        }
        if (getVisibility() != VISIBLE) {
            setVisibility(VISIBLE);
        }
        if (appearAnimator != null || appearProgress >= 1.0f) {
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(appearProgress, 1.0f);
        appearAnimator = animator;
        animator.addUpdateListener(animation -> setAppearProgress((float) animation.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (appearAnimator == animation) {
                    appearAnimator = null;
                    setAppearProgress(1.0f);
                }
            }
        });
        animator.setDuration(APPEAR_DURATION_MS);
        animator.setInterpolator(CubicBezierInterpolator.DEFAULT);
        animator.start();
    }

    private void hideImmediately() {
        cancelAppearAnimation();
        setAppearProgress(0.0f);
        setVisibility(GONE);
    }

    private void cancelAppearAnimation() {
        ValueAnimator animator = appearAnimator;
        if (animator != null) {
            appearAnimator = null;
            animator.cancel();
        }
    }

    private void applyTelegramColors() {
        int background = Theme.getColor(Theme.key_chat_messagePanelBackground, resourcesProvider);
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        int onAccent = Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider);
        int marks = Theme.getColor(Theme.key_chat_messagePanelText, resourcesProvider);
        setColors(background, marks, accent, accent, onAccent);
        setToggleTextColor(marks);
    }

    public void setBlurBackground(BlurredBackgroundDrawable background) {
        if (blurBackground != background) {
            blurBackground = background;
            blurCornerRadius = -1.0f;
            invalidate();
        }
    }

    @Override
    protected boolean drawPillBackground(Canvas canvas, RectF pillBounds, float cornerRadius) {
        if (blurBackground == null) {
            return false;
        }
        if (blurCornerRadius != cornerRadius) {
            blurCornerRadius = cornerRadius;
            blurBackground.setRadius(cornerRadius);
        }
        blurBackground.setBounds(
                Math.round(pillBounds.left),
                Math.round(pillBounds.top),
                Math.round(pillBounds.right),
                Math.round(pillBounds.bottom)
        );
        blurBackground.draw(canvas);
        return true;
    }

    public void setOnCameraZoomChangeListener(OnCameraZoomChangeListener listener) {
        cameraZoomChangeListener = listener;
    }

    public void bindSession(RoundVideoSession session, RoundVideoSession.CameraCapabilities capabilities) {
        String cameraId = capabilities.getActiveCameraId();
        RoundVideoSession.CameraFacing facing = capabilities.getActiveFacing();
        if (session == null || cameraId == null || facing == null) {
            return;
        }
        if (backend == Backend.ROUND_VIDEO
                && roundVideoSession == session
                && cameraId.equals(roundVideoCameraId)) {
            return;
        }
        boolean animateConfiguration = session != null
                && getVisibility() == VISIBLE
                && isLaidOut()
                && (switchingCamera
                        || backend == Backend.ROUND_VIDEO && roundVideoSession == session);
        switchingCamera = false;
        if (animateConfiguration) {
            prepareZoomConfigurationTransition();
        }
        resetBinding(!animateConfiguration);
        backend = Backend.ROUND_VIDEO;
        roundVideoSession = session;
        roundVideoCameraId = cameraId;
        roundVideoFront = facing == RoundVideoSession.CameraFacing.FRONT;
        animateNextConfiguration = animateConfiguration;
        if (animateConfiguration) {
            setEnabled(false);
            setExpanded(false, true);
        }
        tryBind();
    }

    public void beginCameraSwitch() {
        if (backend == Backend.NONE || getVisibility() != VISIBLE || !isLaidOut()) {
            return;
        }
        switchingCamera = true;
        prepareZoomConfigurationTransition();
        setEnabled(false);
        setExpanded(false, true);
    }

    public void unbindSession() {
        switchingCamera = false;
        resetBinding(true);
    }

    private void resetBinding(boolean hide) {
        setExternalZoomGestureActive(false);
        cancelZoomAnimation();
        resetZoomThrottle();
        backend = Backend.NONE;
        setZoom(getZoom());
        roundVideoSession = null;
        roundVideoCameraId = null;
        roundVideoFront = false;
        lensSet = CameraLensStops.LensSet.EMPTY;
        lensCameraId = null;
        lensSwitcher.bind(lensSet, null, null, Float.NaN);
        updateLensIndicator();
        defaultZoom = 1.0f;
        wideZoom = 1.0f;
        displayOneZoom = 1.0f;
        bindRetries = 0;
        removeCallbacks(bindRunnable);
        animateNextConfiguration = false;
        if (hide) {
            cancelZoomConfigurationTransition();
            setEnabled(true);
            setExpanded(false, false);
            hideImmediately();
        }
    }

    public void beginExternalZoomGesture() {
        if (!isRatioBackend()) {
            return;
        }
        discardPendingZoom();
        setZoom(getZoom());
    }

    public void beginPinchZoomGesture() {
        beginExternalZoomGesture();
        setExternalZoomGestureActive(true);
    }

    public void endPinchZoomGesture() {
        setExternalZoomGestureActive(false);
    }

    public void beginSteppedZoomGesture() {
        beginExternalZoomGesture();
        setExpanded(true, true);
    }

    public void scaleCameraXZoom(float factor) {
        if (isRatioBackend() && Float.isFinite(factor)) {
            setCameraXZoomRatio(getZoom() * factor);
        }
    }

    public boolean setCameraXZoomRatio(float zoom) {
        if (!isRatioBackend()) {
            return false;
        }
        float sliderZoom = Utilities.clamp(zoom, getMaximumZoom(), getMinimumZoom());
        setZoom(sliderZoom);
        lensSwitcher.setZoom(sliderZoom);
        updateLensIndicator();
        return true;
    }

    public float getCameraXResetZoom() {
        return ExteraConfig.getStartWithWideAngleCamera() && !roundVideoFront ? wideZoom : defaultZoom;
    }

    public void finishPinchZoomGesture() {
        endPinchZoomGesture();
        if (!ExteraConfig.getStaticZoom()) {
            animateToResetZoom();
        }
    }

    public void animateToResetZoom() {
        if (!isRatioBackend()) {
            return;
        }
        cancelZoomAnimation();
        float currentRatio = getZoom();
        float targetRatio = Utilities.clamp(getCameraXResetZoom(), getMaximumZoom(), getMinimumZoom());
        if (currentRatio < displayOneZoom
                && targetRatio >= displayOneZoom
                && getMinimumZoom() < displayOneZoom) {
            return;
        }
        if (Math.abs(currentRatio - targetRatio) <= 0.001f) {
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(currentRatio, targetRatio);
        resetZoomAnimator = animator;
        animator.addUpdateListener(animation -> setCameraXZoomRatio((float) animation.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (resetZoomAnimator == animation) {
                    resetZoomAnimator = null;
                }
            }
        });
        animator.setDuration(RESET_ZOOM_DURATION_MS);
        animator.setInterpolator(CubicBezierInterpolator.DEFAULT);
        animator.start();
    }

    public void stepZoom(boolean increase) {
        if (!isRatioBackend() || stepZoomAnimator != null && stepZoomAnimator.isRunning()) {
            return;
        }
        cancelZoomAnimation();
        beginSteppedZoomGesture();
        float currentRatio = getZoom();
        float minRatio = getMinimumZoom();
        float maxRatio = getMaximumZoom();
        float displayOneRatio = Utilities.clamp(displayOneZoom, maxRatio, minRatio);
        int steps = Math.max(1, (int) Math.round(Math.log(maxRatio / displayOneRatio) / Math.log(STEP_ZOOM_COEFFICIENT)));
        float stepFactor = (float) Math.pow(maxRatio / displayOneRatio, 1.0 / steps);
        float targetRatio;
        if (increase) {
            targetRatio = currentRatio < displayOneRatio ? displayOneRatio : currentRatio * stepFactor;
        } else if (currentRatio > displayOneRatio) {
            targetRatio = Math.max(displayOneRatio, currentRatio / stepFactor);
        } else {
            targetRatio = minRatio;
        }
        targetRatio = Utilities.clamp(targetRatio, maxRatio, minRatio);
        ValueAnimator animator = ValueAnimator.ofFloat(currentRatio, targetRatio);
        stepZoomAnimator = animator;
        animator.setDuration(STEP_ZOOM_DURATION_MS);
        animator.setInterpolator(CubicBezierInterpolator.DEFAULT);
        animator.addUpdateListener(animation -> setCameraXZoomRatio((float) animation.getAnimatedValue()));
        animator.start();
    }

    public void cancelZoomAnimation() {
        ValueAnimator animator = resetZoomAnimator;
        if (animator != null) {
            resetZoomAnimator = null;
            animator.cancel();
        }
        animator = stepZoomAnimator;
        if (animator != null) {
            stepZoomAnimator = null;
            animator.cancel();
        }
    }

    private boolean isRatioBackend() {
        return backend == Backend.ROUND_VIDEO && roundVideoSession != null;
    }

    public float[] getOpticalZoomRatios() {
        return lensSet.getRatios();
    }

    public float getDisplayOneZoom() {
        return displayOneZoom;
    }

    private void tryBind() {
        if (backend != Backend.ROUND_VIDEO) {
            return;
        }
        float[] range = RoundVideoCamera2Helper.readZoomRange(getContext(), roundVideoCameraId);
        if (roundVideoSession == null || range == null) {
            retryBinding();
            return;
        }
        float min = range[0];
        float max = range[1];
        boolean frontCamera = roundVideoFront;

        if (!Float.isFinite(min) || !Float.isFinite(max) || min <= 0.0f || max <= min) {
            animateNextConfiguration = false;
            cancelZoomConfigurationTransition();
            setEnabled(true);
            hideImmediately();
            return;
        }
        defaultZoom = Utilities.clamp(1.0f, max, min);
        wideZoom = min;
        displayOneZoom = 1.0f;
        setDisplayNormalizationFactor(1.0f);
        lensCameraId = roundVideoCameraId;
        lensSet = CameraLensStops.lensSet(getContext(), lensCameraId, min);
        float[] toggleStops = CameraLensStops.buildToggleStops(frontCamera, min, max, lensSet.getRatios());
        float[] rulerStops = CameraLensStops.buildRulerStops(min, max, toggleStops);
        float configuredZoom = Utilities.clamp(getCameraXResetZoom(), max, min);
        boolean animateConfiguration = animateNextConfiguration;
        animateNextConfiguration = false;
        setZoomConfiguration(
                min,
                max,
                toggleStops,
                rulerStops,
                configuredZoom,
                animateConfiguration
        );
        if (!animateConfiguration) {
            setExpanded(false, false);
        }
        roundVideoSession.setZoomRatio(configuredZoom);
        lensSwitcher.bind(lensSet, lensCameraId, lensCameraId, configuredZoom);
        showAnimated();
        updateLensIndicator();
    }

    private void retryBinding() {
        if (backend != Backend.NONE && bindRetries++ < BIND_RETRY_LIMIT) {
            postDelayed(bindRunnable, BIND_RETRY_DELAY_MS);
        } else {
            animateNextConfiguration = false;
            cancelZoomConfigurationTransition();
            setEnabled(true);
            hideImmediately();
        }
    }

    private void applyZoom(float zoom) {
        pendingZoom = zoom;
        scheduleZoomFlush();
    }

    private void scheduleZoomFlush() {
        if (!zoomFlushScheduled) {
            zoomFlushScheduled = true;
            postOnAnimation(zoomFlushRunnable);
        }
    }

    private void flushPendingZoom() {
        zoomFlushScheduled = false;
        float zoom = pendingZoom;
        if (Float.isNaN(zoom) || backend == Backend.NONE) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!Float.isNaN(lastAppliedZoom)) {
            if (zoom == lastAppliedZoom) {
                return;
            }
            if (now - lastZoomAppliedAt < getZoomUpdateIntervalMs()) {
                scheduleZoomFlush();
                return;
            }
        }
        lastAppliedZoom = zoom;
        lastZoomAppliedAt = now;
        sendZoomToCamera(zoom);
    }

    private long getZoomUpdateIntervalMs() {
        int frameRate = 0;
        if (backend == Backend.ROUND_VIDEO && roundVideoSession != null
                && roundVideoSession.getActiveFrameRate() != null) {
            frameRate = roundVideoSession.getActiveFrameRate().getValue();
        }
        if (frameRate <= 0) {
            frameRate = FALLBACK_FRAME_RATE;
        }
        return Math.max(1L, 1000L / frameRate);
    }

    private void discardPendingZoom() {
        removeCallbacks(zoomFlushRunnable);
        zoomFlushScheduled = false;
        pendingZoom = Float.NaN;
    }

    private void resetZoomThrottle() {
        discardPendingZoom();
        lastAppliedZoom = Float.NaN;
        lastZoomAppliedAt = 0L;
    }

    private void sendZoomToCamera(float zoom) {
        if (backend != Backend.ROUND_VIDEO || roundVideoSession == null) {
            return;
        }
        lensSwitcher.setZoom(zoom);
        if (cameraZoomChangeListener != null) {
            cameraZoomChangeListener.onCameraZoomChanged(zoom, true);
        }
        updateLensIndicator();
    }

    private void sendRatioZoom(float zoom) {
        if (backend == Backend.ROUND_VIDEO && roundVideoSession != null) {
            roundVideoSession.setZoomRatio(zoom);
        }
    }

    private void onActiveLensChanged() {
        updateLensIndicator();
        lensSwitcher.onActiveLensChanged();
    }

    private void updateLensIndicator() {
        if (lensSet.isExpectedLens(getZoom(), CameraActiveLens.get(lensCameraId))) {
            removeCallbacks(lensInactiveRunnable);
            lensInactivePending = false;
            setSelectedLensInactive(false);
        } else if (!lensInactivePending) {
            lensInactivePending = true;
            postDelayed(lensInactiveRunnable, LENS_INACTIVE_DELAY_MS);
        }
    }

    public void setTextureViewSize(int size) {
        if (textureViewSize != size) {
            textureViewSize = size;
            applyPosition();
        }
    }

    public void setAnchorBounds(float circleBottom, float rowTop) {
        if (!hasAnchorBounds || anchorCircleBottom != circleBottom || anchorRowTop != rowTop) {
            hasAnchorBounds = true;
            anchorCircleBottom = circleBottom;
            anchorRowTop = rowTop;
            applyPosition();
        }
    }

    public void setBaseTranslationY(float translationY) {
        if (baseTranslationY != translationY) {
            baseTranslationY = translationY;
            applyPosition();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || getAlpha() < 0.5f) {
            return false;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applyPosition();
    }

    private void applyPosition() {
        if (hasAnchorBounds) {
            float idealCenterY = anchorCircleBottom + AndroidUtilities.dp(62);
            float centerY = anchorRowTop > 0f
                    ? Math.min(idealCenterY, anchorRowTop - AndroidUtilities.dp(38))
                    : idealCenterY;
            float pillCenterInView = getMeasuredHeight() - AndroidUtilities.dp(40);
            setTranslationY(baseTranslationY + centerY - pillCenterInView);
            return;
        }
        setTranslationY(baseTranslationY
                + textureViewSize / 2.0f
                + AndroidUtilities.dp(CIRCLE_GAP_DP + BAR_BLOCK_DP)
                - getMeasuredHeight() / 2.0f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        CameraActiveLens.addListener(activeLensListener);
        boolean needsBinding = backend != Backend.NONE
                && (getVisibility() != VISIBLE || !isEnabled() || animateNextConfiguration);
        if (needsBinding) {
            bindRetries = 0;
            tryBind();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        CameraActiveLens.removeListener(activeLensListener);
        removeCallbacks(lensInactiveRunnable);
        lensInactivePending = false;
        lensSwitcher.stop();
        removeCallbacks(bindRunnable);
        discardPendingZoom();
        if (appearAnimator != null) {
            cancelAppearAnimation();
            setAppearProgress(getVisibility() == VISIBLE ? 1.0f : 0.0f);
        }
    }
}