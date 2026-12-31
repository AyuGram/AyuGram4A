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
import android.view.View
import com.exteragram.messenger.fonts.CustomFont
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.fonts.FontFace
import com.exteragram.messenger.fonts.FontFile
import com.exteragram.messenger.fonts.FontRole
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList
import java.util.Locale
import kotlin.math.abs

class FontStylesActivity(private val fontId: String) : BasePreferencesActivity() {

    private var preloading = false

    private val font: CustomFont?
        get() = CustomFonts.cachedFind(fontId)

    override fun getTitle(): String = font?.name ?: getString(R.string.Fonts)

    override fun createView(context: Context): View {
        val view = super.createView(context)
        if (CustomFonts.supportsFallbacks) {
            listView.allowReorder(true)
            listView.listenReorder(::onReorder)
        }
        return view
    }

    private fun requestPreload() {
        if (preloading) return
        preloading = true
        CustomFonts.preloadStylesAsync(fontId) {
            preloading = false
            if (fragmentView != null) {
                font?.let { actionBar?.setTitle(it.name) }
                listView.adapter?.update(false)
            }
        }
    }

    private class EditableRole(val face: FontFace, val role: FontRole, val editable: Boolean)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val font = font
        if (font == null) {
            if (CustomFonts.cachedList() == null) requestPreload()
            return
        }
        if (font.faces.any { CustomFonts.cachedAxes(font, it) == null }) {
            requestPreload()
            return
        }
        var hasEditable = false
        var needsTypefacePreload = false
        items.add(UItem.asHeader(getString(R.string.FontStyles)))
        for (face in font.faces) {
            val roles = CustomFonts.roles(font, face)
            if (CustomFonts.canEditVariations(font, face) && roles.any { CustomFonts.editableAxes(font, face, it).isNotEmpty() }) {
                hasEditable = true
                for (role in roles) {
                    val editable = CustomFonts.editableAxes(font, face, role).isNotEmpty()
                    val cached = CustomFonts.hasCachedRoleTypeface(font, role)
                    if (!cached) needsTypefacePreload = true
                    val roleTypeface = if (cached) CustomFonts.cachedRoleTypeface(font, role) else null
                    items.add(
                        FontCell.Factory.of(
                            ROLE_ID_FLAG or (((face.file.hashCode() and 0x03ffffff) xor (role.ordinal shl 26))),
                            FontCell.Data(
                                title = roleTitle(role),
                                subtitle = roleSummary(font, face, role),
                                sample = roleTypeface,
                                titleTypeface = roleTypeface,
                                radio = false,
                                pending = !cached,
                            ),
                            tag = EditableRole(face, role, editable),
                        )
                    )
                }
            } else {
                val cached = CustomFonts.hasCachedFaceTypeface(font, face)
                if (!cached) needsTypefacePreload = true
                items.add(
                    FontCell.Factory.of(
                        FACE_ID_FLAG or (face.file.hashCode() and FACE_ID_MASK),
                        FontCell.Data(
                            title = face.style,
                            subtitle = rolesLabel(roles),
                            sample = if (cached) CustomFonts.cachedFaceTypeface(font, face) else null,
                            radio = false,
                            pending = !cached,
                        ),
                        tag = face,
                    )
                )
            }
        }
        items.add(FontUi.addButton(this, ID_ADD, getString(R.string.FontAddStyle)))
        items.add(UItem.asShadow(getString(if (hasEditable) R.string.FontStylesVariableInfo else R.string.FontStylesInfo)))
        if (CustomFonts.supportsFallbacks) {
            items.add(UItem.asHeader(getString(R.string.FontFallbacks)))
            adapter.reorderSectionStart()
            for (fallback in CustomFonts.fallbacks(font)) {
                val cached = CustomFonts.hasCachedPreview(fallback)
                if (!cached) needsTypefacePreload = true
                items.add(
                    FontCell.Factory.of(
                        FALLBACK_ID_FLAG or (fallback.id.hashCode() and FALLBACK_ID_MASK),
                        FontCell.Data(
                            title = fallback.name,
                            subtitle = FontUi.stylesLabel(fallback.isVariable, fallback.faces.size),
                            sample = if (cached) CustomFonts.cachedPreviewTypeface(fallback) else null,
                            radio = false,
                            pending = !cached,
                            reorder = true,
                        ),
                        tag = fallback,
                    )
                )
            }
            adapter.reorderSectionEnd()
            items.add(FontUi.addButton(this, ID_ADD_FALLBACK, getString(R.string.FontAddFallback)))
            items.add(UItem.asShadow(getString(R.string.FontFallbacksInfo)))
        }
        items.add(uButton(ID_SHARE, getString(R.string.FontShare), R.drawable.msg_share, searchable = false))
        items.add(uButton(ID_DELETE, getString(R.string.DeleteFont), R.drawable.msg_delete, red = true, searchable = false))
        items.add(UItem.asShadow())
        if (needsTypefacePreload) requestPreload()
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            ID_ADD -> FontUi.openPicker(this, STYLE_PICKER)
            ID_ADD_FALLBACK -> showFallbackCandidates(view)
            ID_SHARE -> font?.let { FontUi.share(this, it) }
            ID_DELETE -> font?.let { FontsActivity.confirmDelete(this, it, ::finishFragment) }
            else -> when (val tag = item.`object`) {
                is EditableRole -> {
                    if (tag.editable) {
                        presentFragment(FontVariationsActivity(fontId, tag.role))
                    } else {
                        showFaceOptions(tag.face, view)
                    }
                }
                is FontFace -> showFaceOptions(tag, view)
                is CustomFont -> showFallbackOptions(tag, view)
            }
        }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean = when (val tag = item.`object`) {
        is EditableRole -> {
            showFaceOptions(tag.face, view, if (tag.editable) tag.role else null)
            true
        }
        is FontFace -> {
            showFaceOptions(tag, view)
            true
        }
        else -> false
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (requestCode != STYLE_PICKER || resultCode != Activity.RESULT_OK) return
        val uris = FontUi.pickedUris(data)
        val font = font
        if (uris.isEmpty() || font == null) return
        FontsActivity.importFonts(this, uris, font) { result ->
            if (result.fonts.isEmpty()) return@importFonts
            if (CustomFonts.isInUse(font)) {
                CustomFonts.apply()
            } else if (fragmentView != null) {
                listView.adapter?.update(true)
            }
        }
    }

    private fun showFaceOptions(face: FontFace, view: View, editRole: FontRole? = null) {
        ItemOptions.makeOptions(this, view).apply {
            if (editRole != null) {
                add(R.drawable.msg_customize, getString(R.string.FontCustomize)) { presentFragment(FontVariationsActivity(fontId, editRole)) }
            }
            add(R.drawable.msg_share, getString(R.string.ShareFile)) { font?.let { FontUi.share(this@FontStylesActivity, it, listOf(face)) } }
            add(R.drawable.msg_delete, getString(R.string.Delete), true) { removeFace(face) }
            setScrimViewBackground(listView.getClipBackground(view))
            setDismissOnMoveOutside(true)
            show()
        }
    }

    private fun removeFace(face: FontFace) {
        val font = font ?: return
        if (font.faces.size <= 1) {
            FontsActivity.confirmDelete(this, font, ::finishFragment)
            return
        }
        CustomFonts.removeFaceAsync(font, face) { applied ->
            if (!applied && fragmentView != null) listView.adapter?.update(true)
        }
    }

    private fun showFallbackCandidates(view: View) {
        val font = font ?: return
        val candidates = CustomFonts.fallbackCandidates(font)
        if (candidates.isEmpty()) {
            if (BulletinFactory.canShowBulletin(this)) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.FontFallbackNoFonts)).show()
            }
            return
        }
        ItemOptions.makeOptions(this, view).apply {
            for (candidate in candidates) {
                add(candidate.name) { setFallbacks(font.fallbacks + candidate.id) }
            }
            setScrimViewBackground(listView.getClipBackground(view))
            setDismissOnMoveOutside(true)
            show()
        }
    }

    private fun showFallbackOptions(fallback: CustomFont, view: View) {
        ItemOptions.makeOptions(this, view).apply {
            add(R.drawable.msg_edit, getString(R.string.FontStyles)) { presentFragment(FontStylesActivity(fallback.id)) }
            add(R.drawable.msg_cancel, getString(R.string.Remove), true) {
                font?.let { font -> setFallbacks(font.fallbacks - fallback.id) }
            }
            setScrimViewBackground(listView.getClipBackground(view))
            setDismissOnMoveOutside(true)
            show()
        }
    }

    private fun onReorder(sectionId: Int, items: ArrayList<UItem>) {
        val font = font ?: return
        val ids = items.mapNotNull { (it.`object` as? CustomFont)?.id }
        if (ids.isEmpty() || ids == CustomFonts.fallbacks(font).map { it.id }) return
        setFallbacks(ids)
    }

    private fun setFallbacks(ids: List<String>) {
        val font = font ?: return
        CustomFonts.setFallbacksAsync(font, ids) { applied ->
            if (!applied && fragmentView != null) listView.adapter?.update(true)
        }
    }

    private fun roleTitle(role: FontRole): String = getString(
        when (role) {
            FontRole.REGULAR -> R.string.FontRoleRegular
            FontRole.BOLD -> R.string.FontRoleBold
            FontRole.ITALIC -> R.string.FontRoleItalic
            FontRole.BOLD_ITALIC -> R.string.FontRoleBoldItalic
        }
    )

    private fun roleSummary(font: CustomFont, face: FontFace, role: FontRole): String {
        val parts = ArrayList<String>(4)
        if (face.hasWeightAxis) {
            val weight = CustomFonts.resolvedWeight(font, role) ?: face.weight
            parts.add(LocaleController.formatString(R.string.FontAxisWeightShort, weight))
        }
        val axes = CustomFonts.editableAxes(font, face, role)
        if (CustomFonts.supportsSlantEdit(face, role)) {
            val slantAxis = axes.firstOrNull { it.tag == FontFile.AXIS_SLANT }
            if (slantAxis != null) {
                val slant = CustomFonts.effectiveAxisValue(font, face, role, slantAxis)
                if (abs(slant) >= CustomFonts.AXIS_EPSILON) {
                    parts.add("${CustomFonts.formatAxisValue(slant)}°")
                }
            }
        }
        val overrides = font.variations[role]
        if (!overrides.isNullOrEmpty()) {
            var extraCount = 0
            for (axis in axes) {
                if (axis.tag == FontFile.AXIS_WEIGHT || axis.tag == FontFile.AXIS_SLANT) continue
                val value = overrides[axis.tag] ?: continue
                if (extraCount < 2) {
                    parts.add("${FontUi.axisTitle(axis)} ${CustomFonts.formatAxisValue(value)}")
                    extraCount++
                }
            }
        }
        return if (parts.isEmpty()) getString(R.string.FontVariable) else parts.joinToString(", ")
    }

    private fun rolesLabel(roles: List<FontRole>): String {
        if (roles.isEmpty()) return getString(R.string.FontRoleUnused)
        if (roles.size == FontRole.entries.size) return getString(R.string.FontRoleAll)
        val names = roles.map(::roleTitle)
        return names.first() + names.drop(1).joinToString("") { ", " + it.lowercase(Locale.getDefault()) }
    }

    private companion object {
        const val STYLE_PICKER = 0x6673
        const val ID_ADD = 1
        const val ID_DELETE = 2
        const val ID_SHARE = 3
        const val ID_ADD_FALLBACK = 4
        const val ROLE_ID_FLAG = 0x10000000
        const val FALLBACK_ID_FLAG = 0x20000000
        const val FALLBACK_ID_MASK = 0x1fffffff
        const val FACE_ID_FLAG = 0x40000000
        const val FACE_ID_MASK = 0x3fffffff
    }
}
