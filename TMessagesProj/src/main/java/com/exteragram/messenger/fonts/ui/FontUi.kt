/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import androidx.collection.LongSparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.exteragram.messenger.FontMode
import com.exteragram.messenger.fonts.CustomFont
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.fonts.FontFace
import com.exteragram.messenger.fonts.FontFile
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.utils.ui.AddButtonDrawable
import com.exteragram.messenger.utils.ui.FontUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Components.Bulletin
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.ShareAlert
import org.telegram.ui.Components.TypefaceSpan
import org.telegram.ui.Components.UItem

internal object FontUi {

    private const val ADD_ICON_LEFT = 20

    val builtInTypeface: Typeface by lazy { FontUtils.getFontFromAssets(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR) }
    val systemTypeface: Typeface get() = FontUtils.getSystemPreviewTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)
    val systemMediumTypeface: Typeface get() = FontUtils.getSystemPreviewTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM)

    fun stylesLabel(variable: Boolean, count: Int): String =
        if (variable) getString(R.string.FontVariable) else LocaleController.formatPluralString("FontStyles", count)

    fun axisTitle(axis: FontFile.Axis): String = when (axis.tag) {
        FontFile.AXIS_WEIGHT -> getString(R.string.FontAxisWeight)
        FontFile.AXIS_SLANT -> getString(R.string.FontAxisSlant)
        "wdth" -> getString(R.string.FontAxisWidth)
        "opsz" -> getString(R.string.FontAxisOpticalSize)
        "GRAD" -> getString(R.string.FontAxisGrade)
        "ROND" -> getString(R.string.FontAxisRoundness)
        "CASL" -> getString(R.string.FontAxisCasual)
        "MONO" -> getString(R.string.FontAxisMonospace)
        "CRSV" -> getString(R.string.FontAxisCursive)
        else -> axis.name?.takeIf(String::isNotBlank) ?: axis.tag
    }

    fun cell(id: Int, font: CustomFont, checked: Boolean, cyrillicMatters: Boolean): UItem {
        val warning = cyrillicMatters && !CustomFonts.coversCyrillic(font)
        val cached = CustomFonts.hasCachedPreview(font)
        return FontCell.Factory.of(
            id,
            FontCell.Data(
                title = font.name,
                subtitle = if (warning) getString(R.string.FontNoCyrillicShort) else stylesLabel(font.isVariable, font.faces.size),
                sample = if (cached) CustomFonts.cachedPreviewTypeface(font) else null,
                warning = warning,
                pending = !cached,
            ),
            checked,
            font,
        )
    }

    fun addButton(fragment: BaseFragment, id: Int, text: CharSequence): UItem {
        val icon = AddButtonDrawable(fragment.context)
        icon.updateColors(fragment.resourceProvider)
        return UItem.asButton(id, icon, text).accent().apply {
            pad = FontCell.TEXT_START.toInt()
            bind = Utilities.Callback { view -> (view as? TextCell)?.setImageLeft(ADD_ICON_LEFT) }
        }
    }

    fun errorText(result: CustomFonts.ImportResult): String? {
        if (result.failures.isEmpty()) return null
        val reason = result.failures.distinct().singleOrNull()
        return getString(
            when (reason) {
                FontFile.ERROR_WEB_FONT -> R.string.FontErrorWebFont
                FontFile.ERROR_COLLECTION -> R.string.FontErrorCollection
                FontFile.ERROR_TOO_LARGE -> R.string.FontErrorTooLarge
                FontFile.ERROR_UNSUPPORTED -> R.string.FontErrorUnsupported
                FontFile.ERROR_INVALID -> if (result.fonts.isEmpty() && result.failures.size == 1) R.string.FontImportFailed else R.string.FontImportSkipped
                else -> R.string.FontImportSkipped
            }
        )
    }

    fun openPicker(fragment: BaseFragment, requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            fragment.startActivityForResult(intent, requestCode)
        } catch (e: Exception) {
            FileLog.e(e)
        }
    }

    fun pickedUris(data: Intent?): List<Uri> {
        val uris = ArrayList<Uri>()
        data?.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let(uris::add)
            }
        }
        if (uris.isEmpty()) data?.data?.let(uris::add)
        return uris
    }

    fun showError(fragment: BaseFragment, text: String) {
        if (!BulletinFactory.canShowBulletin(fragment)) return
        useSystemFont(BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, text).setDuration(Bulletin.DURATION_PROLONG)).show()
    }

    fun showApplied(fragment: BaseFragment, text: String, previousMode: FontMode, previousId: String?) {
        if (!BulletinFactory.canShowBulletin(fragment)) return
        val bulletin = BulletinFactory.of(fragment).createSimpleBulletin(
            R.raw.contact_check, text, getString(R.string.Undo), Bulletin.DURATION_PROLONG
        ) {
            AndroidUtilities.runOnUIThread {
                val font = CustomFonts.find(previousId)
                if (previousMode == FontMode.CUSTOM && font == null) {
                    CustomFonts.select(FontMode.SYSTEM)
                } else {
                    CustomFonts.select(previousMode, font)
                }
            }
        }
        (bulletin.layout as? Bulletin.LottieLayout)?.textView?.text = systemTags(text)
        useSystemFont(bulletin).show()
    }

    fun share(fragment: BasePreferencesActivity, font: CustomFont, faces: List<FontFace> = font.faces) {
        Utilities.globalQueue.postRunnable {
            val paths = CustomFonts.export(font, faces).map { it.absolutePath }
            AndroidUtilities.runOnUIThread {
                val activity = fragment.parentActivity ?: return@runOnUIThread
                if (paths.isEmpty()) {
                    showError(fragment, getString(R.string.ErrorOccurred))
                    return@runOnUIThread
                }
                fragment.showDialog(object : ShareAlert(
                    activity, null, null, paths.first(), null, null, false, null, null, false, false, false, null, fragment.resourceProvider
                ) {
                    override fun getSendingFiles(): List<String> = paths

                    override fun sendFileWithCaption(): Boolean = true

                    override fun onSend(dids: LongSparseArray<TLGen_Dialog>?, count: Int, topic: TLRPC.TL_forumTopic?, showToast: Boolean) {
                        if (showToast) fragment.showSentBulletin(dids, R.string.FontSentToSavedMessages, R.string.FontSentToUser, R.string.FontSentToChats, top = false)
                    }
                })
            }
        }
    }

    private fun systemTags(text: String): CharSequence {
        val builder = SpannableStringBuilder()
        val parts = text.split("**")
        for ((index, part) in parts.withIndex()) {
            val start = builder.length
            builder.append(part)
            if (index % 2 == 1 && index < parts.size - 1) {
                builder.setSpan(TypefaceSpan(systemMediumTypeface), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return builder
    }

    fun useSystemFont(bulletin: Bulletin): Bulletin {
        bulletin.layout?.let(::useSystemFont)
        return bulletin
    }

    private fun useSystemFont(view: View) {
        if (view is TextView) {
            view.typeface = if (view.parent is Bulletin.UndoButton) systemMediumTypeface else systemTypeface
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) useSystemFont(view.getChildAt(i))
        }
    }
}
