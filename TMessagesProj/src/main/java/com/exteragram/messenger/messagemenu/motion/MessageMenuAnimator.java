/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.motion;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.Choreographer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.Utilities;

public final class MessageMenuAnimator {

    private static final float OPEN_SPATIAL_DAMPING = 0.84f;
    private static final float OPEN_SPATIAL_STIFFNESS = 420f;
    private static final float OPEN_EFFECTS_DAMPING = 1.0f;
    private static final float OPEN_EFFECTS_STIFFNESS = 620f;

    private static final float CLOSE_SPATIAL_DAMPING = 0.92f;
    private static final float CLOSE_SPATIAL_STIFFNESS = 620f;
    private static final float CLOSE_EFFECTS_DAMPING = 1.0f;
    private static final float CLOSE_EFFECTS_STIFFNESS = 750f;

    private static final float MAX_SUBSTEP_SEC = 0.004f;
    private static final float MAX_FRAME_DT_SEC = 0.25f;
    private static final float VALUE_EPSILON = 0.001f;
    private static final float VELOCITY_EPSILON = 0.04f;

    public interface Listener {
        void onProgress(float spatial, float effects);
    }

    private static final class SpringState {
        float value;
        float velocity;
        float target;
        float stiffness;
        float dampingCoeff;
        boolean active;

        void start(float to, float dampingRatio, float stiffness) {
            this.velocity = 0f;
            this.target = to;
            this.stiffness = stiffness;
            this.dampingCoeff = 2f * dampingRatio * (float) Math.sqrt(stiffness);
            active = Math.abs(value - to) >= VALUE_EPSILON;
            if (!active) {
                finish();
            }
        }

        void finish() {
            value = target;
            velocity = 0f;
            active = false;
        }

        void step(float dt) {
            if (!active) {
                return;
            }
            final int steps = Math.max(1, (int) Math.ceil(dt / MAX_SUBSTEP_SEC));
            final float h = dt / steps;
            float x = value;
            float v = velocity;
            for (int i = 0; i < steps; i++) {
                final float force = -stiffness * (x - target) - dampingCoeff * v;
                v += force * h;
                x += v * h;
            }
            if (Math.abs(x - target) < VALUE_EPSILON && Math.abs(v) < VELOCITY_EPSILON) {
                finish();
            } else {
                value = x;
                velocity = v;
            }
        }
    }

    private final Listener listener;
    @Nullable
    private AnimationNotificationsLocker notificationsLocker;

    private final SpringState spatialSpring = new SpringState();
    private final SpringState effectsSpring = new SpringState();

    private float durationScale;
    private long lastFrameTimeNanos;
    private int phase;
    private Runnable pendingEndAction;
    private final Choreographer.FrameCallback frameCallback = this::onFrame;

    public MessageMenuAnimator(@NonNull Listener listener) {
        this.listener = listener;
    }

    public float getSpatialProgress() {
        return spatialSpring.value;
    }

    public float getEffectsProgress() {
        return Utilities.clamp01(effectsSpring.value);
    }

    public boolean isRunning() {
        return hasActiveSpring();
    }

    public enum Transition {
        OPEN, CLOSE
    }

    public void animate(Transition transition, Runnable onEnd) {
        final boolean opening = transition == Transition.OPEN;
        stopFrames();
        pendingEndAction = onEnd;
        spatialSpring.start(opening ? 1f : 0f,
                opening ? OPEN_SPATIAL_DAMPING : CLOSE_SPATIAL_DAMPING,
                opening ? OPEN_SPATIAL_STIFFNESS : CLOSE_SPATIAL_STIFFNESS);
        effectsSpring.start(opening ? 1f : 0f,
                opening ? OPEN_EFFECTS_DAMPING : CLOSE_EFFECTS_DAMPING,
                opening ? OPEN_EFFECTS_STIFFNESS : CLOSE_EFFECTS_STIFFNESS);
        durationScale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? ValueAnimator.getDurationScale() : AndroidUtilities.getAnimatorDurationScale();
        if (durationScale <= 0f || !hasActiveSpring()) {
            spatialSpring.finish();
            effectsSpring.finish();
            dispatchProgress();
            return;
        }
        if (notificationsLocker == null) {
            notificationsLocker = new AnimationNotificationsLocker();
            notificationsLocker.lock();
        }
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void onFrame(long frameTimeNanos) {
        final float rawDt = lastFrameTimeNanos > 0L
                ? Math.max(0.001f, (frameTimeNanos - lastFrameTimeNanos) * 1e-9f)
                : 1f / 60f;
        lastFrameTimeNanos = frameTimeNanos;
        final float dt = Math.min(MAX_FRAME_DT_SEC, rawDt / Math.max(0.05f, durationScale));
        spatialSpring.step(dt);
        effectsSpring.step(dt);
        dispatchProgress();
    }

    private boolean hasActiveSpring() {
        return spatialSpring.active || effectsSpring.active;
    }

    private void dispatchProgress() {
        final int currentPhase = phase;
        listener.onProgress(getSpatialProgress(), getEffectsProgress());
        if (currentPhase != phase) {
            return;
        }
        if (hasActiveSpring()) {
            Choreographer.getInstance().postFrameCallback(frameCallback);
            return;
        }
        final Runnable onEnd = pendingEndAction;
        pendingEndAction = null;
        unlockNotifications();
        if (currentPhase == phase && onEnd != null) {
            onEnd.run();
        }
    }

    public void cancel() {
        stopFrames();
        unlockNotifications();
    }

    private void stopFrames() {
        phase++;
        pendingEndAction = null;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        lastFrameTimeNanos = 0L;
    }

    private void unlockNotifications() {
        final AnimationNotificationsLocker locker = notificationsLocker;
        notificationsLocker = null;
        if (locker != null) {
            locker.unlock();
        }
    }
}
