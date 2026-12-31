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

package com.radolyn.ayugram.utils.remote;

import com.exteragram.messenger.utils.chats.ChatUtils;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.concurrent.atomic.AtomicBoolean;

public class RemoteTelegram implements RemoteFetcher {
    private static final long CHANNEL_ID = -2227431611L;
    private static final long CHANNEL_ID_AYU = -2180718299L;
    private static final long REQUEST_TIMEOUT = 20_000L;

    public static void getMessages(long channelId, String username, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback) {
        getMessages(UserConfig.selectedAccount, channelId, username, callback);
    }

    private static void getMessages(int accountId, long channelId, String username, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback) {
        AtomicBoolean completed = new AtomicBoolean(false);
        AndroidUtilities.runOnUIThread(() -> deliverOnce(completed, callback, null, createError(408, "REQUEST_TIMEOUT")), REQUEST_TIMEOUT);
        try {
            AccountInstance accountInstance = AccountInstance.getInstance(accountId);
            long expectedChannelId = channelId < 0 ? -channelId : channelId;
            TLMethod_messages_getHistory req = new TLMethod_messages_getHistory();
            req.peer = accountInstance.getMessagesController().getInputPeer(channelId);
            req.offset_id = 0;
            req.limit = 50;

            Runnable sendReq = () -> {
                if (completed.get()) {
                    return;
                }
                try {
                    accountInstance.getConnectionsManager().sendRequest(req, (resp, error) -> {
                        if (error != null) {
                            deliverOnce(completed, callback, null, error);
                        } else if (!(resp instanceof TLGen_messages_Messages)) {
                            deliverOnce(completed, callback, null, createError(500, "REMOTE_FETCH_FAILED"));
                        } else {
                            deliverOnce(completed, callback, (TLGen_messages_Messages) resp, null);
                        }
                    });
                } catch (Exception e) {
                    FileLog.e("Failed to send remote Telegram history request", e);
                    deliverOnce(completed, callback, null, createError(500, "REMOTE_FETCH_FAILED"));
                }
            };

            if (req.peer.access_hash != 0L) {
                AndroidUtilities.runOnUIThread(sendReq);
            } else {
                ChatUtils.getInstance(accountId).resolveChannel(username, arg -> {
                    if (completed.get()) {
                        return;
                    }
                    if (arg == null || arg.id != expectedChannelId) {
                        deliverOnce(completed, callback, null, createError(400, "CHANNEL_RESOLVE_FAILED"));
                        return;
                    }
                    TLGen_InputPeer_inputPeerChannel peer = new TLGen_InputPeer_inputPeerChannel();
                    peer.channel_id = arg.id;
                    peer.access_hash = arg.access_hash;
                    req.peer = peer;
                    AndroidUtilities.runOnUIThread(sendReq);
                });
            }
        } catch (Exception e) {
            FileLog.e("Failed to fetch remote Telegram messages", e);
            deliverOnce(completed, callback, null, createError(500, "REMOTE_FETCH_FAILED"));
        }
    }

    private static void deliverOnce(AtomicBoolean completed, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback,
                                    TLGen_messages_Messages result, TLRPC.TL_error error) {
        if (!completed.compareAndSet(false, true)) {
            return;
        }
        callback.run(result, error);
    }

    private static TLRPC.TL_error createError(int code, String text) {
        TLRPC.TL_error error = new TLRPC.TL_error();
        error.code = code;
        error.text = text;
        return error;
    }

    @Override
    public void fetch(Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback) {
        final int accountId = UserConfig.selectedAccount;
        var inner = new Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error>() {
            private int count = 0;
            private boolean completed = false;
            private final TLGen_messages_Messages result = new TLGen_messages_Messages_messages();

            @Override
            public void run(TLGen_messages_Messages result, TLRPC.TL_error error) {
                TLGen_messages_Messages completedResult = null;
                TLRPC.TL_error completedError = null;
                synchronized (this) {
                    if (completed) {
                        return;
                    }
                    try {
                        if (error != null || result == null) {
                            completed = true;
                            completedError = error != null ? error : createError(500, "REMOTE_FETCH_FAILED");
                        } else {
                            this.result.messages.addAll(result.messages);
                            count++;
                            if (count == 2) {
                                completed = true;
                                completedResult = this.result;
                            }
                        }
                    } catch (Exception e) {
                        FileLog.e("Failed to aggregate remote Telegram messages", e);
                        completed = true;
                        completedError = createError(500, "REMOTE_FETCH_FAILED");
                    }
                }

                if (completedResult == null && completedError == null) {
                    return;
                }
                callback.run(completedResult, completedError);
            }
        };

        getMessages(accountId, CHANNEL_ID, "XS6GEcz5ZXMu82UvXQc", inner);
        getMessages(accountId, CHANNEL_ID_AYU, "UFhsu4hOFEufes73fkEeuw", inner);
    }
}
