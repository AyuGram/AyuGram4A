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

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

import java.util.UUID;

@Entity()
public class RegexFilter {
    @NonNull
    @PrimaryKey()
    public UUID id = UUID.randomUUID();
    public String text;
    public boolean enabled;
    @ColumnInfo(defaultValue = "false")
    public boolean reversed;
    public boolean caseInsensitive;
    public Long dialogId;
}
