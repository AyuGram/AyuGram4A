/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.utils.Choreographer60FpsContent;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

public class SnowflakesEffect {
    private static final float FADE_IN_MS = 400f;
    private static final float BAR_FADE_OUT_FRACTION = 0.35f;
    private static final float MAX_FRAME_MS = 50f;
    private static final int TARGET_FPS = 60;

    private final BatchParticlesDrawHelper.BatchParticlesBuffer batchParticlesBuffer;
    private final Paint batchParticlesPaint;
    private final int texSize;

    private final Paint particlePaint;
    private int colorKey = Theme.key_actionBarDefaultTitle;
    private int forcedColor;
    private final int viewType;
    private final int maxCount;

    public boolean occupyStatusBar = true;

    private long lastAnimationTime;
    private boolean prewarmed;
    private float spawnAccumulator;
    private View invalidateTarget;
    private final Runnable invalidateRunnable = () -> {
        View target = invalidateTarget;
        invalidateTarget = null;
        if (target != null && target.isAttachedToWindow()) {
            target.invalidate();
        }
    };

    private static class Particle {
        float baseX;
        float x;
        float y;
        float speed;
        float drift;
        float swayAmplitude;
        float swayFrequency;
        float swayPhase;
        float scale;
        float maxAlpha;
        float alpha;
        float age;
    }

    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ArrayList<Particle> freeParticles = new ArrayList<>();

    private int color;

    public SnowflakesEffect(int viewType) {
        this.viewType = viewType;
        this.maxCount = viewType == 0 ? 50 : 220;
        particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        particlePaint.setStyle(Paint.Style.FILL);

        texSize = dp(TEXTURE_SIZE_DP);
        if (BatchParticlesDrawHelper.isAvailable()) {
            batchParticlesBuffer = new BatchParticlesDrawHelper.BatchParticlesBuffer(maxCount);
            batchParticlesBuffer.fillParticleTextureCords(texSize, 0, texSize * 2, texSize);
            batchParticlesPaint = BatchParticlesDrawHelper.createBatchParticlesPaint(createParticlesBitmap(true));
        } else {
            batchParticlesBuffer = null;
            batchParticlesPaint = null;
        }

        updateColors();
    }

    public void detach() {
        invalidateTarget = null;
        Choreographer60FpsContent.getInstance().removeFrameCallbackOnce(invalidateRunnable);
        lastAnimationTime = 0;
    }

    public void setForcedColor(int forcedColor) {
        this.forcedColor = forcedColor;
        updateColors();
    }

    public void setColorKey(int key) {
        colorKey = key;
        updateColors();
    }

    public void updateColors() {
        final int color = forcedColor != 0 ? forcedColor : Theme.getColor(colorKey) & 0xffe6e6e6;
        if (this.color != color) {
            this.color = color;
            particlePaint.setColor(color);
        }
    }

    private float getAreaTop() {
        return viewType == 0 && occupyStatusBar ? AndroidUtilities.statusBarHeight : 0;
    }

    private static float averageSpeed() {
        return dp(38);
    }

    private void spawn(View parent, float top, float bottom, boolean anywhere) {
        final Particle particle;
        if (!freeParticles.isEmpty()) {
            particle = freeParticles.remove(freeParticles.size() - 1);
        } else {
            particle = new Particle();
        }
        final float depth = (float) Math.pow(Utilities.fastRandom.nextFloat(), 1.4);
        particle.scale = AndroidUtilities.lerp(0.6f, 1.8f, depth);
        particle.speed = dpf2(AndroidUtilities.lerp(22f, 60f, depth)) * (0.9f + 0.2f * Utilities.fastRandom.nextFloat());
        particle.maxAlpha = AndroidUtilities.lerp(0.45f, 1f, depth);
        particle.swayAmplitude = dpf2(AndroidUtilities.lerp(3f, 10f, depth)) * (0.5f + 0.5f * Utilities.fastRandom.nextFloat());
        particle.swayFrequency = (float) (Math.PI * 2 / (2500 + Utilities.fastRandom.nextInt(2500)));
        particle.swayPhase = (float) (Math.PI * 2 * Utilities.fastRandom.nextFloat());
        particle.drift = dp(6) * (Utilities.fastRandom.nextFloat() * 2 - 1);
        particle.baseX = Utilities.fastRandom.nextFloat() * parent.getMeasuredWidth();
        particle.x = particle.baseX;
        particle.y = anywhere ? top + Utilities.fastRandom.nextFloat() * (bottom - top) : top - dp(2) * particle.scale;
        particle.age = 0;
        particle.alpha = 0;
        particles.add(particle);
    }

    private void updateParticles(float dt, float top, float bottom, float width) {
        final float fadeOutStart = bottom - (bottom - top) * BAR_FADE_OUT_FRACTION;
        for (int a = particles.size() - 1; a >= 0; a--) {
            final Particle particle = particles.get(a);
            particle.age += dt;
            particle.y += particle.speed * dt / 1000f;
            particle.baseX += particle.drift * dt / 1000f;
            particle.x = particle.baseX + (float) Math.sin(particle.swayPhase + particle.age * particle.swayFrequency) * particle.swayAmplitude;

            final float margin = dp(4) * particle.scale;
            final boolean gone;
            float alpha = particle.maxAlpha * Math.min(1f, particle.age / FADE_IN_MS);
            if (viewType == 0) {
                if (particle.y > fadeOutStart) {
                    alpha *= Math.max(0f, (bottom - particle.y) / (bottom - fadeOutStart));
                }
                gone = particle.y >= bottom;
            } else {
                gone = particle.y - margin > bottom;
            }
            if (gone || particle.x < -margin - particle.swayAmplitude * 2 || particle.x > width + margin + particle.swayAmplitude * 2) {
                final int last = particles.size() - 1;
                particles.set(a, particles.get(last));
                particles.remove(last);
                if (freeParticles.size() < 40) {
                    freeParticles.add(particle);
                }
                continue;
            }
            particle.alpha = alpha;
        }
    }

    public void onDraw(View parent, Canvas canvas) {
        if (parent == null || canvas == null || !LiteMode.isEnabled(LiteMode.FLAG_CHAT_BACKGROUND)) {
            return;
        }
        final int width = parent.getMeasuredWidth();
        final int height = parent.getMeasuredHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        updateColors();

        final float top = getAreaTop();
        final float bottom = viewType == 0 ? Math.max(top + 1, height) : height;

        final float parentArea = Math.max(1, (float) width * height);
        final float screenArea = Math.max(1, (float) AndroidUtilities.displaySize.x * AndroidUtilities.displaySize.y);
        final float areaScale = viewType == 1 ? Math.max(0.12f, Math.min(1.0f, parentArea / screenArea)) : 1.0f;
        final int targetCount = Math.min(maxCount, Math.max(1, Math.round(maxCount * areaScale)));

        final long now = SystemClock.elapsedRealtime();
        final float dt = lastAnimationTime == 0 ? 0 : Utilities.clamp((float) (now - lastAnimationTime), MAX_FRAME_MS, 0f);
        lastAnimationTime = now;

        if (!prewarmed) {
            prewarmed = true;
            for (int i = 0; i < targetCount; i++) {
                spawn(parent, top, bottom, true);
            }
        }

        updateParticles(dt, top, bottom, width);

        final float spawnPerMs = targetCount * averageSpeed() / Math.max(1f, bottom - top) / 1000f;
        spawnAccumulator += spawnPerMs * dt;
        while (spawnAccumulator >= 1f) {
            spawnAccumulator -= 1f;
            if (particles.size() < targetCount) {
                spawn(parent, top, bottom, false);
            }
        }

        final int count = Math.min(particles.size(), maxCount);
        if (batchParticlesBuffer != null) {
            for (int a = 0; a < count; a++) {
                final Particle particle = particles.get(a);
                final float h = texSize / 2f * particle.scale;
                batchParticlesBuffer.setParticleColor(a, (color & 0x00FFFFFF) | (getAlphaComponent(particle.alpha) << 24));
                batchParticlesBuffer.setParticleVertexCords(a, particle.x - h, particle.y - h, particle.x + h, particle.y + h);
            }
            BatchParticlesDrawHelper.draw(canvas, batchParticlesBuffer, count, batchParticlesPaint);
        } else {
            final float radius = dpf2(0.75f);
            for (int a = 0; a < count; a++) {
                final Particle particle = particles.get(a);
                particlePaint.setAlpha(getAlphaComponent(particle.alpha));
                canvas.drawCircle(particle.x, particle.y, radius * particle.scale, particlePaint);
            }
        }

        invalidateTarget = parent;
        Choreographer60FpsContent.getInstance().addFrameCallbackOnce(invalidateRunnable, TARGET_FPS);
    }

    private static int getAlphaComponent(float alpha) {
        return (int) (255 * Utilities.clamp01(alpha));
    }


    private static final int TEXTURE_SIZE_DP = 10;
    private static Bitmap createParticlesBitmap(boolean useFull) {
        final Paint particleThinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        particleThinPaint.setStrokeWidth(dp(0.5f));
        particleThinPaint.setStrokeCap(Paint.Cap.ROUND);
        particleThinPaint.setStyle(Paint.Style.STROKE);
        particleThinPaint.setColor(0xFFFFFFFF);

        final Bitmap particleBitmap = Bitmap.createBitmap(useFull ? dp(TEXTURE_SIZE_DP * 2) : dp(TEXTURE_SIZE_DP), dp(TEXTURE_SIZE_DP), Bitmap.Config.ARGB_8888);
        final Canvas bitmapCanvas = new Canvas(particleBitmap);
        final float px = dpf2(2.0f) * 2;
        final float px1 = -dpf2(0.57f) * 2;
        final float py1 = dpf2(1.55f) * 2;
        final float x = dp(TEXTURE_SIZE_DP / 2f);
        final float y = dp(TEXTURE_SIZE_DP / 2f);
        final float angleDiff = (float) (Math.PI / 180 * 60);

        float angle = (float) -Math.PI / 2;
        for (int a = 0; a < 6; a++) {
            float x1 = (float) Math.cos(angle) * px;
            float y1 = (float) Math.sin(angle) * px;
            float cx = x1 * 0.66f;
            float cy = y1 * 0.66f;
            bitmapCanvas.drawLine(x, y, x + x1, y + y1, particleThinPaint);

            float angle2 = (float) (angle - Math.PI / 2);
            x1 = (float) (Math.cos(angle2) * px1 - Math.sin(angle2) * py1);
            y1 = (float) (Math.sin(angle2) * px1 + Math.cos(angle2) * py1);
            bitmapCanvas.drawLine(x + cx, y + cy, x + x1, y + y1, particleThinPaint);

            x1 = (float) (-Math.cos(angle2) * px1 - Math.sin(angle2) * py1);
            y1 = (float) (-Math.sin(angle2) * px1 + Math.cos(angle2) * py1);
            bitmapCanvas.drawLine(x + cx, y + cy, x + x1, y + y1, particleThinPaint);

            angle += angleDiff;
        }

        if (useFull) {
            final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            particlePaint.setStrokeWidth(dp(1.5f));
            particlePaint.setStrokeCap(Paint.Cap.ROUND);
            particlePaint.setStyle(Paint.Style.STROKE);
            particlePaint.setColor(0xFFFFFFFF);
            bitmapCanvas.drawPoint(dp(TEXTURE_SIZE_DP * 1.5f), dp(TEXTURE_SIZE_DP / 2f), particlePaint);
        }

        return particleBitmap;
    }
}
