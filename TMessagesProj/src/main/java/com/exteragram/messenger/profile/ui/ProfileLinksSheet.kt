/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.profile.ui

import android.content.Context
import android.content.DialogInterface
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.exteragram.messenger.api.dto.ProfileLinkDTO
import com.exteragram.messenger.api.model.ProfileLinkType
import com.exteragram.messenger.profile.ProfileExtrasController
import kotlinx.coroutines.Job
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.BotWebViewVibrationEffect
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import java.net.URI
import java.util.Locale

private class DialogInput(
    val container: FrameLayout,
    val editText: EditTextBoldCursor
)

private fun createDialogInput(
    context: Context,
    provider: Theme.ResourcesProvider?,
    hint: CharSequence,
    inputType: Int
): DialogInput {
    val editText = EditTextBoldCursor(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
        setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider))
        setHintTextColor(Theme.getColor(Theme.key_groupcreate_hintText, provider))
        setHintColor(Theme.getColor(Theme.key_groupcreate_hintText, provider))
        this.hint = hint
        this.inputType = inputType
        imeOptions = EditorInfo.IME_ACTION_DONE
        isSingleLine = true
        isFocusable = true
        background = null
        setPadding(0, dp(12f), 0, dp(12f))
        setCursorWidth(1.5f)
        setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, provider))
    }
    val container = FrameLayout(context).apply {
        clipChildren = true
        clipToPadding = true
        setPadding(dp(16f), 0, dp(16f), 0)
        background = Theme.createRoundRectDrawable(
            dp(14f),
            Theme.multAlpha(Theme.getColor(Theme.key_dialogTextBlack, provider), 0.06f)
        )
        addView(editText, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        setOnClickListener {
            editText.requestFocus()
            AndroidUtilities.showKeyboard(editText)
        }
    }
    return DialogInput(container, editText)
}

internal class ProfileLinkDialog(
    private val fragment: BaseFragment,
    private val context: Context,
    private val links: List<ProfileLinkDTO>,
    private val index: Int,
    private val onChanged: (List<ProfileLinkDTO>) -> Unit
) {
    private val provider = fragment.resourceProvider
    private val urlField = createDialogInput(
        context, provider, getString(R.string.ProfileLinksUrlHint),
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    )
    private val input = urlField.editText
    private val titleField = createDialogInput(
        context, provider, getString(R.string.ProfileLinksTitleHint),
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    )
    private val titleInput = titleField.editText
    private val dialog: AlertDialog

    init {
        val link = links.getOrNull(index)
        input.imeOptions = EditorInfo.IME_ACTION_NEXT
        input.setText(link?.url.orEmpty())
        input.setSelection(input.length())
        input.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_NEXT && titleInput.requestFocus()
        }
        titleInput.filters = arrayOf(InputFilter.LengthFilter(32))
        titleInput.setText(link?.title.orEmpty())
        titleInput.setSelection(titleInput.length())
        titleInput.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            submit()
            true
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(urlField.container, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24f, 4f, 24f, 0f))
            addView(titleField.container, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24f, 8f, 24f, 9f))
        }
        dialog = AlertDialog.Builder(context, provider)
            .setTitle(getString(if (link == null) R.string.ProfileLinksAddTitle else R.string.ProfileEditLink))
            .setMessage(getString(R.string.ProfileLinksDialogInfo))
            .makeCustomMaxHeight()
            .setView(container)
            .setWidth(minOf(dp(320f), AndroidUtilities.displaySize.x * 85 / 100))
            .setPositiveButton(getString(R.string.Done)) { _, _ -> submit() }
            .setNegativeButton(getString(R.string.Cancel)) { d, _ -> d.dismiss() }
            .create()
        dialog.setDismissDialogByButtons(false)
        dialog.setOnShowListener {
            input.requestFocus()
            AndroidUtilities.showKeyboard(input)
        }
    }

    fun show() {
        fragment.showDialog(dialog) { AndroidUtilities.hideKeyboard(dialog.currentFocus ?: input) }
    }

    private fun showError(field: DialogInput, message: CharSequence) {
        field.editText.requestFocus()
        BotWebViewVibrationEffect.APP_ERROR.vibrate()
        AndroidUtilities.shakeViewSpring(field.container, 4f)
        dialog.setMessage(SpannableString(message).apply {
            setSpan(ForegroundColorSpan(Theme.getColor(Theme.key_text_RedRegular, provider)), 0, length, 0)
        })
    }

    private fun submit() {
        if (!dialog.isShowing) return
        val link = normalizeLink(input.text.toString())
        if (link == null) {
            showError(urlField, getString(R.string.ProfileLinksInvalid))
            return
        }
        if (links.indices.any { it != index && links[it].url.equals(link.url, true) }) {
            showError(urlField, getString(R.string.ProfileLinksDuplicate))
            return
        }
        val title = titleInput.text.toString().trim()
        if (title.length > 32 || title.any { it.isISOControl() || it.code in 0x2028..0x202E || it.code in 0x2066..0x2069 }) {
            showError(titleField, getString(R.string.ProfileLinksTitleInvalid))
            return
        }
        val existingIcon = links.getOrNull(index)?.takeIf { it.url.equals(link.url, true) }?.icon
        val named = link.copy(title = title.takeIf { it.isNotBlank() }, icon = existingIcon)
        onChanged(links.toMutableList().apply {
            if (index in indices) set(index, named) else add(named)
        })
        dialog.dismiss()
    }

    private fun normalizeLink(raw: String): ProfileLinkDTO? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 200) return null
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null
        val candidate = when {
            trimmed.startsWith('@') -> {
                val username = trimmed.drop(1)
                if (!publicUsername.matches(username)) return null
                "https://t.me/$username"
            }
            trimmed.contains("://") -> trimmed
            else -> "https://$trimmed"
        }
        val uri = try {
            URI.create(candidate)
        } catch (_: Throwable) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (uri.rawUserInfo != null || !isValidPublicHost(host) || candidate.length > 200) return null
        return ProfileLinkDTO(classifyLinkType(host.removePrefix("www.")), candidate)
    }

    private fun isValidPublicHost(host: String): Boolean {
        if (host.isEmpty() || host.length > 253
            || host.startsWith('.') || host.endsWith('.') || !host.contains('.')
            || host == "localhost" || host.endsWith(".localhost")
            || host.startsWith('[') || host.contains(':')
            || host.all { it.isDigit() || it == '.' }
        ) {
            return false
        }
        val labels = host.split('.')
        for (label in labels) {
            if (label.isEmpty() || label.length > 63 || label.startsWith('-') || label.endsWith('-')) {
                return false
            }
            if (label.any { !it.isLetterOrDigit() && it != '-' }) {
                return false
            }
        }
        val tld = labels.last()
        return tld.length >= 2 && !tld.all { it.isDigit() }
    }

    private fun classifyLinkType(host: String): ProfileLinkType {
        return when {
            host == "github.com" || host.endsWith(".github.com") -> ProfileLinkType.GITHUB
            host == "steamcommunity.com" || host == "store.steampowered.com" || host == "s.team" -> ProfileLinkType.STEAM
            host == "last.fm" || host.endsWith(".last.fm") -> ProfileLinkType.LAST_FM
            host == "stats.fm" || host.endsWith(".stats.fm") -> ProfileLinkType.STATS_FM
            host == "listenbrainz.org" || host.endsWith(".listenbrainz.org") -> ProfileLinkType.LISTENBRAINZ
            host == "youtube.com" || host == "youtu.be" || host == "m.youtube.com" -> ProfileLinkType.YOUTUBE
            host == "x.com" || host == "twitter.com" -> ProfileLinkType.X
            host == "twitch.tv" || host.endsWith(".twitch.tv") -> ProfileLinkType.TWITCH
            else -> ProfileLinkType.WEBSITE
        }
    }
}

internal class SteamProfileDialog(
    private val fragment: BaseFragment,
    private val context: Context,
    private val identifier: String,
    private val onChanged: (String, String?) -> Unit
) {
    private val provider = fragment.resourceProvider
    private val steamField = createDialogInput(
        context, provider, getString(R.string.SteamIdentifierHint),
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    )
    private val input = steamField.editText
    private val dialog: AlertDialog
    private var checking = false
    private var checkJob: Job? = null

    init {
        input.filters = arrayOf(InputFilter.LengthFilter(128))
        input.setText(identifier)
        input.setSelection(input.length())
        input.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            submit()
            true
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(steamField.container, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24f, 4f, 24f, 9f))
        }
        val builder = AlertDialog.Builder(context, provider)
            .setTitle(getString(R.string.SteamPresence))
            .setMessage(AndroidUtilities.replaceTags(getString(R.string.SteamPrivacyHint)))
            .makeCustomMaxHeight()
            .setView(container)
            .setWidth(minOf(dp(320f), AndroidUtilities.displaySize.x * 85 / 100))
            .setPositiveButton(getString(R.string.ProfileSteamConnect)) { _, _ -> submit() }
            .setNegativeButton(getString(R.string.Cancel)) { d, _ -> d.dismiss() }
        if (identifier.isNotBlank()) {
            builder.setNeutralButton(getString(R.string.Disconnect)) { d, _ ->
                onChanged("", null)
                d.dismiss()
            }
        }
        dialog = builder.create()
        dialog.setDismissDialogByButtons(false)
        dialog.setOnShowListener {
            input.requestFocus()
            AndroidUtilities.showKeyboard(input)
        }
    }

    fun show() {
        fragment.showDialog(dialog) {
            checkJob?.cancel()
            AndroidUtilities.hideKeyboard(dialog.currentFocus ?: input)
        }
        if (identifier.isNotBlank()) {
            (dialog.getButton(DialogInterface.BUTTON_NEUTRAL) as? TextView)
                ?.setTextColor(Theme.getColor(Theme.key_text_RedBold, provider))
        }
    }

    private fun setChecking(loading: Boolean) {
        checking = loading
        input.isEnabled = !loading
        (dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView)?.apply {
            isEnabled = !loading
            alpha = if (loading) 0.5f else 1f
            text = getString(if (loading) R.string.Loading else R.string.ProfileSteamConnect)
        }
    }

    private fun showError(message: CharSequence) {
        input.requestFocus()
        BotWebViewVibrationEffect.APP_ERROR.vibrate()
        AndroidUtilities.shakeViewSpring(steamField.container, 4f)
        dialog.setMessage(SpannableString(message).apply {
            setSpan(ForegroundColorSpan(Theme.getColor(Theme.key_text_RedRegular, provider)), 0, length, 0)
        })
    }

    private fun submit() {
        if (!dialog.isShowing || checking) return
        val value = input.text.toString().trim()
        if (value.isEmpty() || value.any { it.isWhitespace() }) {
            showError(getString(R.string.SteamIdentifierHint))
            return
        }
        setChecking(true)
        checkJob = ProfileExtrasController.checkSteamProfile(value) { result ->
            if (!dialog.isShowing || fragment.parentActivity == null) return@checkSteamProfile
            setChecking(false)
            if (value != input.text.toString().trim()) return@checkSteamProfile
            val name = result?.personaName ?: result?.steamId ?: value
            if (result?.status == "OK") {
                onChanged(ProfileExtrasController.normalizeSteamIdentifier(value) ?: value, name)
                dialog.dismiss()
                BulletinFactory.of(fragment).createSimpleBulletin(
                    R.raw.contact_check,
                    LocaleController.formatString(R.string.SteamCheckOk, name)
                ).show()
            } else {
                val error = when (result?.status) {
                    "PRIVATE" -> LocaleController.formatString(R.string.SteamCheckPrivate, name)
                    "NOT_FOUND" -> getString(R.string.SteamCheckNotFound)
                    "NO_API_KEY" -> getString(R.string.SteamCheckNoApiKey)
                    else -> getString(R.string.SteamCheckError)
                }
                showError(AndroidUtilities.replaceTags(error))
            }
        }
    }
}
