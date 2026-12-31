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

package com.radolyn.ayugram.controllers;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.utils.AyuMessageUtils;
import com.radolyn.ayugram.utils.filters.AyuFilterUtils;

import org.telegram.messenger.BaseController;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

public class AyuFilterController extends BaseController {
    private static final AyuFilterController[] Instance = new AyuFilterController[UserConfig.MAX_ACCOUNT_COUNT];

    public AyuFilterController(int num) {
        super(num);
    }

    public static AyuFilterController getInstance(int num) {
        AyuFilterController localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuFilterController.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuFilterController(num);
                }
            }
        }
        return localInstance;
    }

    public static boolean isEnabled(TLGen_Chat chat) {
        return AyuConfig.getFiltersEnabled() && (AyuConfig.getRegexFiltersInChats() || ChatObject.isChannel(chat));
    }

    public boolean isBlocked(long dialogId) {
        return
                AyuConfig.getFiltersEnabled() &&
                        (
                                getUserConfig().getClientUserId() != dialogId && AyuFilterUtils.isShadowBanned(dialogId) ||
                                        AyuConfig.getHideFromBlocked() && getMessagesController().blockePeers.indexOfKey(dialogId) >= 0
                        );
    }

    public void invalidate(MessageObject msg) {
        if (msg == null) {
            return;
        }

        getAyuFilterCacheController().invalidate(msg);
    }

    public boolean isFilteredWithoutCaching(MessageObject msg) {
        if (!AyuConfig.getFiltersEnabled()) {
            return false;
        }

        if (msg.isOut() || msg.isOutOwner()) {
            return false;
        }

        if (isFilterBlocked(msg)) return true;

        TLGen_Chat chat = null;
        var possibleId = msg.getChatId();
        if (possibleId != 0) {
            chat = getMessagesController().getChat(msg.getChatId());
        }
        if ((chat == null && !AyuConfig.getRegexFiltersInChats()) || !isEnabled(chat)) {
            return false;
        }

        var results = getAyuFilterCacheController().getResults();
        var cached = results.get(msg, null);
        if (cached != null) {
            return cached;
        }

        return isFiltered(AyuMessageUtils.extractAllText(msg, null), msg.getDialogId(), results.snapshot);
    }

    public boolean isFilteredWithoutCaching(TLRPC.Message message) {
        if (!AyuConfig.getFiltersEnabled() || message.out) {
            return false;
        }

        var snapshot = AyuFilterCacheController.getSnapshot();
        if (snapshot == null || !snapshot.hasPatternsFor(MessageObject.getDialogId(message))) {
            return isFilterBlocked(message, MessageObject.getDialogId(message));
        }

        return isFilteredWithoutCaching(new MessageObject(currentAccount, message, false, false));
    }

    public boolean isFiltered(TLGen_Chat chat, MessageObject msg, MessageObject.GroupedMessages group) {
        if (!AyuConfig.getFiltersEnabled()) {
            return false;
        }

        if (msg == null) {
            if (group == null) {
                return false;
            }

            msg = group.findPrimaryMessageObject();
            if (msg == null) {
                return false;
            }
        }

        if (msg.isOut() || msg.isOutOwner()) {
            return false;
        }

        if (isFilterBlocked(msg)) return true;

        if (chat == null) {
            var possibleId = msg.getChatId();
            if (possibleId != 0) {
                chat = getMessagesController().getChat(msg.getChatId());
            }
        }
        if ((chat == null && !AyuConfig.getRegexFiltersInChats()) || !isEnabled(chat)) {
            return false;
        }

        var results = getAyuFilterCacheController().getResults();
        var cached = results.get(msg, group);
        if (cached != null) {
            return cached;
        }

        var res = isFiltered(AyuMessageUtils.extractAllText(msg, group), msg.getDialogId(), results.snapshot);
        results.put(msg, group, res);

        return res;
    }

    private boolean isFilterBlocked(MessageObject msg) {
        return isFilterBlocked(msg.messageOwner, msg.getDialogId());
    }

    private boolean isFilterBlocked(TLRPC.Message message, long dialogId) {
        // no need to cache filtered messages from blocked users as checks are cheap
        if (message.via_bot_id != 0 && isBlocked(message.via_bot_id)) {
            return true;
        }

        // also here's a check to not filter in the chat with blocked user
        if (MessageObject.getPeerId(message.from_id) != dialogId) {
            if (isBlocked(MessageObject.getPeerId(message.from_id))) {
                return true;
            }

            return message.fwd_from != null && message.fwd_from.from_id != null && isBlocked(MessageObject.getPeerId(message.fwd_from.from_id));
        }
        return false;
    }

    private boolean isFiltered(CharSequence text, long dialogId, AyuFilterCacheController.Snapshot snapshot) {
        if (snapshot == null || TextUtils.isEmpty(text)) {
            return false;
        }

        var dialogPatterns = snapshot.getPatternsByDialogId(dialogId);
        if (dialogPatterns != null) {
            for (var pattern : dialogPatterns) {
                var matches = pattern.pattern().matcher(text).find();
                var reversed = pattern.reversed();
                if (reversed && !matches || !reversed && matches) {
                    return true;
                }
            }
        }

        var exclusions = snapshot.getExclusionsByDialogId(dialogId);
        var sharedPatterns = snapshot.sharedPatterns;
        if (sharedPatterns != null) {
            for (var pattern : sharedPatterns) {
                if (exclusions != null && exclusions.contains(pattern)) {
                    continue;
                }

                var matches = pattern.getPattern().matcher(text).find();
                var reversed = pattern.isReversed();
                if (reversed && !matches || !reversed && matches) {
                    return true;
                }
            }
        }

        return false;
    }
}
