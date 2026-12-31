/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.SpringAnimation;

import com.exteragram.messenger.player.ui.ExpressiveStateDrawable;
import com.exteragram.messenger.utils.ui.MonetUtils;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.HashSet;

public final class FloatingToolbarItem {

    public static final int SIZE_DP = 48;

    private static final int ICON_SIZE_DP = 24;
    private static final int ICON_LABEL_SPACE_DP = 8;
    private static final int LABEL_TRAILING_SPACE_DP = 16;
    private static final int LABEL_MAX_WIDTH_DP = 160;
    private static final float LABEL_TEXT_SIZE_DP = 14f;
    private static final float LABEL_LETTER_SPACING = 0.1f / LABEL_TEXT_SIZE_DP;
    private static final float COUNTER_OFFSET_X_DP = 11f;
    private static final float COUNTER_OFFSET_Y_DP = 6f;

    private final View view;
    private final TextView label;
    private final Theme.ResourcesProvider resourcesProvider;
    private final Runnable onColorProgressChanged;
    private final ExpressiveStateDrawable background = new ExpressiveStateDrawable(SIZE_DP / 2f);
    private final SpringAnimation expandSpring;
    private final SpringAnimation colorSpring;

    private String measuredText;
    private int labelWidth;
    private float expandProgress;
    private float colorProgress;
    private boolean selected;

    private int containerColor;
    private int contentColor;
    private int selectedContentColor;
    private boolean colorsResolved;

    public FloatingToolbarItem(View view, TextView label, Theme.ResourcesProvider resourcesProvider, Runnable onColorProgressChanged) {
        this.view = view;
        this.label = label;
        this.resourcesProvider = resourcesProvider;
        this.onColorProgressChanged = onColorProgressChanged;

        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, LABEL_TEXT_SIZE_DP);
        label.setLetterSpacing(LABEL_LETTER_SPACING);
        label.setIncludeFontPadding(false);
        label.setPadding(0, 0, 0, 0);
        label.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        label.setLayoutParams(new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT));
        label.setAlpha(0f);

        view.setBackground(background);

        expandSpring = Material3Tokens.createSpring(Material3Tokens.DEFAULT_SPATIAL_DAMPING, Material3Tokens.DEFAULT_SPATIAL_STIFFNESS, Material3Tokens.MIN_VISIBLE_CHANGE, value -> {
            expandProgress = value;
            view.requestLayout();
        });
        colorSpring = Material3Tokens.createSpring(Material3Tokens.EFFECTS_DAMPING, Material3Tokens.EFFECTS_STIFFNESS, Material3Tokens.MIN_VISIBLE_CHANGE, value -> {
            colorProgress = Utilities.clamp01(value);
            label.setAlpha(colorProgress);
            onColorProgressChanged.run();
        });
        updateColors();
    }

    public boolean updateColors() {
        final int content = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        final int container;
        final int selectedContent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Theme.isCurrentThemeMonet(resourcesProvider)) {
            final boolean dark = !ColorTones.isLightSurface(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
            container = MonetUtils.getSecondaryContainerColor(dark);
            selectedContent = MonetUtils.getOnSecondaryContainerColor(dark);
        } else {
            container = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
            selectedContent = Theme.getColor(Theme.key_featuredStickers_buttonText, resourcesProvider);
        }
        if (colorsResolved && container == containerColor && content == contentColor && selectedContent == selectedContentColor) {
            return false;
        }
        colorsResolved = true;
        containerColor = container;
        contentColor = content;
        selectedContentColor = selectedContent;
        background.setSelectedContainerColor(container);
        background.setColors(selected ? selectedContentColor : contentColor, 0);
        return true;
    }

    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(Theme.key_glass_tabUnselected);
        colors.add(Theme.key_featuredStickers_addButton);
        colors.add(Theme.key_featuredStickers_buttonText);
    }

    public int getSelectedContentColor() {
        return selectedContentColor;
    }

    public float getColorProgress() {
        return colorProgress;
    }

    public boolean isRevealing() {
        return selected && expandSpring.isRunning();
    }

    public float getRevealProgress() {
        return Utilities.clamp01(expandProgress);
    }

    public float getExpandedWidth() {
        return dp((SIZE_DP + ICON_SIZE_DP) / 2f + ICON_LABEL_SPACE_DP + LABEL_TRAILING_SPACE_DP) + labelWidth;
    }

    public float getWidth() {
        final String text = label.getText().toString();
        if (!text.equals(measuredText)) {
            measuredText = text;
            labelWidth = TextUtils.isEmpty(text) ? 0 : Math.min(dp(LABEL_MAX_WIDTH_DP), (int) Math.ceil(label.getPaint().measureText(text)));
            label.getLayoutParams().width = labelWidth;
            view.setContentDescription(text);
        }
        return lerp((float) dp(SIZE_DP), getExpandedWidth(), Math.max(0, expandProgress));
    }

    public void layout(@Nullable View icon, @Nullable View avatar) {
        layoutIcon(icon);
        layoutIcon(avatar);
        final int left = dp((SIZE_DP + ICON_SIZE_DP) / 2f + ICON_LABEL_SPACE_DP);
        final int top = (view.getHeight() - label.getMeasuredHeight()) / 2;
        label.layout(left, top, left + label.getMeasuredWidth(), top + label.getMeasuredHeight());
    }

    private void layoutIcon(@Nullable View icon) {
        if (icon == null || icon.getVisibility() == View.GONE) {
            return;
        }
        final int left = (dp(SIZE_DP) - icon.getMeasuredWidth()) / 2;
        final int top = (view.getHeight() - icon.getMeasuredHeight()) / 2;
        icon.layout(left, top, left + icon.getMeasuredWidth(), top + icon.getMeasuredHeight());
    }

    public float getCounterCenterX() {
        return dpf2(SIZE_DP / 2f + COUNTER_OFFSET_X_DP);
    }

    public float getCounterCenterY() {
        return view.getHeight() / 2f - dpf2(COUNTER_OFFSET_Y_DP);
    }

    public void setAttachScale(float scale) {
        background.setAlpha(Math.round(0xFF * Utilities.clamp01(scale)));
    }

    public void setSelected(boolean selected, boolean animated) {
        final float target = selected ? 1f : 0f;
        if (this.selected == selected && (animated || expandProgress == target && colorProgress == target)) {
            return;
        }
        this.selected = selected;
        background.setSelected(selected, animated);
        background.setColors(selected ? selectedContentColor : contentColor, 0);
        if (animated) {
            Material3Tokens.animate(expandSpring, expandProgress, target);
            Material3Tokens.animate(colorSpring, colorProgress, target);
        } else {
            expandSpring.cancel();
            colorSpring.cancel();
            expandProgress = colorProgress = target;
            label.setAlpha(target);
            view.requestLayout();
            onColorProgressChanged.run();
        }
    }
}
