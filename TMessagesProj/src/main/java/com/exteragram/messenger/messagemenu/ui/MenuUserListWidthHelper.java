/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Paint;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.exteragram.messenger.badges.BadgesController;

import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;

import java.util.List;

public final class MenuUserListWidthHelper {

    private static final int MIN_SEEN_WIDTH_DP = 176;
    private static final int MIN_REACTED_WIDTH_DP = 196;
    private static final int MAX_USER_LIST_WIDTH_DP = 280;
    private static final int ROW_LEFT_DP = 55;
    private static final int BADGE_WIDTH_DP = 24;
    private static final int CHECK_ICON_WIDTH_DP = 20;
    private static final int REACTION_RESERVE_DP = 46;
    private static final int RIGHT_PADDING_DP = 18;

    private static final TextPaint NAME_PAINT = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private static final TextPaint SUBTITLE_PAINT = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private MenuUserListWidthHelper() {
    }

    private static void syncPaints() {
        NAME_PAINT.setTextSize(dp(16));
        SUBTITLE_PAINT.setTextSize(dp(13));
    }

    private static boolean hasStatusBadge(@Nullable TLObject peer) {
        if (peer instanceof TLGen_User user) {
            return user.verified
                    || user.premium
                    || DialogObject.getEmojiStatusDocumentId(user.emoji_status) != 0
                    || BadgesController.INSTANCE.getBadge(user) != null;
        }
        if (peer instanceof TLGen_Chat chat) {
            return chat.verified
                    || DialogObject.getEmojiStatusDocumentId(chat.emoji_status) != 0
                    || BadgesController.INSTANCE.getBadge(chat) != null;
        }
        return false;
    }

    public static int measureSeenListWidth(
            int widthSpec,
            @NonNull List<TLObject> users,
            @NonNull List<Integer> dates
    ) {
        final int mode = View.MeasureSpec.getMode(widthSpec);
        final int specSize = View.MeasureSpec.getSize(widthSpec);
        if (mode == View.MeasureSpec.EXACTLY) {
            return specSize;
        }
        final int maxW = mode == View.MeasureSpec.AT_MOST && specSize > 0
                ? Math.min(specSize, dp(MAX_USER_LIST_WIDTH_DP))
                : dp(MAX_USER_LIST_WIDTH_DP);
        final int minW = Math.min(maxW, dp(MIN_SEEN_WIDTH_DP));
        if (users.isEmpty()) {
            return minW;
        }
        syncPaints();
        final int rowLeft = dp(ROW_LEFT_DP);
        final int badgeW = dp(BADGE_WIDTH_DP);
        final int checkW = dp(CHECK_ICON_WIDTH_DP);
        final int rightPad = dp(RIGHT_PADDING_DP);
        int widest = minW;
        for (int i = 0, count = users.size(); i < count; i++) {
            final TLObject obj = users.get(i);
            if (obj != null) {
                final String name = ContactsController.formatName(obj);
                if (!TextUtils.isEmpty(name)) {
                    final int nameW = rowLeft + (int) Math.ceil(NAME_PAINT.measureText(name))
                            + (hasStatusBadge(obj) ? badgeW : 0) + rightPad;
                    if (nameW > widest) {
                        widest = nameW;
                    }
                }
            }
            if (i < dates.size()) {
                final int date = dates.get(i);
                if (date > 0) {
                    final String dateStr = LocaleController.formatSeenDate(date);
                    if (!TextUtils.isEmpty(dateStr)) {
                        final int dateW = rowLeft + checkW + (int) Math.ceil(SUBTITLE_PAINT.measureText(dateStr)) + rightPad;
                        if (dateW > widest) {
                            widest = dateW;
                        }
                    }
                }
            }
            if (widest >= maxW) {
                return maxW;
            }
        }
        return Math.min(maxW, widest);
    }

    public static int measureReactedListWidth(
            int currentAccount,
            int maxWidth,
            @NonNull List<TLGen_MessagePeerReaction> reactions,
            boolean showReactionPreview
    ) {
        if (reactions.isEmpty()) {
            return 0;
        }
        syncPaints();
        final MessagesController controller = MessagesController.getInstance(currentAccount);
        final int rowLeft = dp(ROW_LEFT_DP);
        final int badgeW = dp(BADGE_WIDTH_DP);
        final int checkW = dp(CHECK_ICON_WIDTH_DP);
        final int reactionPad = dp(REACTION_RESERVE_DP);
        final int plainPad = dp(RIGHT_PADDING_DP);
        int widest = 0;
        for (int i = 0, count = reactions.size(); i < count; i++) {
            final TLGen_MessagePeerReaction reaction = reactions.get(i);
            if (reaction == null || reaction.peer_id == null) {
                continue;
            }
            final TLObject peer = controller.getUserOrChat(MessageObject.getPeerId(reaction.peer_id));
            final boolean hasReactIcon = showReactionPreview && reaction.reaction != null;
            final int rightPad = hasReactIcon ? reactionPad : plainPad;
            if (peer != null) {
                final String name = peer instanceof TLGen_User
                        ? UserObject.getUserName((TLGen_User) peer)
                        : peer instanceof TLGen_Chat ? ((TLGen_Chat) peer).title : null;
                if (!TextUtils.isEmpty(name)) {
                    final int nameW = rowLeft + (int) Math.ceil(NAME_PAINT.measureText(name))
                            + (hasStatusBadge(peer) ? badgeW : 0) + rightPad;
                    if (nameW > widest) {
                        widest = nameW;
                    }
                }
            }
            if (reaction.date > 0) {
                final String dateStr = LocaleController.formatSeenDate(reaction.date);
                if (!TextUtils.isEmpty(dateStr)) {
                    final int dateW = rowLeft + checkW + (int) Math.ceil(SUBTITLE_PAINT.measureText(dateStr)) + rightPad;
                    if (dateW > widest) {
                        widest = dateW;
                    }
                }
            }
            if (maxWidth > 0 && widest >= maxWidth) {
                return maxWidth;
            }
        }
        return widest;
    }

    public static int resolveReactedContainerWidth(int widthMeasureSpec, boolean hasHeader, int measuredContentWidth) {
        final int specSize = View.MeasureSpec.getSize(widthMeasureSpec);
        final int cap = specSize > 0 ? Math.min(specSize, dp(MAX_USER_LIST_WIDTH_DP)) : dp(MAX_USER_LIST_WIDTH_DP);
        if (hasHeader) {
            int size = specSize;
            if (size < dp(240)) {
                size = dp(240);
            }
            if (size > dp(MAX_USER_LIST_WIDTH_DP)) {
                size = dp(MAX_USER_LIST_WIDTH_DP);
            }
            return Math.max(0, size);
        }
        final int minW = Math.min(cap, dp(MIN_REACTED_WIDTH_DP));
        return measuredContentWidth > 0 ? Math.max(minW, Math.min(cap, measuredContentWidth)) : minW;
    }
}
