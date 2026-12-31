/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.Cells.ChatMessageCell;

public final class GroupedMessageDecoration extends RecyclerView.ItemDecoration {

    public static boolean hasSiblingChild(MessageObject.GroupedMessages group, MessageObject message) {
        final MessageObject.GroupedMessagePosition pos = group.getPosition(message);
        if (pos == null || pos.minX == pos.maxX || pos.minY != pos.maxY || pos.minY == 0) {
            return false;
        }
        final int count = group.posArray.size();
        for (int a = 0; a < count; a++) {
            final MessageObject.GroupedMessagePosition p = group.posArray.get(a);
            if (p != pos && p.minY <= pos.minY && p.maxY >= pos.minY) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        outRect.bottom = 0;
        if (!(view instanceof ChatMessageCell cell)) {
            return;
        }
        final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
        final MessageObject.GroupedMessagePosition position = cell.getCurrentPosition();
        if (group == null || position == null || position.siblingHeights == null) {
            return;
        }
        final float maxH = Math.max(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y) * 0.5f;
        int h = cell.getExtraInsetHeight();
        for (int a = 0; a < position.siblingHeights.length; a++) {
            h += (int) Math.ceil(maxH * position.siblingHeights[a]);
        }
        h += (position.maxY - position.minY) * Math.round(7 * AndroidUtilities.density);
        final int count = group.posArray.size();
        for (int a = 0; a < count; a++) {
            final MessageObject.GroupedMessagePosition pos = group.posArray.get(a);
            if (pos.minY != position.minY || (pos.minX == position.minX && pos.maxX == position.maxX && pos.maxY == position.maxY)) {
                continue;
            }
            h -= (int) Math.ceil(maxH * pos.ph) - dp(4);
            break;
        }
        outRect.bottom = -h;
    }
}
