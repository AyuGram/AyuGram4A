/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins

import org.telegram.messenger.MediaDataController
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.BackupImageView

class PluginIcon private constructor(
    val pack: String?,
    val index: Int,
    val emojiId: Long,
) {
    val isEmoji: Boolean get() = emojiId != 0L

    companion object {
        private val STICKER_PATTERN = Regex("^[a-zA-Z][a-zA-Z0-9_]*/\\d{1,9}$")
        private val EMOJI_PATTERN = Regex("^\\d{1,19}$")

        @JvmStatic
        fun parse(input: String?): PluginIcon? {
            val value = input?.trim() ?: return null
            if (value.contains('/')) {
                if (!STICKER_PATTERN.matches(value)) return null
                val separator = value.lastIndexOf('/')
                val index = value.substring(separator + 1).toIntOrNull() ?: return null
                return PluginIcon(value.substring(0, separator), index, 0L)
            }
            if (!EMOJI_PATTERN.matches(value)) return null
            val id = value.toLongOrNull()?.takeIf { it > 0 } ?: return null
            return PluginIcon(null, -1, id)
        }

        @JvmStatic
        fun isValid(input: String?): Boolean = parse(input) != null

        @JvmStatic
        @JvmOverloads
        fun load(
            view: BackupImageView,
            icon: String?,
            account: Int,
            filter: String,
            resourcesProvider: Theme.ResourcesProvider? = null,
        ): Boolean = load(view, parse(icon), account, filter, resourcesProvider)

        @JvmStatic
        @JvmOverloads
        fun load(
            view: BackupImageView,
            parsed: PluginIcon?,
            account: Int,
            filter: String,
            resourcesProvider: Theme.ResourcesProvider? = null,
        ): Boolean {
            if (parsed == null) {
                view.tag = null
                view.setAnimatedEmojiDrawable(null)
                view.setEmojiColorFilter(null)
                view.setImageDrawable(null)
                return false
            }
            if (parsed.isEmoji) {
                view.tag = "emoji_${parsed.emojiId}"
                view.setImageDrawable(null)
                view.setColorFilter(null)
                view.setEmojiColorFilter(Theme.getAnimatedEmojiColorFilter(resourcesProvider))
                view.setAnimatedEmojiDrawable(
                    AnimatedEmojiDrawable.make(
                        account,
                        AnimatedEmojiDrawable.CACHE_TYPE_AVATAR_CONSTRUCTOR_PREVIEW2,
                        parsed.emojiId,
                    )
                )
            } else {
                view.setAnimatedEmojiDrawable(null)
                view.setEmojiColorFilter(null)
                MediaDataController.getInstance(account)
                    .setPlaceholderImageByIndex(view, parsed.pack, parsed.index, filter, resourcesProvider)
            }
            return true
        }
    }
}
