/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu;

import android.content.SharedPreferences;
import android.text.TextUtils;
import android.text.style.URLSpan;
import android.view.View;

import androidx.annotation.Nullable;

import com.exteragram.messenger.feed.FeedMessageUtils;
import com.exteragram.messenger.translator.TranslatorUtils;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.TranslateController;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.TranslateAlert2;

import java.util.ArrayList;

public final class MessageMenuTranslation {
    private boolean cancelled;

    public void cancel() {
        cancelled = true;
    }

    public void bind(ChatActivity chat, View cell, View source, MessageObject message,
                     MessageObject.GroupedMessages groupedMessages, @Nullable MessageObject menuTarget, boolean noforwardsOrPaidMedia,
                     Utilities.CallbackVoidReturn<Boolean> isCurrent, Utilities.Callback<TranslateAlert2> onShown,
                     @Nullable Runnable onContentChanged) {
        if (menuTarget == null) {
            cell.setVisibility(View.GONE);
            return;
        }
        final int currentAccount = chat.getCurrentAccount();
        final TLGen_Chat currentChat = chat.getCurrentChat();
        final boolean translateEnabled = chat.getMessagesController().getTranslateController().isContextTranslateEnabled();
        final String toLang = TranslateAlert2.getToLanguage();
        final int[] messageIdToTranslate = new int[] { message.getId() };
        final CharSequence messageText = message.getMessageTextToTranslate(groupedMessages, messageIdToTranslate);
        Utilities.CallbackReturn<URLSpan, Boolean> onLinkPress = (link) -> {
            final ChatMessageCell sourceCell = source instanceof ChatMessageCell bound && bound.getMessageObject() == message ? bound : null;
            chat.didPressMessageUrl(link, false, menuTarget, sourceCell);
            return true;
        };
        final TLRPC.Message owner = menuTarget.messageOwner;
        final boolean allowPublicTranslation = currentChat != null && (currentChat.has_link || ChatObject.isPublic(currentChat))
                || owner != null && owner.fwd_from != null;
        final boolean translateTextOnly = menuTarget.isPoll() || menuTarget.isVoiceTranscriptionOpen()
                || menuTarget.isSponsored() || menuTarget.scheduled || chat.getChatMode() == ChatActivity.MODE_QUICK_REPLIES;
        final TLGen_InputPeer inputPeer = translateTextOnly ? null : FeedMessageUtils.getInputPeerForMessageRequest(
                chat.getMessagesController(), chat.getDialogId(), chat.isFeedSearch(), message);
        final TLGen_RichMessage article = owner != null && menuTarget.type == MessageObject.TYPE_ARTICLE ? owner.rich_message : null;
        final TLRPC.Message languageOwner = resolveLanguageOwner(owner, groupedMessages, messageIdToTranslate[0]);
        final String originalLanguage = languageOwner == null ? null : languageOwner.originalLanguage;
        final boolean fallback = article == null && originalLanguage == null && !LanguageDetector.hasSupport();
        final Utilities.Callback2<String, Boolean> bindTranslation = (fromLang, async) -> {
            final boolean visible;
            if (article != null) {
                visible = true;
            } else if (fallback) {
                visible = translateEnabled;
            } else if (fromLang == null) {
                visible = false;
            } else {
                final boolean sameLanguage = !TranslateController.UNKNOWN_LANGUAGE.equals(fromLang)
                        && TextUtils.equals(TranslatorUtils.primaryLanguageOf(fromLang), TranslatorUtils.primaryLanguageOf(toLang));
                final boolean publicTranslation = allowPublicTranslation && ("uk".equals(fromLang) || "ru".equals(fromLang));
                visible = !sameLanguage && (publicTranslation || translateEnabled && !TranslatorUtils.isRestrictedLanguage(fromLang));
            }
            cell.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (!visible) {
                return;
            }
            cell.setOnClickListener(e -> {
                if (!isCurrent.run() || cancelled || chat.getParentActivity() == null) {
                    return;
                }
                final TranslateAlert2 alert;
                if (article != null) {
                    alert = TranslateAlert2.showAlert(chat.getParentActivity(), chat, currentAccount, inputPeer, messageIdToTranslate[0],
                            fromLang, toLang, article, noforwardsOrPaidMedia, onLinkPress, null);
                } else {
                    final ArrayList<TLRPC.MessageEntity> entities = !fallback && menuTarget.messageOwner != null ? menuTarget.messageOwner.entities : null;
                    alert = TranslateAlert2.showAlert(chat.getParentActivity(), chat, currentAccount, inputPeer, messageIdToTranslate[0],
                            menuTarget.summarized, fromLang, toLang, messageText, entities, noforwardsOrPaidMedia, onLinkPress, null);
                }
                onShown.run(alert);

                final SharedPreferences preferences = MessagesController.getNotificationsSettings(currentAccount);
                final String key = "dialog_show_translate_count" + chat.getDialogId();
                final int hintCount = preferences.getInt(key, 5);
                if (hintCount > 0) {
                    preferences.edit().putInt(key, hintCount - 1).apply();
                    chat.updateTopPanel(true);
                }
            });
            if (async) {
                cell.animate().cancel();
                cell.setAlpha(0f);
                cell.animate()
                        .alpha(cell.isEnabled() ? 1f : 0.5f)
                        .setDuration(150)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT)
                        .start();
                if (onContentChanged != null) {
                    onContentChanged.run();
                }
            }
        };
        if (article != null || originalLanguage != null) {
            bindTranslation.run(originalLanguage, false);
        } else if (fallback) {
            bindTranslation.run(TranslateController.UNKNOWN_LANGUAGE, false);
        } else {
            cell.setVisibility(View.GONE);
            if (!TextUtils.isEmpty(messageText) && (translateEnabled || allowPublicTranslation)) {
                LanguageDetector.detectLanguage(messageText.toString(), lang -> {
                    if (!cancelled) {
                        if (languageOwner != null && languageOwner.id == messageIdToTranslate[0] && !TextUtils.isEmpty(lang)) {
                            languageOwner.originalLanguage = lang;
                        }
                        bindTranslation.run(lang, true);
                    }
                }, FileLog::e);
            }
        }
    }

    @Nullable
    private static TLRPC.Message resolveLanguageOwner(
            @Nullable TLRPC.Message owner,
            @Nullable MessageObject.GroupedMessages groupedMessages,
            int targetMessageId
    ) {
        if (owner != null && owner.id == targetMessageId) {
            return owner;
        }
        if (groupedMessages != null) {
            for (int i = 0, count = groupedMessages.messages.size(); i < count; i++) {
                final MessageObject item = groupedMessages.messages.get(i);
                if (item != null && item.getId() == targetMessageId && item.messageOwner != null) {
                    return item.messageOwner;
                }
            }
        }
        return owner;
    }
}
