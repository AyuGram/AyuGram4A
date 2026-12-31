/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.preferences.utils;

import android.view.View;

import com.radolyn.ayugram.controllers.AyuFilterCacheController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.RegexFilter;
import com.radolyn.ayugram.preferences.RegexFilterEditActivity;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

public class RegexFilterPopup {
    public static void show(BaseFragment fragment, View anchorView, float touchedX, float touchedY, RegexFilter filter, Long exclusionFromId, Runnable onChanged) {
        if (fragment.getFragmentView() == null) {
            return;
        }

        var layout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(fragment.getContext());
        var popupWindow = new ActionBarPopupWindow(layout, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
        var windowLayout = exclusionFromId != null ? createExclusionPopupLayout(layout, popupWindow, fragment, filter, exclusionFromId, onChanged) : createPopupLayout(layout, popupWindow, fragment, filter, onChanged);

        popupWindow.setPauseNotifications(true);
        popupWindow.setDismissAnimationDuration(220);
        popupWindow.setOutsideTouchable(true);
        popupWindow.setClippingEnabled(true);
        popupWindow.setAnimationStyle(R.style.PopupContextAnimation);
        popupWindow.setFocusable(true);
        windowLayout.measure(View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(1000), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(1000), View.MeasureSpec.AT_MOST));
        popupWindow.setInputMethodMode(ActionBarPopupWindow.INPUT_METHOD_NOT_NEEDED);
        popupWindow.getContentView().setFocusableInTouchMode(true);

        float x = touchedX, y = touchedY;
        View view = anchorView;
        while (view != fragment.getFragmentView()) {
            if (!(view.getParent() instanceof View)) {
                return;
            }
            x += view.getX();
            y += view.getY();
            view = (View) view.getParent();
        }
        x -= windowLayout.getMeasuredWidth() / 2f;
        y += windowLayout.getMeasuredHeight() / 2f;
        popupWindow.showAtLocation(fragment.getFragmentView(), 0, (int) x, (int) y);
        popupWindow.dimBehind();
    }

    private static ActionBarPopupWindow.ActionBarPopupWindowLayout createPopupLayout(ActionBarPopupWindow.ActionBarPopupWindowLayout layout, ActionBarPopupWindow popupWindow, BaseFragment fragment, RegexFilter filter, Runnable onChanged) {
        layout.setFitItems(true);

        var editBtn = ActionBarMenuItem.addItem(layout, R.drawable.msg_edit, LocaleController.getString(R.string.Edit), false, fragment.getResourceProvider());
        editBtn.setOnClickListener(view -> {
            fragment.presentFragment(new RegexFilterEditActivity(filter));
            popupWindow.dismiss();
        });

        var toggleBtnText = filter.enabled ? LocaleController.getString(R.string.Disable) : LocaleController.getString(R.string.Enable);
        var toggleBtnIcon = filter.enabled ? R.drawable.msg_noise_off : R.drawable.msg_noise_on;
        var toggleBtn = ActionBarMenuItem.addItem(layout, toggleBtnIcon, toggleBtnText, false, fragment.getResourceProvider());
        toggleBtn.setOnClickListener(view -> {
            filter.enabled = !filter.enabled;
            AyuData.getRegexFilterDao().update(filter);
            AyuFilterCacheController.rebuildCache();

            onChanged.run();
            popupWindow.dismiss();
        });

        var deleteBtn = ActionBarMenuItem.addItem(layout, R.drawable.msg_delete, LocaleController.getString(R.string.Delete), false, fragment.getResourceProvider());
        deleteBtn.setOnClickListener(view -> {
            AyuData.getRegexFilterDao().delete(filter.id);
            AyuData.getRegexFilterDao().deleteExclusionsByFilterId(filter.id);
            AyuFilterCacheController.rebuildCache();

            onChanged.run();
            popupWindow.dismiss();
        });
        var deleteBtnColor = Theme.getColor(Theme.key_text_RedBold);
        deleteBtn.setColors(deleteBtnColor, deleteBtnColor);

        return layout;
    }

    private static ActionBarPopupWindow.ActionBarPopupWindowLayout createExclusionPopupLayout(ActionBarPopupWindow.ActionBarPopupWindowLayout layout, ActionBarPopupWindow popupWindow, BaseFragment fragment, RegexFilter filter, Long exclusionFromId, Runnable onChanged) {
        layout.setFitItems(true);

        var deleteBtn = ActionBarMenuItem.addItem(layout, R.drawable.msg_delete, LocaleController.getString(R.string.Delete), false, fragment.getResourceProvider());
        deleteBtn.setOnClickListener(view -> {
            AyuData.getRegexFilterDao().deleteExclusion(exclusionFromId, filter.id);
            AyuFilterCacheController.rebuildCache();

            onChanged.run();
            popupWindow.dismiss();
        });
        var deleteBtnColor = Theme.getColor(Theme.key_text_RedBold);
        deleteBtn.setColors(deleteBtnColor, deleteBtnColor);

        return layout;
    }
}
