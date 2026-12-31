/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.exteragram.messenger.FontMode
import com.exteragram.messenger.customFontId
import com.exteragram.messenger.fontMode
import com.exteragram.messenger.fonts.CustomFont
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.chats.components.MessagesPreviewCell
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.LinkSpanDrawable
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class FontsActivity : BasePreferencesActivity() {

    private var previewCell: MessagesPreviewCell? = null
    private var warningCell: View? = null
    private var loadingList = false
    private var preloadingPreviews = false

    override fun getTitle(): String = getString(R.string.Fonts)

    override fun createView(context: Context): View {
        previewCell = MessagesPreviewCell(context, parentLayout, MessagesPreviewCell.TYPE_FONT)
        warningCell = createWarningCell(context)
        return super.createView(context)
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val fonts = CustomFonts.cachedList()
        val selected = if (fontMode == FontMode.CUSTOM) CustomFonts.cachedFind(customFontId) else null
        val cyrillicMatters = CustomFonts.cyrillicMatters()

        items.add(UItem.asCustom(ID_PREVIEW, previewCell))
        items.add(UItem.asShadow())

        if (cyrillicMatters && selected != null && !CustomFonts.coversCyrillic(selected)) {
            items.add(UItem.asCustom(ID_WARNING, warningCell))
            items.add(UItem.asShadow())
        }

        items.add(UItem.asHeader(getString(R.string.FontsApp)))
        items.add(
            FontCell.Factory.of(
                ID_BUILT_IN,
                FontCell.Data(getString(R.string.FontBuiltIn), null, FontUi.builtInTypeface, FontUi.builtInTypeface),
                fontMode == FontMode.BUILT_IN || (fontMode == FontMode.CUSTOM && fonts != null && selected == null),
            )
        )
        items.add(
            FontCell.Factory.of(
                ID_SYSTEM,
                FontCell.Data(getString(R.string.FontSystem), null, FontUi.systemTypeface, FontUi.systemTypeface),
                fontMode == FontMode.SYSTEM,
            )
        )
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.FontsCustom)))
        if (fonts == null) {
            if (!loadingList) {
                loadingList = true
                CustomFonts.preloadListAsync {
                    loadingList = false
                    if (fragmentView != null) listView.adapter?.update(false)
                }
            }
        } else {
            for (font in fonts) {
                items.add(FontUi.cell(CUSTOM_ID_FLAG or (font.id.hashCode() and CUSTOM_ID_MASK), font, selected?.id == font.id, cyrillicMatters))
            }
            if (fonts.any { !CustomFonts.hasCachedPreview(it) } && !preloadingPreviews) {
                preloadingPreviews = true
                CustomFonts.preloadPreviewsAsync(fonts) {
                    preloadingPreviews = false
                    if (fragmentView != null) listView.adapter?.update(false)
                }
            }
        }
        items.add(FontUi.addButton(this, ID_ADD, getString(R.string.FontAdd)))
        items.add(UItem.asShadow(getString(R.string.FontsInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            ID_BUILT_IN -> select(FontMode.BUILT_IN, null)
            ID_SYSTEM -> select(FontMode.SYSTEM, null)
            ID_ADD -> showAddOptions(view)
            else -> (item.`object` as? CustomFont)?.let { select(FontMode.CUSTOM, it) }
        }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        val font = item.`object` as? CustomFont ?: return false
        ItemOptions.makeOptions(this, view).apply {
            add(R.drawable.msg_edit, getString(R.string.FontStyles)) { presentFragment(FontStylesActivity(font.id)) }
            add(R.drawable.msg_share, getString(R.string.ShareFile)) { FontUi.share(this@FontsActivity, font) }
            add(R.drawable.msg_delete, getString(R.string.Delete), true) { confirmDelete(this@FontsActivity, font) }
            setScrimViewBackground(listView.getClipBackground(view))
            setDismissOnMoveOutside(true)
            show()
        }
        return true
    }

    private fun showAddOptions(view: View) {
        ItemOptions.makeOptions(this, view).apply {
            add(R.drawable.msg_sendfile, getString(R.string.FontFromFile)) { FontUi.openPicker(this@FontsActivity, FONT_PICKER) }
            add(R.drawable.msg_language, getString(R.string.FontFromGoogle)) { presentFragment(GoogleFontsActivity()) }
            setScrimViewBackground(listView.getClipBackground(view))
            setDismissOnMoveOutside(true)
            show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (fragmentView != null) listView.adapter?.update(false)
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (requestCode != FONT_PICKER || resultCode != Activity.RESULT_OK) return
        val uris = FontUi.pickedUris(data)
        if (uris.isEmpty()) return
        importFonts(this, uris, null) { result ->
            val current = selectedFont()?.id
            val previousMode = fontMode
            val previousId = customFontId
            val imported = result.fonts.singleOrNull()
            if (imported != null && imported.id != current) {
                CustomFonts.select(FontMode.CUSTOM, imported)
                showUndo(previousMode, previousId)
            } else if (result.fonts.any(CustomFonts::isInUse)) {
                CustomFonts.apply()
            }
            if (fragmentView != null) listView.adapter?.update(true)
        }
    }

    private fun select(mode: FontMode, font: CustomFont?) {
        val current = selectedFont()
        if (mode == FontMode.CUSTOM) {
            if (current?.id == font?.id) {
                font?.let { presentFragment(FontStylesActivity(it.id)) }
                return
            }
        } else if (current == null && (mode == FontMode.SYSTEM) == (fontMode == FontMode.SYSTEM)) {
            return
        }
        val previousMode = fontMode
        val previousId = customFontId
        AndroidUtilities.runOnUIThread {
            CustomFonts.select(mode, font)
            showUndo(previousMode, previousId)
        }
    }

    private fun showUndo(mode: FontMode, fontId: String?) {
        FontUi.showApplied(this, getString(R.string.FontChanged), mode, fontId)
    }

    private fun createWarningCell(context: Context): View {
        val layout = LinearLayout(context)
        layout.orientation = LinearLayout.HORIZONTAL
        layout.setPadding(dp(21f), dp(13f), dp(21f), dp(13f))

        val icon = ImageView(context)
        icon.setImageResource(R.drawable.warning_sign)
        icon.colorFilter = PorterDuffColorFilter(getThemedColor(Theme.key_text_RedRegular), PorterDuff.Mode.SRC_IN)
        layout.addView(icon, LayoutHelper.createLinear(24, 24, Gravity.CENTER_VERTICAL, 0, 0, 16, 0))

        val text = LinkSpanDrawable.LinksTextView(context, resourceProvider)
        text.typeface = FontUi.systemTypeface
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        text.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))
        text.setLinkTextColor(getThemedColor(Theme.key_windowBackgroundWhiteLinkText))
        text.text = if (CustomFonts.supportsFallbacks) {
            AndroidUtilities.replaceArrows(AndroidUtilities.replaceSingleTag(getString(R.string.FontNoCyrillicFallback)) {
                selectedFont()?.let { presentFragment(FontStylesActivity(it.id)) }
            }, true)
        } else {
            getString(R.string.FontNoCyrillic)
        }
        layout.addView(text, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL))
        return layout
    }

    companion object {
        private const val FONT_PICKER = 0x666f
        private const val ID_PREVIEW = 1
        private const val ID_WARNING = 2
        private const val ID_BUILT_IN = 3
        private const val ID_SYSTEM = 4
        private const val ID_ADD = 5
        private const val CUSTOM_ID_FLAG = 0x40000000
        private const val CUSTOM_ID_MASK = 0x3fffffff
        private const val PROGRESS_DELAY = 300L

        private fun selectedFont(): CustomFont? =
            if (fontMode == FontMode.CUSTOM) CustomFonts.selected() else null

        @JvmStatic
        fun currentFontName(): String = selectedFont()?.name ?: getString(
            if (fontMode == FontMode.SYSTEM) R.string.FontSystem else R.string.FontBuiltIn
        )

        internal fun importFonts(
            fragment: BasePreferencesActivity,
            uris: List<Uri>,
            into: CustomFont?,
            onDone: (CustomFonts.ImportResult) -> Unit,
        ) {
            val context = fragment.context ?: return
            val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
            progress.setCanCancel(false)
            progress.showDelayed(PROGRESS_DELAY)
            Utilities.globalQueue.postRunnable {
                val result = CustomFonts.install(CustomFonts.readUris(uris), into)
                AndroidUtilities.runOnUIThread {
                    progress.dismiss()
                    onDone(result)
                    FontUi.errorText(result)?.let { FontUi.showError(fragment, it) }
                }
            }
        }

        internal fun confirmDelete(fragment: BasePreferencesActivity, font: CustomFont, onDeleted: (() -> Unit)? = null) {
            val dialog = AlertDialog.Builder(fragment.parentActivity, fragment.resourceProvider)
                .setTitle(getString(R.string.DeleteFont))
                .setMessage(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.DeleteFontInfo, font.name)))
                .setPositiveButton(getString(R.string.Delete)) { _, _ ->
                    CustomFonts.deleteAsync(font) {
                        if (onDeleted != null) {
                            if (!fragment.isFinished) onDeleted()
                        } else if (fragment.fragmentView != null) {
                            fragment.listView.adapter?.update(true)
                        }
                    }
                }
                .setNegativeButton(getString(R.string.Cancel), null)
                .makeRed(android.content.DialogInterface.BUTTON_POSITIVE)
                .show()
            fragment.setVisibleDialog(dialog)
        }
    }
}
