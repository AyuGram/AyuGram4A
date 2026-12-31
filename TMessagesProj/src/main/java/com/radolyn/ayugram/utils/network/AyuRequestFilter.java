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

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuGhostExclusions;
import com.radolyn.ayugram.controllers.AyuGhostController;
import com.radolyn.ayugram.utils.AyuWorker;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLEnumObject;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;

import java.util.function.ToIntFunction;

public final class AyuRequestFilter {

    public enum Action {SEND, DROP, DROP_AND_COMPLETE}

    public static final class Decision {
        public final Action action;
        public final TLMethod<?> request;
        public final TLObject localResponse;

        Decision(Action action, TLMethod<?> request, TLObject localResponse) {
            this.action = action;
            this.request = request;
            this.localResponse = localResponse;
        }
    }

    public static final class Result {
        public final TLMethod<?> request;
        public final RequestDelegate onComplete;

        Result(TLMethod<?> request, RequestDelegate onComplete) {
            this.request = request;
            this.onComplete = onComplete;
        }
    }

    private AyuRequestFilter() {
    }

    public static Decision decide(
            TLMethod<?> request,
            boolean sendUploadProgress,
            boolean sendOnlinePackets,
            boolean sendReadMessagePackets,
            boolean sendReadStoryPackets,
            boolean disableAds,
            int currentTime,
            ToIntFunction<TLObject> typingException,
            ToIntFunction<TLObject> readException
    ) {
        if (AyuRequestUtils.isSetTypingRequest(request)) {
            int exception = typingException.applyAsInt(request);
            boolean drop = sendUploadProgress
                    ? exception == AyuGhostExclusions.TYPING_SEND_NEVER
                    : exception != AyuGhostExclusions.TYPING_SEND_ALWAYS;
            return drop ? dropAndComplete(null) : send(request);
        }

        if (!sendOnlinePackets && request instanceof TLMethod_account_updateStatus) {
            var offline = new TLMethod_account_updateStatus();
            offline.offline = true;
            return send(offline);
        }

        if (AyuRequestUtils.isReadMessageRequest(request)) {
            if (!isReadBlocked(request, sendReadMessagePackets, readException)) {
                return send(request);
            }
            boolean callersNeedCompletion = request instanceof TLMethod_messages_markDialogUnread || request instanceof TLMethod_channels_readMessageContents;
            return callersNeedCompletion ? dropAndComplete(null) : new Decision(Action.DROP, null, null);
        }

        if (AyuRequestUtils.isReadReportRequest(request)) {
            return isReadBlocked(request, sendReadMessagePackets, readException) ? dropAndComplete(null) : send(request);
        }

        if (request instanceof TLMethod_messages_reportFeedEvents report) {
            // one batch mixes channels
            var allowed = new TLMethod_messages_reportFeedEvents();
            for (var event : report.events) {
                if (!isReadBlocked(event, sendReadMessagePackets, readException)) {
                    allowed.events.add(event);
                }
            }
            if (allowed.events.size() == report.events.size()) {
                return send(request);
            }
            // the outbox retries a batch until it is accepted
            return allowed.events.isEmpty() ? dropAndComplete(new TLEnumObject<>(TLGen_Bool.boolTrue)) : send(allowed);
        }

        if (!sendReadStoryPackets && AyuRequestUtils.isReadStoryRequest(request)) {
            return new Decision(Action.DROP, null, null);
        }

        if (disableAds && request instanceof TLMethod_help_getPromoData) {
            var empty = new TLGen_help_PromoData_promoDataEmpty();
            empty.expires = currentTime + 60 * 60 * 24 * 365;
            return dropAndComplete(empty);
        }

        return send(request);
    }

    private static boolean isReadBlocked(TLObject object, boolean sendReadMessagePackets, ToIntFunction<TLObject> readException) {
        int exception = readException.applyAsInt(object);
        return sendReadMessagePackets
                ? exception == AyuGhostExclusions.READ_SEND_NEVER
                : exception != AyuGhostExclusions.READ_SEND_ALWAYS;
    }

    private static Decision send(TLMethod<?> request) {
        return new Decision(Action.SEND, request, null);
    }

    private static Decision dropAndComplete(TLObject localResponse) {
        return new Decision(Action.DROP_AND_COMPLETE, null, localResponse);
    }

    public static Result filter(int account, TLMethod<?> request, RequestDelegate onComplete) {
        if (request instanceof TLRPCWrappedBypass bypass) {
            return new Result(bypass.getWrappedObject(), onComplete);
        }

        var ghost = AyuGhostController.getInstance(account);
        var connectionsManager = ConnectionsManager.getInstance(account);
        var decision = decide(
                request,
                ghost.isSendUploadProgress(),
                ghost.isSendOnlinePackets(),
                ghost.isSendReadMessagePackets(),
                ghost.isSendReadStoryPackets(),
                AyuConfig.getDisableAds(),
                connectionsManager.getCurrentTime(),
                AyuGhostExclusions::getTypingException,
                AyuGhostExclusions::getReadException
        );

        if (decision.action == Action.DROP) {
            return null;
        }
        if (decision.action == Action.DROP_AND_COMPLETE) {
            if (onComplete != null) {
                Utilities.stageQueue.postRunnable(() -> onComplete.run(decision.localResponse, null));
            }
            return null;
        }

        var toSend = decision.request;
        var completion = onComplete;

        if (!ghost.isSendReadMessagePackets() && ghost.isMarkReadAfterAction()) {
            completion = markReadAfterAction(account, toSend, completion);
        }

        long userId = UserConfig.getInstance(account).getClientUserId();
        if (ghost.isSendOfflinePacketAfterOnline() && AyuRequestUtils.isOnlineRequest(userId, toSend)) {
            var original = completion;
            completion = (response, error) -> {
                if (original != null) {
                    original.run(response, error);
                }
                AyuWorker.setOnline(account, true);
            };
        }

        return new Result(toSend, completion);
    }

    private static RequestDelegate markReadAfterAction(int account, TLMethod<?> request, RequestDelegate onComplete) {
        var peer = AyuRequestUtils.extractPeer(request);
        if (peer == null || !(AyuRequestUtils.isSendMessageRequest(request) || AyuRequestUtils.isSendReactionRequest(request) || AyuRequestUtils.isSendPollRequest(request))) {
            return onComplete;
        }

        var dialogId = AyuRequestUtils.getDialogId(peer);
        var messageId = AyuRequestUtils.getMessageId(request);
        var threadId = AyuRequestUtils.getThreadId(dialogId);

        return (response, error) -> {
            if (onComplete != null) {
                onComplete.run(response, error);
            }
            if (error != null) {
                return;
            }

            if (DialogObject.isEncryptedDialog(dialogId)) {
                var maxDate = Integer.MAX_VALUE;
                var dialog = MessagesController.getInstance(account).getDialog(dialogId);
                if (dialog != null && dialog.last_message_date != 0) {
                    maxDate = dialog.last_message_date;
                }
                AyuRequestUtils.markReadOnServer(account, dialogId, messageId, maxDate, threadId);
            } else if (messageId == null) {
                MessagesStorage.getInstance(account).getDialogMaxMessageId(dialogId, maxId -> {
                    AyuRequestUtils.markReadOnServer(account, dialogId, maxId, 0, threadId, true);
                });
            } else {
                AyuRequestUtils.markReadOnServer(account, dialogId, messageId, 0, threadId, true);
            }
        };
    }
}
