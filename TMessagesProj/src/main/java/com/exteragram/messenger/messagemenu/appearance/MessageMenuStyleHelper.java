/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.components.ActionRow;
import com.exteragram.messenger.utils.chats.GlassMenuHelper;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.ChatScrimPopupContainerLayout;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;

import java.util.List;

public final class MessageMenuStyleHelper {

    public static final int SURFACE_PADDING_DP = 8;

    private MessageMenuStyleHelper() {
    }

    public static void stylePopupLayout(
            @NonNull BlurredBackgroundDrawableViewFactory factory,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int currentAccount,
            @NonNull ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout
    ) {
        if (GlassMenuHelper.isEnabled(currentAccount, resourcesProvider)) {
            GlassMenuHelper.applyToPopup(factory, resourcesProvider, popupLayout);
            GlassMenuHelper.applyToGaps(popupLayout, GlassMenuHelper.separatorColor(true, resourcesProvider));
        }
    }

    public static void styleReactions(
            @NonNull BlurredBackgroundDrawableViewFactory factory,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int currentAccount,
            @NonNull ReactionsContainerLayout reactionsLayout
    ) {
        reactionsLayout.elevatedMenu = true;
        reactionsLayout.forceAttachToParent = true;
        if (GlassMenuHelper.isEnabled(currentAccount, resourcesProvider)) {
            GlassMenuHelper.applyToReactions(factory, resourcesProvider, reactionsLayout);
        }
    }

    private static void setPanelColor(@NonNull Drawable background, @Nullable Theme.ResourcesProvider resourcesProvider) {
        background.setColorFilter(new PorterDuffColorFilter(
                Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider), PorterDuff.Mode.MULTIPLY));
    }

    private static Drawable createClassicPanelBackground(@NonNull Context context, @Nullable Theme.ResourcesProvider resourcesProvider) {
        final Drawable background = ContextCompat.getDrawable(context, R.drawable.popup_fixed_alert4).mutate();
        setPanelColor(background, resourcesProvider);
        return background;
    }

    private static FrameLayout createCompactPanel(Context context, BlurredBackgroundDrawableViewFactory factory,
            Theme.ResourcesProvider resourcesProvider, int currentAccount) {
        final FrameLayout panel = new FrameLayout(context);
        if (GlassMenuHelper.isEnabled(currentAccount, resourcesProvider)) {
            panel.setBackground(GlassMenuHelper.createCompactPanelBackground(factory, resourcesProvider, panel));
        } else {
            panel.setBackground(createClassicPanelBackground(context, resourcesProvider));
        }
        return panel;
    }

    private static FrameLayout createClassicCardPanel(ChatScrimPopupContainerLayout popup, BlurredBackgroundDrawableViewFactory factory,
                                                      Theme.ResourcesProvider resourcesProvider, int currentAccount, View content) {
        if (content instanceof ActionRow row) {
            return wrapActionRow(popup.getContext(), factory, resourcesProvider, currentAccount, row);
        }
        final FrameLayout panel = createCompactPanel(popup.getContext(), factory, resourcesProvider, currentAccount);
        if (!GlassMenuHelper.isEnabled(currentAccount, resourcesProvider)) {
            ThemeBind.drawableColorFilter(panel, panel.getBackground(), Theme.key_actionBarDefaultSubmenuBackground,
                    resourcesProvider, PorterDuff.Mode.MULTIPLY);
        }
        panel.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 11, 11, 11, 11));
        return panel;
    }

    public static void addClassicTopCard(ChatScrimPopupContainerLayout popup, BlurredBackgroundDrawableViewFactory factory,
                                         Theme.ResourcesProvider resourcesProvider, int currentAccount, View content, boolean hasReactions) {
        final FrameLayout panel = createClassicCardPanel(popup, factory, resourcesProvider, currentAccount, content);
        popup.addView(panel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT,
                hasReactions ? 16 : 0, 0, hasReactions ? 36 : 0, 0));
        popup.applyViewTop(panel);
    }

    public static void addClassicCard(ChatScrimPopupContainerLayout popup, BlurredBackgroundDrawableViewFactory factory,
                                      Theme.ResourcesProvider resourcesProvider, int currentAccount, View content, boolean hasReactions) {
        final FrameLayout panel = createClassicCardPanel(popup, factory, resourcesProvider, currentAccount, content);
        popup.addView(panel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT,
                hasReactions ? 16 : 0, -8, hasReactions ? 36 : 0, 0));
        popup.applyViewBottom(panel);
    }

    public static FrameLayout wrapActionRow(
            @NonNull Context context,
            @NonNull BlurredBackgroundDrawableViewFactory factory,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int currentAccount,
            @NonNull ActionRow actionRow
    ) {
        final FrameLayout container = new FrameLayout(context);
        container.setTag(R.id.fit_width_tag, 1);
        container.addView(actionRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 56));
        applyActionRowPanel(container, factory, resourcesProvider, currentAccount, actionRow);
        return container;
    }

    public static void applyActionRowPanel(
            @NonNull FrameLayout container,
            @NonNull BlurredBackgroundDrawableViewFactory factory,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int currentAccount,
            @NonNull ActionRow actionRow
    ) {
        final boolean glass = GlassMenuHelper.isEnabled(currentAccount, resourcesProvider);
        final boolean roundedGlass = ExteraConfig.getRoundedGlassMessageMenu();
        if (glass) {
            container.setBackground(GlassMenuHelper.createPillPanelBackground(factory, resourcesProvider, container, 60));
        } else {
            container.setBackground(createClassicPanelBackground(container.getContext(), resourcesProvider));
        }
        final ViewGroup.LayoutParams lp = actionRow.getLayoutParams();
        final int targetHeight = dp(roundedGlass ? 60 : 56);
        if (lp != null && lp.height != targetHeight) {
            lp.height = targetHeight;
            actionRow.setLayoutParams(lp);
        }
    }

    public static FrameLayout wrapInfoCard(
            @NonNull Context context,
            @NonNull BlurredBackgroundDrawableViewFactory factory,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int currentAccount,
            @NonNull View contentView
    ) {
        final FrameLayout container = createCompactPanel(context, factory, resourcesProvider, currentAccount);
        container.addView(contentView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 10, 12, 10));
        return container;
    }

    public static void updateColors(
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int currentAccount,
            @Nullable View primaryMenuView,
            @Nullable ActionRow actionRow,
            @NonNull List<FrameLayout> bottomCardWrappers
    ) {
        final boolean glass = GlassMenuHelper.isEnabled(currentAccount, resourcesProvider);
        if (!glass) {
            for (FrameLayout panel : bottomCardWrappers) {
                final Drawable bg = panel.getBackground();
                if (bg != null) {
                    setPanelColor(bg, resourcesProvider);
                }
            }
        }
        if (primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout) {
            final int separatorColor = GlassMenuHelper.separatorColor(glass, resourcesProvider);
            if (ExteraConfig.getRoundedGlassMessageMenu()) {
                popupLayout.setGapColorOverride(separatorColor);
            }
            GlassMenuHelper.applyToGaps(popupLayout, separatorColor, !glass);
        }
        if (actionRow != null) {
            updateActionRowColors(actionRow, resourcesProvider);
        }
    }

    public static void updateActionRowColors(@NonNull ViewGroup group, @Nullable Theme.ResourcesProvider resourcesProvider) {
        final int iconColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuItemIcon, resourcesProvider);
        final int selectorColor = Theme.getColor(Theme.key_dialogButtonSelector, resourcesProvider);
        for (int i = 0, count = group.getChildCount(); i < count; i++) {
            final View child = group.getChildAt(i);
            if (child instanceof ImageView button) {
                button.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY));
                final Drawable bg = button.getBackground();
                if (bg != null) {
                    Theme.setSelectorDrawableColor(bg, selectorColor, true);
                }
                button.invalidate();
            } else if (child instanceof ViewGroup) {
                updateActionRowColors((ViewGroup) child, resourcesProvider);
            }
        }
    }
}
