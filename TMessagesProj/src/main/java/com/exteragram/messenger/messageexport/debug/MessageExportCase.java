/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.debug;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

public final class MessageExportCase {

    public enum Content {
        TEXT_SHORT, TEXT_RANDOM, TEXT_LONG, TEXT_WORD, TEXT_LINES, TEXT_STYLED, TEXT_QUOTE, TEXT_QUOTE_ONLY, TEXT_QUOTE_COLLAPSED,
        TEXT_CODE, TEXT_CODE_MIXED, TEXT_RTL, TEXT_FACT_CHECK, TEXT_PAID, TEXT_SUGGESTED, EMOJI_ONE, EMOJI_THREE,
        LINK_TEXT, LINK_SMALL, LINK_LARGE, LINK_ABOVE, LINK_BOOST,
        PHOTO_WIDE, PHOTO_TALL, PHOTO_TINY, PHOTO_WIDE_CAPTION, PHOTO_TALL_CAPTION, PHOTO_QUOTE, ALBUM_TWO, ALBUM_THREE_CAPTION, ALBUM_FIVE,
        VIDEO_WIDE, VIDEO_TALL_CAPTION, GIF, GIF_CAPTION, ROUND, VOICE, VOICE_CAPTION, MUSIC, MUSIC_LONG_CAPTION,
        FILE_SHORT, FILE_LONG, FILE_THUMB, FILE_CAPTION, FILE_LONG_CAPTION, FILE_LONG_QUOTE, FILE_THUMB_CAPTION, FILE_ALBUM,
        STICKER, DICE, GEO, VENUE, LIVE_LOCATION, CONTACT, POLL, POLL_LONG, QUIZ, TODO, INVOICE, GAME, GIVEAWAY, GIVEAWAY_RESULTS,
        ARTICLE, UNSUPPORTED, SERVICE_PIN, SERVICE_TITLE;

        public boolean isService() {
            return this == SERVICE_PIN || this == SERVICE_TITLE;
        }

        public int count() {
            return switch (this) {
                case ALBUM_TWO, FILE_ALBUM -> 2;
                case ALBUM_THREE_CAPTION -> 3;
                case ALBUM_FIVE -> 5;
                default -> 1;
            };
        }
    }

    public enum Place {
        PRIVATE_IN, PRIVATE_OUT, BOT_IN, GROUP_IN, GROUP_OUT, SUPERGROUP_IN, SUPERGROUP_OUT, PUBLIC_IN,
        CHANNEL, CHANNEL_SIGNED, CHANNEL_PUBLIC, COMMENTS_ROOT, COMMENTS_REPLY, THREAD_ROOT, SEND_AS, ANONYMOUS, FORUM, SAVED, SAVED_FORWARD;

        boolean isOut() {
            return this == PRIVATE_OUT || this == GROUP_OUT || this == SUPERGROUP_OUT || this == SAVED;
        }

        boolean isThreadRoot() {
            return this == COMMENTS_ROOT || this == THREAD_ROOT;
        }

        boolean isChannel() {
            return this == CHANNEL || this == CHANNEL_SIGNED || this == CHANNEL_PUBLIC;
        }

        boolean isGroup() {
            return this == GROUP_IN || this == SUPERGROUP_IN || this == PUBLIC_IN || this == COMMENTS_REPLY || this == THREAD_ROOT || this == ANONYMOUS || this == FORUM;
        }
    }

    public enum Header {
        NONE, REPLY, REPLY_LONG, REPLY_QUOTE, REPLY_GIFT, FORWARD_USER, FORWARD_CHANNEL, FORWARD_HIDDEN, VIA_BOT
    }

    public enum Keyboard {
        NONE, SHORT, LONG, GRID
    }

    public enum Footer {
        NONE, VIEWS, EDITED
    }

    enum Author {
        SHORT, LONG, RANK
    }

    enum Settings {
        DEFAULT, NO_SOURCE, AUTHORS, NO_TIME, WIDE, COMPACT
    }

    static final int[] REACTIONS = {0, 1, 4, 14};
    static final int[] WIDTHS = {360, 320, 411, 480};
    static final int[] RADII = {17, 10, 0};
    static final int[] FONTS = {16, 12, 24};

    private static final int[] SIZES = {
            Content.values().length, Place.values().length, Header.values().length, REACTIONS.length, Keyboard.values().length, Footer.values().length,
            Author.values().length, 2, WIDTHS.length, RADII.length, FONTS.length, Settings.values().length
    };

    final long seed;
    final Content content;
    final Place place;
    final Header header;
    final int reactions;
    final Keyboard keyboard;
    final Footer footer;
    final Author author;
    final boolean comments;
    final int width;
    final int radius;
    final int font;
    final Settings settings;
    final boolean stickerTimeSide;

    private MessageExportCase(int[] row, long seed) {
        this(row, seed, (row[0] == Content.STICKER.ordinal() || row[0] == Content.DICE.ordinal()) && seed % 2 == 1);
    }

    private MessageExportCase(int[] row, long seed, boolean stickerTimeSide) {
        this.seed = seed;
        this.stickerTimeSide = stickerTimeSide;
        content = Content.values()[row[0]];
        place = Place.values()[row[1]];
        header = Header.values()[row[2]];
        reactions = REACTIONS[row[3]];
        keyboard = Keyboard.values()[row[4]];
        footer = Footer.values()[row[5]];
        author = Author.values()[row[6]];
        comments = row[7] == 1;
        width = WIDTHS[row[8]];
        radius = RADII[row[9]];
        font = FONTS[row[10]];
        settings = Settings.values()[row[11]];
    }

    public static MessageExportCase createSample(Place place, Content content, Header header, int reactions, Keyboard keyboard, Footer footer, long seed) {
        int[] row = new int[SIZES.length];
        row[0] = content.ordinal();
        row[1] = place.ordinal();
        row[2] = header.ordinal();
        row[3] = reactions;
        row[4] = keyboard.ordinal();
        row[5] = footer.ordinal();
        return new MessageExportCase(row, seed);
    }

    static MessageExportCase fromJson(JSONObject json) throws JSONException {
        int[] row = {
                Content.valueOf(json.getString("content")).ordinal(), Place.valueOf(json.getString("place")).ordinal(), Header.valueOf(json.getString("header")).ordinal(),
                indexOf(REACTIONS, json.getInt("reactions")), Keyboard.valueOf(json.getString("keyboard")).ordinal(), Footer.valueOf(json.getString("footer")).ordinal(),
                Author.valueOf(json.getString("author")).ordinal(), json.getBoolean("comments") ? 1 : 0, indexOf(WIDTHS, json.getInt("width")),
                indexOf(RADII, json.getInt("radius")), indexOf(FONTS, json.getInt("font")), Settings.valueOf(json.getString("settings")).ordinal()
        };
        return new MessageExportCase(row, json.getLong("seed"), json.optBoolean("stickerTimeSide"));
    }

    private static int indexOf(int[] values, int value) throws JSONException {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        throw new JSONException("unknown value " + value);
    }

    static ArrayList<MessageExportCase> createRound(int round) {
        ArrayList<int[]> rows = MessageExportPairwise.generate(SIZES, round);
        ArrayList<MessageExportCase> cases = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            cases.add(new MessageExportCase(rows.get(i), round * 100_000L + i));
        }
        cases.sort((a, b) -> a.settings.compareTo(b.settings));
        return cases;
    }

    boolean isNarrowGiveaway() {
        return width < 360 && (content == Content.GIVEAWAY || content == Content.GIVEAWAY_RESULTS);
    }

    boolean isTypical() {
        return settings == Settings.DEFAULT && width >= 360 && (content != Content.TEXT_PAID || place == Place.PRIVATE_IN || place == Place.PRIVATE_OUT);
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("seed", seed)
                .put("content", content)
                .put("place", place)
                .put("header", header)
                .put("reactions", reactions)
                .put("keyboard", keyboard)
                .put("footer", footer)
                .put("author", author)
                .put("comments", comments)
                .put("width", width)
                .put("radius", radius)
                .put("font", font)
                .put("settings", settings)
                .put("stickerTimeSide", stickerTimeSide);
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%s, %s, header %s, reactions %d, keyboard %s, footer %s, author %s, comments %b, width %d, radius %d, font %d, settings %s, sticker time %s, seed %d",
                content, place, header, reactions, keyboard, footer, author, comments, width, radius, font, settings, stickerTimeSide ? "side" : "default", seed);
    }
}
