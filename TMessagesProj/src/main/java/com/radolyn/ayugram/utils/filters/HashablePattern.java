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

package com.radolyn.ayugram.utils.filters;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public class HashablePattern {
    private final UUID id;
    private final ReversiblePattern pattern;

    public HashablePattern(UUID id, ReversiblePattern pattern) {
        this.id = id;
        this.pattern = pattern;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        HashablePattern that = (HashablePattern) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    public UUID getId() {
        return id;
    }

    public Pattern getPattern() {
        return pattern.pattern();
    }

    public boolean isReversed() {
        return pattern.reversed();
    }
}
