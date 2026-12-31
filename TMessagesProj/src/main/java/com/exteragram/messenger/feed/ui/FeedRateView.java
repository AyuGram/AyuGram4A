/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.feed.ui;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.exteragram.messenger.feed.FeedController;
import com.exteragram.messenger.feed.FeedRecommendations;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

public final class FeedRateView {

    private FeedRateView() {
    }

    public static View create(Context context, BaseFragment fragment, MessageObject message, MessageObject.GroupedMessages group,
                              Theme.ResourcesProvider resourcesProvider, Runnable closeMenu,
                              Utilities.Callback<ArrayList<Integer>> onDeletedRows) {
        if (message == null || message.isSponsored()
                || !FeedController.getInstance(fragment.getCurrentAccount()).isShowingRecommendations()) {
            return null;
        }
        FeedRecommendations recommendations = FeedRecommendations.getInstance(fragment.getCurrentAccount());

        FrameLayout rate = new FrameLayout(context);
        TextView title = new TextView(context);
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setText(LocaleController.getString(R.string.FeedRateRecommendation));
        rate.addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 0, 12, 0, 0));
        rate.addView(createButton(context, R.drawable.msg_rate_up, R.string.NewsInteresting, resourcesProvider, () -> {
            closeMenu.run();
            recommendations.sendFeedback(fragment, message, group, true, onDeletedRows);
        }), LayoutHelper.createFrame(33, 33, Gravity.CENTER_HORIZONTAL | Gravity.TOP, -42, 39, 0, 0));
        rate.addView(createButton(context, R.drawable.msg_rate_down, R.string.NewsNotInterested, resourcesProvider, () -> {
            closeMenu.run();
            recommendations.sendFeedback(fragment, message, group, false, onDeletedRows);
        }), LayoutHelper.createFrame(33, 33, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 42, 39, 0, 0));

        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(rate, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 81));
        layout.addView(new ActionBarPopupWindow.GapView(context, resourcesProvider), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
        return layout;
    }

    private static ImageView createButton(Context context, int icon, int description, Theme.ResourcesProvider resourcesProvider, Runnable onClick) {
        ImageView button = new ImageView(context);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setScaleX(1.25f);
        button.setScaleY(1.25f);
        button.setBackground(Theme.createCircleSelectorDrawable(Theme.getColor(Theme.key_dialogButtonSelector, resourcesProvider), 0, 0));
        Drawable drawable = ContextCompat.getDrawable(context, icon);
        if (drawable != null) {
            drawable = drawable.mutate();
            drawable.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_actionBarDefaultSubmenuItemIcon, resourcesProvider), PorterDuff.Mode.SRC_IN));
            button.setImageDrawable(drawable);
        }
        button.setContentDescription(LocaleController.getString(description));
        button.setOnClickListener(v -> onClick.run());
        return button;
    }
}
