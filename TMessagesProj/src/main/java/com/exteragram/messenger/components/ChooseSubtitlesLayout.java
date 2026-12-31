/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.exteragram.messenger.utils.media.VideoSubtitlesHelper;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.Components.VideoPlayer;

import java.util.List;

public class ChooseSubtitlesLayout {

    public final ActionBarPopupWindow.ActionBarPopupWindowLayout layout;
    private final LinearLayout tracksLayout;
    private final Callback callback;

    public ChooseSubtitlesLayout(Context context, PopupSwipeBackLayout swipeBackLayout, Callback callback) {
        this.callback = callback;
        layout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(context, 0, null);
        layout.setFitItems(true);

        ActionBarMenuSubItem backItem = ActionBarMenuItem.addItem(layout, R.drawable.msg_arrow_back, LocaleController.getString(R.string.Back), false, null);
        backItem.setOnClickListener(view -> swipeBackLayout.closeForeground());
        backItem.setColors(0xfffafafa, 0xfffafafa);
        backItem.setSelectorColor(0x0fffffff);

        addGap(context);

        ActionBarMenuSubItem chooseItem = ActionBarMenuItem.addItem(layout, R.drawable.msg_folders, LocaleController.getString(R.string.SubtitlesChooseFile), false, null);
        chooseItem.setColors(0xfffafafa, 0xfffafafa);
        chooseItem.setSelectorColor(0x0fffffff);
        chooseItem.setOnClickListener(view -> callback.onChooseFile());

        addGap(context);

        tracksLayout = new LinearLayout(context);
        tracksLayout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(tracksLayout);
    }

    private void addGap(Context context) {
        FrameLayout gap = new FrameLayout(context);
        gap.setMinimumWidth(dp(196));
        gap.setBackgroundColor(0xff181818);
        layout.addView(gap);
        LinearLayout.LayoutParams gapLayoutParams = (LinearLayout.LayoutParams) gap.getLayoutParams();
        gapLayoutParams.gravity = LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT;
        gapLayoutParams.width = LayoutHelper.MATCH_PARENT;
        gapLayoutParams.height = dp(8);
        gap.setLayoutParams(gapLayoutParams);
    }

    public void update(List<VideoPlayer.TextTrack> tracks) {
        tracksLayout.removeAllViews();
        boolean anySelected = false;
        for (VideoPlayer.TextTrack track : tracks) {
            anySelected |= track.selected();
        }
        addTrackItem(null, LocaleController.getString(R.string.PasswordOff), !anySelected);
        for (VideoPlayer.TextTrack track : tracks) {
            addTrackItem(track, VideoSubtitlesHelper.getTrackTitle(track), track.selected());
        }
    }

    private void addTrackItem(@Nullable VideoPlayer.TextTrack track, CharSequence title, boolean checked) {
        ActionBarMenuSubItem item = ActionBarMenuItem.addItem(tracksLayout, 0, title, true, null);
        item.setChecked(checked);
        item.setColors(0xfffafafa, 0xfffafafa);
        item.setSelectorColor(0x0fffffff);
        item.setOnClickListener(view -> callback.onTrackSelected(track));
    }

    public interface Callback {
        void onChooseFile();
        void onTrackSelected(@Nullable VideoPlayer.TextTrack track);
    }
}
