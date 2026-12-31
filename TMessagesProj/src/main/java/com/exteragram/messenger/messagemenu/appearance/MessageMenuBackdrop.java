/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.appearance;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.utils.chats.GlassMenuHelper;
import com.exteragram.messenger.utils.ui.material.ColorTones;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ScrimOptions;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.utils.glass.source.GlassSourceBitmap;

import me.vkryl.core.reference.ReferenceList;

public final class MessageMenuBackdrop {

    private static final int BLUR_VEIL_ALPHA_LIGHT = 0x26;
    private static final int BLUR_VEIL_ALPHA_DARK = 0x4C;
    private static final int FALLBACK_SCRIM_ALPHA_LIGHT = 0x4D;
    private static final int FALLBACK_SCRIM_ALPHA_DARK = 0x7A;

    private final Theme.ResourcesProvider resourcesProvider;
    private final ViewPositionWatcher viewPositionWatcher;
    private final ReferenceList<BlurredBackgroundDrawable> linkedDrawables = new ReferenceList<>();
    private final GlassSourceBitmap glassSourceBitmap;
    private final BlurredBackgroundDrawableViewFactory glassFactory;
    private final Paint scrimVeilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix blurMatrix = new Matrix();
    private final Matrix glassMatrix = new Matrix();

    private Bitmap blurBitmap;
    private Bitmap optionsBitmap;
    private BitmapShader blurBitmapShader;
    private Paint blurBitmapPaint;
    private int veilMaxAlpha;
    private int fallbackMaxAlpha;
    private boolean released;

    public MessageMenuBackdrop(@NonNull ViewGroup rootView, @Nullable Theme.ResourcesProvider resourcesProvider) {
        this.resourcesProvider = resourcesProvider;
        this.viewPositionWatcher = new ViewPositionWatcher(rootView);
        this.glassSourceBitmap = new GlassSourceBitmap();
        this.glassFactory = new BlurredBackgroundDrawableViewFactory(glassSourceBitmap);
        this.glassFactory.setLinkedViewsRef(new ReferenceList<>());
        this.glassFactory.setLinkedDrawablesRef(linkedDrawables);
        this.glassFactory.setSourceRootView(viewPositionWatcher, rootView);
        updateScrimColors();
    }

    public BlurredBackgroundDrawableViewFactory getGlassFactory() {
        return glassFactory;
    }

    public static int resolveScrimVeilColor(@Nullable Theme.ResourcesProvider resourcesProvider, boolean dark) {
        int baseScrim = Color.BLACK;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Theme.isCurrentThemeMonet(resourcesProvider)) {
            final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
            baseScrim = ColorTones.withTone(surface, dark ? 4f : 12f, 6.0);
        }
        return ColorUtils.setAlphaComponent(baseScrim, 0xFF);
    }

    public static int getVeilMaxAlpha(boolean dark) {
        return dark ? BLUR_VEIL_ALPHA_DARK : BLUR_VEIL_ALPHA_LIGHT;
    }

    public static int getFallbackMaxAlpha(boolean dark) {
        return dark ? FALLBACK_SCRIM_ALPHA_DARK : FALLBACK_SCRIM_ALPHA_LIGHT;
    }

    public static boolean isBackdropBlurEnabled() {
        return ExteraConfig.getElevatedMessageMenuBlur();
    }

    public static boolean needsGlassSource(int currentAccount, @Nullable Theme.ResourcesProvider resourcesProvider) {
        return GlassMenuHelper.isEnabled(currentAccount, resourcesProvider)
                && BlurredBackgroundProviderImpl.checkBlurEnabled(currentAccount, resourcesProvider);
    }

    public void updateScrimColors() {
        final boolean dark = isDark();
        scrimVeilPaint.setColor(resolveScrimVeilColor(resourcesProvider, dark));
        veilMaxAlpha = getVeilMaxAlpha(dark);
        fallbackMaxAlpha = getFallbackMaxAlpha(dark);
        for (BlurredBackgroundDrawable drawable : linkedDrawables) {
            drawable.updateColors();
        }
        glassFactory.invalidateAllLinkedViews();
    }

    public void prepare(@NonNull View rootView, int currentAccount) {
        final boolean useBackdropBlur = isBackdropBlurEnabled();
        final boolean useGlassSource = needsGlassSource(currentAccount, resourcesProvider);
        if (!useBackdropBlur && !useGlassSource) {
            return;
        }
        ScrimOptions.makeGlobalBlurBitmaps(isDark(), (bitmapBg, bitmapOptions) -> {
            if (released) {
                if (bitmapBg != null && !bitmapBg.isRecycled()) {
                    bitmapBg.recycle();
                }
                if (bitmapOptions != null && !bitmapOptions.isRecycled()) {
                    bitmapOptions.recycle();
                }
                return;
            }
            if (useBackdropBlur && bitmapBg != null && !bitmapBg.isRecycled()) {
                blurBitmap = bitmapBg;
                blurBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                blurBitmapShader = new BitmapShader(blurBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                blurBitmapPaint.setShader(blurBitmapShader);
            } else if (bitmapBg != null && !bitmapBg.isRecycled()) {
                bitmapBg.recycle();
            }
            if (useGlassSource && bitmapOptions != null && !bitmapOptions.isRecycled()) {
                optionsBitmap = bitmapOptions;
                glassSourceBitmap.setBitmap(optionsBitmap);
                updateMatrix(rootView);
            } else if (bitmapOptions != null && !bitmapOptions.isRecycled()) {
                bitmapOptions.recycle();
            }
            rootView.invalidate();
        });
    }

    public void updateMatrix(@NonNull View rootView) {
        if (released) {
            return;
        }
        final int w = rootView.getWidth();
        final int h = rootView.getHeight();
        final Bitmap bitmap = glassSourceBitmap.getBitmap();
        if (w > 0 && h > 0 && bitmap != null && !bitmap.isRecycled() && bitmap.getWidth() > 0 && bitmap.getHeight() > 0) {
            final float sx = (float) w / bitmap.getWidth();
            final float sy = (float) h / bitmap.getHeight();
            final float s = Math.max(sx, sy);
            glassMatrix.reset();
            glassMatrix.setScale(s, s);
            glassSourceBitmap.setMatrix(glassMatrix);
        }
        glassFactory.invalidateAllLinkedViews();
    }

    public void draw(@NonNull Canvas canvas, int width, int height, float alpha) {
        if (alpha <= 0f || width <= 0 || height <= 0) {
            return;
        }
        if (blurBitmapPaint != null && blurBitmap != null && !blurBitmap.isRecycled()) {
            blurMatrix.reset();
            final float sx = (float) width / Math.max(1, blurBitmap.getWidth());
            final float sy = (float) height / Math.max(1, blurBitmap.getHeight());
            final float s = Math.max(sx, sy);
            blurMatrix.postScale(s, s);
            blurBitmapShader.setLocalMatrix(blurMatrix);
            blurBitmapPaint.setAlpha(Math.round(0xFF * alpha));
            canvas.drawRect(0, 0, width, height, blurBitmapPaint);

            scrimVeilPaint.setAlpha(Math.round(veilMaxAlpha * alpha));
            canvas.drawRect(0, 0, width, height, scrimVeilPaint);
        } else {
            scrimVeilPaint.setAlpha(Math.round(fallbackMaxAlpha * alpha));
            canvas.drawRect(0, 0, width, height, scrimVeilPaint);
        }
    }

    public void release() {
        if (released) {
            return;
        }
        released = true;
        viewPositionWatcher.shutdown();
        glassSourceBitmap.setBitmap(null);
        blurBitmapPaint = null;
        blurBitmapShader = null;
        if (blurBitmap != null) {
            if (!blurBitmap.isRecycled()) {
                blurBitmap.recycle();
            }
            blurBitmap = null;
        }
        if (optionsBitmap != null) {
            if (!optionsBitmap.isRecycled()) {
                optionsBitmap.recycle();
            }
            optionsBitmap = null;
        }
    }

    private boolean isDark() {
        return resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
    }
}
