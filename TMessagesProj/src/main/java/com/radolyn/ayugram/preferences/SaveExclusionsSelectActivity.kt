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

package com.radolyn.ayugram.preferences

import android.content.Context
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.radolyn.ayugram.SAVE_EXCLUSION_BOT_DIALOGS
import com.radolyn.ayugram.SAVE_EXCLUSION_BOT_MESSAGES
import com.radolyn.ayugram.SAVE_EXCLUSION_PRIVATE_CHANNELS
import com.radolyn.ayugram.SAVE_EXCLUSION_PRIVATE_CHATS
import com.radolyn.ayugram.SAVE_EXCLUSION_PRIVATE_GROUPS
import com.radolyn.ayugram.SAVE_EXCLUSION_PUBLIC_CHANNELS
import com.radolyn.ayugram.SAVE_EXCLUSION_PUBLIC_GROUPS
import com.radolyn.ayugram.SAVE_EXCLUSION_SECRET_CHATS
import com.radolyn.ayugram.utils.AyuLog
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ChatObject
import org.telegram.messenger.ContactsController
import org.telegram.messenger.DialogObject
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserObject
import org.telegram.messenger.Utilities
import org.telegram.tgnet.TLObject
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Adapters.SearchAdapterHelper
import org.telegram.ui.Cells.GraySectionCell
import org.telegram.ui.Cells.GroupCreateUserCell
import org.telegram.ui.Components.AvatarDrawable
import org.telegram.ui.Components.ColoredImageSpan
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.FlickerLoadingView
import org.telegram.ui.Components.FragmentFloatingButton
import org.telegram.ui.Components.FragmentSearchField
import org.telegram.ui.Components.FragmentSpansContainer
import org.telegram.ui.Components.GroupCreateSpan
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.StickerEmptyView
import org.telegram.ui.Components.inset.WindowAnimatedInsetsProvider
import org.telegram.ui.DialogsActivity
import org.telegram.ui.HeaderShadowView
import org.telegram.ui.LaunchActivity
import me.vkryl.android.animator.FactorAnimator
import java.util.concurrent.CountDownLatch

class SaveExclusionsSelectActivity(
    private val titleText: String,
    private val initialIds: Collection<Long>,
    private val initialFlags: Int,
    private val onDone: (ids: ArrayList<Long>, flags: Int) -> Unit,
) : BaseFragment(), NotificationCenter.NotificationCenterDelegate, FactorAnimator.Target, View.OnClickListener, WindowAnimatedInsetsProvider.Listener {

    companion object {
        class Category(val key: String, val flag: Int, val title: Int, val avatarType: Int, val colorIndex: Int = -1, val icon: Int = 0, val iconScale: Float = 1f)

        val categories = listOf(
            Category("ayu_private_chats", SAVE_EXCLUSION_PRIVATE_CHATS, R.string.MessageSavingSaveMediaInPrivateChats, AvatarDrawable.AVATAR_TYPE_FILTER_CONTACTS),
            Category("ayu_secret_chats", SAVE_EXCLUSION_SECRET_CHATS, R.string.SaveExclusionsSecretChats, AvatarDrawable.AVATAR_TYPE_NORMAL, colorIndex = 3, icon = R.drawable.msg_filled_lockedrecord, iconScale = 0.85f),
            Category("ayu_bot_dialogs", SAVE_EXCLUSION_BOT_DIALOGS, R.string.SaveExclusionsBotDialogs, AvatarDrawable.AVATAR_TYPE_FILTER_BOTS),
            Category("ayu_private_groups", SAVE_EXCLUSION_PRIVATE_GROUPS, R.string.MessageSavingSaveMediaInPrivateGroups, AvatarDrawable.AVATAR_TYPE_FILTER_GROUPS, colorIndex = 4),
            Category("ayu_public_groups", SAVE_EXCLUSION_PUBLIC_GROUPS, R.string.MessageSavingSaveMediaInPublicGroups, AvatarDrawable.AVATAR_TYPE_FILTER_GROUPS),
            Category("ayu_private_channels", SAVE_EXCLUSION_PRIVATE_CHANNELS, R.string.MessageSavingSaveMediaInPrivateChannels, AvatarDrawable.AVATAR_TYPE_FILTER_CHANNELS, colorIndex = 6),
            Category("ayu_public_channels", SAVE_EXCLUSION_PUBLIC_CHANNELS, R.string.MessageSavingSaveMediaInPublicChannels, AvatarDrawable.AVATAR_TYPE_FILTER_CHANNELS),
            Category("ayu_bot_messages", SAVE_EXCLUSION_BOT_MESSAGES, R.string.SaveExclusionsBotsInGroups, AvatarDrawable.AVATAR_TYPE_NORMAL, colorIndex = 2, icon = R.drawable.filled_premium_bots),
        )

        private const val ANIMATOR_ID_SELECTED_CONTAINER_HEIGHT = 0

        private const val ROW_TYPES_HEADER = 0
        private val ROW_CHATS_HEADER = categories.size + 1
        private val CHATS_START_ROW = categories.size + 2

        private const val VIEW_TYPE_SECTION = 0
        private const val VIEW_TYPE_CELL = 1

        @JvmStatic
        fun setCategoryAvatar(context: Context, key: String, avatarDrawable: AvatarDrawable, resourcesProvider: Theme.ResourcesProvider?): String {
            val category = categories.first { it.key == key }
            avatarDrawable.setAvatarType(category.avatarType)
            if (category.colorIndex >= 0) {
                avatarDrawable.setColor(
                    Theme.getColor(Theme.keys_avatar_background[category.colorIndex], resourcesProvider),
                    Theme.getColor(Theme.keys_avatar_background2[category.colorIndex], resourcesProvider)
                )
            }
            if (category.icon != 0) {
                val icon = ContextCompat.getDrawable(context, category.icon)?.mutate()?.apply {
                    colorFilter = PorterDuffColorFilter(Theme.getColor(Theme.key_avatar_text, resourcesProvider), PorterDuff.Mode.SRC_IN)
                }
                avatarDrawable.setCustomIcon(if (icon == null || category.iconScale == 1f) icon else object : DrawableWrapper(icon) {
                    override fun getIntrinsicWidth() = (icon.intrinsicWidth * category.iconScale).toInt()
                    override fun getIntrinsicHeight() = (icon.intrinsicHeight * category.iconScale).toInt()
                })
            }
            return getString(category.title)
        }

        @JvmStatic
        fun createSecretChatLock(context: Context, resourcesProvider: Theme.ResourcesProvider?): Drawable? =
            ContextCompat.getDrawable(context, R.drawable.list_secret)?.mutate()?.apply {
                colorFilter = PorterDuffColorFilter(Theme.getColor(Theme.key_chats_secretIcon, resourcesProvider), PorterDuff.Mode.SRC_IN)
            }

        @JvmStatic
        fun withSecretChatLock(context: Context, name: CharSequence): CharSequence {
            val lock = ContextCompat.getDrawable(context, R.drawable.list_secret)?.mutate() ?: return name
            return SpannableStringBuilder("l ").append(name).apply {
                setSpan(ColoredImageSpan(lock), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private val animatorSelectorContainerHeight = FactorAnimator(ANIMATOR_ID_SELECTED_CONTAINER_HEIGHT, this, CubicBezierInterpolator.EASE_OUT_QUINT, 350)

    private lateinit var actionBarBackgroundView: View
    private lateinit var headerShadowView: HeaderShadowView
    private lateinit var searchField: FragmentSearchField
    private lateinit var spansContainer: FragmentSpansContainer
    private lateinit var listView: RecyclerListView
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var emptyView: StickerEmptyView
    private lateinit var adapter: Adapter
    private lateinit var floatingButton: FragmentFloatingButton

    private val categorySpans = HashMap<Category, GroupCreateSpan>()
    private val hiddenIds = ArrayList<Long>()
    private var currentDeletingSpan: GroupCreateSpan? = null

    private var searching = false
    private var searchWas = false
    private var maxSize = 0
    private var navigationBarHeight = 0
    private var imeInsetAnimatedHeight = 0

    override fun onFragmentCreate(): Boolean {
        loadMissingPeers()
        notificationCenter.addObserver(this, NotificationCenter.updateInterfaces)
        return super.onFragmentCreate()
    }

    private fun loadMissingPeers() {
        val userIds = ArrayList<Long>()
        val chatIds = ArrayList<Long>()
        val encryptedChatIds = ArrayList<Int>()
        for (id in initialIds) {
            if (DialogObject.isUserDialog(id) && messagesController.getUser(id) == null) {
                userIds.add(id)
            } else if (DialogObject.isChatDialog(id) && messagesController.getChat(-id) == null) {
                chatIds.add(-id)
            } else if (DialogObject.isEncryptedDialog(id)) {
                val encryptedChat = messagesController.getEncryptedChat(DialogObject.getEncryptedChatId(id))
                if (encryptedChat == null) {
                    encryptedChatIds.add(DialogObject.getEncryptedChatId(id))
                } else if (messagesController.getUser(encryptedChat.user_id) == null) {
                    userIds.add(encryptedChat.user_id)
                }
            }
        }
        if (userIds.isEmpty() && chatIds.isEmpty() && encryptedChatIds.isEmpty()) {
            return
        }
        val encryptedChats = ArrayList<TLRPC.EncryptedChat>()
        var users = ArrayList<TLGen_User>()
        var chats = ArrayList<TLGen_Chat>()
        val countDownLatch = CountDownLatch(1)
        messagesStorage.storageQueue.postRunnable {
            for (id in encryptedChatIds) {
                val encryptedChat = messagesStorage.getEncryptedChat(id.toLong()) ?: continue
                encryptedChats.add(encryptedChat)
                if (messagesController.getUser(encryptedChat.user_id) == null) {
                    userIds.add(encryptedChat.user_id)
                }
            }
            if (userIds.isNotEmpty()) users = messagesStorage.getUsers(userIds)
            if (chatIds.isNotEmpty()) chats = messagesStorage.getChats(chatIds)
            countDownLatch.countDown()
        }
        try {
            countDownLatch.await()
        } catch (e: InterruptedException) {
            AyuLog.e(e)
        }
        messagesController.putUsers(users, true)
        messagesController.putChats(chats, true)
        for (encryptedChat in encryptedChats) {
            messagesController.putEncryptedChat(encryptedChat, true)
        }
    }

    private fun getPeer(dialogId: Long): TLObject? = when {
        DialogObject.isUserDialog(dialogId) -> messagesController.getUser(dialogId)
        DialogObject.isChatDialog(dialogId) -> messagesController.getChat(-dialogId)
        DialogObject.isEncryptedDialog(dialogId) -> messagesController.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId))
            ?.takeIf { messagesController.getUser(it.user_id) != null }
        else -> null
    }

    private fun getDialogId(obj: Any?): Long? = when (obj) {
        is TLGen_User -> obj.id
        is TLGen_Chat -> -obj.id
        is TLRPC.EncryptedChat -> DialogObject.makeEncryptedDialogId(obj.id.toLong())
        else -> null
    }

    override fun onFragmentDestroy() {
        super.onFragmentDestroy()
        notificationCenter.removeObserver(this, NotificationCenter.updateInterfaces)
        LaunchActivity.instance?.rootAnimatedInsetsListener?.unsubscribeFromWindowInsetsAnimation(this)
    }

    override fun createActionBar(context: Context): ActionBar {
        val actionBar = super.createActionBar(context)
        actionBar.setAddToContainer(false)
        return actionBar
    }

    override fun createView(context: Context): View {
        searching = false
        searchWas = false
        categorySpans.clear()
        hiddenIds.clear()
        currentDeletingSpan = null

        actionBar.setBackgroundColor(0)
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(titleText)
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1 && checkDiscard(true)) {
                    finishFragment()
                }
            }
        })

        searchField = FragmentSearchField(context, resourceProvider)
        val contentView = object : FrameLayout(context) {
            override fun dispatchDraw(canvas: Canvas) {
                super.dispatchDraw(canvas)
                AndroidUtilities.drawNavigationBarProtection(canvas, this, getThemedColor(Theme.key_windowBackgroundWhite), navigationBarHeight)
            }

            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = View.MeasureSpec.getSize(widthMeasureSpec)
                val height = View.MeasureSpec.getSize(heightMeasureSpec)
                maxSize = if (AndroidUtilities.isTablet() || height > width) dp(144f) else dp(56f)

                measureChildWithMargins(actionBar, widthMeasureSpec, 0, heightMeasureSpec, 0)
                (emptyView.layoutParams as ViewGroup.MarginLayoutParams).topMargin = actionBar.measuredHeight + dp(DialogsActivity.SEARCH_FIELD_HEIGHT.toFloat())
                (headerShadowView.layoutParams as ViewGroup.MarginLayoutParams).topMargin = actionBar.measuredHeight
                (searchField.layoutParams as ViewGroup.MarginLayoutParams).topMargin = actionBar.measuredHeight
                (spansContainer.layoutParams as ViewGroup.MarginLayoutParams).topMargin = actionBar.measuredHeight
                spansContainer.layoutParams.height = maxSize
                actionBarBackgroundView.layoutParams.height = actionBar.measuredHeight + dp((DialogsActivity.SEARCH_FIELD_HEIGHT + 5).toFloat()) + maxSize

                updateListViewPadding()
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }

            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                super.onLayout(changed, left, top, right, bottom)
                updateFloatingButtonY()
                updateHeaderY()
            }
        }
        fragmentView = contentView
        contentView.isFocusableInTouchMode = true
        contentView.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS

        spansContainer = object : FragmentSpansContainer(context, currentAccount) {
            override fun removeSpan(span: GroupCreateSpan) {
                categorySpans.values.remove(span)
                super.removeSpan(span)
            }
        }
        spansContainer.setDelegate { height -> animatorSelectorContainerHeight.animateTo(minOf(height, maxSize).toFloat()) }
        spansContainer.spansContainer.setOnClickListener {
            searchField.editText.clearFocus()
            searchField.editText.requestFocus()
            AndroidUtilities.showKeyboard(searchField.editText)
        }

        searchField.editText.hint = getString(R.string.SearchForChats)
        searchField.editText.setOnKeyListener(object : View.OnKeyListener {
            private var wasEmpty = false

            override fun onKey(v: View, keyCode: Int, event: KeyEvent): Boolean {
                if (keyCode == KeyEvent.KEYCODE_DEL) {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        wasEmpty = searchField.editText.length() == 0
                    } else if (event.action == KeyEvent.ACTION_UP && wasEmpty && spansContainer.allSpans.isNotEmpty()) {
                        spansContainer.removeSpan(spansContainer.allSpans.last())
                        checkVisibleRows()
                        return true
                    }
                }
                return false
            }
        })
        searchField.editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(editable: Editable) {
                if (searchField.editText.length() != 0) {
                    if (!adapter.searching) {
                        searching = true
                        searchWas = true
                        adapter.setSearching(true)
                        listView.isVerticalScrollBarEnabled = true
                    }
                    adapter.searchDialogs(searchField.editText.text.toString())
                    emptyView.showProgress(true, false)
                } else {
                    closeSearch()
                }
            }
        })

        val flickerLoadingView = FlickerLoadingView(context)
        flickerLoadingView.setViewType(FlickerLoadingView.USERS_TYPE)
        flickerLoadingView.showDate(false)

        emptyView = StickerEmptyView(context, flickerLoadingView, StickerEmptyView.STICKER_TYPE_SEARCH)
        emptyView.addView(flickerLoadingView)
        emptyView.showProgress(true, false)
        emptyView.title.text = getString(R.string.NoResult)
        contentView.addView(emptyView)

        layoutManager = LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
        listView = RecyclerListView(context)
        listView.setEmptyView(emptyView)
        adapter = Adapter(context)
        listView.adapter = adapter
        listView.layoutManager = layoutManager
        listView.isVerticalScrollBarEnabled = false
        listView.clipToPadding = false
        listView.verticalScrollbarPosition = if (LocaleController.isRTL) View.SCROLLBAR_POSITION_LEFT else View.SCROLLBAR_POSITION_RIGHT
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        listView.setOnItemClickListener(RecyclerListView.OnItemClickListener { view, _ -> onItemClick(view) })
        listView.setOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val topChild = listView.getChildAt(0)
                val shadowVisible = !(layoutManager.findFirstVisibleItemPosition() == 0 && (topChild?.top ?: 0) >= listView.paddingTop)
                headerShadowView.setShadowVisible(shadowVisible, true)
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    searchField.editText.hideActionMode()
                    AndroidUtilities.hideKeyboard(searchField.editText)
                }
            }
        })
        listView.setAnimateEmptyView(true, RecyclerListView.EMPTY_VIEW_ANIMATION_TYPE_ALPHA)

        floatingButton = FragmentFloatingButton(context, resourceProvider)
        floatingButton.imageView.setImageResource(R.drawable.floating_check)
        contentView.addView(floatingButton, FragmentFloatingButton.createDefaultLayoutParams())
        floatingButton.setOnClickListener { onDonePressed() }
        floatingButton.contentDescription = getString(R.string.Done)

        actionBarBackgroundView = object : View(context) {
            override fun onDraw(canvas: Canvas) {
                val searchH = dp(DialogsActivity.SEARCH_FIELD_HEIGHT.toFloat()) + animatorSelectorContainerHeight.factor.toInt()
                canvas.save()
                canvas.clipRect(0, 0, measuredWidth, actionBar.measuredHeight + searchH)
                canvas.drawColor(getThemedColor(Theme.key_actionBarDefault))
                canvas.restore()
            }
        }
        contentView.addView(actionBarBackgroundView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP))
        contentView.addView(actionBar)
        contentView.addView(searchField, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 40f, Gravity.TOP, 11f, 0f, 11f, 0f))
        contentView.addView(spansContainer)

        headerShadowView = HeaderShadowView(context, parentLayout)
        headerShadowView.setShadowVisible(false, false)
        contentView.addView(headerShadowView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 5, Gravity.TOP))

        for (category in categories) {
            if (initialFlags and category.flag != 0) {
                categorySpans[category] = addSpan(category.key)
            }
        }
        for (id in initialIds) {
            val obj = getPeer(id)
            if (obj != null) {
                addSpan(obj)
            } else {
                hiddenIds.add(id)
            }
        }
        spansContainer.endAnimation()

        LaunchActivity.instance?.rootAnimatedInsetsListener?.subscribeToWindowInsetsAnimation(this)
        ViewCompat.setOnApplyWindowInsetsListener(contentView) { _, insets ->
            navigationBarHeight = AndroidUtilities.getDefaultWindowInsets(insets, false).bottom
            updateListViewPadding()
            updateFloatingButtonY()
            WindowInsetsCompat.CONSUMED
        }
        return contentView
    }

    private fun addSpan(obj: Any): GroupCreateSpan {
        val span = GroupCreateSpan(searchField.editText.context, obj)
        spansContainer.addSpan(span)
        span.setOnClickListener(this)
        return span
    }

    private fun onItemClick(view: View) {
        if (view !is GroupCreateUserCell) {
            return
        }
        when (val obj = view.getObject()) {
            is String -> {
                val category = categories.firstOrNull { it.key == obj } ?: return
                val span = categorySpans[category]
                if (span != null) {
                    spansContainer.removeSpan(span)
                } else {
                    categorySpans[category] = addSpan(category.key)
                }
            }
            is TLGen_User, is TLGen_Chat, is TLRPC.EncryptedChat -> {
                val selectedSpan = spansContainer.selectedContacts.get(getDialogId(obj)!!)
                if (selectedSpan != null) {
                    spansContainer.removeSpan(selectedSpan)
                } else {
                    if (obj is TLGen_User) {
                        messagesController.putUser(obj, !searching)
                    } else if (obj is TLGen_Chat) {
                        messagesController.putChat(obj, !searching)
                    }
                    addSpan(obj)
                }
                if (searching || searchWas) {
                    AndroidUtilities.showKeyboard(searchField.editText)
                }
                if (searchField.editText.length() > 0) {
                    searchField.editText.text = null
                }
            }
            else -> return
        }
        checkVisibleRows()
    }

    override fun onClick(v: View) {
        val span = v as GroupCreateSpan
        if (span.isDeleting) {
            currentDeletingSpan = null
            spansContainer.removeSpan(span)
            checkVisibleRows()
        } else {
            currentDeletingSpan?.cancelDeleteAnimation()
            currentDeletingSpan = span
            span.startDeleteAnimation()
        }
    }

    private fun isChecked(obj: Any?): Boolean = when (obj) {
        is String -> categorySpans.keys.any { it.key == obj }
        else -> getDialogId(obj)?.let { spansContainer.selectedContacts.indexOfKey(it) >= 0 } ?: false
    }

    private fun checkVisibleRows() {
        for (i in 0 until listView.childCount) {
            val child = listView.getChildAt(i)
            if (child is GroupCreateUserCell) {
                child.setChecked(isChecked(child.getObject()), true)
            }
        }
    }

    private fun getSelectedIds(): ArrayList<Long> {
        val result = ArrayList(hiddenIds)
        for (i in 0 until spansContainer.selectedContacts.size()) {
            result.add(spansContainer.selectedContacts.keyAt(i))
        }
        return result
    }

    private fun getSelectedFlags(): Int {
        var flags = 0
        for (category in categorySpans.keys) {
            flags = flags or category.flag
        }
        return flags
    }

    private fun onDonePressed() {
        onDone(getSelectedIds(), getSelectedFlags())
        finishFragment()
    }

    private fun closeSearch() {
        searching = false
        searchWas = false
        adapter.setSearching(false)
        adapter.searchDialogs(null)
        listView.isVerticalScrollBarEnabled = false
    }

    override fun canBeginSlide(): Boolean = checkDiscard(true)

    override fun onBackPressed(invoked: Boolean): Boolean {
        if (!checkDiscard(invoked)) {
            return false
        }
        return super.onBackPressed(invoked)
    }

    private fun checkDiscard(invoked: Boolean): Boolean {
        val ids = getSelectedIds()
        val hasChanges = getSelectedFlags() != initialFlags || ids.size != initialIds.size || !initialIds.containsAll(ids)
        if (!hasChanges) {
            return true
        }
        if (invoked) {
            val builder = AlertDialog.Builder(parentActivity)
            builder.setTitle(getString(R.string.FilterDiscardTitle))
            builder.setMessage(getString(R.string.SaveExclusionsDiscardAlert))
            builder.setPositiveButton(getString(R.string.ApplyTheme)) { _, _ -> onDonePressed() }
            builder.setNegativeButton(getString(R.string.PassportDiscard)) { _, _ -> finishFragment() }
            showDialog(builder.create())
        }
        return false
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        if (id == NotificationCenter.updateInterfaces && ::listView.isInitialized) {
            val mask = args[0] as Int
            if (mask and (MessagesController.UPDATE_MASK_AVATAR or MessagesController.UPDATE_MASK_NAME or MessagesController.UPDATE_MASK_STATUS) != 0) {
                for (i in 0 until listView.childCount) {
                    (listView.getChildAt(i) as? GroupCreateUserCell)?.update(mask)
                }
            }
        }
    }

    override fun onFactorChanged(id: Int, factor: Float, fraction: Float, callee: FactorAnimator) {
        if (id == ANIMATOR_ID_SELECTED_CONTAINER_HEIGHT) {
            val oldPaddingTop = listView.paddingTop
            updateListViewPadding()
            updateHeaderY()
            actionBarBackgroundView.invalidate()
            val newPaddingTop = listView.paddingTop
            if (newPaddingTop != oldPaddingTop && !headerShadowView.isShadowVisible) {
                listView.scrollBy(0, oldPaddingTop - newPaddingTop)
            }
        }
    }

    override fun isSupportEdgeToEdge(): Boolean = true

    override fun drawEdgeNavigationBar(): Boolean = false

    override fun getAnimatedInsetsTargetView(): View? = fragmentView

    override fun onAnimatedInsetsChanged(view: View, insets: WindowInsetsCompat) {
        imeInsetAnimatedHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        updateFloatingButtonY()
    }

    override fun onResume() {
        super.onResume()
        AndroidUtilities.requestAdjustResize(parentActivity, classGuid)
    }

    private fun updateListViewPadding() {
        listView.setPadding(0, dp(DialogsActivity.SEARCH_FIELD_HEIGHT.toFloat()) + actionBar.measuredHeight + animatorSelectorContainerHeight.factor.toInt(), 0, navigationBarHeight)
        emptyView.setPadding(0, 0, 0, navigationBarHeight)
    }

    private fun updateHeaderY() {
        searchField.translationY = animatorSelectorContainerHeight.factor
        headerShadowView.translationY = dp(DialogsActivity.SEARCH_FIELD_HEIGHT.toFloat()) + animatorSelectorContainerHeight.factor
    }

    private fun updateFloatingButtonY() {
        floatingButton.translationY = -maxOf(navigationBarHeight, imeInsetAnimatedHeight).toFloat()
    }

    private inner class Adapter(private val context: Context) : RecyclerListView.SelectionAdapter() {

        var searching = false
            private set
        private val chats = ArrayList<TLObject>()
        private var searchResult = ArrayList<Any>()
        private var searchResultNames = ArrayList<CharSequence>()
        private val searchAdapterHelper = SearchAdapterHelper(false)
        private var searchRunnable: Runnable? = null

        init {
            var hasSelf = false
            for (dialog in messagesController.allDialogs) {
                if (DialogObject.isEncryptedDialog(dialog.id)) {
                    getPeer(dialog.id)?.let { chats.add(it) }
                } else if (DialogObject.isUserDialog(dialog.id)) {
                    val user = messagesController.getUser(dialog.id) ?: continue
                    chats.add(user)
                    if (UserObject.isUserSelf(user)) {
                        hasSelf = true
                    }
                } else {
                    messagesController.getChat(-dialog.id)?.let { chats.add(it) }
                }
            }
            if (!hasSelf) {
                messagesController.getUser(userConfig.clientUserId)?.let { chats.add(0, it) }
            }

            searchAdapterHelper.setAllowGlobalResults(false)
            searchAdapterHelper.setDelegate {
                if (searchRunnable == null && !searchAdapterHelper.isSearchInProgress && itemCount == 0) {
                    emptyView.showProgress(false, true)
                }
                notifyDataSetChanged()
            }
        }

        fun setSearching(value: Boolean) {
            if (searching == value) {
                return
            }
            searching = value
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int {
            if (searching) {
                return searchResult.size + searchAdapterHelper.localServerSearch.size
            }
            return CHATS_START_ROW + chats.size
        }

        override fun getItemViewType(position: Int): Int {
            if (!searching && (position == ROW_TYPES_HEADER || position == ROW_CHATS_HEADER)) {
                return VIEW_TYPE_SECTION
            }
            return VIEW_TYPE_CELL
        }

        override fun isEnabled(holder: RecyclerView.ViewHolder): Boolean = holder.itemViewType == VIEW_TYPE_CELL

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = if (viewType == VIEW_TYPE_SECTION) GraySectionCell(context) else GroupCreateUserCell(context, 1, 0, true)
            return RecyclerListView.Holder(view)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder.itemViewType == VIEW_TYPE_SECTION) {
                (holder.itemView as GraySectionCell).setText(getString(if (position == ROW_TYPES_HEADER) R.string.FilterChatTypes else R.string.FilterChats))
                return
            }

            val cell = holder.itemView as GroupCreateUserCell
            if (!searching && position < ROW_CHATS_HEADER) {
                val category = categories[position - 1]
                cell.setObject(category.key, getString(category.title), null)
            } else if (!searching) {
                val obj = chats[position - CHATS_START_ROW]
                cell.setObject(obj, null, if (obj is TLRPC.EncryptedChat) getString(R.string.AccDescrSecretChat) else null)
            } else {
                var name: CharSequence? = null
                var username: CharSequence? = null
                val obj: TLObject
                if (position < searchResult.size) {
                    obj = searchResult[position] as TLObject
                    name = searchResultNames[position]
                    val objectUserName = getPublicUsername(obj)
                    if (obj is TLRPC.EncryptedChat) {
                        username = getString(R.string.AccDescrSecretChat)
                    } else if (!TextUtils.isEmpty(objectUserName) && name.toString().startsWith("@$objectUserName")) {
                        username = name
                        name = null
                    }
                } else {
                    obj = searchAdapterHelper.localServerSearch[position - searchResult.size]
                    val objectUserName = getPublicUsername(obj)
                    if (!TextUtils.isEmpty(objectUserName)) {
                        username = highlightUsername(objectUserName!!)
                    }
                }
                cell.setObject(obj, name, username)
            }
            cell.setChecked(isChecked(cell.getObject()), false)
            cell.setCheckBoxEnabled(true)
        }

        private fun getPublicUsername(obj: TLObject): String? = when (obj) {
            is TLGen_User -> obj.username
            is TLGen_Chat -> ChatObject.getPublicUsername(obj)
            else -> null
        }

        private fun highlightUsername(objectUserName: String): CharSequence {
            var foundUserName = searchAdapterHelper.lastFoundUsername
            if (foundUserName.startsWith("@")) {
                foundUserName = foundUserName.substring(1)
            }
            val builder = SpannableStringBuilder("@").append(objectUserName)
            var index = AndroidUtilities.indexOfIgnoreCase(objectUserName, foundUserName)
            if (index != -1) {
                var len = foundUserName.length
                if (index == 0) {
                    len++
                } else {
                    index++
                }
                builder.setSpan(ForegroundColorSpan(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4)), index, index + len, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return builder
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            (holder.itemView as? GroupCreateUserCell)?.recycle()
        }

        fun searchDialogs(query: String?) {
            searchRunnable?.let { Utilities.searchQueue.cancelRunnable(it) }
            searchRunnable = null

            searchResult.clear()
            searchResultNames.clear()
            searchAdapterHelper.mergeResults(null)
            searchAdapterHelper.queryServerSearch(null, true, true, true, true, false, 0, false, 0, 0)
            notifyDataSetChanged()

            if (TextUtils.isEmpty(query)) {
                return
            }
            val runnable = Runnable {
                AndroidUtilities.runOnUIThread {
                    searchAdapterHelper.queryServerSearch(query, true, true, true, true, false, 0, false, 0, 0)
                    val localRunnable = Runnable { searchLocal(query!!) }
                    searchRunnable = localRunnable
                    Utilities.searchQueue.postRunnable(localRunnable)
                }
            }
            searchRunnable = runnable
            Utilities.searchQueue.postRunnable(runnable, 300)
        }

        private fun searchLocal(query: String) {
            val search1 = query.trim().lowercase()
            if (search1.isEmpty()) {
                updateSearchResults(ArrayList(), ArrayList())
                return
            }
            var search2: String? = LocaleController.getInstance().getTranslitString(search1)
            if (search1 == search2 || search2.isNullOrEmpty()) {
                search2 = null
            }
            val search = listOfNotNull(search1, search2)

            val resultArray = ArrayList<Any>()
            val resultArrayNames = ArrayList<CharSequence>()
            for (chat in chats) {
                val obj = if (chat is TLRPC.EncryptedChat) messagesController.getUser(chat.user_id) ?: continue else chat
                val name: String
                val username: String?
                if (obj is TLGen_User) {
                    name = (if (UserObject.isUserSelf(obj)) getString(R.string.SavedMessages) else ContactsController.formatName(obj.first_name, obj.last_name)).lowercase()
                    username = UserObject.getPublicUsername(obj)
                } else if (obj is TLGen_Chat) {
                    name = obj.title.lowercase()
                    username = ChatObject.getPublicUsername(obj)
                } else {
                    continue
                }
                var tName: String? = LocaleController.getInstance().getTranslitString(name)
                if (name == tName) {
                    tName = null
                }

                for (q in search) {
                    if (name.startsWith(q) || name.contains(" $q") || tName != null && (tName.startsWith(q) || tName.contains(" $q"))) {
                        resultArrayNames.add(when {
                            obj is TLGen_User && UserObject.isUserSelf(obj) -> AndroidUtilities.generateSearchName(getString(R.string.SavedMessages), null, q)
                            obj is TLGen_User -> AndroidUtilities.generateSearchName(obj.first_name, obj.last_name, q)
                            else -> AndroidUtilities.generateSearchName((obj as TLGen_Chat).title, null, q)
                        })
                        resultArray.add(chat)
                        break
                    } else if (username != null && username.startsWith(q)) {
                        resultArrayNames.add(AndroidUtilities.generateSearchName("@$username", null, "@$q"))
                        resultArray.add(chat)
                        break
                    }
                }
            }
            updateSearchResults(resultArray, resultArrayNames)
        }

        private fun updateSearchResults(results: ArrayList<Any>, names: ArrayList<CharSequence>) {
            AndroidUtilities.runOnUIThread {
                if (!searching) {
                    return@runOnUIThread
                }
                searchRunnable = null
                searchResult = results
                searchResultNames = names
                searchAdapterHelper.mergeResults(searchResult)
                notifyDataSetChanged()
                if (!searchAdapterHelper.isSearchInProgress && itemCount == 0) {
                    emptyView.showProgress(false, true)
                }
            }
        }
    }
}
