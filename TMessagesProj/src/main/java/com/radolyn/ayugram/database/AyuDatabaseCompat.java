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

package com.radolyn.ayugram.database;

import org.telegram.messenger.BuildVars;

import java.util.ArrayList;
import java.util.List;

public class AyuDatabaseCompat {

    public static final int CURRENT_VERSION = AyuMigrations.CURRENT_VERSION;

    public static class Entry {
        public final String label;
        public final int dbVersion;
        public final String identityHash;
        public final boolean current;

        Entry(String label, int dbVersion, String identityHash, boolean current) {
            this.label = label;
            this.dbVersion = dbVersion;
            this.identityHash = identityHash;
            this.current = current;
        }
    }

    public static final Entry CURRENT = new Entry(BuildVars.BUILD_VERSION_STRING, CURRENT_VERSION, "cde2437626754b78379b4868ad1d3858", true);
    public static final Entry V12_10 = new Entry("12.10.6 - 13.1.1", 39, "6257e9eadbe8b9a9c41888424126852b", false);
    public static final Entry V12_1 = new Entry("12.1.1 - 12.5.1", 35, "3902602c75eac45a92a76e4acaab4efd", false);
    public static final Entry V11_12 = new Entry("11.12.0 - 11.12.1", 34, "fe66ea1c540b31f7b50e2ef1d194a167", false);
    public static final Entry V11_5 = new Entry("11.5.3", 32, "1f8a22de132d8e4345683f7b9fdf4a39", false);

    public static List<Entry> recentTargets() {
        var list = new ArrayList<Entry>();
        list.add(CURRENT);
        list.add(V12_10);
        list.add(V12_1);
        list.add(V11_12);
        list.add(V11_5);
        return list;
    }
}
