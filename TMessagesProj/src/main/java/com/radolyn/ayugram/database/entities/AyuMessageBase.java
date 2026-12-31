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

package com.radolyn.ayugram.database.entities;

public abstract class AyuMessageBase {
    public long userId;
    public long dialogId;
    public long groupedId;
    public long peerId;
    public long fromId;
    public long topicId;
    public int messageId;
    public int date;
    public int flags;
    public int editDate;
    public int views;
    public int fwdFlags;
    public long fwdFromId;
    public String fwdName;
    public int fwdDate;
    public String fwdPostAuthor;
    public String postAuthor;
    public int replyFlags;
    public int replyMessageId;
    public long replyPeerId;
    public int replyTopId;
    public boolean replyForumTopic;
    public byte[] replySerialized;
    public byte[] replyMarkupSerialized;
    public int entityCreateDate;
    public String text;
    public byte[] textEntities;
    public String mediaPath;
    public String hqThumbPath;
    public int documentType;
    public byte[] documentSerialized;
    public byte[] thumbsSerialized;
    public byte[] documentAttributesSerialized;
    public String mimeType;
    public byte[] richMessageSerialized;
}
