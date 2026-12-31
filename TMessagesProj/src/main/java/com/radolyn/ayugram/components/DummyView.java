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

package com.radolyn.ayugram.components;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;

import org.telegram.messenger.MessageObject;

@SuppressLint("ViewConstructor")
public class DummyView extends View {
    private MessageObject messageObject;

    public DummyView(Context context) {
        super(context);

        // 1px minimum height so chatLayoutManager.findFirstVisibleItemPosition() sees this view
        setMinimumHeight(1);
    }

    public MessageObject getMessageObject() {
        return messageObject;
    }

    public void setMessageObject(MessageObject messageObject) {
        this.messageObject = messageObject;
    }
}
