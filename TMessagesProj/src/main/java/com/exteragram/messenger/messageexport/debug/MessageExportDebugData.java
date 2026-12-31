/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.debug;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import com.exteragram.messenger.messageexport.model.MessageExportChatContext;

import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.tlgen.*;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Random;

public final class MessageExportDebugData {

    private static final long USER_ID = 1_090_000_000_000L;
    private static final long CHAT_ID = 1_091_000_000_000L;

    private static final long SELF = USER_ID + 99;
    private static final long ALICE = USER_ID + 1;
    private static final long BOT = USER_ID + 2;
    private static final long MEMBER = USER_ID + 3;
    private static final long GIFTED = USER_ID + 4;
    private static final long GIFT_EMOJI = 5330328892811018097L;
    private static final long PATTERN_EMOJI = 5359441070201513074L;
    private static final long LONG_NAME = 100;

    private static final long GROUP = CHAT_ID + 1;
    private static final long SUPERGROUP = CHAT_ID + 2;
    private static final long PUBLIC = CHAT_ID + 3;
    private static final long CHANNEL = CHAT_ID + 4;
    private static final long CHANNEL_SIGNED = CHAT_ID + 5;
    private static final long CHANNEL_PUBLIC = CHAT_ID + 6;
    private static final long DISCUSSION = CHAT_ID + 7;
    private static final long FORUM = CHAT_ID + 8;

    private static final int DATE = 1_790_000_000;

    private static final String[] WORDS = {
            "Сегодня", "утро", "дом", "лето", "тоже", "погода", "встреча", "город", "вечером", "обычный", "и", "в", "а", "расписание", "на", "проверка",
            "например", "первый", "следующий", "строка", "несколько", "message", "export", "a", "width", "bubble", "the", "keyboard", "of", "screenshot"
    };
    private static final String[] REACTIONS = {"👍", "❤", "🔥", "🥰", "👏", "😁", "🤔", "🤯", "😱", "🤬", "😢", "🎉", "🤩", "🤮"};
    private static final String RTL = "هذه رسالة طويلة بما يكفي لتشغل أكثر من سطر واحد داخل فقاعة المحادثة";

    private final int account;
    private final long selfId;
    private int nextId = 1000;
    private String dummyPath;

    public MessageExportDebugData(int account) {
        this.account = account;
        ensureSelf(account);
        selfId = UserConfig.getInstance(account).getClientUserId();
        for (long shift = 0; shift <= LONG_NAME; shift += LONG_NAME) {
            putUser(ALICE + shift, shift == 0 ? "Ann" : "Bartholomew Maximilian", shift == 0 ? null : "Featherstonehaugh-Cholmondeley the Third", false);
            putUser(BOT + shift, shift == 0 ? "Bot" : "Очень Полезный Робот Для Проверки Ширины", null, true);
            putUser(MEMBER + shift, shift == 0 ? "Иван" : "Достопримечательность | Example Partners Longname", null, false);
            String suffix = shift == 0 ? "" : " — самый длинный заголовок, который не помещается в пузырь";
            putGroup(GROUP + shift, "Group" + suffix);
            putChannel(SUPERGROUP + shift, "Supergroup" + suffix, true, null);
            putChannel(PUBLIC + shift, "Public" + suffix, true, "exportpublic");
            putChannel(CHANNEL + shift, "Channel" + suffix, false, null);
            TLGen_Chat_channel signed = putChannel(CHANNEL_SIGNED + shift, "Signed" + suffix, false, null);
            signed.signatures = signed.signature_profiles = true;
            putChannel(CHANNEL_PUBLIC + shift, "Public channel" + suffix, false, "exportchannel").has_link = true;
            putChannel(DISCUSSION + shift, "Discussion" + suffix, true, null).has_link = true;
            putChannel(FORUM + shift, "Forum" + suffix, true, null).forum = true;
        }
        putGifted();
    }

    private void putGifted() {
        TLGen_User_user user = new TLGen_User_user();
        user.id = GIFTED;
        user.access_hash = 1;
        user.first_name = "Коллекционер";
        user.flags |= 1 | 2;
        user.status = new TLGen_UserStatus_userStatusRecently();
        TLRPC.TL_peerColorCollectible color = new TLRPC.TL_peerColorCollectible();
        color.collectible_id = 1;
        color.gift_emoji_id = GIFT_EMOJI;
        color.background_emoji_id = PATTERN_EMOJI;
        color.accent_color = 0x5A5A5A;
        color.colors = new ArrayList<>();
        color.colors.add(0x5A5A5A);
        color.colors.add(0xC0C0C0);
        user.color = color;
        MessagesController.getInstance(account).putUser(user, false);
    }

    private static void ensureSelf(int account) {
        final UserConfig userConfig = UserConfig.getInstance(account);
        if (userConfig.isClientActivated()) {
            return;
        }
        final TLGen_User_user user = new TLGen_User_user();
        user.id = SELF;
        user.access_hash = 1;
        user.first_name = "Debug";
        user.last_name = "Self";
        user.flags |= 1 | 2 | 4;
        user.status = new TLGen_UserStatus_userStatusOnline();
        user.status.expires = Integer.MAX_VALUE;
        userConfig.setCurrentUser(user);
    }

    static void restoreSelf(int account) {
        final UserConfig userConfig = UserConfig.getInstance(account);
        if (userConfig.getClientUserId() == SELF) {
            userConfig.clearConfig();
        }
    }

    private void putUser(long id, String firstName, String lastName, boolean bot) {
        TLGen_User_user user = new TLGen_User_user();
        user.id = id;
        user.access_hash = 1;
        user.first_name = firstName;
        user.last_name = lastName;
        user.bot = bot;
        user.flags |= 1 | 2 | (lastName != null ? 4 : 0);
        user.status = new TLGen_UserStatus_userStatusRecently();
        MessagesController.getInstance(account).putUser(user, false);
    }

    private void putGroup(long id, String title) {
        TLGen_Chat_chat chat = new TLGen_Chat_chat();
        chat.id = id;
        chat.title = title;
        chat.photo = new TLRPC.TL_chatPhotoEmpty();
        chat.default_banned_rights = new TLRPC.TL_chatBannedRights();
        MessagesController.getInstance(account).putChat(chat, false);
    }

    private TLGen_Chat_channel putChannel(long id, String title, boolean megagroup, String username) {
        TLGen_Chat_channel chat = new TLGen_Chat_channel();
        chat.id = id;
        chat.access_hash = 1;
        chat.title = title;
        chat.username = username;
        chat.megagroup = megagroup;
        chat.broadcast = !megagroup;
        chat.photo = new TLRPC.TL_chatPhotoEmpty();
        chat.default_banned_rights = new TLRPC.TL_chatBannedRights();
        MessagesController.getInstance(account).putChat(chat, false);
        return chat;
    }

    private static long shift(MessageExportCase c) {
        return c.author == MessageExportCase.Author.LONG ? LONG_NAME : 0;
    }

    private long chatId(MessageExportCase c) {
        long id = switch (c.place) {
            case GROUP_IN, GROUP_OUT -> GROUP;
            case SUPERGROUP_IN, SUPERGROUP_OUT, THREAD_ROOT, SEND_AS, ANONYMOUS -> SUPERGROUP;
            case PUBLIC_IN -> PUBLIC;
            case CHANNEL -> CHANNEL;
            case CHANNEL_SIGNED -> CHANNEL_SIGNED;
            case CHANNEL_PUBLIC -> CHANNEL_PUBLIC;
            case COMMENTS_ROOT, COMMENTS_REPLY -> DISCUSSION;
            case FORUM -> FORUM;
            default -> 0;
        };
        return id == 0 ? 0 : id + shift(c);
    }

    private long userId(MessageExportCase c) {
        return switch (c.place) {
            case PRIVATE_IN, PRIVATE_OUT -> ALICE + shift(c);
            case BOT_IN -> BOT + shift(c);
            case SAVED, SAVED_FORWARD -> selfId;
            default -> 0;
        };
    }

    public MessageExportChatContext createContext(MessageExportCase c) {
        MessagesController controller = MessagesController.getInstance(account);
        long chatId = chatId(c);
        TLGen_Chat chat = chatId != 0 ? controller.getChat(chatId) : null;
        TLGen_User user = chat == null ? controller.getUser(userId(c)) : null;
        if (user == null && chat == null) {
            user = UserConfig.getInstance(account).getCurrentUser();
            if (user != null) {
                user.self = true;
            }
        }
        boolean thread = c.place.isThreadRoot() || c.place == MessageExportCase.Place.COMMENTS_REPLY;
        boolean topic = c.place == MessageExportCase.Place.FORUM;
        long linkedChatId = c.place == MessageExportCase.Place.CHANNEL_PUBLIC ? DISCUSSION + shift(c) : 0;
        return new MessageExportChatContext(account, chat, user, null, thread, topic ? 1 : 0, topic, false, linkedChatId, false);
    }

    public ArrayList<MessageObject> createMessages(MessageExportCase c) {
        Random random = new Random(c.seed);
        int count = c.content.count();
        long groupId = count > 1 ? 1 + c.seed : 0;
        ArrayList<MessageObject> messages = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            TLRPC.Message message = createMessage(c);
            if (c.content.isService()) {
                fillService(message, c);
                messages.add(new MessageObject(account, message, createTextReply(c, random), true, true));
                continue;
            }
            fillContent(message, c, i, random);
            if (groupId != 0) {
                message.grouped_id = groupId;
                message.flags |= 131072;
            }
            MessageObject reply = applyHeader(message, c, random);
            boolean last = i == count - 1;
            if (last) {
                applyReactions(message, c, random);
                applyKeyboard(message, c);
                applyComments(message, c);
            }
            applyFooter(message, c);
            MessageObject object = new MessageObject(account, message, reply, true, true);
            object.loadingCancelled = true;
            messages.add(object);
        }
        return messages;
    }

    private TLRPC.Message createMessage(MessageExportCase c) {
        TLRPC.Message message = c.content.isService() ? new TLRPC.TL_messageService() : new TLRPC.TL_message();
        long shift = shift(c);
        long chatId = chatId(c);
        message.id = nextId++;
        message.date = DATE;
        message.message = "";
        message.media = new TLRPC.TL_messageMediaEmpty();
        message.flags |= 256;
        if (c.place == MessageExportCase.Place.GROUP_IN || c.place == MessageExportCase.Place.GROUP_OUT) {
            message.peer_id = new TLGen_Peer_peerChat();
            message.peer_id.chat_id = chatId;
        } else {
            message.peer_id = chatId != 0 ? channelPeer(chatId) : userPeer(userId(c));
        }
        message.from_id = switch (c.place) {
            case PRIVATE_IN, BOT_IN -> userPeer(userId(c));
            case PRIVATE_OUT, GROUP_OUT, SUPERGROUP_OUT, SAVED, SAVED_FORWARD -> userPeer(selfId);
            case CHANNEL, CHANNEL_PUBLIC, ANONYMOUS -> channelPeer(chatId);
            case COMMENTS_ROOT, SEND_AS -> channelPeer(CHANNEL + shift);
            default -> userPeer(MEMBER + shift);
        };
        message.out = c.place.isOut() || c.place == MessageExportCase.Place.SAVED_FORWARD;
        message.post = c.place.isChannel();
        if (c.author == MessageExportCase.Author.RANK && c.place.isGroup()) {
            message.from_rank = "Модератор чата";
            message.from_boosts_applied = 12;
        }
        if (c.place == MessageExportCase.Place.ANONYMOUS) {
            message.post_author = "Админ с подписью";
        } else if (c.place == MessageExportCase.Place.CHANNEL_SIGNED) {
            message.post_author = "Иван";
        }
        if (c.place == MessageExportCase.Place.COMMENTS_ROOT) {
            message.fwd_from = forward(channelPeer(CHANNEL + shift), null);
            message.fwd_from.channel_post = 77;
            message.fwd_from.saved_from_peer = channelPeer(CHANNEL + shift);
            message.fwd_from.saved_from_msg_id = 77;
        } else if (c.place == MessageExportCase.Place.SAVED_FORWARD) {
            message.fwd_from = forward(userPeer(MEMBER + shift), null);
            message.fwd_from.saved_from_peer = userPeer(MEMBER + shift);
            message.fwd_from.saved_from_msg_id = 77;
        } else if (c.place == MessageExportCase.Place.FORUM) {
            message.reply_to = new TLRPC.TL_messageReplyHeader();
            message.reply_to.forum_topic = true;
            message.reply_to.reply_to_msg_id = 5;
            message.reply_to.flags |= 8 | 16;
            message.flags |= 8;
        }
        if (message.fwd_from != null) {
            message.flags |= 4;
        }
        message.isThreadMessage = c.place.isThreadRoot();
        return message;
    }

    private static TLGen_Peer userPeer(long id) {
        TLGen_Peer_peerUser peer = new TLGen_Peer_peerUser();
        peer.user_id = id;
        return peer;
    }

    private static TLGen_Peer channelPeer(long id) {
        TLGen_Peer_peerChannel peer = new TLGen_Peer_peerChannel();
        peer.channel_id = id;
        return peer;
    }

    private static TLGen_MessageFwdHeader forward(TLGen_Peer from, String name) {
        TLGen_MessageFwdHeader_messageFwdHeader header = new TLGen_MessageFwdHeader_messageFwdHeader();
        header.from_id = from;
        header.from_name = name;
        header.date = DATE - 3600;
        header.flags |= (from != null ? 1 : 0) | (name != null ? 32 : 0);
        return header;
    }

    private static void fillService(TLRPC.Message message, MessageExportCase c) {
        if (c.content == MessageExportCase.Content.SERVICE_PIN) {
            message.action = new TLGen_MessageAction_messageActionPinMessage();
        } else {
            message.action = new TLGen_MessageAction_messageActionChatEditTitle();
            message.action.title = "Очень длинное новое название, которое не помещается в одну строку служебного сообщения";
        }
    }

    private MessageObject createTextReply(MessageExportCase c, Random random) {
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = nextId++;
        message.date = DATE - 60;
        long chatId = chatId(c);
        message.peer_id = chatId != 0 ? channelPeer(chatId) : userPeer(userId(c));
        message.from_id = userPeer(c.header == MessageExportCase.Header.REPLY_LONG ? MEMBER + LONG_NAME : c.header == MessageExportCase.Header.REPLY_GIFT ? GIFTED : MEMBER);
        message.media = new TLRPC.TL_messageMediaEmpty();
        message.message = words(random, c.header == MessageExportCase.Header.REPLY_LONG || c.header == MessageExportCase.Header.REPLY_GIFT ? 40 : 2);
        message.flags |= 256;
        return new MessageObject(account, message, true, false);
    }

    private MessageObject applyHeader(TLRPC.Message message, MessageExportCase c, Random random) {
        switch (c.header) {
            case REPLY, REPLY_LONG, REPLY_QUOTE, REPLY_GIFT -> {
                MessageObject reply = createTextReply(c, random);
                if (message.reply_to == null) {
                    message.reply_to = new TLRPC.TL_messageReplyHeader();
                }
                message.reply_to.reply_to_msg_id = reply.getId();
                message.reply_to.flags |= 16;
                if (c.header == MessageExportCase.Header.REPLY_QUOTE) {
                    message.reply_to.quote = true;
                    message.reply_to.quote_text = words(random, 12);
                    message.reply_to.flags |= 64 | 512;
                }
                message.flags |= 8;
                return reply;
            }
            case FORWARD_USER, FORWARD_CHANNEL, FORWARD_HIDDEN -> {
                if (message.fwd_from == null) {
                    message.fwd_from = c.header == MessageExportCase.Header.FORWARD_USER ? forward(userPeer(ALICE), null)
                            : c.header == MessageExportCase.Header.FORWARD_CHANNEL ? forward(channelPeer(CHANNEL + LONG_NAME), null)
                            : forward(null, "Скрытый пользователь с очень длинным именем и фамилией");
                    message.flags |= 4;
                }
            }
            case VIA_BOT -> {
                message.via_bot_id = BOT;
                message.via_bot_name = "verylongbotusername_bot";
                message.flags |= 2048;
            }
            default -> {
            }
        }
        return null;
    }

    private static void applyReactions(TLRPC.Message message, MessageExportCase c, Random random) {
        if (c.reactions == 0) {
            return;
        }
        message.reactions = new TLGen_MessageReactions_messageReactions();
        for (int i = 0; i < c.reactions; i++) {
            TLRPC.TL_reactionCount count = new TLRPC.TL_reactionCount();
            TLRPC.TL_reactionEmoji emoji = new TLRPC.TL_reactionEmoji();
            emoji.emoticon = REACTIONS[i % REACTIONS.length];
            count.reaction = emoji;
            count.count = 1 + random.nextInt(i == 0 ? 20000 : 300);
            message.reactions.results.add(count);
        }
        message.flags |= 1048576;
    }

    private static void applyKeyboard(TLRPC.Message message, MessageExportCase c) {
        if (c.keyboard == MessageExportCase.Keyboard.NONE) {
            return;
        }
        TLRPC.TL_replyInlineMarkup markup = new TLRPC.TL_replyInlineMarkup();
        switch (c.keyboard) {
            case SHORT -> addRow(markup, "Ok");
            case LONG -> addRow(markup, "Очень длинная подпись кнопки, которая шире любого пузыря в чате");
            default -> {
                addRow(markup, "Первая кнопка", "Вторая кнопка", "Третья");
                addRow(markup, "1", "2", "3", "4", "5", "6", "7", "8");
            }
        }
        message.reply_markup = markup;
        message.flags |= 64;
    }

    private static void addRow(TLRPC.TL_replyInlineMarkup markup, String... titles) {
        TL_keyboard.TL_keyboardInlineButtonRow row = new TL_keyboard.TL_keyboardInlineButtonRow();
        for (String title : titles) {
            TL_keyboard.TL_inlineButtonTypeUrl type = new TL_keyboard.TL_inlineButtonTypeUrl();
            type.url = "https://exteragram.app";
            TL_keyboard.TL_keyboardInlineButton button = new TL_keyboard.TL_keyboardInlineButton();
            button.text = title;
            button.type = type;
            row.buttons.add(button);
        }
        markup.rows.add(row);
    }

    private static void applyComments(TLRPC.Message message, MessageExportCase c) {
        if (!c.comments || c.place != MessageExportCase.Place.CHANNEL_PUBLIC) {
            return;
        }
        message.replies = new TLGen_MessageReplies_messageReplies();
        message.replies.comments = true;
        message.replies.replies = 123;
        message.replies.channel_id = DISCUSSION + shift(c);
        message.replies.recent_repliers.add(userPeer(ALICE));
        message.replies.recent_repliers.add(userPeer(MEMBER));
        message.replies.flags |= 1 | 2;
        message.flags |= 8388608;
    }

    private static void applyFooter(TLRPC.Message message, MessageExportCase c) {
        switch (c.footer) {
            case VIEWS -> {
                message.views = 8497;
                message.flags |= 1024;
                if (message.post && message.post_author == null) {
                    message.post_author = "Константин Константинопольский";
                    message.flags |= 65536;
                }
            }
            case EDITED -> {
                message.edit_date = DATE + 60;
                message.pinned = true;
                message.flags |= 32768;
            }
            default -> {
            }
        }
    }

    private void fillContent(TLRPC.Message message, MessageExportCase c, int index, Random random) {
        switch (c.content) {
            case TEXT_SHORT -> message.message = words(random, 1 + random.nextInt(3));
            case TEXT_RANDOM -> message.message = words(random, 1 + random.nextInt(50));
            case TEXT_LONG -> message.message = words(random, 80 + random.nextInt(40));
            case TEXT_WORD -> message.message = word(random, 30 + random.nextInt(60));
            case TEXT_LINES -> {
                StringBuilder text = new StringBuilder();
                int lines = 2 + random.nextInt(5);
                for (int i = 0; i < lines; i++) {
                    text.append(i > 0 ? "\n" : "").append(words(random, 1 + random.nextInt(8)));
                }
                message.message = text.toString();
            }
            case TEXT_STYLED -> {
                message.message = words(random, 25) + " https://t.me/boost/examplechannel " + words(random, 5);
                addEntity(message, new TLRPC.TL_messageEntityBold(), 0, 10);
                addEntity(message, new TLRPC.TL_messageEntitySpoiler(), 12, 20);
                addEntity(message, new TLRPC.TL_messageEntityCode(), 36, 12);
                addEntity(message, new TLRPC.TL_messageEntityUrl(), message.message.indexOf("https"), 33);
            }
            case TEXT_QUOTE -> quoteAfter(message, words(random, 8), words(random, 10 + random.nextInt(30)), false);
            case TEXT_QUOTE_ONLY -> quoteAfter(message, "", words(random, 3 + random.nextInt(30)), false);
            case TEXT_QUOTE_COLLAPSED -> quoteAfter(message, words(random, 4), words(random, 60), true);
            case TEXT_CODE -> code(message, "", random);
            case TEXT_CODE_MIXED -> code(message, words(random, 12) + "\n", random);
            case TEXT_RTL -> message.message = RTL;
            case TEXT_FACT_CHECK -> {
                message.message = words(random, 10);
                message.factcheck = new TLGen_FactCheck();
                message.factcheck.country = "US";
                message.factcheck.text = textWithEntities(words(random, 20));
                message.flags2 |= 8;
            }
            case TEXT_PAID -> {
                message.message = words(random, 10);
                message.paid_message_stars = 25;
                message.flags2 |= 64;
            }
            case TEXT_SUGGESTED -> {
                message.message = words(random, 10);
                message.suggested_post = new TLGen_SuggestedPost();
                message.flags2 |= 128;
            }
            case EMOJI_ONE -> message.message = "🔥";
            case EMOJI_THREE -> message.message = "🔥🎉👍";
            case LINK_TEXT, LINK_SMALL, LINK_LARGE, LINK_ABOVE, LINK_BOOST -> link(message, c, random);
            case PHOTO_WIDE, PHOTO_WIDE_CAPTION -> photo(message, 1280, 720);
            case PHOTO_TALL, PHOTO_TALL_CAPTION, PHOTO_QUOTE -> photo(message, 720, 1280);
            case PHOTO_TINY -> photo(message, 90, 90);
            case ALBUM_TWO, ALBUM_FIVE, ALBUM_THREE_CAPTION -> photo(message, index % 2 == 0 ? 1280 : 720, index % 3 == 0 ? 720 : 1280);
            case VIDEO_WIDE -> video(message, 1280, 720, false, false);
            case VIDEO_TALL_CAPTION -> video(message, 720, 1280, false, false);
            case GIF, GIF_CAPTION -> video(message, 640, 360, true, false);
            case ROUND -> video(message, 400, 400, false, true);
            case VOICE, VOICE_CAPTION -> audio(message, true, random);
            case MUSIC, MUSIC_LONG_CAPTION -> audio(message, false, random);
            case FILE_SHORT, FILE_CAPTION -> file(message, "a" + random.nextInt(10) + ".txt", false);
            case FILE_LONG, FILE_LONG_CAPTION, FILE_LONG_QUOTE -> file(message, word(random, 12 + random.nextInt(60)) + "-1.0.0.eaf", false);
            case FILE_THUMB, FILE_THUMB_CAPTION -> file(message, word(random, 4 + random.nextInt(60)) + ".png", true);
            case FILE_ALBUM -> file(message, word(random, 4 + random.nextInt(60)) + ".plugin", false);
            case STICKER -> sticker(message);
            case DICE -> {
                TLRPC.TL_messageMediaDice dice = new TLRPC.TL_messageMediaDice();
                dice.emoticon = "🎲";
                dice.value = 1 + random.nextInt(6);
                setMedia(message, dice);
            }
            case GEO, VENUE, LIVE_LOCATION -> geo(message, c, random);
            case CONTACT -> {
                TLRPC.TL_messageMediaContact contact = new TLRPC.TL_messageMediaContact();
                contact.first_name = words(random, 1 + random.nextInt(6));
                contact.last_name = "";
                contact.phone_number = "+12025550147";
                contact.vcard = "";
                setMedia(message, contact);
            }
            case POLL, POLL_LONG, QUIZ -> poll(message, c, random);
            case TODO -> {
                TLRPC.TL_messageMediaToDo media = new TLRPC.TL_messageMediaToDo();
                media.todo = new TLGen_TodoList();
                media.todo.title = textWithEntities(words(random, 6));
                for (int i = 0; i < 5; i++) {
                    TLGen_TodoItem item = new TLGen_TodoItem();
                    item.id = i + 1;
                    item.title = textWithEntities(words(random, 1 + random.nextInt(14)));
                    media.todo.list.add(item);
                }
                setMedia(message, media);
            }
            case INVOICE -> {
                TLRPC.TL_messageMediaInvoice invoice = new TLRPC.TL_messageMediaInvoice();
                invoice.title = words(random, 4);
                invoice.description = words(random, 14);
                invoice.currency = "USD";
                invoice.total_amount = 19900;
                invoice.start_param = "";
                setMedia(message, invoice);
            }
            case GAME -> {
                TLRPC.TL_messageMediaGame game = new TLRPC.TL_messageMediaGame();
                game.game = new TLGen_Game();
                game.game.short_name = "game";
                game.game.title = words(random, 3);
                game.game.description = words(random, 14);
                game.game.photo = createPhoto(640, 360);
                setMedia(message, game);
            }
            case GIVEAWAY -> {
                TLRPC.TL_messageMediaGiveaway giveaway = new TLRPC.TL_messageMediaGiveaway();
                giveaway.channels.add(CHANNEL);
                giveaway.channels.add(CHANNEL + LONG_NAME);
                giveaway.quantity = 5;
                giveaway.months = 3;
                giveaway.until_date = DATE + 86400;
                setMedia(message, giveaway);
            }
            case GIVEAWAY_RESULTS -> {
                TLRPC.TL_messageMediaGiveawayResults results = new TLRPC.TL_messageMediaGiveawayResults();
                results.channel_id = CHANNEL;
                results.winners_count = 2;
                results.winners.add(ALICE);
                results.winners.add(MEMBER + LONG_NAME);
                results.months = 3;
                results.until_date = DATE;
                setMedia(message, results);
            }
            case ARTICLE -> {
                message.rich_message = new TLGen_RichMessage();
                TL_iv.pageBlockHeading1 heading = new TL_iv.pageBlockHeading1();
                heading.text = plain(words(random, 5));
                message.rich_message.blocks.add(heading);
                TL_iv.pageBlockParagraph paragraph = new TL_iv.pageBlockParagraph();
                paragraph.text = plain(words(random, 40));
                message.rich_message.blocks.add(paragraph);
                TL_iv.pageBlockBlockquote quote = new TL_iv.pageBlockBlockquote();
                quote.text = plain(words(random, 15));
                quote.caption = plain("");
                message.rich_message.blocks.add(quote);
            }
            case UNSUPPORTED -> setMedia(message, new TLRPC.TL_messageMediaUnsupported());
            default -> {
            }
        }
        switch (c.content) {
            case PHOTO_WIDE_CAPTION, PHOTO_TALL_CAPTION, VIDEO_TALL_CAPTION, GIF_CAPTION, VOICE_CAPTION, MUSIC_LONG_CAPTION, FILE_CAPTION, FILE_LONG_CAPTION, FILE_THUMB_CAPTION ->
                    message.message = words(random, 1 + random.nextInt(40));
            case PHOTO_QUOTE, FILE_LONG_QUOTE -> quoteAfter(message, words(random, 8), words(random, 10 + random.nextInt(30)), false);
            case ALBUM_THREE_CAPTION -> message.message = index == 0 ? words(random, 20) : "";
            default -> {
            }
        }
        if (message.entities != null && !message.entities.isEmpty()) {
            message.flags |= 128;
        }
    }

    private static void setMedia(TLRPC.Message message, TLRPC.MessageMedia media) {
        message.media = media;
        message.flags |= 512;
    }

    private static String words(Random random, int count) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                text.append(random.nextInt(9) == 0 ? ", " : " ");
            }
            text.append(WORDS[random.nextInt(WORDS.length)]);
        }
        return text.toString();
    }

    private static String word(Random random, int length) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            text.append((char) ('a' + random.nextInt(26)));
        }
        return text.toString();
    }

    private static void addEntity(TLRPC.Message message, TLRPC.MessageEntity entity, int offset, int length) {
        entity.offset = offset;
        entity.length = length;
        message.entities.add(entity);
    }

    private static void quoteAfter(TLRPC.Message message, String before, String quote, boolean collapsed) {
        String prefix = before.isEmpty() ? "" : before + "\n";
        message.message = prefix + quote;
        TLRPC.TL_messageEntityBlockquote entity = new TLRPC.TL_messageEntityBlockquote();
        entity.collapsed = collapsed;
        addEntity(message, entity, prefix.length(), quote.length());
    }

    private static void code(TLRPC.Message message, String before, Random random) {
        String code = "val width = parentWidth + " + random.nextInt(1000) + "\n" + word(random, 10 + random.nextInt(60)) + "(width)";
        message.message = before + code;
        TLRPC.TL_messageEntityPre entity = new TLRPC.TL_messageEntityPre();
        entity.language = "kotlin";
        addEntity(message, entity, before.length(), code.length());
    }

    private static TLRPC.TL_textWithEntities textWithEntities(String text) {
        TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
        result.text = text;
        return result;
    }

    private static TL_iv.RichText plain(String text) {
        TL_iv.textPlain result = new TL_iv.textPlain();
        result.text = text;
        return result;
    }

    private void link(TLRPC.Message message, MessageExportCase c, Random random) {
        String url = "https://t.me/boost/examplechannel";
        message.message = words(random, 1 + random.nextInt(14)) + " " + url;
        addEntity(message, new TLRPC.TL_messageEntityUrl(), message.message.length() - url.length(), url.length());
        TLGen_WebPage_webPage page = new TLGen_WebPage_webPage();
        page.id = nextId;
        page.url = url;
        page.display_url = "t.me";
        page.site_name = "Telegram";
        page.title = words(random, 1 + random.nextInt(8));
        page.description = words(random, 4 + random.nextInt(30));
        page.type = c.content == MessageExportCase.Content.LINK_BOOST ? "telegram_channel_boost" : "article";
        page.flags |= 1 | 2 | 4 | 8;
        TLRPC.TL_messageMediaWebPage media = new TLRPC.TL_messageMediaWebPage();
        if (c.content != MessageExportCase.Content.LINK_TEXT) {
            page.photo = createPhoto(c.content == MessageExportCase.Content.LINK_LARGE ? 1280 : 320, c.content == MessageExportCase.Content.LINK_LARGE ? 720 : 320);
            page.flags |= 16;
            page.has_large_media = true;
            media.force_large_media = c.content == MessageExportCase.Content.LINK_LARGE;
            media.force_small_media = !media.force_large_media;
        }
        media.webpage = page;
        message.invert_media = c.content == MessageExportCase.Content.LINK_ABOVE;
        setMedia(message, media);
    }

    private TLRPC.Photo createPhoto(int width, int height) {
        TLRPC.TL_photo photo = new TLRPC.TL_photo();
        photo.id = 1 + width * 10_000L + height;
        photo.access_hash = 1;
        photo.file_reference = new byte[0];
        photo.dc_id = 2;
        photo.date = DATE;
        photo.sizes.add(photoSize("m", Math.max(1, width / 4), Math.max(1, height / 4), width, height, 1));
        photo.sizes.add(photoSize("x", width, height, width, height, 2));
        return photo;
    }

    private TLRPC.PhotoSize photoSize(String type, int w, int h, int width, int height, int level) {
        TLRPC.TL_fileLocationToBeDeprecated location = new TLRPC.TL_fileLocationToBeDeprecated();
        location.volume_id = -(CHAT_ID + width * 10_000L + height);
        location.local_id = level;
        TLRPC.TL_photoSize size = new TLRPC.TL_photoSize();
        size.type = type;
        size.w = w;
        size.h = h;
        size.size = 1000;
        size.location = location;
        File file = FileLoader.getInstance(account).getPathToAttach(location, true);
        if (!file.exists()) {
            Bitmap bitmap = Bitmap.createBitmap(Math.max(1, w / 4), Math.max(1, h / 4), Bitmap.Config.ARGB_8888);
            new Canvas(bitmap).drawColor(0xFF3A7BD5);
            try (FileOutputStream stream = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, stream);
            } catch (Exception e) {
                FileLog.e(e);
            }
            bitmap.recycle();
        }
        return size;
    }

    private void photo(TLRPC.Message message, int width, int height) {
        TLRPC.TL_messageMediaPhoto media = new TLRPC.TL_messageMediaPhoto();
        media.photo = createPhoto(width, height);
        media.flags |= 1;
        setMedia(message, media);
    }

    private String getDummyPath() {
        if (dummyPath == null) {
            File file = new File(MessageExportMonitor.getDirectory(), "dummy.bin");
            File directory = file.getParentFile();
            if (!file.exists() && directory != null && (directory.exists() || directory.mkdirs())) {
                try (FileOutputStream stream = new FileOutputStream(file)) {
                    stream.write(new byte[16]);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            dummyPath = file.getAbsolutePath();
        }
        return dummyPath;
    }

    private TLRPC.TL_document document(TLRPC.Message message, String mimeType, long size, TLRPC.DocumentAttribute... attributes) {
        TLRPC.TL_document document = new TLRPC.TL_document();
        document.id = 1 + message.id;
        document.access_hash = 1;
        document.file_reference = new byte[0];
        document.mime_type = mimeType;
        document.size = size;
        document.dc_id = 2;
        document.date = DATE;
        for (TLRPC.DocumentAttribute attribute : attributes) {
            document.attributes.add(attribute);
        }
        TLRPC.TL_messageMediaDocument media = new TLRPC.TL_messageMediaDocument();
        media.document = document;
        media.flags |= 1;
        setMedia(message, media);
        message.attachPath = getDummyPath();
        return document;
    }

    private static void addThumb(TLRPC.Document document, TLRPC.PhotoSize size) {
        document.thumbs.add(size);
        document.flags |= 1;
    }

    private void video(TLRPC.Message message, int width, int height, boolean gif, boolean round) {
        TLRPC.TL_documentAttributeVideo attribute = new TLRPC.TL_documentAttributeVideo();
        attribute.w = width;
        attribute.h = height;
        attribute.duration = 42;
        attribute.round_message = round;
        TLRPC.Document document = gif ? document(message, "video/mp4", 1_500_000, attribute, new TLRPC.TL_documentAttributeAnimated()) : document(message, "video/mp4", 1_500_000, attribute);
        addThumb(document, photoSize("m", width / 4, height / 4, width, height, 1));
        message.media.video = !gif;
        message.media.round = round;
    }

    private void audio(TLRPC.Message message, boolean voice, Random random) {
        TLRPC.TL_documentAttributeAudio attribute = new TLRPC.TL_documentAttributeAudio();
        attribute.voice = voice;
        attribute.duration = 1 + random.nextInt(600);
        if (voice) {
            attribute.waveform = new byte[63];
            random.nextBytes(attribute.waveform);
            attribute.flags |= 4;
        } else {
            attribute.title = words(random, 1 + random.nextInt(10));
            attribute.performer = words(random, 1 + random.nextInt(6));
            attribute.flags |= 1 | 2;
        }
        document(message, voice ? "audio/ogg" : "audio/mpeg", 3_000_000, attribute);
        message.media.voice = voice;
    }

    private void file(TLRPC.Message message, String name, boolean thumb) {
        TLRPC.TL_documentAttributeFilename attribute = new TLRPC.TL_documentAttributeFilename();
        attribute.file_name = name;
        TLRPC.Document document = document(message, thumb ? "image/png" : "application/octet-stream", 101_478, attribute);
        if (thumb) {
            addThumb(document, photoSize("m", 320, 180, 1280, 720, 1));
        }
    }

    private void sticker(TLRPC.Message message) {
        TLRPC.TL_documentAttributeSticker sticker = new TLRPC.TL_documentAttributeSticker();
        sticker.alt = "🔥";
        sticker.stickerset = new TLGen_InputStickerSet_inputStickerSetEmpty();
        TLRPC.TL_documentAttributeImageSize size = new TLRPC.TL_documentAttributeImageSize();
        size.w = size.h = 512;
        document(message, "image/webp", 20_000, sticker, size);
    }

    private void geo(TLRPC.Message message, MessageExportCase c, Random random) {
        TLRPC.MessageMedia media;
        if (c.content == MessageExportCase.Content.VENUE) {
            media = new TLRPC.TL_messageMediaVenue();
            media.title = words(random, 5);
            media.address = words(random, 8);
            media.provider = media.venue_id = media.venue_type = "";
        } else if (c.content == MessageExportCase.Content.LIVE_LOCATION) {
            media = new TLRPC.TL_messageMediaGeoLive();
            media.period = 900;
        } else {
            media = new TLRPC.TL_messageMediaGeo();
        }
        media.geo = new TLGen_GeoPoint_geoPoint();
        media.geo.lat = 51.5;
        media.geo._long = -0.12;
        setMedia(message, media);
    }

    private void poll(TLRPC.Message message, MessageExportCase c, Random random) {
        boolean large = c.content == MessageExportCase.Content.POLL_LONG;
        TLRPC.TL_messageMediaPoll media = new TLRPC.TL_messageMediaPoll();
        media.poll = new TLGen_Poll_poll();
        media.poll.id = 1 + message.id;
        media.poll.question = textWithEntities(words(random, large ? 25 : 5));
        media.poll.quiz = c.content == MessageExportCase.Content.QUIZ;
        media.poll.closed = media.poll.quiz;
        media.poll.multiple_choice = large;
        media.results = new TLGen_PollResults_pollResults();
        media.results.total_voters = 120;
        media.results.flags |= 4;
        for (int i = 0; i < (large ? 10 : 3); i++) {
            TLRPC.TL_pollAnswer answer = new TLRPC.TL_pollAnswer();
            answer.text = textWithEntities(words(random, large ? 1 + random.nextInt(14) : 2));
            answer.option = new byte[]{(byte) i};
            media.poll.answers.add(answer);
            if (media.poll.closed) {
                TLGen_PollAnswerVoters_pollAnswerVoters voters = new TLGen_PollAnswerVoters_pollAnswerVoters();
                voters.option = answer.option;
                voters.voters = 40;
                voters.correct = i == 0;
                media.results.results.add(voters);
            }
        }
        if (media.poll.closed) {
            media.results.flags |= 2;
        }
        setMedia(message, media);
    }
}
