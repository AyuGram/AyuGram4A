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

package com.radolyn.ayugram.controllers.messages;

import com.radolyn.ayugram.controllers.AyuMessagesController;

public class MessageDeleteWrapper {

    private final AyuMessagesController controller;
    private final DeletedMessageService deletedMessageService;
    private boolean deletedSmth = false;

    public MessageDeleteWrapper(AyuMessagesController controller, DeletedMessageService deletedMessageService) {
        this.controller = controller;
        this.deletedMessageService = deletedMessageService;
    }

    public MessageDeleteWrapper deleteMessage(long dialogId, int messageId) {
        deletedSmth |= deletedMessageService.deleteMessage(dialogId, messageId);
        return this;
    }

    public void commit() {
        if (deletedSmth) {
            controller.getDeletedDialogServiceInternal().reloadLastMessages();
        }
    }
}
