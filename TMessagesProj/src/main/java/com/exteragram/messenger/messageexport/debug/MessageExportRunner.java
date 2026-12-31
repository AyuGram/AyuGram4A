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

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.View;
import android.widget.FrameLayout;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.StickerTimeMode;
import com.exteragram.messenger.messageexport.appearance.MessageExportAppearance;
import com.exteragram.messenger.messageexport.model.MessageExportChatContext;
import com.exteragram.messenger.messageexport.model.MessageExportDocument;
import com.exteragram.messenger.messageexport.model.MessageExportSession;
import com.exteragram.messenger.messageexport.render.MessageExportListView;
import com.exteragram.messenger.messageexport.render.MessageExportRenderHost;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.Messages.ChatItemType;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class MessageExportRunner {

    interface Listener {
        void onProgress(int done, int total);

        void onFinished();
    }

    static final class Group {
        final String rule;
        final String detail;
        final MessageExportCase sample;
        int count;
        float maxDp;
        String image;

        Group(MessageExportCase sample, MessageExportCheck.Issue issue) {
            this.sample = sample;
            rule = issue.rule;
            detail = issue.detail;
        }
    }

    private static final class ChatLayout {
        boolean measured;
        boolean comparable;
        int left;
        int right;
        int backgroundWidth;
        ArrayList<Integer> lines;
        int[] bubble;
        int bubbleWidth;
        int bubbleHeight;
        boolean replyWraps;
    }

    private static final long STEP_MS = 20;
    private static final int MAX_IMAGES = 80;
    private static final int GALLERY_ROUNDS = 10;
    private static final int MAX_HEIGHT = 3000;
    private static final int PADDING = 48;
    private static final int MAX_GAP = 22;
    private static final int DIFF_COLOR = 40;
    private static final int DIFF_AREA = 16;

    private final Activity activity;
    private final int account;
    private final FrameLayout container;
    private final Listener listener;
    private final MessageExportDebugData data;
    private final SparseArray<MessageExportAppearance> appearances = new SparseArray<>();
    private final ArrayList<MessageExportCase> cases = new ArrayList<>();
    private final LinkedHashMap<String, Group> groups = new LinkedHashMap<>();
    private final ArrayList<String> broken = new ArrayList<>();
    private final HashSet<String> imageKeys = new HashSet<>();
    private final LinkedHashMap<String, float[]> captionGaps = new LinkedHashMap<>();

    private final int displayWidth = AndroidUtilities.displaySize.x;
    private final int roundSize = AndroidUtilities.roundMessageSize;
    private final int bubbleRadius = SharedConfig.bubbleRadius;
    private final int fontSize = SharedConfig.fontSize;
    private final boolean compactMode = SharedConfig.compactMode;
    private final boolean exportSource = ExteraConfig.getMessageExportSource();
    private final boolean exportAuthors = ExteraConfig.getMessageExportAuthors();
    private final boolean exportTime = ExteraConfig.getMessageExportTime();
    private final boolean widePosts = ExteraConfig.getWidePostsInChannels();
    private final StickerTimeMode stickerTimeMode = ExteraConfig.getStickerTimeMode();

    private MessageExportCase.Settings settings;
    private Bitmap strip;
    private int[] pixels;
    private int position;
    private int images;
    private int compared;
    private boolean running;
    private Bitmap captured;

    MessageExportRunner(Activity activity, int account, FrameLayout container, Listener listener) {
        this.activity = activity;
        this.account = account;
        this.container = container;
        this.listener = listener;
        Theme.createChatResources(activity, false);
        data = new MessageExportDebugData(account);
    }

    boolean isRunning() {
        return running;
    }

    int getCompared() {
        return compared;
    }

    int getDone() {
        return position;
    }

    ArrayList<Group> getGroups() {
        ArrayList<Group> list = new ArrayList<>(groups.values());
        list.sort((a, b) -> Integer.compare(b.count, a.count));
        return list;
    }

    ArrayList<String> getBroken() {
        return broken;
    }

    void start(int rounds) {
        cases.clear();
        groups.clear();
        broken.clear();
        imageKeys.clear();
        captionGaps.clear();
        position = images = compared = 0;
        for (int i = 0; i < rounds; i++) {
            cases.addAll(MessageExportCase.createRound(i));
        }
        cases.sort((a, b) -> a.settings.compareTo(b.settings));
        running = true;
        Utilities.globalQueue.postRunnable(MessageExportRunner::deleteImages);
        MessageExportMonitor.setPaused(true);
        AndroidUtilities.runOnUIThread(this::step);
    }

    void stop() {
        if (running) {
            finish();
        }
    }

    private void step() {
        if (!running) {
            return;
        }
        long start = SystemClock.elapsedRealtime();
        while (position < cases.size() && SystemClock.elapsedRealtime() - start < STEP_MS) {
            runCase(cases.get(position++));
        }
        if (position >= cases.size()) {
            finish();
            return;
        }
        listener.onProgress(position, cases.size());
        AndroidUtilities.runOnUIThread(this::step);
    }

    private void finish() {
        running = false;
        applySettings(null);
        MessageExportMonitor.setPaused(false);
        if (strip != null) {
            strip.recycle();
            strip = null;
        }
        saveReport();
        listener.onFinished();
    }

    private void applySettings(MessageExportCase.Settings value) {
        settings = value;
        ExteraConfig.setMessageExportSource(value != null ? value != MessageExportCase.Settings.NO_SOURCE : exportSource);
        ExteraConfig.setMessageExportAuthors(value != null ? value == MessageExportCase.Settings.AUTHORS : exportAuthors);
        ExteraConfig.setMessageExportTime(value != null ? value != MessageExportCase.Settings.NO_TIME : exportTime);
        ExteraConfig.setWidePostsInChannels(value != null ? value == MessageExportCase.Settings.WIDE : widePosts);
    }

    private void applyEnvironment(int width, int radius, int font, boolean compact, StickerTimeMode stickerTime) {
        AndroidUtilities.displaySize.x = width;
        ExteraConfig.setStickerTimeMode(stickerTime);
        AndroidUtilities.roundMessageSize = width == displayWidth ? roundSize : (int) (width * 0.6f);
        SharedConfig.bubbleRadius = radius;
        SharedConfig.compactMode = compact;
        if (SharedConfig.fontSize != font) {
            SharedConfig.fontSize = font;
            Theme.createCommonMessageResources();
            Theme.createChatResources(activity, false);
        }
    }

    private void applyEnvironment(MessageExportCase c) {
        applyEnvironment(dp(c.width), c.radius, c.font, c.settings == MessageExportCase.Settings.COMPACT, c.stickerTimeSide ? StickerTimeMode.SIDE : StickerTimeMode.DEFAULT);
    }

    private void restoreEnvironment() {
        applyEnvironment(displayWidth, bubbleRadius, fontSize, compactMode, stickerTimeMode);
    }

    private void runCase(MessageExportCase c) {
        if (settings != c.settings) {
            applySettings(c.settings);
        }
        ArrayList<MessageExportCheck.Issue> issues = new ArrayList<>();
        Bitmap image = null;
        captured = null;
        applyEnvironment(c);
        try {
            checkCase(c, issues);
            if (!issues.isEmpty() && !c.isNarrowGiveaway() && addIssues(c, issues) && images < MAX_IMAGES) {
                image = captured != null ? captured : renderCase(c);
            }
        } finally {
            restoreEnvironment();
        }
        if (image != null) {
            saveImage(c, issues, image);
        }
    }

    private boolean addIssues(MessageExportCase c, ArrayList<MessageExportCheck.Issue> issues) {
        boolean added = false;
        for (int i = 0; i < issues.size(); i++) {
            MessageExportCheck.Issue issue = issues.get(i);
            String key = key(c, issue);
            Group group = groups.get(key);
            if (group == null) {
                groups.put(key, group = new Group(c, issue));
                added |= imageKeys.add(issue.rule + "|" + issue.detail + "|" + c.content);
            }
            group.count++;
            group.maxDp = Math.max(group.maxDp, issue.dp);
        }
        return added;
    }

    private static String key(MessageExportCase c, MessageExportCheck.Issue issue) {
        return issue.rule + "|" + issue.detail + "|" + c.content + "|" + c.place;
    }

    private void checkCase(MessageExportCase c, ArrayList<MessageExportCheck.Issue> issues) {
        ArrayList<MessageObject> messages;
        MessageExportChatContext context;
        ChatLayout chat;
        try {
            messages = data.createMessages(c);
            context = data.createContext(c);
            chat = layoutInChat(c, context, messages);
        } catch (Throwable e) {
            FileLog.e(e);
            String text = c.content + ", " + c.place + ": " + e;
            if (!broken.contains(text)) {
                broken.add(text);
            }
            return;
        }
        MessageExportRenderHost host = null;
        try {
            MessageExportSession session = createSession(context, messages);
            host = new MessageExportRenderHost(activity, session);
            container.addView(host, new FrameLayout.LayoutParams(0, 0));
            int cardWidth = getCardWidth();
            ArrayList<Integer> first = layout(host, session, cardWidth, issues, chat);
            session.invalidateAll();
            if (!first.equals(layout(host, session, cardWidth, null, null))) {
                issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_UNSTABLE, "layout changes after a rebuild", 0));
            }
            if (messages.size() > 1) {
                ArrayList<MessageObject> hidden = new ArrayList<>();
                hidden.add(findMessages(session).get(0));
                session.setExcluded(hidden, true);
                ArrayList<MessageExportCheck.Issue> hiddenIssues = new ArrayList<>();
                layout(host, session, cardWidth, hiddenIssues, null);
                for (int i = 0; i < hiddenIssues.size(); i++) {
                    issues.add(hiddenIssues.get(i).withSuffix(" after hiding"));
                }
                session.setExcluded(hidden, false);
                if (!first.equals(layout(host, session, cardWidth, null, null))) {
                    issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_UNSTABLE, "layout changes after hiding a message", 0));
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_CRASH, e.toString(), 0));
        } finally {
            if (host != null) {
                host.clear();
                container.removeView(host);
            }
        }
    }

    private static int getCardWidth() {
        return AndroidUtilities.displaySize.x - dp(MessageExportChatContext.CARD_MARGIN) * 2;
    }

    private MessageExportSession createSession(MessageExportChatContext context, ArrayList<MessageObject> messages) {
        SparseArray<MessageObject> selected = new SparseArray<>();
        for (int i = 0; i < messages.size(); i++) {
            selected.put(messages.get(i).getId(), messages.get(i));
        }
        @SuppressWarnings({"unchecked", "rawtypes"})
        SparseArray<MessageObject>[] selection = new SparseArray[]{selected, new SparseArray<>()};
        MessageExportDocument document = MessageExportDocument.create(context, selection, null);
        MessageExportSession session = new MessageExportSession(activity, document, getAppearance());
        for (MessageObject message : findMessages(session)) {
            message.loadingCancelled = true;
        }
        document.setParentWidth(getCardWidth());
        return session;
    }

    private MessageExportAppearance getAppearance() {
        MessageExportAppearance appearance = appearances.get(SharedConfig.fontSize);
        if (appearance == null) {
            appearances.put(SharedConfig.fontSize, appearance = new MessageExportAppearance(account, null, null, null, true));
        }
        return appearance;
    }

    private static ArrayList<MessageObject> findMessages(MessageExportSession session) {
        ArrayList<MessageObject> messages = new ArrayList<>();
        for (int i = 0; i < session.document.blocks.size(); i++) {
            MessageExportDocument.Block block = session.document.blocks.get(i);
            if (block.type == MessageExportDocument.BLOCK_MESSAGES) {
                messages.addAll(block.messages);
            }
        }
        return messages;
    }

    private ChatMessageCell createChatCell(MessageExportChatContext context, MessageObject message) {
        ChatMessageCell cell = new ChatMessageCell(activity, account);
        cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
            @Override
            public boolean isAdmin(long uid) {
                return context.isAdmin(uid);
            }

            @Override
            public boolean isOwner(long uid) {
                return context.isOwner(uid);
            }

            @Override
            public String getAdminRank(long uid) {
                return context.getAdminRank(uid);
            }
        });
        context.apply(cell, message);
        cell.isChat = context.chat != null || UserObject.isUserSelf(context.user) || UserObject.isReplyUser(context.user);
        cell.setFullyDraw(true);
        container.addView(cell, new FrameLayout.LayoutParams(0, 0));
        try {
            cell.setMessageObject(message, null, false, false, false, false);
            cell.measure(View.MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.x, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            cell.layout(0, 0, cell.getMeasuredWidth(), cell.getMeasuredHeight());
        } catch (RuntimeException e) {
            container.removeView(cell);
            throw e;
        }
        return cell;
    }

    private ChatLayout layoutInChat(MessageExportCase c, MessageExportChatContext context, ArrayList<MessageObject> messages) {
        ChatLayout result = new ChatLayout();
        MessageObject message = messages.get(0);
        if (c.content.isService() || message.contentType != ChatItemType.MESSAGE) {
            return result;
        }
        ChatMessageCell cell = createChatCell(context, message);
        try {
            if (messages.size() == 1) {
                int height = draw(cell);
                result.left = findOverflow(0, height, true);
                result.right = findOverflow(dp(PADDING) + AndroidUtilities.displaySize.x, height, false);
                Rect bubble = getBubbleRect(cell, dp(PADDING), cell.getPaddingTop());
                result.bubble = copyPixels(bubble, height);
                result.bubbleWidth = bubble.width();
                result.bubbleHeight = bubble.height();
            }
        } finally {
            container.removeView(cell);
        }
        result.comparable = messages.size() == 1 && !AndroidUtilities.isTablet() && !message.needDrawShareButton()
                && (c.settings == MessageExportCase.Settings.DEFAULT || c.settings == MessageExportCase.Settings.NO_SOURCE || c.settings == MessageExportCase.Settings.AUTHORS
                || c.settings == MessageExportCase.Settings.COMPACT && message.isOutOwner());
        result.measured = messages.size() == 1;
        result.backgroundWidth = cell.backgroundWidth;
        result.lines = findLines(cell);
        result.replyWraps = MessageExportCheck.wrapsReply(cell);
        return result;
    }

    private static ArrayList<Integer> findLines(ChatMessageCell cell) {
        ArrayList<Integer> lines = new ArrayList<>();
        MessageObject.TextLayoutBlocks caption = cell.getCaptionLayout();
        ArrayList<MessageObject.TextLayoutBlock> blocks = caption != null ? caption.textLayoutBlocks : cell.getMessageObject().textLayoutBlocks;
        if (blocks != null) {
            for (int i = 0; i < blocks.size(); i++) {
                MessageObject.TextLayoutBlock block = blocks.get(i);
                for (int line = 0; line < block.textLayout.getLineCount(); line++) {
                    lines.add(block.charactersOffset + block.textLayout.getLineEnd(line));
                }
            }
        }
        return lines;
    }

    private ArrayList<Integer> layout(MessageExportRenderHost host, MessageExportSession session, int cardWidth, ArrayList<MessageExportCheck.Issue> issues, ChatLayout chat) {
        ArrayList<Integer> metrics = new ArrayList<>();
        for (int i = 0; i < session.document.blocks.size(); i++) {
            MessageExportListView view = host.obtain(session.document.blocks.get(i), cardWidth);
            metrics.add(view.getMeasuredHeight());
            view.setServiceOrigin(0);
            int height = draw(view);
            int count = issues != null ? issues.size() : 0;
            if (issues != null) {
                checkPixels(cardWidth, height, issues);
            }
            for (int child = 0; child < view.getChildCount(); child++) {
                if (!(view.getChildAt(child) instanceof ChatMessageCell cell)) {
                    continue;
                }
                metrics.add(cell.getLeft() + cell.getBackgroundDrawableLeft());
                metrics.add(cell.getLeft() + cell.getBackgroundDrawableRight());
                metrics.add(cell.getMeasuredHeight());
                if (issues != null) {
                    MessageExportCheck.check(cell, cardWidth, issues);
                    checkGap(cell, height, issues);
                    addCaptionGap(cell);
                    if (chat != null) {
                        compareWithChat(cell, chat, height, issues);
                        checkNarrow(cell, chat, cardWidth, issues);
                    }
                }
            }
            if (issues != null && chat != null) {
                for (int issue = count; issue < issues.size(); issue++) {
                    MessageExportCheck.Issue value = issues.get(issue);
                    int inChat = value.isLeft() ? chat.left : chat.right;
                    if (value.isPastEdge() && inChat > 0 && value.dp <= inChat / AndroidUtilities.density + 2
                            || chat.replyWraps && value.detail.equals(MessageExportCheck.REPLY_WRAPS)) {
                        issues.set(issue, value.asSameInChat());
                    }
                }
            }
            if (issues != null && issues.size() > count && captured == null && images < MAX_IMAGES) {
                captured = capture(cardWidth, height);
            }
        }
        return metrics;
    }

    private Bitmap capture(int cardWidth, int height) {
        Bitmap bitmap = Bitmap.createBitmap(cardWidth + dp(PADDING) * 2, Math.max(1, height), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawCard(canvas, cardWidth, bitmap.getHeight());
        canvas.drawBitmap(strip, 0, 0, null);
        canvas.setBitmap(null);
        return bitmap;
    }

    private static void drawCard(Canvas canvas, int cardWidth, int height) {
        canvas.drawColor(0xFFB00020);
        canvas.save();
        canvas.clipRect(dp(PADDING), 0, dp(PADDING) + cardWidth, height);
        canvas.drawColor(0xFF5E7F96);
        canvas.restore();
    }

    private Rect getBubbleRect(ChatMessageCell cell, int x, int y) {
        return new Rect(x + cell.getBackgroundDrawableLeft(), y + cell.getBackgroundDrawableTop(), x + cell.getBackgroundDrawableRight(), y + cell.getBackgroundDrawableBottom());
    }

    private int[] copyPixels(Rect rect, int height) {
        if (rect.width() <= 0 || rect.height() <= 0 || rect.left < 0 || rect.top < 0 || rect.right > strip.getWidth() || rect.bottom > height) {
            return null;
        }
        int[] result = new int[rect.width() * rect.height()];
        strip.getPixels(result, 0, rect.width(), rect.left, rect.top, rect.width(), rect.height());
        return result;
    }

    private void compareBubble(ChatMessageCell cell, ChatLayout chat, int height, ArrayList<MessageExportCheck.Issue> issues) {
        Rect rect = getBubbleRect(cell, dp(PADDING) + cell.getLeft(), cell.getTop() + cell.getPaddingTop());
        if (rect.height() != chat.bubbleHeight) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_CHAT, "bubble height differs", Math.abs(rect.height() - chat.bubbleHeight)));
            return;
        }
        MessageObject message = cell.getMessageObject();
        if (message.isOutOwner() || hasSpoilers(message)) {
            return;
        }
        int[] mine = copyPixels(rect, height);
        if (mine == null || chat.bubble == null || rect.width() != chat.bubbleWidth) {
            return;
        }
        int width = rect.width();
        int corner = dp(Math.max(6, SharedConfig.bubbleRadius) + 2);
        int edge = dp(1);
        Rect photo = new Rect();
        ImageReceiver image = cell.getPhotoImage();
        if (image != null && image.getVisible() && image.getImageWidth() > 0) {
            photo.set((int) (image.getImageX() - cell.getBackgroundDrawableLeft()) - edge, (int) (image.getImageY() - cell.getBackgroundDrawableTop()) - edge,
                    (int) (image.getImageX2() - cell.getBackgroundDrawableLeft()) + edge, (int) (image.getImageY2() - cell.getBackgroundDrawableTop()) + edge);
        }
        boolean[] mask = new boolean[mine.length];
        int count = 0;
        Rect bounds = new Rect();
        for (int y = edge; y < rect.height() - edge; y++) {
            boolean cornerRow = y < corner || y >= rect.height() - corner;
            for (int x = edge; x < width - edge; x++) {
                if (cornerRow && (x < corner || x >= width - corner) || photo.contains(x, y)) {
                    continue;
                }
                int i = y * width + x;
                int a = chat.bubble[i];
                int b = mine[i];
                if (Math.abs((a >> 16 & 0xff) - (b >> 16 & 0xff)) > DIFF_COLOR || Math.abs((a >> 8 & 0xff) - (b >> 8 & 0xff)) > DIFF_COLOR || Math.abs((a & 0xff) - (b & 0xff)) > DIFF_COLOR) {
                    mask[i] = true;
                    if (count++ == 0) {
                        bounds.set(x, y, x + 1, y + 1);
                    } else {
                        bounds.union(x, y);
                    }
                }
            }
        }
        if (count < dp(DIFF_AREA) * AndroidUtilities.density) {
            return;
        }
        issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_CHAT, "looks different from the chat", Math.max(bounds.width(), bounds.height())));
        if (captured == null && images < MAX_IMAGES) {
            captured = createDiffImage(chat.bubble, mine, mask, width, rect.height());
        }
    }

    private static boolean hasSpoilers(MessageObject message) {
        for (TLRPC.MessageEntity entity : message.messageOwner.entities) {
            if (entity instanceof TLRPC.TL_messageEntitySpoiler) {
                return true;
            }
        }
        return message.hasMediaSpoilers();
    }

    private static Bitmap createDiffImage(int[] chat, int[] mine, boolean[] mask, int width, int height) {
        int gap = dp(8);
        int[] diff = new int[mine.length];
        for (int i = 0; i < mine.length; i++) {
            diff[i] = mask[i] ? 0xFFFF0040 : (mine[i] & 0x00FFFFFF) | 0x50000000;
        }
        Bitmap bitmap = Bitmap.createBitmap(width * 3 + gap * 2, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xFFFFFFFF);
        bitmap.setPixels(chat, 0, width, 0, 0, width, height);
        bitmap.setPixels(mine, 0, width, width + gap, 0, width, height);
        bitmap.setPixels(diff, 0, width, (width + gap) * 2, 0, width, height);
        return bitmap;
    }

    private void compareWithChat(ChatMessageCell cell, ChatLayout chat, int height, ArrayList<MessageExportCheck.Issue> issues) {
        MessageObject message = cell.getMessageObject();
        TLRPC.MessageReplyHeader reply = message.messageOwner.reply_to;
        if (!chat.comparable || message.forceAvatar || reply != null && reply.quote || MessageExportChatContext.getWidthCompensation(message) != dp(MessageExportChatContext.CARD_MARGIN) * 2) {
            return;
        }
        compared++;
        if (cell.backgroundWidth != chat.backgroundWidth) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_CHAT, "bubble width differs", Math.abs(cell.backgroundWidth - chat.backgroundWidth)));
        }
        if (!findLines(cell).equals(chat.lines)) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_CHAT, "line breaks differ", 0));
        } else if (cell.backgroundWidth == chat.backgroundWidth) {
            compareBubble(cell, chat, height, issues);
        }
    }

    private static void checkNarrow(ChatMessageCell cell, ChatLayout chat, int cardWidth, ArrayList<MessageExportCheck.Issue> issues) {
        MessageObject message = cell.getMessageObject();
        if (!chat.measured || message.notime || MessageExportChatContext.isCompactIn(message) || cell.getCurrentMessagesGroup() != null || !hasFixedWidth(message)) {
            return;
        }
        int free = (message.isOutOwner() ? cell.getBackgroundDrawableLeft() : cardWidth - cell.getBackgroundDrawableRight()) - dp(8);
        int missing = Math.min(free, chat.backgroundWidth - cell.backgroundWidth);
        if (missing > dp(6)) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_NARROW, "narrower than in the chat", missing));
        }
    }

    private void addCaptionGap(ChatMessageCell cell) {
        MessageObject message = cell.getMessageObject();
        if (cell.getCaptionLayout() == null || cell.reactionsLayoutInBubble.isEmpty || cell.reactionsLayoutInBubble.isSmall || cell.getCurrentMessagesGroup() != null || MessageExportChatContext.isCompactIn(message)) {
            return;
        }
        String name = switch (message.type) {
            case MessageObject.TYPE_FILE -> message.getDocument() != null && !message.getDocument().thumbs.isEmpty() ? "file with a preview" : "file";
            case MessageObject.TYPE_PHOTO, MessageObject.TYPE_VIDEO, MessageObject.TYPE_GIF -> "media";
            case MessageObject.TYPE_VOICE -> "voice";
            case MessageObject.TYPE_MUSIC -> "music";
            default -> null;
        };
        if (name == null) {
            return;
        }
        float gap = (cell.reactionsLayoutInBubble.y - cell.getCaptionY() - cell.getCaptionLayout().textHeight()) / AndroidUtilities.density;
        float[] range = captionGaps.get(name);
        if (range == null) {
            captionGaps.put(name, new float[]{gap, gap});
        } else {
            range[0] = Math.min(range[0], gap);
            range[1] = Math.max(range[1], gap);
        }
    }

    private static boolean hasFixedWidth(MessageObject message) {
        return switch (message.type) {
            case MessageObject.TYPE_PHOTO, MessageObject.TYPE_VIDEO, MessageObject.TYPE_GIF, MessageObject.TYPE_POLL, MessageObject.TYPE_VOICE,
                    MessageObject.TYPE_MUSIC, MessageObject.TYPE_CONTACT, MessageObject.TYPE_GEO -> true;
            default -> false;
        };
    }

    private void checkGap(ChatMessageCell cell, int height, ArrayList<MessageExportCheck.Issue> issues) {
        MessageObject message = cell.getMessageObject();
        boolean media = message.type == MessageObject.TYPE_PHOTO || message.type == MessageObject.TYPE_VIDEO || message.type == MessageObject.TYPE_GIF;
        if (!media && message.type != MessageObject.TYPE_TEXT && message.type != MessageObject.TYPE_FILE || MessageExportChatContext.isCompactIn(message) || cell.getCurrentMessagesGroup() != null) {
            return;
        }
        int x = dp(PADDING) + cell.getLeft() + cell.getBackgroundDrawableLeft() + dp(14);
        int width = cell.getBackgroundDrawableRight() - cell.getBackgroundDrawableLeft() - dp(28);
        int y = cell.getTop() + cell.getPaddingTop();
        int top = y + (media ? (int) cell.getPhotoImage().getImageY2() : cell.getBackgroundDrawableTop()) + dp(2);
        int bottom = Math.min(height, y + cell.getBackgroundDrawableBottom()) - dp(2);
        if (width <= 0 || x < 0 || x + width > strip.getWidth() || top < 0) {
            return;
        }
        int[] row = new int[width];
        int run = 0;
        int longest = 0;
        for (int line = top; line < bottom; line++) {
            strip.getPixels(row, 0, width, x, line, width, 1);
            run = isUniform(row) ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        if (longest > dp(MAX_GAP * Math.max(1f, SharedConfig.fontSize / 16f))) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_GAP, "empty rows in the bubble", longest));
        }
    }

    private static boolean isUniform(int[] row) {
        for (int i = 3; i < row.length; i += 3) {
            int a = row[i - 3];
            int b = row[i];
            if (Math.abs((a >> 16 & 0xff) - (b >> 16 & 0xff)) > 4 || Math.abs((a >> 8 & 0xff) - (b >> 8 & 0xff)) > 4 || Math.abs((a & 0xff) - (b & 0xff)) > 4) {
                return false;
            }
        }
        return true;
    }

    private int draw(View view) {
        if (strip == null) {
            int maxWidth = 0;
            for (int width : MessageExportCase.WIDTHS) {
                maxWidth = Math.max(maxWidth, width);
            }
            strip = Bitmap.createBitmap(dp(maxWidth) + dp(PADDING) * 2, MAX_HEIGHT, Bitmap.Config.ARGB_8888);
        }
        strip.eraseColor(0);
        Canvas canvas = new Canvas(strip);
        canvas.translate(dp(PADDING), 0);
        view.draw(canvas);
        canvas.setBitmap(null);
        return Math.min(MAX_HEIGHT, view.getMeasuredHeight());
    }

    private void checkPixels(int cardWidth, int height, ArrayList<MessageExportCheck.Issue> issues) {
        int left = findOverflow(0, height, true);
        int right = findOverflow(dp(PADDING) + cardWidth, height, false);
        if (left > dp(2)) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_PIXELS, "drawn past the left edge", left));
        }
        if (right > dp(2)) {
            issues.add(new MessageExportCheck.Issue(MessageExportCheck.RULE_PIXELS, "drawn past the right edge", right));
        }
    }

    private int findOverflow(int x, int height, boolean fromLeft) {
        int width = dp(PADDING);
        if (pixels == null) {
            pixels = new int[width * MAX_HEIGHT];
        }
        strip.getPixels(pixels, 0, width, x, 0, width, height);
        for (int distance = width - 1; distance >= 0; distance--) {
            int column = fromLeft ? width - 1 - distance : distance;
            for (int y = 0; y < height; y++) {
                if (pixels[y * width + column] >>> 24 > 32) {
                    return distance + 1;
                }
            }
        }
        return 0;
    }

    Bitmap render(MessageExportCase c) {
        boolean wasRunning = running;
        MessageExportCase.Settings wasSettings = settings;
        MessageExportMonitor.setPaused(true);
        applySettings(c.settings);
        applyEnvironment(c);
        try {
            return renderCase(c);
        } finally {
            restoreEnvironment();
            applySettings(wasRunning ? wasSettings : null);
            MessageExportMonitor.setPaused(wasRunning);
        }
    }

    private Bitmap renderCase(MessageExportCase c) {
        MessageExportRenderHost host = null;
        try {
            MessageExportSession session = createSession(data.createContext(c), data.createMessages(c));
            host = new MessageExportRenderHost(activity, session);
            container.addView(host, new FrameLayout.LayoutParams(0, 0));
            int cardWidth = getCardWidth();
            int padding = dp(PADDING);
            int height = 0;
            for (int i = 0; i < session.document.blocks.size(); i++) {
                height += host.obtain(session.document.blocks.get(i), cardWidth).getMeasuredHeight();
            }
            Bitmap bitmap = Bitmap.createBitmap(cardWidth + padding * 2, Math.max(1, Math.min(MAX_HEIGHT, height)), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawCard(canvas, cardWidth, bitmap.getHeight());
            canvas.translate(padding, 0);
            for (int i = 0; i < session.document.blocks.size(); i++) {
                MessageExportListView view = host.obtain(session.document.blocks.get(i), cardWidth);
                view.setServiceOrigin(0);
                view.draw(canvas);
                canvas.translate(0, view.getMeasuredHeight());
            }
            canvas.setBitmap(null);
            return bitmap;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        } finally {
            if (host != null) {
                host.clear();
                container.removeView(host);
            }
        }
    }

    private void saveImage(MessageExportCase c, ArrayList<MessageExportCheck.Issue> issues, Bitmap image) {
        File file = new File(MessageExportMonitor.getDirectory(), "issue_" + images++ + ".png");
        for (int i = 0; i < issues.size(); i++) {
            Group group = groups.get(key(c, issues.get(i)));
            if (group != null && group.sample == c) {
                group.image = file.getName();
            }
        }
        writeImage(file, image);
    }

    int saveGallery() {
        HashSet<MessageExportCase.Content> saved = new HashSet<>();
        for (int round = 0; round < GALLERY_ROUNDS; round++) {
            for (MessageExportCase c : MessageExportCase.createRound(round)) {
                if (!c.isTypical() || !saved.add(c.content)) {
                    continue;
                }
                Bitmap bitmap = render(c);
                if (bitmap != null) {
                    writeImage(new File(MessageExportMonitor.getDirectory(), "gallery_" + c.content.name().toLowerCase(Locale.US) + ".png"), bitmap);
                }
            }
        }
        Utilities.globalQueue.postRunnable(this::loadCases);
        return saved.size();
    }

    private void loadCases() {
        File file = new File(MessageExportMonitor.getDirectory(), "cases.json");
        if (!file.exists()) {
            return;
        }
        byte[] bytes = new byte[(int) file.length()];
        try (DataInputStream stream = new DataInputStream(new FileInputStream(file))) {
            stream.readFully(bytes);
            JSONArray list = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            ArrayList<MessageExportCase> result = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) {
                result.add(MessageExportCase.fromJson(list.getJSONObject(i)));
            }
            AndroidUtilities.runOnUIThread(() -> saveCases(result));
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void saveCases(ArrayList<MessageExportCase> list) {
        for (int i = 0; i < list.size(); i++) {
            MessageExportCase c = list.get(i);
            Bitmap image = render(c);
            if (image != null) {
                writeImage(new File(MessageExportMonitor.getDirectory(), "case_" + i + "_export.png"), image);
            }
            image = renderInChat(c);
            if (image != null) {
                writeImage(new File(MessageExportMonitor.getDirectory(), "case_" + i + "_chat.png"), image);
            }
        }
    }

    private Bitmap renderInChat(MessageExportCase c) {
        applyEnvironment(c);
        ChatMessageCell cell = null;
        try {
            ArrayList<MessageObject> messages = data.createMessages(c);
            if (messages.size() != 1 || messages.get(0).contentType != ChatItemType.MESSAGE) {
                return null;
            }
            cell = createChatCell(data.createContext(c), messages.get(0));
            Bitmap bitmap = Bitmap.createBitmap(cell.getMeasuredWidth() + dp(PADDING) * 2, Math.max(1, Math.min(MAX_HEIGHT, cell.getMeasuredHeight())), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawCard(canvas, cell.getMeasuredWidth(), bitmap.getHeight());
            canvas.translate(dp(PADDING), 0);
            cell.draw(canvas);
            ImageReceiver avatar = cell.getAvatarImage();
            if (avatar != null && cell.needDrawAvatarOutside()) {
                avatar.setImageY(cell.getPaddingTop() + cell.getLayoutHeight() - dp(44));
                avatar.setVisible(true, false);
                avatar.draw(canvas);
            }
            canvas.setBitmap(null);
            return bitmap;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        } finally {
            if (cell != null) {
                container.removeView(cell);
            }
            restoreEnvironment();
        }
    }

    private static void writeImage(File file, Bitmap image) {
        Utilities.globalQueue.postRunnable(() -> {
            File directory = file.getParentFile();
            if (directory != null && (directory.exists() || directory.mkdirs())) {
                try (FileOutputStream stream = new FileOutputStream(file)) {
                    image.compress(Bitmap.CompressFormat.PNG, 100, stream);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            image.recycle();
        });
    }

    private static void deleteImages() {
        File[] files = MessageExportMonitor.getDirectory().listFiles((directory, name) -> name.startsWith("issue_"));
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
    }

    static File getReportFile() {
        return new File(MessageExportMonitor.getDirectory(), "report.json");
    }

    private void saveReport() {
        String report;
        try {
            JSONArray list = new JSONArray();
            for (Group group : getGroups()) {
                list.put(new JSONObject()
                        .put("rule", group.rule)
                        .put("detail", group.detail)
                        .put("count", group.count)
                        .put("maxDp", MessageExportCheck.round(group.maxDp))
                        .put("image", group.image)
                        .put("case", group.sample.toJson()));
            }
            JSONObject gaps = new JSONObject();
            for (Map.Entry<String, float[]> entry : captionGaps.entrySet()) {
                gaps.put(entry.getKey(), MessageExportCheck.round(entry.getValue()[0]) + " - " + MessageExportCheck.round(entry.getValue()[1]));
            }
            report = new JSONObject()
                    .put("version", BuildVars.BUILD_VERSION_STRING)
                    .put("density", AndroidUtilities.density)
                    .put("cases", position)
                    .put("compared", compared)
                    .put("captionGaps", gaps)
                    .put("broken", new JSONArray(broken))
                    .put("groups", list)
                    .toString(2);
        } catch (JSONException e) {
            FileLog.e(e);
            return;
        }
        FileLog.d("message export check: cases=" + position + " compared=" + compared + " groups=" + groups.size() + " broken=" + broken.size());
        Utilities.globalQueue.postRunnable(() -> {
            File file = getReportFile();
            File directory = file.getParentFile();
            if (directory == null || !directory.exists() && !directory.mkdirs()) {
                return;
            }
            try (FileOutputStream stream = new FileOutputStream(file)) {
                stream.write(report.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }
}
