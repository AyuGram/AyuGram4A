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

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(indices = {
        @Index(value = {"userId", "dialogId", "topicId", "messageId"}),
        @Index(value = {"userId", "dialogId", "topicId", "groupedId", "messageId"}),
        @Index(value = {"userId", "dialogId", "messageId", "fakeId"}),
        @Index(value = {"userId", "dialogId", "groupedId", "messageId"}),
        @Index(value = {"userId", "dialogId", "date", "messageId"}),
        @Index(value = {"userId", "dialogId", "topicId", "date", "messageId"})
})
public class DeletedMessage extends AyuMessageBase {
    @PrimaryKey(autoGenerate = true)
    public long fakeId;
}
