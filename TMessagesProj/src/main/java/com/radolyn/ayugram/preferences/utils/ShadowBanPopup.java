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
import com.radolyn.ayugram.utils.filters.AyuFilterUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.ProfileActivity;

public class ShadowBanPopup {
    public static void show(BaseFragment fragment, View anchorView, float touchedX, float touchedY, long dialogId, Runnable onChanged) {
        if (fragment.getFragmentView() == null) {
            return;
        }

        var layout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(fragment.getContext());
        var popupWindow = new ActionBarPopupWindow(layout, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
        var windowLayout = createPopupLayout(layout, popupWindow, fragment, dialogId, onChanged);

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

    private static ActionBarPopupWindow.ActionBarPopupWindowLayout createPopupLayout(ActionBarPopupWindow.ActionBarPopupWindowLayout layout, ActionBarPopupWindow popupWindow, BaseFragment fragment, long dialogId, Runnable onChanged) {
        layout.setFitItems(true);

        var peer = MessagesController.getInstance(fragment.getCurrentAccount()).getUserOrChat(dialogId);
        if (peer instanceof TLGen_User) {
            var openBtn = ActionBarMenuItem.addItem(layout, R.drawable.msg_openprofile, LocaleController.getString(R.string.OpenProfile), false, fragment.getResourceProvider());
            openBtn.setOnClickListener(view -> {
                popupWindow.dismiss();
                fragment.presentFragment(ProfileActivity.of(dialogId));
            });
        } else if (peer instanceof TLGen_Chat chat) {
            var isChannel = ChatObject.isChannelAndNotMegaGroup(chat);
            var openBtn = ActionBarMenuItem.addItem(layout, isChannel ? R.drawable.msg_channel : R.drawable.msg_discussion, LocaleController.getString(isChannel ? R.string.OpenChannel2 : R.string.OpenGroup2), false, fragment.getResourceProvider());
            openBtn.setOnClickListener(view -> {
                popupWindow.dismiss();
                fragment.presentFragment(ChatActivity.of(dialogId));
            });
        }

        var deleteBtn = ActionBarMenuItem.addItem(layout, R.drawable.msg_delete, LocaleController.getString(R.string.Delete), false, fragment.getResourceProvider());
        deleteBtn.setOnClickListener(view -> {
            AyuFilterUtils.removeShadowBan(dialogId);
            AyuFilterCacheController.rebuildCache();

            onChanged.run();
            popupWindow.dismiss();
        });
        var deleteBtnColor = Theme.getColor(Theme.key_text_RedBold);
        deleteBtn.setColors(deleteBtnColor, deleteBtnColor);

        return layout;
    }
}
