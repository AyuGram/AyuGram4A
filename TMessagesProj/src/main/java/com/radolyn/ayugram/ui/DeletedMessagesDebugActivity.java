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

package com.radolyn.ayugram.ui;

import com.exteragram.messenger.messageexport.debug.MessageExportCase;
import com.exteragram.messenger.messageexport.debug.MessageExportDebugData;
import com.exteragram.messenger.messageexport.model.MessageExportChatContext;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.ArrayList;

/** Every kind of message as a deleted one, on the real screen: a numbered label, then the message with a header and one that follows it. */
public final class DeletedMessagesDebugActivity extends AyuMessageHistory {

    private static final String[] TITLES = {"Private chat", "Group", "Channel", "Bot", "My messages in a group", "All chats (feed)"};
    private static final MessageExportCase.Place[] PLACES = {
            MessageExportCase.Place.PRIVATE_IN, MessageExportCase.Place.SUPERGROUP_IN, MessageExportCase.Place.CHANNEL,
            MessageExportCase.Place.BOT_IN, MessageExportCase.Place.SUPERGROUP_OUT
    };

    private final MessageExportDebugData data;
    private final MessageExportCase.Place place; // null: the feed, places go in turn

    private DeletedMessagesDebugActivity(MessageExportDebugData data) {
        super();
        this.data = data;
        place = null;
    }

    private DeletedMessagesDebugActivity(MessageExportDebugData data, MessageExportCase.Place place, MessageExportChatContext context) {
        super(null, context.chat, context.user, null, 0, null);
        this.data = data;
        this.place = place;
    }

    public static void choose(BaseFragment fragment) {
        fragment.showDialog(new AlertDialog.Builder(fragment.getContext(), fragment.getResourceProvider())
                .setTitle("Deleted messages gallery")
                .setItems(TITLES, (dialog, which) -> fragment.presentFragment(create(which)))
                .create());
    }

    public static AyuMessageHistory create(int which) {
        MessageExportDebugData data = new MessageExportDebugData(UserConfig.selectedAccount);
        if (which >= PLACES.length) {
            return new DeletedMessagesDebugActivity(data);
        }
        MessageExportCase.Place place = PLACES[which];
        return new DeletedMessagesDebugActivity(data, place, data.createContext(MessageExportCase.createSample(place, MessageExportCase.Content.TEXT_SHORT, MessageExportCase.Header.NONE, 0, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.NONE, 1)));
    }

    @Override
    protected ArrayList<DebugGroup> createDebugGroups() {
        ArrayList<DebugGroup> groups = new ArrayList<>();
        for (MessageExportCase.Content content : MessageExportCase.Content.values()) {
            if (!content.isService()) {
                add(groups, content, MessageExportCase.Header.NONE, 0, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.NONE);
            }
        }
        for (MessageExportCase.Header header : MessageExportCase.Header.values()) {
            if (header != MessageExportCase.Header.NONE) {
                add(groups, MessageExportCase.Content.TEXT_SHORT, header, 0, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.NONE);
            }
        }
        MessageExportCase.Content[] contents = {
                MessageExportCase.Content.TEXT_SHORT, MessageExportCase.Content.PHOTO_WIDE, MessageExportCase.Content.PHOTO_WIDE_CAPTION, MessageExportCase.Content.VOICE,
                MessageExportCase.Content.FILE_SHORT, MessageExportCase.Content.STICKER, MessageExportCase.Content.ROUND
        };
        for (MessageExportCase.Content content : contents) {
            add(groups, content, MessageExportCase.Header.NONE, 2, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.NONE);
            add(groups, content, MessageExportCase.Header.REPLY, 0, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.NONE);
            add(groups, content, MessageExportCase.Header.NONE, 0, MessageExportCase.Keyboard.GRID, MessageExportCase.Footer.NONE);
            add(groups, content, MessageExportCase.Header.NONE, 0, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.EDITED);
            add(groups, content, MessageExportCase.Header.NONE, 0, MessageExportCase.Keyboard.NONE, MessageExportCase.Footer.VIEWS);
        }
        return groups;
    }

    private void add(ArrayList<DebugGroup> groups, MessageExportCase.Content content, MessageExportCase.Header header, int reactions, MessageExportCase.Keyboard keyboard, MessageExportCase.Footer footer) {
        int number = groups.size() + 1;
        MessageExportCase.Place where = place != null ? place : PLACES[groups.size() % 4];
        MessageExportCase sample = MessageExportCase.createSample(where, content, header, reactions, keyboard, footer, number);
        String label = number + " · " + content
                + (header != MessageExportCase.Header.NONE ? " + " + header : "")
                + (reactions != 0 ? " + REACTIONS" : "")
                + (keyboard != MessageExportCase.Keyboard.NONE ? " + BUTTONS" : "")
                + (footer != MessageExportCase.Footer.NONE ? " + " + footer : "");
        ArrayList<MessageObject> messages = new ArrayList<>(data.createMessages(sample));
        if (content.count() == 1) {
            messages.addAll(data.createMessages(sample));
        }
        groups.add(new DebugGroup(label, messages));
    }
}
