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

package com.radolyn.ayugram.utils.network;

import android.text.TextUtils;

import androidx.media3.common.util.Consumer;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.AyuGhostConfig;
import com.radolyn.ayugram.controllers.AyuGhostController;
import com.radolyn.ayugram.utils.AyuLog;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SecretChatHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;
import org.telegram.tlgen.*;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.PrivacyControlActivity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class AyuRequestUtils {

    private static final DispatchQueue queue = new DispatchQueue("AyuRequestUtils");
    private static final DispatchQueue resolveQueue = new DispatchQueue("AyuResolveChats");
    private static final int MAX_RESOLVE_ATTEMPTS = 3;

    public static void markReadOnServer(int accountId, long dialogId, int maxPositiveId, int maxDate, long threadId) {
        markReadOnServer(accountId, dialogId, maxPositiveId, maxDate, threadId, false);
    }

    public static void markReadOnServer(int accountId, long dialogId, int maxPositiveId, int maxDate, long threadId, ReadCallback callback) {
        markReadOnServer(accountId, dialogId, maxPositiveId, maxDate, threadId, false, callback);
    }

    public static void markReadOnServer(int accountId, long dialogId, int maxPositiveId, int maxDate, long threadId, boolean skipMonoForum) {
        markReadOnServer(accountId, dialogId, maxPositiveId, maxDate, threadId, skipMonoForum, null);
    }

    public static void markReadOnServer(int accountId, long dialogId, int maxPositiveId, int maxDate, long threadId, boolean skipMonoForum, ReadCallback callback) {
        var messagesController = MessagesController.getInstance(accountId);
        var connectionsManager = ConnectionsManager.getInstance(accountId);

        long monoForumPeerId;
        if (MessagesStorage.getInstance(accountId).isForum(dialogId, MessagesStorage.FORUM_TYPE_DIRECT)) {
            if (threadId == 0 && skipMonoForum) {
                if (callback != null) callback.onResult(false);
                return;
            }
            monoForumPeerId = threadId;
        } else {
            monoForumPeerId = 0;
        }

        if (threadId != 0 && monoForumPeerId == 0) {
            TLMethod_messages_readDiscussion req = new TLMethod_messages_readDiscussion();
            req.msg_id = (int) threadId;
            req.peer = messagesController.getInputPeer(dialogId);
            req.read_max_id = maxPositiveId;
            queue.postRunnable(() -> connectionsManager.sendRequest(TLRPCWrappedBypass.wrap(req), (response, error) -> {
                if (callback != null) callback.onResult(error == null);
            }));
        } else if (!DialogObject.isEncryptedDialog(dialogId)) {
            TLGen_InputPeer inputPeer = messagesController.getInputPeer(dialogId);
            TLMethod<?> req;

            if (monoForumPeerId != 0) {
                TLMethod_messages_readSavedHistory request = new TLMethod_messages_readSavedHistory();
                request.parent_peer = messagesController.getInputPeer(dialogId);
                request.peer = messagesController.getInputPeer(monoForumPeerId);
                request.max_id = maxPositiveId;
                req = request;
            } else if (inputPeer instanceof TLGen_InputPeer_inputPeerChannel) {
                TLMethod_channels_readHistory request = new TLMethod_channels_readHistory();
                request.channel = messagesController.getInputChannel(-dialogId);
                request.max_id = maxPositiveId;
                req = request;
            } else {
                TLMethod_messages_readHistory request = new TLMethod_messages_readHistory();
                request.peer = inputPeer;
                request.max_id = maxPositiveId;
                req = request;
            }
            queue.postRunnable(() -> connectionsManager.sendRequest(TLRPCWrappedBypass.wrap(req), (response, error) -> {
                if (error == null) {
                    if (response instanceof TLGen_messages_AffectedMessages res) {
                        messagesController.processNewDifferenceParams(-1, res.pts, -1, res.pts_count);
                    }
                }
                if (callback != null) callback.onResult(error == null);
            }));
        } else {
            TLRPC.EncryptedChat chat = messagesController.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            markReadOnServerSecret(accountId, maxDate, chat, callback);
        }
    }

    public static void markContentReadOnServer(int accountId, MessageObject message) {
        MessagesController.getInstance(accountId).markMessageContentAsRead(message, true);
        message.setContentIsRead();
    }

    public static void markReadOnServerSecret(int accountId, int date, TLRPC.EncryptedChat chat, ReadCallback callback) {
        var connectionsManager = ConnectionsManager.getInstance(accountId);

        if (chat.auth_key != null && chat.auth_key.length > 1) {
            TLMethod_messages_readEncryptedHistory req = new TLMethod_messages_readEncryptedHistory();

            req.peer = new TLGen_InputEncryptedChat();
            req.peer.chat_id = chat.id;
            req.peer.access_hash = chat.access_hash;
            req.max_date = date;

            queue.postRunnable(() -> connectionsManager.sendRequest(TLRPCWrappedBypass.wrap(req), (response, error) -> {
                if (callback != null) callback.onResult(error == null);
            }));
        } else {
            if (callback != null) callback.onResult(false);
        }
    }

    public static void burnMedia(int accountId, boolean encrypted, long dialogId, MessageObject messageObject, ReadCallback callback) {
        if (!encrypted) {
            burnNormalMedia(accountId, dialogId, messageObject.getId(), callback);
        } else {
            burnSecretMedia(accountId, dialogId, messageObject.messageOwner.random_id, callback);
        }
    }

    private static void burnNormalMedia(int accountId, long dialogId, int messageId, ReadCallback callback) {
        TLMethod_messages_readMessageContents req = new TLMethod_messages_readMessageContents();
        req.ayuDialogId = dialogId;
        req.id.add(messageId);
        ConnectionsManager.getInstance(accountId).sendRequest(TLRPCWrappedBypass.wrap(req), (response, error) -> {
            if (error == null) {
                TLGen_messages_AffectedMessages res = (TLGen_messages_AffectedMessages) response;
                MessagesController.getInstance(accountId).processNewDifferenceParams(-1, res.pts, -1, res.pts_count);
            }
            if (callback != null) callback.onResult(error == null);
        });
    }

    private static void burnSecretMedia(int accountId, long dialogId, long randomId, ReadCallback callback) {
        if (randomId == 0 || dialogId == 0) {
            if (callback != null) callback.onResult(false);
            return;
        }
        if (!DialogObject.isEncryptedDialog(dialogId)) {
            if (callback != null) callback.onResult(false);
            return;
        }
        TLRPC.EncryptedChat chat = MessagesController.getInstance(accountId).getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
        if (chat == null) {
            if (callback != null) callback.onResult(false);
            return;
        }
        ArrayList<Long> randomIds = new ArrayList<>();
        randomIds.add(randomId);
        SecretChatHelper.getInstance(accountId).sendMessagesReadMessage(chat, randomIds, null);
        if (callback != null) callback.onResult(true);
    }

    public static void requestUser(int accountId, long userId, Consumer<TLGen_User> callback) {
        var controller = MessagesController.getInstance(accountId);
        var connectionsManager = ConnectionsManager.getInstance(accountId);

        TLMethod_users_getUsers req = new TLMethod_users_getUsers();
        req.id.add(controller.getInputUser(userId));

        connectionsManager.sendRequest(req, (response, error) -> {
            if (error == null) {
                if (response instanceof Vector) {
                    ArrayList<Object> objects = ((Vector) response).objects;
                    ArrayList<TLGen_User> users = new ArrayList<>();
                    for (int i = 0; i < objects.size(); ++i) {
                        if (objects.get(i) instanceof TLGen_User) {
                            users.add((TLGen_User) objects.get(i));
                        }
                    }

                    if (!users.isEmpty()) {
                        var user = users.get(0);
                        callback.accept(user);
                        return;
                    }
                }
            }
            callback.accept(null);
        });
    }

    public static void sendOnline(int accountId) {
        var connectionsManager = ConnectionsManager.getInstance(accountId);

        TLMethod_account_updateStatus req = new TLMethod_account_updateStatus();
        req.offline = false;
        connectionsManager.sendRequest(TLRPCWrappedBypass.wrap(req), (response, error) -> {
        });
    }

    public static void sendOffline(int accountId) {
        var connectionsManager = ConnectionsManager.getInstance(accountId);

        TLMethod_account_updateStatus req = new TLMethod_account_updateStatus();
        req.offline = true;
        connectionsManager.sendRequest(TLRPCWrappedBypass.wrap(req), (response, error) -> {
            if (error == null) {
                AndroidUtilities.runOnUIThread(() -> AyuGhostController.getInstance(accountId).onOfflineSent());
            }
        });
    }

    public static Long getDialogId(TLGen_InputPeer peer) {
        long dialogId;
        if (peer.chat_id != 0) {
            dialogId = -peer.chat_id;
        } else if (peer.channel_id != 0) {
            dialogId = -peer.channel_id;
        } else {
            dialogId = peer.user_id;
        }

        return dialogId;
    }

    public static Long getDialogId(TLGen_InputChannel peer) {
        return -peer.channel_id;
    }

    public static void probeOnline(TLGen_User user, ProbeConsumer callback) {
        queue.postRunnable(() -> probeOnlineInner(user, callback));
    }

    public static void probeOnlineInner(TLGen_User user, ProbeConsumer callback) {
        if (user == null) {
            AndroidUtilities.runOnUIThread(() -> callback.accept(null, UserConfig.selectedAccount));
            return;
        }

        var success = new boolean[1];
        var completed = new int[1];
        var total = new int[1];
        ProbeConsumer wrapped = (probedUser, viaAccountId) -> {
            synchronized (success) {
                if (success[0]) {
                    return;
                }

                if (probedUser != null) {
                    success[0] = true;
                    AndroidUtilities.runOnUIThread(() -> callback.accept(probedUser, viaAccountId));
                    return;
                }

                completed[0]++;
                if (completed[0] >= total[0]) {
                    success[0] = true;
                    AndroidUtilities.runOnUIThread(() -> callback.accept(null, UserConfig.selectedAccount));
                }
            }
        };

        var userId = user.id;
        var username = user.username;

        var currentAccountWrapper = new CountDownLatch(1);
        probeWithAccount(UserConfig.selectedAccount, userId, username, (probedUser, viaAccountId) -> {
            if (probedUser != null) {
                synchronized (success) {
                    if (!success[0]) {
                        success[0] = true;
                        AndroidUtilities.runOnUIThread(() -> callback.accept(probedUser, viaAccountId));
                    }
                }
            }
            currentAccountWrapper.countDown();
        });
        try {
            currentAccountWrapper.await();
        } catch (InterruptedException e) {
        }

        if (success[0]) {
            return;
        }

        if (!AyuConfig.getProbeUsingOtherAccounts()) {
            AndroidUtilities.runOnUIThread(() -> callback.accept(null, UserConfig.selectedAccount));
            return;
        }

        for (int id = 0; id < UserConfig.MAX_ACCOUNT_COUNT; ++id) {
            if (id != UserConfig.selectedAccount && UserConfig.getInstance(id).isClientActivated()) {
                total[0]++;
            }
        }

        if (total[0] == 0) {
            AndroidUtilities.runOnUIThread(() -> callback.accept(null, UserConfig.selectedAccount));
            return;
        }

        for (int id = 0; id < UserConfig.MAX_ACCOUNT_COUNT; ++id) {
            if (id == UserConfig.selectedAccount || !UserConfig.getInstance(id).isClientActivated()) {
                continue;
            }

            probeWithAccount(id, userId, username, wrapped);
        }
    }

    private static void probeWithAccount(int id, long userId, String username, ProbeConsumer wrapped) {
        if (!UserConfig.getInstance(id).isClientActivated()) {
            wrapped.accept(null, id);
            return;
        }

        var messagesController = MessagesController.getInstance(id);
        var messagesStorage = MessagesStorage.getInstance(id);

        var storedUser = messagesController.getUser(userId);
        if (storedUser == null) {
            storedUser = messagesStorage.getUserSync(userId);
        }
        if (storedUser == null) {
            if (!TextUtils.isEmpty(username)) {
                messagesController.getUserNameResolver().resolve(username, res -> {
                    if (res != null) {
                        var user2 = messagesController.getUser(res);
                        if (user2 != null) {
                            probeOnline(id, user2, wrapped);
                        } else {
                            wrapped.accept(null, id);
                        }
                    } else {
                        wrapped.accept(null, id);
                    }
                });
            } else {
                wrapped.accept(null, id);
            }
            return;
        }

        probeOnline(id, storedUser, wrapped);
    }

    private static void probeOnline(int accountNum, TLGen_User fetched, ProbeConsumer probeConsumer) {
        AndroidUtilities.runOnUIThread(() -> ContactsController.getInstance(accountNum).loadPrivacySettings(() -> probeOnlineInner(accountNum, fetched, probeConsumer)));
    }

    private static void probeOnlineInner(int accountNum, TLGen_User fetched, ProbeConsumer probeConsumer) {
        if (fetched == null) {
            probeConsumer.accept(null, accountNum);
            return;
        }

        Consumer<TLGen_User> callback = x -> probeConsumer.accept(x, accountNum);

        if (isKnownOnline(fetched)) {
            acceptIfKnownOnline(fetched, callback);
            return;
        }

        var currentPlus = new ArrayList<Long>();
        var currentMinus = new ArrayList<Long>();
        var privacyRules = ContactsController.getInstance(accountNum).getPrivacyRules(ContactsController.PRIVACY_RULES_TYPE_LASTSEEN);
        if (privacyRules == null) {
            callback.accept(null);
            return;
        }

        var currentType = 666;

        if (privacyRules.isEmpty()) {
            currentType = PrivacyControlActivity.TYPE_NOBODY;
        } else {
            int type = -1;
            for (TLGen_PrivacyRule rule : privacyRules) {
                if (rule instanceof TLGen_PrivacyRule_privacyValueAllowChatParticipants privacyValueAllowChatParticipants) {
                    for (int b = 0, N = privacyValueAllowChatParticipants.chats.size(); b < N; b++) {
                        currentPlus.add(-privacyValueAllowChatParticipants.chats.get(b));
                    }
                } else if (rule instanceof TLGen_PrivacyRule_privacyValueDisallowChatParticipants privacyValueDisallowChatParticipants) {
                    for (int b = 0, N = privacyValueDisallowChatParticipants.chats.size(); b < N; b++) {
                        currentMinus.add(-privacyValueDisallowChatParticipants.chats.get(b));
                    }
                } else if (rule instanceof TLGen_PrivacyRule_privacyValueAllowUsers privacyValueAllowUsers) {
                    currentPlus.addAll(privacyValueAllowUsers.users);
                } else if (rule instanceof TLGen_PrivacyRule_privacyValueDisallowUsers privacyValueDisallowUsers) {
                    currentMinus.addAll(privacyValueDisallowUsers.users);
                } else if (type == -1) {
                    if (rule instanceof TLGen_PrivacyRule_privacyValueAllowAll) {
                        type = 0;
                    } else if (rule instanceof TLGen_PrivacyRule_privacyValueDisallowAll) {
                        type = 1;
                    } else {
                        type = 2;
                    }
                }
            }

            if (type == PrivacyControlActivity.TYPE_EVERYBODY || type == -1 && !currentMinus.isEmpty()) {
                currentType = PrivacyControlActivity.TYPE_EVERYBODY;
            } else if (type == PrivacyControlActivity.TYPE_CONTACTS || type == -1 && !currentMinus.isEmpty() && !currentPlus.isEmpty()) {
                currentType = PrivacyControlActivity.TYPE_CONTACTS;
            } else if (type == PrivacyControlActivity.TYPE_NOBODY || type == -1 && !currentPlus.isEmpty()) {
                currentType = PrivacyControlActivity.TYPE_NOBODY;
            }
        }

        if (currentType == PrivacyControlActivity.TYPE_EVERYBODY && !currentMinus.contains(fetched.id)) {
            callback.accept(null);
            return;
        }

        if (currentType == PrivacyControlActivity.TYPE_CONTACTS && (fetched.contact && !currentMinus.contains(fetched.id) || currentPlus.contains(fetched.id))) {
            callback.accept(null);
            return;
        }

        if (currentType == PrivacyControlActivity.TYPE_NOBODY && currentPlus.contains(fetched.id)) {
            callback.accept(null);
            return;
        }

        var messagesController = MessagesController.getInstance(accountNum);

        performHack(accountNum, currentType, fetched, currentPlus, currentMinus, messagesController, callback);
    }

    private static void performHack(int accountNum, int currentType, TLGen_User fetched, ArrayList<Long> currentPlus, ArrayList<Long> currentMinus, MessagesController messagesController, Consumer<TLGen_User> callback) {
        TLMethod_account_setPrivacy req = new TLMethod_account_setPrivacy();
        req.key = TLGen_InputPrivacyKey.inputPrivacyKeyStatusTimestamp;
        fillPrivacy(currentType, true, fetched, currentPlus, currentMinus, messagesController, req);

        ConnectionsManager.getInstance(accountNum).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error == null) {
                TLGen_account_PrivacyRules privacyRules2 = (TLGen_account_PrivacyRules) response;
                MessagesController.getInstance(accountNum).putUsers(privacyRules2.users, false);
                MessagesController.getInstance(accountNum).putChats(privacyRules2.chats, false);
                ContactsController.getInstance(accountNum).setPrivacyRules(privacyRules2.rules, ContactsController.PRIVACY_RULES_TYPE_LASTSEEN);

                Consumer<TLGen_User> wrapped = x -> {
                    TLMethod_account_setPrivacy req2 = new TLMethod_account_setPrivacy();
                    req2.key = TLGen_InputPrivacyKey.inputPrivacyKeyStatusTimestamp;
                    fillPrivacy(currentType, false, fetched, currentPlus, currentMinus, messagesController, req2);

                    restorePrivacy(accountNum, req2, true);

                    callback.accept(x);
                };
                fetchAndSet(accountNum, fetched, wrapped);
            } else {
                callback.accept(null);
            }
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private static void restorePrivacy(int accountNum, TLMethod_account_setPrivacy req, boolean retry) {
        ConnectionsManager.getInstance(accountNum).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error == null) {
                TLGen_account_PrivacyRules privacyRules = (TLGen_account_PrivacyRules) response;
                MessagesController.getInstance(accountNum).putUsers(privacyRules.users, false);
                MessagesController.getInstance(accountNum).putChats(privacyRules.chats, false);
                ContactsController.getInstance(accountNum).setPrivacyRules(privacyRules.rules, ContactsController.PRIVACY_RULES_TYPE_LASTSEEN);
            } else if (retry) {
                restorePrivacy(accountNum, req, false);
            } else {
                AyuLog.e("AyuRequestUtils: failed to restore last seen privacy: " + error.text);
            }
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private static void fillPrivacy(int currentType, boolean first, TLGen_User fetched, ArrayList<Long> currentPlus, ArrayList<Long> currentMinus, MessagesController messagesController, TLMethod_account_setPrivacy req) {
        if (currentType == PrivacyControlActivity.TYPE_EVERYBODY) {
            if (first) {
                fillPrivacyEverybody(fetched.id, currentMinus, messagesController, req);
            } else {
                fillPrivacyEverybody(null, currentMinus, messagesController, req);
            }
        } else if (currentType == PrivacyControlActivity.TYPE_NOBODY) {
            fillPrivacyNobody(fetched, !first, currentPlus, messagesController, req);
        } else if (currentType == PrivacyControlActivity.TYPE_CONTACTS) {
            if (first) {
                fillPrivacyEverybody(fetched.id, currentMinus, messagesController, req);
                fillPrivacyNobody(fetched, false, currentPlus, messagesController, req);
            } else {
                fillPrivacyEverybody(null, currentMinus, messagesController, req);
                fillPrivacyNobody(fetched, true, currentPlus, messagesController, req);
            }
        } else {
        }

        if (currentType == PrivacyControlActivity.TYPE_EVERYBODY) {
            req.rules.add(new TLGen_InputPrivacyRule_inputPrivacyValueAllowAll());
        } else if (currentType == PrivacyControlActivity.TYPE_NOBODY) {
            req.rules.add(new TLGen_InputPrivacyRule_inputPrivacyValueDisallowAll());
        } else if (currentType == PrivacyControlActivity.TYPE_CONTACTS) {
            req.rules.add(new TLGen_InputPrivacyRule_inputPrivacyValueAllowContacts());
        }
    }

    private static void fillPrivacyEverybody(Long ignoreId, ArrayList<Long> currentMinus, MessagesController messagesController, TLMethod_account_setPrivacy req) {
        if (currentMinus.isEmpty()) {
            return;
        }

        TLGen_InputPrivacyRule_inputPrivacyValueDisallowUsers usersRule = new TLGen_InputPrivacyRule_inputPrivacyValueDisallowUsers();
        TLGen_InputPrivacyRule_inputPrivacyValueDisallowChatParticipants chatsRule = new TLGen_InputPrivacyRule_inputPrivacyValueDisallowChatParticipants();
        for (long id : currentMinus) {
            if (ignoreId != null && id == ignoreId) {
                continue;
            }

            if (DialogObject.isUserDialog(id)) {
                TLGen_User user = messagesController.getUser(id);
                if (user != null) {
                    TLGen_InputUser inputUser = messagesController.getInputUser(user);
                    if (inputUser != null) {
                        usersRule.users.add(inputUser);
                    }
                }
            } else {
                chatsRule.chats.add(-id);
            }
        }
        req.rules.add(usersRule);
        req.rules.add(chatsRule);
    }

    private static void fillPrivacyNobody(TLGen_User additional, boolean ignoreAdditional, ArrayList<Long> currentPlus, MessagesController messagesController, TLMethod_account_setPrivacy req) {
        if (currentPlus.isEmpty() && ignoreAdditional) {
            return;
        }

        TLGen_InputPrivacyRule_inputPrivacyValueAllowUsers usersRule = new TLGen_InputPrivacyRule_inputPrivacyValueAllowUsers();
        TLGen_InputPrivacyRule_inputPrivacyValueAllowChatParticipants chatsRule = new TLGen_InputPrivacyRule_inputPrivacyValueAllowChatParticipants();
        for (long id : currentPlus) {
            if (ignoreAdditional && id == additional.id) {
                continue;
            }

            if (DialogObject.isUserDialog(id)) {
                TLGen_User user = messagesController.getUser(id);
                if (user != null) {
                    TLGen_InputUser inputUser = messagesController.getInputUser(user);
                    if (inputUser != null) {
                        usersRule.users.add(inputUser);
                    }
                }
            } else {
                chatsRule.chats.add(-id);
            }
        }
        if (!ignoreAdditional) {
            TLGen_InputUser inputUser = messagesController.getInputUser(additional);
            if (inputUser != null) {
                usersRule.users.add(inputUser);
            }
        }
        req.rules.add(usersRule);
        req.rules.add(chatsRule);
    }

    private static void fetchAndSet(int accountNum, TLGen_User fetched, Consumer<TLGen_User> callback) {
        TLMethod_users_getFullUser req = new TLMethod_users_getFullUser();
        req.id = new TLGen_InputUser_inputUser();
        req.id.user_id = fetched.id;
        req.id.access_hash = fetched.access_hash;

        var connectionsManager = ConnectionsManager.getInstance(accountNum);
        connectionsManager.sendRequest(req, (response, error) -> {
            if (error == null) {
                if (response instanceof TLGen_UserFull_userFull userFull) {
                    var user = userFull.user;
                    acceptIfKnownOnline(user, callback);
                } else if (response instanceof TLGen_users_UserFull usersUserFull) {
                    TLGen_User user = null;
                    if (usersUserFull.full_user != null) {
                        user = usersUserFull.full_user.user;
                    }
                    if (user == null) {
                        for (var predUser : usersUserFull.users) {
                            if (predUser.id == fetched.id) {
                                user = predUser;
                                break;
                            }
                        }
                    }
                    acceptIfKnownOnline(user, callback);
                } else {
                    callback.accept(null);
                }
            } else {
                callback.accept(null);
            }
        });
    }

    public static boolean isKnownOnline(TLGen_User user) {
        // a long time ago
        if (user == null || user.status == null || user.status.expires == 0 || UserObject.isDeleted(user) || user instanceof TLGen_User_userEmpty) {
            return false;
        }

        // invisible, lately, within a week, within a month
        if (user.status.expires == -1 || user.status.expires == -100 || user.status.expires == -101 || user.status.expires == -102) {
            return false;
        }

        return (user.status instanceof TLGen_UserStatus_userStatusOffline || user.status instanceof TLGen_UserStatus_userStatusOnline);
    }

    private static void acceptIfKnownOnline(TLGen_User user, Consumer<TLGen_User> callback) {
        callback.accept(isKnownOnline(user) ? user : null);
    }

    public static void resolveAllChats(HashMap<Long, String> chats) {
        resolveQueue.postRunnable(() -> {
            var copy = new HashMap<>(chats);
            var failedAttempts = new HashMap<Long, Integer>();

            while (!copy.isEmpty()) {
                var copy2 = new HashMap<>(copy);

                for (var entry : copy2.entrySet()) {
                    var chatId = entry.getKey();
                    var chatName = entry.getValue();

                    var latch = new CountDownLatch(1);
                    var success = new boolean[1];
                    AndroidUtilities.runOnUIThread(() -> {
                        resolveChat(chatName, chatId, res -> {
                            success[0] = res;
                            latch.countDown();
                        });
                    });

                    try {
                        latch.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                    }

                    if (!success[0]) {
                        int attempts = failedAttempts.getOrDefault(chatId, 0) + 1;
                        failedAttempts.put(chatId, attempts);
                        if (attempts >= MAX_RESOLVE_ATTEMPTS) {
                            AyuLog.w("AyuRequestUtils: giving up resolving " + chatName);
                            copy.remove(chatId);
                            continue;
                        }

                        try {
                            Thread.sleep(20000);
                        } catch (InterruptedException e) {
                        }
                    } else {
                        copy.remove(chatId);

                        AndroidUtilities.runOnUIThread(() -> NotificationCenter.getGlobalInstance().postNotificationName(AyuConstants.PEER_RESOLVED_NOTIFICATION));

                        try {
                            Thread.sleep(1500);
                        } catch (InterruptedException e) {
                        }
                    }
                }
            }
        });
    }

    public static void resolveChat(String data, long expectedId, Consumer<Boolean> callback) {
        var messagesController = MessagesController.getInstance(UserConfig.selectedAccount);

        if (data.startsWith("@")) {
            var username = data.substring(1);
            messagesController.getUserNameResolver().resolve(username, res -> {
                callback.accept(true);
            });
        } else if (data.startsWith("t.me") || data.startsWith("https://t.me")) {
            var hash = data.substring(data.lastIndexOf("/+") + 2);
            var req = new TLMethod_messages_checkChatInvite();
            req.hash = hash;

            var connectionsManager = ConnectionsManager.getInstance(UserConfig.selectedAccount);
            connectionsManager.sendRequest(req, (response, error) -> {
                if (error == null) {
                    if (response instanceof TLGen_ChatInvite chatInvite) {
                        if (chatInvite.chat != null && Math.abs(expectedId) == Math.abs(chatInvite.chat.id)) {
                            var messagesStorage = MessagesStorage.getInstance(UserConfig.selectedAccount);

                            var chats = new ArrayList<TLGen_Chat>();
                            chats.add(chatInvite.chat);

                            messagesController.putChat(chatInvite.chat, false);
                            messagesStorage.putUsersAndChats(null, chats, true, true);
                        } else {
                        }
                    }
                }

                if (error != null && error.text.contains("FLOOD_WAIT")) {
                    callback.accept(false);
                } else {
                    callback.accept(true);
                }
            });
        } else {
            callback.accept(true);
        }
    }

    public static TLGen_InputPeer extractPeer(TLObject object) {
        TLGen_InputPeer peer = null;
        if (object instanceof TLRPC.TL_messages_sendMessage req) {
            peer = req.peer;
        } else if (object instanceof TLRPC.TL_messages_sendMedia req) {
            peer = req.peer;
        } else if (object instanceof TLMethod_messages_sendMultiMedia req) {
            peer = req.peer;
        } else if (object instanceof TLMethod_messages_forwardMessages req) {
            peer = req.to_peer;
        } else if (object instanceof TLMethod_messages_sendInlineBotResult req) {
            peer = req.peer;
        } else if (object instanceof TLMethod_messages_sendPaidReaction req) {
            peer = req.peer;
        }

        if (object instanceof TLMethod_messages_sendReaction req) {
            peer = req.peer;
        } else if (object instanceof TLMethod_messages_sendVote req) {
            peer = req.peer;
        }

        return peer;
    }

    public static long getDialogIdFromReadReq(TLObject object) {
        long dialogId = 0L;

        if (object instanceof TLMethod_messages_readHistory req) {
            dialogId = getDialogId(req.peer);
        } else if (object instanceof TLMethod_messages_readEncryptedHistory req) {
            dialogId = DialogObject.makeEncryptedDialogId(req.peer.chat_id);
        } else if (object instanceof TLMethod_messages_readDiscussion req) {
            dialogId = getDialogId(req.peer);
        } else if (object instanceof TLMethod_messages_readMessageContents req) {
            dialogId = req.ayuDialogId;
        } else if (object instanceof TLMethod_messages_readSavedHistory req) {
            if (req.peer != null) {
                dialogId = getDialogId(req.peer);
            }
            if (dialogId == 0 && req.parent_peer != null) {
                dialogId = getDialogId(req.parent_peer);
            }
        } else if (object instanceof TLMethod_channels_readHistory req) {
            dialogId = getDialogId(req.channel);
        } else if (object instanceof TLMethod_channels_readMessageContents req) {
            dialogId = getDialogId(req.channel);
        } else if (object instanceof TLMethod_messages_markDialogUnread req) {
            if (req.peer instanceof TLGen_InputDialogPeer_inputDialogPeer) {
                dialogId = getDialogId(((TLGen_InputDialogPeer_inputDialogPeer) req.peer).peer);
            } else if (req.peer instanceof TLGen_InputDialogPeer_inputDialogPeerFolder) {
                // this thing has only folder_id
            }
        } else if (object instanceof TLMethod_messages_reportReadMetrics req) {
            dialogId = getDialogId(req.peer);
        } else if (object instanceof TLGen_InputFeedEvent event) {
            dialogId = getDialogId(event.peer);
        }

        return dialogId;
    }

    public static long getDialogIdFromTypingReq(TLObject object) {
        long dialogId = 0;
        if (object instanceof TLMethod_messages_setTyping req) {
            dialogId = getDialogId(req.peer);
        } else if (object instanceof TLMethod_messages_setEncryptedTyping req) {
            dialogId = DialogObject.makeEncryptedDialogId(req.peer.chat_id);
        }
        return dialogId;
    }

    public static boolean isOnlineRequest(long userId, TLObject object) {
        return
                isSendMessageRequest(object) ||
                        isReadMessageRequest(object) ||
                        isEditMessageRequest(object) ||
                        AyuGhostConfig.isMarkReadAfterAction(userId) && isSendReactionRequest(object) ||
                        AyuGhostConfig.isMarkReadAfterAction(userId) && isSendPollRequest(object) ||
                        object instanceof TLMethod_messages_createChat ||
                        object instanceof TLMethod_channels_createChannel ||
                        object instanceof TLMethod_messages_createForumTopic ||
                        object instanceof TLMethod_channels_leaveChannel ||
                        object instanceof TLMethod_messages_deleteTopicHistory ||
                        object instanceof TLMethod_messages_editForumTopic ||
                        object instanceof TLMethod_messages_updatePinnedMessage ||
                        object instanceof TLMethod_phone_requestCall ||
                        object instanceof TLMethod_phone_acceptCall ||
                        object instanceof TLMethod_phone_confirmCall ||
                        object instanceof TLMethod_stories_sendStory ||
                        object instanceof TLMethod_stories_sendReaction ||
                        object instanceof TLMethod_stories_readStories;
    }

    public static boolean isSetTypingRequest(TLObject object) {
        return object instanceof TLMethod_messages_setTyping ||
                object instanceof TLMethod_messages_setEncryptedTyping;
    }

    public static boolean isSendMessageRequest(TLObject object) {
        return
                object instanceof TLRPC.TL_messages_sendMessage ||
                        object instanceof TLRPC.TL_messages_sendMedia ||
                        object instanceof TLMethod_messages_sendMultiMedia ||
                        object instanceof TLMethod_messages_forwardMessages ||
                        object instanceof TLMethod_messages_sendInlineBotResult ||
                        object instanceof TLMethod_messages_sendEncrypted ||
                        object instanceof TLMethod_messages_sendEncryptedFile ||
                        object instanceof TLRPC.TL_messages_sendEncryptedMultiMedia ||
                        object instanceof TLMethod_messages_sendEncryptedService;
    }

    public static boolean isEditMessageRequest(TLObject object) {
        return object instanceof TLMethod_messages_editMessage;
    }

    public static boolean isSendReactionRequest(TLObject object) {
        return object instanceof TLMethod_messages_sendReaction ||
                object instanceof TLMethod_messages_sendPaidReaction;
    }

    public static boolean isSendPollRequest(TLObject object) {
        return object instanceof TLMethod_messages_sendVote;
    }

    public static boolean isReadMessageRequest(TLObject object) {
        return object instanceof TLMethod_messages_readHistory ||
                object instanceof TLMethod_messages_readEncryptedHistory ||
                object instanceof TLMethod_messages_readDiscussion ||
                object instanceof TLMethod_messages_readMessageContents ||
                object instanceof TLMethod_messages_readSavedHistory ||
                object instanceof TLMethod_channels_readHistory ||
                object instanceof TLMethod_channels_readMessageContents ||
                object instanceof TLMethod_messages_markDialogUnread;
    }

    public static boolean isReadReportRequest(TLObject object) {
        return object instanceof TLMethod_messages_reportReadMetrics ||
                object instanceof TLMethod_messages_reportMusicListen ||
                object instanceof TLMethod_feed_readFeed;
    }

    public static boolean isReadStoryRequest(TLObject object) {
        return object instanceof TLMethod_stories_readStories ||
                object instanceof TLMethod_stories_incrementStoryViews;
    }

    public static Integer getMessageId(TLObject object) {
        Integer messageId = null;
        if (object instanceof TLMethod_messages_sendReaction req) {
            messageId = req.msg_id;
        } else if (object instanceof TLMethod_messages_sendPaidReaction req) {
            messageId = req.msg_id;
        } else if (object instanceof TLMethod_messages_sendVote req) {
            messageId = req.msg_id;
        }

        return messageId;
    }

    public static long getThreadId(long dialogId) {
        var lastFragment = LaunchActivity.getSafeLastFragment();
        if (lastFragment instanceof ChatActivity chatActivity && chatActivity.getDialogId() == dialogId) {
            return chatActivity.getThreadId();
        }
        return 0;
    }

    public interface ProbeConsumer {
        void accept(TLGen_User user, int accountId);
    }

    public interface ReadCallback {
        void onResult(boolean success);
    }
}
