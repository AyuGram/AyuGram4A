/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.debug;

import static org.telegram.messenger.AndroidUtilities.dp;

import com.exteragram.messenger.messageexport.model.MessageExportChatContext;
import com.exteragram.messenger.utils.chats.WidePosts;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Cells.ChatMessageCell;

import java.util.ArrayList;
import java.util.Locale;

public final class MessageExportCheck {

    public static final String RULE_EDGE = "edge";
    public static final String RULE_AVATAR = "avatar";
    public static final String RULE_BUBBLE = "bubble";
    public static final String RULE_CHAT = "chat";
    public static final String RULE_UNSTABLE = "unstable";
    public static final String RULE_PIXELS = "pixels";
    public static final String RULE_CRASH = "crash";
    public static final String RULE_GAP = "gap";
    public static final String RULE_NARROW = "narrow";
    public static final String RULE_SAME_IN_CHAT = "same in chat";

    public static final class Issue {
        public final String rule;
        public final String detail;
        public final float dp;

        Issue(String rule, String detail, int pixels) {
            this(rule, detail, pixels / AndroidUtilities.density);
        }

        private Issue(String rule, String detail, float dp) {
            this.rule = rule;
            this.detail = detail;
            this.dp = dp;
        }

        Issue withSuffix(String suffix) {
            return new Issue(rule, detail + suffix, dp);
        }

        boolean isPastEdge() {
            return rule.equals(RULE_EDGE) || rule.equals(RULE_PIXELS);
        }

        boolean isLeft() {
            return detail.contains("left");
        }

        Issue asSameInChat() {
            return new Issue(RULE_SAME_IN_CHAT, detail, dp);
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("rule", rule).put("detail", detail).put("dp", round(dp));
        }

        @Override
        public String toString() {
            return rule + ": " + detail + (dp != 0 ? " " + round(dp) + "dp" : "");
        }
    }

    private static final int MIN_SIDE_NAME = 32;

    private MessageExportCheck() {
    }

    static double round(float value) {
        return Math.round(value * 10f) / 10.0;
    }

    static void check(ChatMessageCell cell, int cardWidth, ArrayList<Issue> issues) {
        MessageObject message = cell.getMessageObject();
        if (message == null || message.messageOwner == null) {
            return;
        }
        checkEdges(cell, message, cardWidth, issues);
        checkAvatar(cell, message, issues);
        checkBubble(cell, message, issues);
        checkReactions(cell, message, issues);
        checkSideName(cell, message, issues);
        checkReply(cell, issues);
    }

    static final String REPLY_WRAPS = "reply text wraps";

    static boolean wrapsReply(ChatMessageCell cell) {
        return cell.replyTextLayout != null && !cell.isReplyQuote && cell.replyTextLayout.getLineCount() > 1;
    }

    private static void checkReply(ChatMessageCell cell, ArrayList<Issue> issues) {
        if (wrapsReply(cell)) {
            issues.add(new Issue(RULE_BUBBLE, REPLY_WRAPS, cell.replyTextLayout.getHeight() - cell.replyTextLayout.getLineBottom(0)));
        }
    }

    private static void checkReactions(ChatMessageCell cell, MessageObject message, ArrayList<Issue> issues) {
        if (cell.reactionsLayoutInBubble.isEmpty || cell.reactionsLayoutInBubble.isSmall || cell.getCurrentMessagesGroup() != null || MessageExportChatContext.isCompactIn(message)
                || message.shouldDrawWithoutBackground() || message.isRoundVideo()) {
            return;
        }
        int bottom = cell.reactionsLayoutInBubble.y + cell.reactionsLayoutInBubble.height;
        addOutside(issues, "reactions below", bottom - cell.getBackgroundDrawableBottom());
        if (cell.timeLayout != null && !message.notime && !cell.shouldDrawTimeOnMedia() && cell.reactionsLayoutInBubble.x + cell.reactionsLayoutInBubble.lastLineX - dp(4) > cell.timeX) {
            int overlap = bottom - dp(3) - Math.round(cell.getTimeY());
            if (overlap > 0) {
                issues.add(new Issue(RULE_BUBBLE, "reactions over the time", overlap));
            }
        }
    }

    private static void checkSideName(ChatMessageCell cell, MessageObject message, ArrayList<Issue> issues) {
        if (!message.isRoundVideo() && !message.isAnyKindOfSticker() || message.type == MessageObject.TYPE_EMOJIS || MessageExportChatContext.isCompactIn(message) || WidePosts.isEnabledFor(message)) {
            return;
        }
        boolean named = cell.hasNameLayout() || message.messageOwner.fwd_from != null;
        int space = cell.getMaxNameWidth();
        if (named && !cell.needDrawAvatarOutside() && space < dp(MIN_SIDE_NAME)) {
            issues.add(new Issue(RULE_BUBBLE, "no space for the name", dp(MIN_SIDE_NAME) - space));
        }
    }

    private static void checkEdges(ChatMessageCell cell, MessageObject message, int cardWidth, ArrayList<Issue> issues) {
        if (MessageExportChatContext.isCompactIn(message)) {
            return;
        }
        int left = cell.getLeft() + cell.getBackgroundDrawableLeft();
        int right = cell.getLeft() + cell.getBackgroundDrawableRight();
        addPastEdge(issues, "bubble left", -left);
        addPastEdge(issues, "bubble right", right - cardWidth);
        if (!message.hasInlineBotButtons() || cell.getCurrentMessagesGroup() != null) {
            return;
        }
        if (message.isOutOwner()) {
            addPastEdge(issues, "keyboard left", cell.getWidthForButtons() + dp(11) - cell.getLeft() - cell.getMeasuredWidth());
        } else if (!message.isVoice() && !message.isRoundVideo()) {
            addPastEdge(issues, "keyboard right", cell.getLeft() + cell.getBoundsRight() - cardWidth);
        }
    }

    private static void addPastEdge(ArrayList<Issue> issues, String what, int excess) {
        if (excess > dp(1)) {
            issues.add(new Issue(RULE_EDGE, what, excess));
        }
    }

    private static void checkAvatar(ChatMessageCell cell, MessageObject message, ArrayList<Issue> issues) {
        if (message.isOutOwner() || !cell.needDrawAvatarOutside() || cell.isSideMenuEnabled || message.parentWidth <= 0
                || MessageExportChatContext.isCompactIn(message) || WidePosts.isEnabledFor(message)) {
            return;
        }
        int space = message.hasCode && !message.isSaved ? 60 : message.type == MessageObject.TYPE_ARTICLE ? 40 : 80;
        int excess = message.getMaxMessageTextWidth() - (message.parentWidth - dp(space) - dp(52));
        if (excess > 0) {
            issues.add(new Issue(RULE_AVATAR, "no space for the avatar", excess));
        }
    }

    private static void checkBubble(ChatMessageCell cell, MessageObject message, ArrayList<Issue> issues) {
        if (cell.getCurrentMessagesGroup() != null || MessageExportChatContext.isCompactIn(message)) {
            return;
        }
        boolean text = message.type == MessageObject.TYPE_TEXT;
        boolean file = message.type == MessageObject.TYPE_FILE;
        if (!text && !file) {
            return;
        }
        int right = cell.getBackgroundDrawableRight() + dp(1);
        if (text && !message.hasRtl && message.textLayoutBlocks != null) {
            addOutside(issues, "text", cell.getTextX() + message.textWidth - right);
        }
        MessageObject.TextLayoutBlocks caption = cell.getCaptionLayout();
        if (file && caption != null && !caption.hasRtl) {
            addOutside(issues, "caption", Math.round(cell.getCaptionX()) + caption.textWidth - right);
        }
        if (cell.timeLayout != null && !message.notime) {
            addOutside(issues, "time", cell.timeX + cell.timeWidth - right);
        }
        if (!cell.reactionsLayoutInBubble.isEmpty && !cell.reactionsLayoutInBubble.isSmall) {
            addOutside(issues, "reactions", cell.reactionsLayoutInBubble.x + cell.reactionsLayoutInBubble.width - right);
        }
    }

    private static void addOutside(ArrayList<Issue> issues, String what, int excess) {
        if (excess > 0) {
            issues.add(new Issue(RULE_BUBBLE, what + " outside the bubble", excess));
        }
    }

    static JSONObject describe(ChatMessageCell cell, int cardWidth) throws JSONException {
        MessageObject message = cell.getMessageObject();
        TLRPC.Message owner = message.messageOwner;
        long dialogId = message.getDialogId();
        JSONArray entities = new JSONArray();
        for (TLRPC.MessageEntity entity : owner.entities) {
            entities.put(entity.getClass().getSimpleName().replace("TL_messageEntity", ""));
        }
        return new JSONObject()
                .put("type", message.type)
                .put("media", owner.media != null ? owner.media.getClass().getSimpleName() : null)
                .put("peer", dialogId > 0 ? "user" : cell.isMegagroup ? "supergroup" : owner.post ? "channel" : "group")
                .put("out", message.isOutOwner())
                .put("post", owner.post)
                .put("album", message.getGroupId() != 0)
                .put("forceAvatar", message.forceAvatar)
                .put("avatar", cell.needDrawAvatarOutside())
                .put("forward", owner.fwd_from != null)
                .put("reply", owner.reply_to != null)
                .put("viaBot", owner.via_bot_id != 0)
                .put("textLength", message.messageText != null ? message.messageText.length() : 0)
                .put("captionLength", message.caption != null ? message.caption.length() : 0)
                .put("fileNameLength", message.getDocument() != null ? message.getDocumentName().length() : 0)
                .put("entities", entities)
                .put("reactions", owner.reactions != null ? owner.reactions.results.size() : 0)
                .put("keyboard", message.hasInlineBotButtons())
                .put("views", owner.views > 0)
                .put("signature", owner.post_author != null)
                .put("edited", owner.edit_date != 0)
                .put("comments", owner.replies != null && owner.replies.comments)
                .put("wide", WidePosts.isEnabledFor(message))
                .put("compact", message.isCompactMode())
                .put("cardWidth", toDp(cardWidth))
                .put("compensation", toDp(message.parentWidth - cardWidth))
                .put("bubbleLeft", toDp(cell.getLeft() + cell.getBackgroundDrawableLeft()))
                .put("bubbleRight", toDp(cell.getLeft() + cell.getBackgroundDrawableRight()))
                .put("density", String.format(Locale.US, "%.3f", AndroidUtilities.density))
                .put("fontSize", SharedConfig.fontSize)
                .put("bubbleRadius", SharedConfig.bubbleRadius);
    }

    private static double toDp(int pixels) {
        return round(pixels / AndroidUtilities.density);
    }
}
