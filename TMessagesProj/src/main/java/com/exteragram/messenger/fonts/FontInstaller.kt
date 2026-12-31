/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts

import com.exteragram.messenger.FontMode
import com.exteragram.messenger.customFontId
import com.exteragram.messenger.fontMode
import com.exteragram.messenger.fonts.ui.FontInstallSheet
import com.exteragram.messenger.fonts.ui.FontUi
import com.exteragram.messenger.utils.chats.ChatUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLoader
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessageObject
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.BulletinFactory
import java.io.File
import java.util.Locale
import kotlin.math.abs

object FontInstaller {

    private const val PROGRESS_DELAY = 300L

    class Candidate(val font: FontFile, val meta: FontMeta? = null) {
        val family get() = meta?.family ?: CustomFonts.familyName(font)
        val weight get() = meta?.weight ?: font.weight
        val italic get() = meta?.italic ?: font.italic
    }

    @JvmStatic
    fun isFontFile(name: String?): Boolean {
        val lower = name?.lowercase(Locale.ROOT) ?: return false
        return lower.endsWith(".ttf") || lower.endsWith(".otf")
    }

    @JvmStatic
    fun open(fragment: BaseFragment, file: File, message: MessageObject?) {
        val siblings = albumFonts(fragment, message)
        if (siblings.isEmpty()) {
            prepare(fragment, file, listOf(file))
        } else {
            AlbumLoader(fragment, siblings) { files -> prepare(fragment, file, listOf(file) + files) }.start()
        }
    }

    private fun albumFonts(fragment: BaseFragment, message: MessageObject?): List<MessageObject> {
        val groupId = message?.groupId ?: return emptyList()
        if (groupId == 0L) return emptyList()
        val group = (fragment as? ChatActivity)?.getGroup(groupId) ?: return emptyList()
        return group.messages.filter {
            it.id != message.id && isFontFile(it.documentName) && (it.document?.size ?: Long.MAX_VALUE) <= FontFile.MAX_SIZE
        }
    }

    private fun prepare(fragment: BaseFragment, tapped: File, files: List<File>) {
        Utilities.globalQueue.postRunnable {
            val primary = CustomFonts.readFiles(listOf(tapped))
            val candidates = ArrayList<Candidate>()
            primary.files.firstOrNull()?.let { candidates.add(Candidate(it)) }
            if (candidates.isNotEmpty()) {
                for (file in files) {
                    if (file == tapped) continue
                    CustomFonts.readFiles(listOf(file)).files.firstOrNull()?.let { candidates.add(Candidate(it)) }
                }
            }
            if (candidates.isEmpty()) {
                AndroidUtilities.runOnUIThread {
                    val error = FontUi.errorText(CustomFonts.ImportResult(emptyList(), primary.failures))
                    FontUi.showError(fragment, error ?: getString(R.string.FontImportFailed))
                }
            } else {
                offer(fragment, candidates)
            }
        }
    }

    fun offer(fragment: BaseFragment, candidates: List<Candidate>) {
        val family = candidates.first().family
        val sample = candidates.filter { it.family == family }
            .let { faces -> faces.filter { !it.italic }.ifEmpty { faces } }
            .minByOrNull { abs(it.weight - 400) }
            ?.let { CustomFonts.sampleTypeface(it.font) }
        AndroidUtilities.runOnUIThread {
            val context = fragment.context
            if (context == null || !BulletinFactory.canShowBulletin(fragment)) return@runOnUIThread
            fragment.showDialog(FontInstallSheet(context, candidates, sample, fragment.resourceProvider) { apply ->
                install(fragment, candidates, apply)
            })
        }
    }

    private fun install(fragment: BaseFragment, candidates: List<Candidate>, apply: Boolean) {
        val family = candidates.first().family
        val existed = CustomFonts.list().any { it.name.equals(family, ignoreCase = true) }
        Utilities.globalQueue.postRunnable {
            val meta = HashMap<FontFile, FontMeta>()
            for (candidate in candidates) candidate.meta?.let { meta[candidate.font] = it }
            val result = CustomFonts.install(ParsedFonts(candidates.map { it.font }, emptyList(), meta))
            AndroidUtilities.runOnUIThread {
                val primary = result.fonts.firstOrNull { it.name.equals(family, ignoreCase = true) } ?: result.fonts.firstOrNull()
                val previousMode = fontMode
                val previousId = customFontId
                val applied = primary != null && apply && !CustomFonts.isActive(primary)
                if (applied) {
                    CustomFonts.select(FontMode.CUSTOM, primary)
                } else if (result.fonts.any(CustomFonts::isInUse)) {
                    CustomFonts.apply()
                }
                if (!BulletinFactory.canShowBulletin(fragment)) return@runOnUIThread
                if (primary == null) {
                    FontUi.showError(fragment, FontUi.errorText(result) ?: getString(R.string.FontImportFailed))
                    return@runOnUIThread
                }
                val text = if (result.fonts.size > 1) {
                    getString(R.string.FontsInstalled)
                } else {
                    LocaleController.formatString(if (existed) R.string.FontUpdated else R.string.FontInstalled, primary.name)
                }
                if (applied) {
                    FontUi.showApplied(fragment, text, previousMode, previousId)
                } else {
                    BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, text).show()
                }
            }
        }
    }

    private class AlbumLoader(
        private val fragment: BaseFragment,
        private val messages: List<MessageObject>,
        private val onDone: (List<File>) -> Unit,
    ) : NotificationCenter.NotificationCenterDelegate {

        private val account = fragment.currentAccount
        private val pending = HashMap<String, MessageObject>()
        private val files = ArrayList<File>()
        private var progress: AlertDialog? = null
        private var observing = false

        fun start() {
            for (message in messages) {
                val path = ChatUtils.getInstance().getPathToMessage(message)
                val document = message.document
                if (!path.isNullOrEmpty()) {
                    files.add(File(path))
                } else if (document != null) {
                    pending[FileLoader.getAttachFileName(document)] = message
                }
            }
            if (pending.isEmpty()) {
                onDone(files)
                return
            }
            val context = fragment.context ?: return
            observing = true
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoaded)
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoadFailed)
            progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER).apply {
                setOnCancelListener { stop() }
                showDelayed(PROGRESS_DELAY)
            }
            for (message in pending.values.toList()) {
                FileLoader.getInstance(account).loadFile(message.document, message, FileLoader.PRIORITY_NORMAL, 0)
            }
        }

        override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
            val name = args.getOrNull(0) as? String ?: return
            pending.remove(name) ?: return
            if (id == NotificationCenter.fileLoaded) {
                (args.getOrNull(1) as? File)?.takeIf(File::isFile)?.let(files::add)
            }
            if (pending.isEmpty() && observing) {
                stop()
                progress?.dismiss()
                onDone(files)
            }
        }

        private fun stop() {
            if (!observing) return
            observing = false
            NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoaded)
            NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoadFailed)
        }
    }
}
