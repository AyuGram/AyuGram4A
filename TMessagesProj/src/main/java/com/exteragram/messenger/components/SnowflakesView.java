/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/
package com.exteragram.messenger.components;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.SnowflakesEffect;

public class SnowflakesView extends View {
    private final int viewType;
    private SnowflakesEffect effect;
    private int colorKey = -1;

    public SnowflakesView(Context context, int viewType) {
        super(context);
        this.viewType = viewType;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE);
        }
    }

    public void setColorKey(int colorKey) {
        this.colorKey = colorKey;
        if (effect != null) {
            effect.setColorKey(colorKey);
        }
    }

    public boolean isSnowEnabled() {
        return Theme.canStartHolidayAnimation() && LiteMode.isEnabled(LiteMode.FLAG_CHAT_BACKGROUND);
    }

    public void check() {
        if (isSnowEnabled() && shouldDraw()) {
            invalidate();
        } else if (effect != null) {
            effect.detach();
            effect = null;
            invalidate();
        }
    }

    protected boolean shouldDraw() {
        return true;
    }

    protected int getForcedColor() {
        return 0;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!isSnowEnabled() || !shouldDraw()) {
            if (effect != null) {
                effect.detach();
                effect = null;
            }
            return;
        }
        if (effect == null) {
            effect = new SnowflakesEffect(viewType);
            effect.occupyStatusBar = false;
            if (colorKey != -1) {
                effect.setColorKey(colorKey);
            }
        }
        effect.setForcedColor(getForcedColor());
        effect.onDraw(this, canvas);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (isVisible) {
            check();
        } else if (effect != null) {
            effect.detach();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (effect != null) {
            effect.detach();
        }
    }
}
