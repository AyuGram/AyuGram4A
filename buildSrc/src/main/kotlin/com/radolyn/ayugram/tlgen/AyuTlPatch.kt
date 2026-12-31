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

package com.radolyn.ayugram.tlgen

/**
 * AyuGram's changes to the generated TL classes: the server's `noforwards*` go to `ayuNoforwards*` and the original
 * fields stay false, chats and users are never `restricted`.
 *
 * Methods are left alone: their `noforwards` is what the user asks the server for.
 */
object AyuTlPatch {
    private val NO_FORWARDS = listOf("noforwards", "noforwards_my_enabled", "noforwards_peer_enabled")

    // Other types have a `restricted` of another meaning (account.simBindState).
    private val RESTRICTED_TYPES = Regex("TLGen_(Chat|User)(_.+)?")

    fun patch(className: String, source: String): String {
        if (className.startsWith("TLMethod_")) return source
        var text = source
        for (field in NO_FORWARDS) {
            val companion = "ayuN" + field.substring(1)
            text = text
                .replace(Regex("(?m)^( *)public boolean $field;$"), "$1public boolean $field;\n$1public boolean $companion;")
                .replace(Regex("(?m)^( *)$field = (.+);$"), "$1$field = false;\n$1$companion = $2;")
                .replace(Regex("(setFlag\\(\\w+, \\w+, )$field\\)"), "$1$companion)")
        }
        if (RESTRICTED_TYPES.matches(className)) {
            text = text.replace(Regex("(?m)^( *)restricted = .+;$"), "$1restricted = false;")
        }
        return text
    }
}
