/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.translator

import org.telegram.messenger.UserConfig
import org.telegram.messenger.Utilities
import org.telegram.tgnet.TLRPC

object NewsTranslationBridge {

    private const val FIRST_TAG = 0x6000000000000000L

    private var lastTag = FIRST_TAG

    @JvmStatic
    fun isAvailable(account: Int): Boolean = TranslationProviders.isChatTranslationUnlocked(account)

    @JvmStatic
    fun usesProvider(): Boolean = TranslationProviders.isAlternative()

    @JvmStatic
    fun keepsSettingsOnDevice(account: Int): Boolean = !UserConfig.getInstance(account).isPremium

    @JvmStatic
    fun translate(
        posts: List<TLRPC.Message>,
        toLang: String,
        onDone: Utilities.Callback2<List<TLRPC.TL_textWithEntities?>?, Boolean>
    ): Runnable {
        val tag = ++lastTag
        val sources = posts.map { post ->
            TLRPC.TL_textWithEntities().apply {
                text = post.message.orEmpty()
                entities = ArrayList(post.entities.orEmpty())
            }
        }
        ChatTranslationBridge.translate(tag, sources, toLang, FIRST_TAG) { translated, cancelled ->
            onDone.run(translated, cancelled)
        }
        return Runnable { ChatTranslator.cancel(tag) }
    }
}
