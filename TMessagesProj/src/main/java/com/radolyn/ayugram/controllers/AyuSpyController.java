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

import android.util.LruCache;

import com.exteragram.messenger.utils.chats.ChatUtils;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.SpyLastSeen;
import com.radolyn.ayugram.database.entities.SpyMessageContentsRead;
import com.radolyn.ayugram.database.entities.SpyMessageRead;
import com.radolyn.ayugram.utils.AyuLocalDatabaseUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BaseController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.tlgen.*;

import java.util.Locale;

public class AyuSpyController extends BaseController {
    private static final AyuSpyController[] Instance = new AyuSpyController[UserConfig.MAX_ACCOUNT_COUNT];

    private final LruCache<Long, Integer> onlineCache = new LruCache<>(1000);

    public AyuSpyController(int num) {
        super(num);
    }

    public static AyuSpyController getInstance(int num) {
        AyuSpyController localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuSpyController.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuSpyController(num);
                }
            }
        }
        return localInstance;
    }

    public void onMessageRead(long dialogId, int messageId) {
        if (!AyuConfig.getSaveReadDate()) {
            return;
        }

        try {
            onMessageReadInner(dialogId, String.format(Locale.US, "SELECT mid FROM messages_v2 WHERE uid = %d AND mid > 0 AND mid <= %d AND read_state IN(0,2) AND out = 1", dialogId, messageId));
        } catch (Throwable e) {
        }
    }

    public void onEncryptedMessageRead(long dialogId, int maxDate) {
        if (!AyuConfig.getSaveReadDate()) {
            return;
        }

        try {
            onMessageReadInner(dialogId, String.format(Locale.US, "SELECT mid FROM messages_v2 WHERE uid = %d AND date <= %d AND read_state IN(0,2) AND out = 1", dialogId, maxDate));
        } catch (Throwable e) {
        }
    }

    private void onMessageReadInner(long dialogId, String sqlQuery) {
        var now = getConnectionsManager().getCurrentTime();
        try (var it = AyuLocalDatabaseUtils.iterateThroughMessageIds(currentAccount, sqlQuery)) {
            while (it.hasNext()) {
                var msgId = it.next();
                var spiedData = new SpyMessageRead();
                spiedData.userId = getUserConfig().getClientUserId();
                spiedData.dialogId = dialogId;
                spiedData.messageId = msgId;
                spiedData.entityCreateDate = now;

                getAyuMessagesController().executeForMessage(dialogId, msgId,
                        () -> AyuData.getSpyDao().insert(spiedData), "saveMessageRead");
            }
        }
    }

    public void onMessageContentsRead(long dialogId, String midsStr) {
        if (!AyuConfig.getSaveReadDate()) {
            return;
        }

        try {
            onMessageContentsReadInner(dialogId, midsStr);
        } catch (Throwable e) {
        }
    }

    private void onMessageContentsReadInner(long dialogId, String midsStr) {
        var now = getConnectionsManager().getCurrentTime();
        try (var it = AyuLocalDatabaseUtils.iterateThroughMessageIds(currentAccount, String.format(Locale.US, "SELECT mid FROM messages_v2 WHERE mid IN (%s) AND uid = %d", midsStr, dialogId))) {
            while (it.hasNext()) {
                var msgId = it.next();
                var spiedData = new SpyMessageContentsRead();
                spiedData.userId = getUserConfig().getClientUserId();
                spiedData.dialogId = dialogId;
                spiedData.messageId = msgId;
                spiedData.entityCreateDate = now;

                getAyuMessagesController().executeForMessage(dialogId, msgId,
                        () -> AyuData.getSpyDao().insert(spiedData), "saveMessageRead");
            }
        }
    }

    public SpyMessageRead getMessageRead(long dialogId, int id) {
        if (!AyuConfig.getSaveReadDate()) {
            return null;
        }

        return AyuData.getSpyDao().getMessageRead(getUserConfig().getClientUserId(), dialogId, id);
    }

    public SpyMessageContentsRead getMessageContentsRead(long dialogId, int id) {
        if (!AyuConfig.getSaveReadDate()) {
            return null;
        }

        return AyuData.getSpyDao().getMessageContentsRead(getUserConfig().getClientUserId(), dialogId, id);
    }

    public boolean saveOnlineActivity(TLGen_Update update, int updateDate) {
        if (!AyuConfig.getSaveLocalOnline() || update == null) {
            return false;
        }

        var date = 0;
        var userId = 0L;
        if (update instanceof TLGen_Update_updateNewMessage messageUpdate) {
            return saveOnlineActivity(messageUpdate.message);
        } else if (update instanceof TLGen_Update_updateNewChannelMessage channelMessageUpdate) {
            return saveOnlineActivity(channelMessageUpdate.message);
        } else if (update instanceof TLGen_Update_updateReadMessagesContents readContentsUpdate) {
            if (readContentsUpdate.date != 0) {
                date = readContentsUpdate.date;
            } else {
                date = updateDate;
            }

            int catchDate = date;
            for (int messageId : readContentsUpdate.messages) {
                getMessagesStorage().resolveAyuContentReadUser(messageId, resolvedUserId -> {
                    if (resolvedUserId != 0 && saveOnlineActivity(resolvedUserId, catchDate)) {
                        AndroidUtilities.runOnUIThread(() -> getNotificationCenter().postNotificationName(
                                NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_STATUS));
                    }
                });
            }
            return false;
        } else if (update instanceof TLGen_Update_updateReadHistoryOutbox readHistoryUpdate) {
            if (readHistoryUpdate.peer == null || readHistoryUpdate.peer.user_id == 0) {
                return false;
            }

            date = updateDate;
            userId = readHistoryUpdate.peer.user_id;
        } else if (update instanceof TLGen_Update_updateUserTyping privateTypingUpdate) {
            date = updateDate;
            userId = privateTypingUpdate.user_id;
        } else if (update instanceof TLGen_Update_updateChatUserTyping groupTypingUpdate) {
            if (groupTypingUpdate.from_id == null || groupTypingUpdate.from_id.user_id == 0) {
                return false;
            }

            date = updateDate;
            userId = groupTypingUpdate.from_id.user_id;
        } else if (update instanceof TLGen_Update_updateChannelUserTyping channelTypingUpdate) {
            if (channelTypingUpdate.from_id == null || channelTypingUpdate.from_id.user_id == 0) {
                return false;
            }

            date = updateDate;
            userId = channelTypingUpdate.from_id.user_id;
        } else if (update instanceof TLGen_Update_updateStory storyUpdate) {
            if (storyUpdate.peer == null || storyUpdate.peer.user_id == 0 || !(storyUpdate.story instanceof TL_stories.TL_storyItem)) {
                return false;
            }

            date = storyUpdate.story.date;
            userId = storyUpdate.peer.user_id;
        } else if (update instanceof TLGen_Update_updateUserName userNameUpdate) {
            if (userNameUpdate.user_id == 0) {
                return false;
            }

            date = updateDate;
            userId = userNameUpdate.user_id;
        } else if (update instanceof TLGen_Update_updateUserPhone userPhoneUpdate) {
            if (userPhoneUpdate.user_id == 0) {
                return false;
            }

            date = updateDate;
            userId = userPhoneUpdate.user_id;
        } else if (update instanceof TLGen_Update_updateUserStatus userStatusUpdate) {
            if (userStatusUpdate.user_id == 0) {
                return false;
            }

            if (isBadStatus(userStatusUpdate.status)) {
                return false;
            }

            if (userStatusUpdate.status instanceof TLGen_UserStatus_userStatusOnline) {
                date = updateDate;
            } else {
                date = userStatusUpdate.status.expires;
            }
            userId = userStatusUpdate.user_id;
        } else if (update instanceof TLGen_Update_updateNewStoryReaction storyReactionUpdate) {
            long dialogId = DialogObject.getPeerDialogId(storyReactionUpdate.peer);
            if (dialogId == 0) {
                return false;
            }

            var user = getMessagesController().getUser(dialogId);
            if (user == null) {
                return false;
            }

            date = updateDate;
            userId = dialogId;
        } else if (update instanceof TLGen_Update_updateGroupCallParticipants groupCallParticipantsUpdate) {
            var savedAny = false;
            for (var participant : groupCallParticipantsUpdate.participants) {
                if (participant.peer == null || participant.peer.user_id == 0) {
                    continue;
                }
                savedAny |= saveOnlineActivity(participant.peer.user_id, Math.max(participant.date, participant.active_date));
            }
            return savedAny;
        }

        if (date == 0 || userId == 0) {
            return false;
        }

        return saveOnlineActivity(userId, date);
    }

    public boolean saveOnlineActivity(TLRPC.Message message) {
        if (message == null || message instanceof TLRPC.TL_messageEmpty || message.from_scheduled
                || message.from_id == null || message.from_id.user_id == 0) {
            return false;
        }
        return saveOnlineActivity(message.from_id.user_id, message.date);
    }

    public boolean saveOnlineActivity(long userId, int date) {
        if (!AyuConfig.getSaveLocalOnline() || userId <= 0 || UserConfig.getInstance(currentAccount).getClientUserId() == userId) {
            return false;
        }

        int now = getConnectionsManager().getCurrentTime();
        if (date < AyuConstants.MIN_DATE || date > now) {
            return false;
        }

        var existing = getLastSeen(userId);
        if (existing != null && existing <= now && existing >= date) {
            return false;
        }

        var lastSeen = new SpyLastSeen();
        lastSeen.userId = userId;
        lastSeen.lastSeenDate = date;

        AyuData.getSpyDao().insert(lastSeen);
        var controller = MessagesController.getInstance(currentAccount);
        if (date >= now - 30) {
            controller.onlinePrivacy.put(userId, date);
        }
        onlineCache.put(userId, date);

        var user = controller.getUser(userId);
        return user != null && !user.bot && isBadStatus(user.status);
    }

    public void saveProbedOnline(long userId, int expires) {
        if (!AyuConfig.getSaveLocalOnline()) {
            return;
        }

        ChatUtils.utilsQueue.postRunnable(() -> {
            int now = getConnectionsManager().getCurrentTime();
            saveOnlineActivity(userId, Math.min(expires, now));

            if (expires <= now) {
                // user is known to be offline, don't let the recent activity mark show them as online
                var onlinePrivacy = getMessagesController().onlinePrivacy;
                var markDate = onlinePrivacy.get(userId);
                if (markDate != null && markDate <= expires) {
                    onlinePrivacy.remove(userId, markDate);
                }
            }

            updateInterfaces();
        });
    }

    public Integer getLastSeenCached(long userId) {
        if (!AyuConfig.getSaveLocalOnline()) {
            return null;
        }

        return onlineCache.get(userId);
    }

    public Integer getLastSeen(long userId) {
        if (!AyuConfig.getSaveLocalOnline()) {
            return null;
        }

        var data = onlineCache.get(userId);
        if (data != null && data >= AyuConstants.MIN_DATE) {
            return data;
        }

        var lastSeen = AyuData.getSpyDao().getLastSeen(userId);
        if (lastSeen == null || lastSeen.lastSeenDate < AyuConstants.MIN_DATE) {
            return null;
        }

        onlineCache.put(userId, lastSeen.lastSeenDate);
        return lastSeen.lastSeenDate;
    }

    public void loadLastSeen(long userId) {
        if (!AyuConfig.getSaveLocalOnline()) {
            return;
        }

        var existing = onlineCache.get(userId);
        if (existing != null && existing > AyuConstants.MIN_DATE) {
            return;
        }

        ChatUtils.utilsQueue.postRunnable(() -> {
            var res = getLastSeen(userId);
            if (res != null) {
                updateInterfaces();
            }
        });
    }

    public void updateInterfaces() {
        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_STATUS);
        });
    }

    public static boolean isBadStatus(TLGen_UserStatus status) {
        return
                status == null ||
                        (status instanceof TLGen_UserStatus_userStatusRecently || status instanceof TLGen_UserStatus_userStatusLastWeek || status instanceof TLGen_UserStatus_userStatusLastMonth) ||
                        (
                                status.expires == -1 ||
                                        status.expires == -100 || status.expires == -101 || status.expires == -102 ||
                                        status.expires == -1000 || status.expires == -1001 || status.expires == -1002
                        );
    }
}
