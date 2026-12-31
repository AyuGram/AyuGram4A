/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.nowplaying.ui

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.view.View
import androidx.core.content.ContextCompat
import com.exteragram.messenger.api.dto.GamePresenceInfoDTO
import com.exteragram.messenger.api.dto.NowPlayingInfoDTO
import com.exteragram.messenger.api.dto.ProfileDetailsDTO
import com.exteragram.messenger.api.dto.ProfileLinkDTO
import com.exteragram.messenger.api.model.GamePresenceServiceType
import com.exteragram.messenger.api.model.NowPlayingServiceType
import com.exteragram.messenger.nowplaying.NowPlayingController
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.profile.ProfileExtrasController
import com.exteragram.messenger.profile.ui.ProfileLinkCell
import com.exteragram.messenger.profile.ui.ProfileLinkDialog
import com.exteragram.messenger.profile.ui.SteamProfileDialog
import com.exteragram.messenger.utils.ui.AddButtonDrawable
import kotlinx.coroutines.Job
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.BotWebViewVibrationEffect
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.ActionBar.ActionBarMenuOnItemClick
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.EditTextCell
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.CircularProgressDrawable
import org.telegram.ui.Components.CrossfadeDrawable
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.concurrent.atomic.AtomicInteger

class SetupNowPlayingActivity : BasePreferencesActivity() {
    private lateinit var nowPlayingEdit: EditTextCell
    private var addLinkIcon: AddButtonDrawable? = null
    private var loadJob: Job? = null
    private var steamName: String? = null
    private var loadingDetails = false
    private var loadFailed = false
    private var saving = false

    private data class ProfileSetupState(
        val serviceType: NowPlayingServiceType,
        val username: String,
        val steamIdentifier: String,
        val links: List<ProfileLinkDTO>
    )

    private var initialState: ProfileSetupState? = null
    private var currentState: ProfileSetupState = ProfileSetupState(
        serviceType = NowPlayingServiceType.NONE,
        username = "",
        steamIdentifier = "",
        links = emptyList()
    )

    private var doneCheckmark: Drawable? = null
    private var doneProgressDrawable: CircularProgressDrawable? = null
    private var doneButtonDrawable: CrossfadeDrawable? = null
    private var doneButton: ActionBarMenuItem? = null
    private var shiftDp = -4

    override fun getTitle() = getString(R.string.ProfileActivitySettings)

    override fun createView(context: Context): View {
        val cached = ProfileExtrasController.getCachedDetails(userConfig.clientUserId)
        if (initialState == null && cached != null) {
            val loaded = cached.toSetupState()
            initialState = loaded
            currentState = loaded
        }

        nowPlayingEdit = object : EditTextCell(
            context,
            getString(R.string.Username),
            false,
            false,
            50,
            resourceProvider
        ) {
            override fun onTextChanged(newText: CharSequence) {
                super.onTextChanged(newText)
                currentState = currentState.copy(username = newText.toString())
                checkDone(true)
            }
        }
        nowPlayingEdit.editText.isEnabled = !saving
        nowPlayingEdit.hideKeyboardOnEnter()
        nowPlayingEdit.text = currentState.username

        val contentView = super.createView(context)
        listView.allowReorder(!saving)
        listView.listenReorder { _, items ->
            val reordered = items.map { it.`object` as ProfileLinkDTO }
            currentState = currentState.copy(links = reordered)
            checkDone(true)
        }
        actionBar.setActionBarMenuOnItemClick(object : ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1 && onBackPressed(true)) finishFragment()
            }
        })

        val iconColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
        val checkmark = ContextCompat.getDrawable(context, R.drawable.ic_ab_done)?.mutate()
        checkmark?.colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY)
        val progress = CircularProgressDrawable(iconColor)
        doneCheckmark = checkmark
        doneProgressDrawable = progress
        doneButtonDrawable = CrossfadeDrawable(checkmark, progress)
        doneButton = actionBar.menu.addItemWithWidth(
            0,
            doneButtonDrawable,
            dp(56f),
            getString(R.string.Done)
        )
        doneButton?.setOnClickListener { processDone() }
        checkDone(false)

        loadInitialState(silent = initialState != null)
        return contentView
    }

    override fun onFragmentDestroy() {
        loadJob?.cancel()
        loadJob = null
        super.onFragmentDestroy()
    }

    override fun onBackPressed(invoked: Boolean): Boolean {
        if (!super.onBackPressed(invoked) || saving) return false
        if (!hasUnsavedChanges()) return true
        if (invoked) {
            showDialog(AlertDialog.Builder(parentActivity, resourceProvider)
                .setTitle(getString(R.string.DiscardChanges))
                .setMessage(getString(R.string.PhotoEditorDiscardAlert))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Discard)) { _, _ -> finishFragment() }
                .create())
        }
        return false
    }

    private fun hasUnsavedChanges(): Boolean {
        val initial = initialState ?: return false
        return initial.serviceType != currentState.serviceType
                || initial.username.trim() != currentState.username.trim()
                || initial.steamIdentifier.trim() != currentState.steamIdentifier.trim()
                || initial.links != currentState.links
    }

    private fun ProfileDetailsDTO.toSetupState(): ProfileSetupState {
        val np = nowPlaying
        val gp = gamePresence
        return ProfileSetupState(
            serviceType = np?.serviceType ?: NowPlayingServiceType.NONE,
            username = np?.username.orEmpty(),
            steamIdentifier = if (gp?.serviceType == GamePresenceServiceType.STEAM) gp.identifier.orEmpty() else "",
            links = links.orEmpty()
        )
    }

    private fun loadInitialState(silent: Boolean = false) {
        loadJob?.cancel()
        loadFailed = false
        loadingDetails = !silent
        listView.adapter.update(false)
        loadJob = ProfileExtrasController.loadOwnProfileDetails(currentAccount) { details ->
            if (fragmentView == null || isFinishing) return@loadOwnProfileDetails
            loadingDetails = false
            if (details == null) {
                if (initialState == null) {
                    loadFailed = true
                    listView.adapter.update(true)
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.ProfileActivityLoadError)).show()
                }
                return@loadOwnProfileDetails
            }
            val loaded = details.toSetupState()
            val userAlreadyEdited = initialState != null && initialState != currentState
            if (!userAlreadyEdited) {
                currentState = loaded
                initialState = loaded
                nowPlayingEdit.text = loaded.username
                listView.adapter.update(true)
                checkDone(false)
            }
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val state = currentState
        val isInitialLoading = loadingDetails && initialState == null

        if (loadFailed && initialState == null) {
            items.add(UItem.asButton(ID_RETRY, R.drawable.msg_retry, getString(R.string.Retry)).accent())
            items.add(UItem.asShadow(getString(R.string.ProfileActivityLoadError)))
            return
        }

        items.add(UItem.asHeader(getString(R.string.ProfileActivityHeader)))
        val steamValue = if (isInitialLoading) "" else {
            steamName ?: ProfileExtrasController.normalizeSteamIdentifier(state.steamIdentifier) ?: getString(R.string.ProfileSteamConnect)
        }
        items.add(
            UItem.asButton(ID_STEAM, R.drawable.msg_gamepad, getString(R.string.SteamPresence), steamValue)
                .onBind { view -> (view as? TextCell)?.setDrawLoading(isInitialLoading, 52, true) }
        )
        val musicValue = if (isInitialLoading) "" else state.serviceType.displayName
        items.add(
            UItem.asButton(ID_MUSIC, R.drawable.msg_voice_headphones, getString(R.string.ProfileMusicService), musicValue)
                .onBind { view -> (view as? TextCell)?.setDrawLoading(isInitialLoading, 52, true) }
        )
        if (!isInitialLoading && state.serviceType != NowPlayingServiceType.NONE) {
            items.add(UItem.asCustom(ID_USERNAME, nowPlayingEdit))
            val nowPlayingInfo: CharSequence = AndroidUtilities.replaceSingleTag(
                getString(R.string.EnterUsernameInfo)
            ) {
                val url = when (currentState.serviceType) {
                    NowPlayingServiceType.LAST_FM -> "https://www.last.fm/"
                    NowPlayingServiceType.STATS_FM -> "https://stats.fm/"
                    NowPlayingServiceType.LISTENBRAINZ -> "https://listenbrainz.org/"
                    NowPlayingServiceType.NONE -> return@replaceSingleTag
                }
                Browser.openUrl(parentActivity, url)
            }
            items.add(UItem.asShadow(nowPlayingInfo))
        } else {
            items.add(UItem.asShadow(getString(R.string.SelectServiceInfo)))
        }

        items.add(UItem.asHeader(getString(R.string.ProfileLinks)))
        if (state.links.size < MAX_LINKS) {
            val icon = addLinkIcon ?: AddButtonDrawable(context).also { addLinkIcon = it }
            icon.updateColors(resourceProvider)
            items.add(UItem.asButton(ID_ADD_LINK, icon, getString(R.string.ProfileLinksAdd)).accent())
        }
        if (state.links.size > 1) adapter.reorderSectionStart()
        for (link in state.links) {
            items.add(ProfileLinkCell.Factory.of(ID_LINK, link, currentAccount) { showLinkOptions(it, link) })
        }
        if (state.links.size > 1) adapter.reorderSectionEnd()
        items.add(UItem.asShadow(getString(R.string.ProfileLinksHint)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (saving || (loadingDetails && initialState == null)) return
        when (item.id) {
            ID_RETRY -> loadInitialState(silent = false)
            ID_MUSIC -> {
                val services = NowPlayingServiceType.entries
                showListDialog(item, services.map { it.displayName }.toTypedArray(), getString(R.string.SelectService), currentState.serviceType.ordinal) { index ->
                    currentState = currentState.copy(serviceType = services[index])
                    if (services[index] == NowPlayingServiceType.NONE) {
                        AndroidUtilities.hideKeyboard(nowPlayingEdit.editText)
                        currentState = currentState.copy(username = initialState?.username.orEmpty())
                        nowPlayingEdit.text = currentState.username
                    }
                    listView.adapter.update(true)
                    checkDone(true)
                }
            }
            ID_STEAM -> {
                val activity = parentActivity ?: return
                SteamProfileDialog(this, activity, currentState.steamIdentifier) { value, name ->
                    currentState = currentState.copy(steamIdentifier = value)
                    steamName = name
                    refresh()
                }.show()
            }
            ID_ADD_LINK -> editLink(null)
            ID_LINK -> editLink(item.`object` as ProfileLinkDTO)
        }
    }

    override fun onThemeColorsChanged() {
        super.onThemeColorsChanged()
        addLinkIcon?.updateColors(resourceProvider)
        val iconColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
        doneCheckmark?.colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY)
        doneProgressDrawable?.setColor(iconColor)
        doneButtonDrawable?.invalidateSelf()
    }

    private fun editLink(link: ProfileLinkDTO?) {
        val activity = parentActivity ?: return
        val links = currentState.links
        val index = if (link == null) -1 else links.indexOf(link)
        if (saving || (link != null && index < 0) || (link == null && links.size >= MAX_LINKS)) return
        ProfileLinkDialog(this, activity, links, index) {
            currentState = currentState.copy(links = it)
            refresh()
        }.show()
    }

    private fun showLinkOptions(view: View, link: ProfileLinkDTO) {
        if (saving || !view.isAttachedToWindow) return
        lateinit var options: ItemOptions
        options = ItemOptions.makeOptions(this, view)
            .setScrimViewBackground(listView.getClipBackground(view))
            .setDimAlpha(40)
            .add(R.drawable.msg_edit, getString(R.string.ProfileEditLink)) { editLink(link) }
            .add(R.drawable.msg_openin, getString(R.string.OpenLink)) {
                ProfileLinkCell.openLink(this, link.url)
            }
            .add(R.drawable.msg_copy, getString(R.string.CopyLink)) {
                if (AndroidUtilities.addToClipboard(link.url)) {
                    BulletinFactory.of(this).createCopyLinkBulletin().show()
                }
            }
            .add(R.drawable.msg_delete, getString(R.string.Remove), true) {
                options.setDrawScrim(false)
                currentState = currentState.copy(links = currentState.links.filterNot { it.url.equals(link.url, true) })
                refresh()
            }
        options.show()
    }

    private fun refresh() {
        listView.adapter.update(true)
        (listView.findViewByItemId(ID_ADD_LINK) as? TextCell)?.setNeedDivider(currentState.links.isNotEmpty())
        val lastLink = currentState.links.lastOrNull()
        for (link in currentState.links) {
            (listView.findViewByItemObject(link) as? ProfileLinkCell)?.setNeedDivider(link !== lastLink)
        }
        checkDone(true)
    }

    private fun processDone() {
        val initial = initialState ?: return
        if (saving) return

        val username = currentState.username.trim()
        if (currentState.serviceType != NowPlayingServiceType.NONE && username.isEmpty()) {
            BotWebViewVibrationEffect.APP_ERROR.vibrate()
            scrollToItem(ID_USERNAME)
            nowPlayingEdit.editText.requestFocus()
            AndroidUtilities.showKeyboard(nowPlayingEdit.editText)
            AndroidUtilities.shakeViewSpring(nowPlayingEdit, (-shiftDp).also { shiftDp = it }.toFloat())
            return
        }

        val musicChanged = initial.serviceType != currentState.serviceType || initial.username.trim() != username
        val steamTrimmed = currentState.steamIdentifier.trim()
        val steamChanged = initial.steamIdentifier.trim() != steamTrimmed
        val linksChanged = initial.links != currentState.links

        if (!musicChanged && !steamChanged && !linksChanged) {
            finishFragment()
            return
        }

        val snapshot = currentState.copy(username = username, steamIdentifier = steamTrimmed)
        saving = true
        listView.allowReorder(false)
        nowPlayingEdit.editText.isEnabled = false
        doneButtonDrawable?.animateToProgress(1f)

        val selfId = userConfig.clientUserId
        val account = currentAccount
        val pending = AtomicInteger(
            (if (musicChanged) 1 else 0) +
                (if (steamChanged) 1 else 0) +
                (if (linksChanged) 1 else 0)
        )
        var anyFailed = false
        var savedState = initial

        fun onPartDone(ok: Boolean, onSuccess: (ProfileSetupState) -> ProfileSetupState) {
            AndroidUtilities.runOnUIThread {
                if (ok) {
                    savedState = onSuccess(savedState)
                } else {
                    anyFailed = true
                }
                if (pending.decrementAndGet() == 0) {
                    val savedDetails = ProfileDetailsDTO(
                        id = selfId,
                        nowPlaying = NowPlayingInfoDTO(
                            savedState.serviceType,
                            if (savedState.serviceType == NowPlayingServiceType.NONE) null else savedState.username
                        ),
                        gamePresence = if (savedState.steamIdentifier.isBlank()) {
                            GamePresenceInfoDTO(GamePresenceServiceType.NONE, null)
                        } else {
                            GamePresenceInfoDTO(GamePresenceServiceType.STEAM, savedState.steamIdentifier)
                        },
                        links = savedState.links
                    )
                    ProfileExtrasController.invalidate(selfId, clearDetails = true)
                    ProfileExtrasController.cacheDetails(selfId, savedDetails)
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.nowPlayingUpdated, savedState.serviceType)
                    if (fragmentView == null || isFinishing) return@runOnUIThread
                    initialState = savedState
                    if (anyFailed) {
                        saving = false
                        listView.allowReorder(true)
                        nowPlayingEdit.editText.isEnabled = true
                        doneButtonDrawable?.animateToProgress(0f)
                        checkDone(true)
                        BulletinFactory.of(this).createErrorBulletin(getString(R.string.UnknownError)).show()
                    } else {
                        finishFragment()
                    }
                }
            }
        }

        if (musicChanged) {
            val dto = NowPlayingInfoDTO(
                snapshot.serviceType,
                if (snapshot.serviceType == NowPlayingServiceType.NONE) null else snapshot.username
            )
            NowPlayingController.updateNowPlayingInfo(dto, currentAccount) { ok ->
                onPartDone(ok) { it.copy(serviceType = snapshot.serviceType, username = snapshot.username) }
            }
        }

        if (steamChanged) {
            val dto = if (snapshot.steamIdentifier.isEmpty()) {
                GamePresenceInfoDTO(GamePresenceServiceType.NONE, null)
            } else {
                GamePresenceInfoDTO(GamePresenceServiceType.STEAM, snapshot.steamIdentifier)
            }
            ProfileExtrasController.updateGamePresence(currentAccount, dto) { ok ->
                onPartDone(ok) { it.copy(steamIdentifier = snapshot.steamIdentifier) }
            }
        }

        if (linksChanged) {
            ProfileExtrasController.updateProfileLinks(currentAccount, snapshot.links) { ok ->
                onPartDone(ok) { it.copy(links = snapshot.links) }
            }
        }
    }

    private fun checkDone(animated: Boolean) {
        val button = doneButton ?: return
        val hasChanges = hasUnsavedChanges()
        button.isEnabled = hasChanges
        AndroidUtilities.updateViewVisibilityAnimated(button, hasChanges, .5f, true, 1f, animated) {
            actionBar.requestLayout()
        }
    }

    private companion object {
        const val ID_MUSIC = 100
        const val ID_RETRY = 101
        const val ID_USERNAME = 102
        const val ID_STEAM = 200
        const val ID_ADD_LINK = 300
        const val ID_LINK = 400
        const val MAX_LINKS = 4
    }
}
