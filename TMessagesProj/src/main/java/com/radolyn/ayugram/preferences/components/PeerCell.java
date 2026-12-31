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

package com.radolyn.ayugram.preferences.components;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.widget.FrameLayout;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.utils.AyuMessageUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.UserCell;


public class PeerCell extends UserCell {

    public static final long PEER_ID_SHARED_FILTERS = Long.MIN_VALUE;
    public static final long PEER_ID_SHADOW_BAN = Long.MIN_VALUE + 1;

    private static final String ICON_GHOST_GLOBAL = "groups";

    private CharSequence text;
    private CharSequence subtext;

    public PeerCell(Context context) {
        super(context, 12, 0, false);

        disableFilter = true;
    }

    public void setPeer(long dialogId, CharSequence text, CharSequence subtext) {
        this.dialogId = dialogId;
        this.text = text;
        this.subtext = subtext;
        avatarDrawable.setCustomIcon(null);
        avatarDrawable.setScaleSize(1f);

        if (dialogId == PEER_ID_SHARED_FILTERS) {
            setIconPeer(ICON_GHOST_GLOBAL, text, subtext);
            return;
        } else if (dialogId == PEER_ID_SHADOW_BAN) {
            setBlockedPeer(text, subtext);
            return;
        }

        var obj = AyuMessageUtils.getDialogInAnyWay(dialogId, UserConfig.selectedAccount);
        if (obj == null) {
            return;
        }

        setData(obj, text, subtext, 0);
    }

    private void setIconPeer(String iconType, CharSequence text, CharSequence subtext) {
        setData(iconType, text, subtext, 0);
        if (ICON_GHOST_GLOBAL.equals(iconType)) {
            avatarDrawable.setColor(0xFFFFB743, 0xFFF68E34);
        }
        avatarImageView.setImage(null, "50_50", avatarDrawable);
        updateIconPeerTextLayout(subtext);
    }

    private void setBlockedPeer(CharSequence text, CharSequence subtext) {
        setData("muted", text, subtext, 0);
        Drawable icon = getContext().getResources().getDrawable(R.drawable.ayu_eye_crossed).mutate();
        Theme.setDrawableColorByKey(icon, Theme.key_avatar_text);
        avatarDrawable.setCustomIcon(icon);
        avatarDrawable.setScaleSize(AndroidUtilities.dp(24) / (float) icon.getIntrinsicWidth());
        avatarImageView.setImage(null, "50_50", avatarDrawable);
        updateIconPeerTextLayout(subtext);
    }

    private void updateIconPeerTextLayout(CharSequence subtext) {
        FrameLayout.LayoutParams nameLayoutParams = (FrameLayout.LayoutParams) nameTextView.getLayoutParams();
        nameLayoutParams.topMargin = AndroidUtilities.dp(TextUtils.isEmpty(subtext) ? 16 : 7);
        nameTextView.setLayoutParams(nameLayoutParams);
        statusTextView.setText(subtext);
    }

    @Override
    protected void onAttachedToWindow() {
        NotificationCenter.getGlobalInstance().addObserver(this, AyuConstants.PEER_RESOLVED_NOTIFICATION);
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        NotificationCenter.getGlobalInstance().removeObserver(this, AyuConstants.PEER_RESOLVED_NOTIFICATION);
        super.onDetachedFromWindow();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == AyuConstants.PEER_RESOLVED_NOTIFICATION) {
            setPeer(dialogId, text, subtext);
            invalidate();
        } else {
            super.didReceivedNotification(id, account, args);
        }
    }
}
