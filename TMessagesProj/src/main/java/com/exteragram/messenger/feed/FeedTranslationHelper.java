/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.feed;

import android.text.TextUtils;
import android.view.View;

import androidx.collection.LongSparseArray;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.translator.TranslatorUtils;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.TranslateController;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

public final class FeedTranslationHelper {

    public static final long FEED_DIALOG_ID = 0x1000000000000000L;

    private FeedTranslationHelper() {
    }

    public static boolean isFeedDialog(long dialogId) {
        return dialogId == FEED_DIALOG_ID;
    }

    public static long getDialogIdForMessage(MessageObject messageObject) {
        if (messageObject == null) {
            return 0;
        }
        return messageObject.searchType == ChatActivity.SEARCH_FEED ? FEED_DIALOG_ID : messageObject.getDialogId();
    }

    public static boolean isMessageTranslationSkipped(
            TranslateController translateController,
            MessageObject messageObject,
            long translateDialogId
    ) {
        if (!isFeedDialog(translateDialogId) || translateController == null || messageObject == null || messageObject.messageOwner == null) {
            return false;
        }
        final String originalLanguage = messageObject.messageOwner.originalLanguage;
        if (TextUtils.isEmpty(originalLanguage) || TranslateController.UNKNOWN_LANGUAGE.equals(originalLanguage)) {
            return false;
        }
        final String toLanguage = translateController.getDialogTranslateTo(translateDialogId);
        if (TextUtils.equals(TranslatorUtils.primaryLanguageOf(originalLanguage), TranslatorUtils.primaryLanguageOf(toLanguage))) {
            return true;
        }
        return TextUtils.equals(
                TranslatorUtils.primaryLanguageOf(toLanguage),
                TranslatorUtils.primaryLanguageOf(TranslatorUtils.getResolvedTargetLanguageCode())
        ) && TranslatorUtils.isRestrictedLanguage(originalLanguage);
    }

    public static void checkVisibleFeedTranslations(
            RecyclerListView chatListView,
            int messagesStartRow,
            ArrayList<MessageObject> messages,
            LongSparseArray<MessageObject.GroupedMessages> groupedMessagesMap,
            TranslateController translateController
    ) {
        if (chatListView == null || messages == null || messages.isEmpty() || translateController == null) {
            return;
        }
        int minIndex = Integer.MAX_VALUE;
        int maxIndex = Integer.MIN_VALUE;
        for (int i = 0; i < chatListView.getChildCount(); ++i) {
            View child = chatListView.getChildAt(i);
            if (child instanceof ChatMessageCell) {
                int adapterPos = chatListView.getChildAdapterPosition(child);
                if (adapterPos == RecyclerView.NO_POSITION) {
                    continue;
                }
                int index = adapterPos - messagesStartRow;
                if (index >= 0 && index < messages.size()) {
                    minIndex = Math.min(minIndex, index);
                    maxIndex = Math.max(maxIndex, index);
                }
            }
        }
        if (minIndex > maxIndex) {
            return;
        }
        int onScreenStart = Math.max(0, minIndex - 7);
        int onScreenEnd = Math.min(messages.size() - 1, maxIndex + 7);
        ArrayList<Long> groupsChecked = new ArrayList<>();
        for (int pass = 0; pass < 2; ++pass) {
            boolean onScreen = pass == 0;
            int start = onScreen ? onScreenStart : 0;
            int end = onScreen ? onScreenEnd : messages.size() - 1;
            for (int i = start; i <= end; ++i) {
                if (!onScreen && i >= onScreenStart && i <= onScreenEnd) {
                    continue;
                }
                MessageObject messageObject = messages.get(i);
                if (messageObject == null) {
                    continue;
                }
                MessageObject.GroupedMessages group = groupedMessagesMap != null ? groupedMessagesMap.get(messageObject.getGroupId()) : null;
                if (group != null) {
                    if (!groupsChecked.contains(group.groupId)) {
                        for (int j = 0; j < group.messages.size(); ++j) {
                            MessageObject groupMessage = group.messages.get(j);
                            if (groupMessage != null) {
                                translateController.checkTranslation(groupMessage, onScreen);
                            }
                        }
                        groupsChecked.add(group.groupId);
                    }
                } else {
                    translateController.checkTranslation(messageObject, onScreen);
                }
            }
        }
    }
}
