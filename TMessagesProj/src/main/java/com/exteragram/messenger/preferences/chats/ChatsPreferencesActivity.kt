/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.chats

import android.content.Context
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.view.View
import androidx.core.content.ContextCompat
import com.exteragram.messenger.*
import com.exteragram.messenger.ai.ui.activities.AiPreferencesActivity
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.SwitchGroup
import com.exteragram.messenger.preferences.chats.components.DoubleTapCell
import com.exteragram.messenger.preferences.chats.components.MessagesPreviewCell
import com.exteragram.messenger.preferences.chats.components.SliderPreviewCell
import com.exteragram.messenger.preferences.chats.components.StickerShapeCell
import com.exteragram.messenger.utils.chats.DoubleTapUtils
import com.exteragram.messenger.utils.chats.SwipeAction
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.INavigationLayout.REBUILD_FLAG_REBUILD_LAST
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.ColoredImageSpan
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class ChatsPreferencesActivity : BasePreferencesActivity() {

    companion object {
        private const val SWIPE_ACTIONS_SHOWN = 5
    }

    enum class ChatsItem {
        STICKER_SIZE,
        STICKER_TIME,
        REPLY_ELEMENTS,
        REPLY_COLORS,
        REPLY_EMOJI,
        REPLY_BACKGROUND,
        STICKER_SHAPE,
        AI,
        UNLIMITED_RECENT_STICKERS,
        HIDE_REACTIONS,
        DOUBLE_TAP,
        DOUBLE_TAP_ACTION,
        DOUBLE_TAP_ACTION_OUT_OWNER,
        SWIPE_ACTIONS,
        BOTTOM_BUTTON,
        WIDE_POSTS,
        WIDE_POSTS_FEED,
        WIDE_POSTS_CHANNELS,
        AI_FEATURES,
        AI_FEATURES_EDITOR,
        AI_FEATURES_SUMMARIES,
        AI_FEATURES_INSTANT_VIEW_SUMMARIES,
        ADMIN_SHORTCUTS,
        QUICK_TRANSITIONS,
        QUICK_TRANSITION_FOR_CHANNELS,
        QUICK_TRANSITION_FOR_TOPICS,
        DISABLE_GREETING_STICKER,
        AUTO_RUN_WIDGETS,
        HIDE_KEYBOARD_ON_SCROLL,
        ADD_COMMA_AFTER_MENTION,
        INLINE_MATH_RESULT,
        HIDE_SEND_AS_PEER,
        MESSAGES_PREVIEW,
        REMOVE_MESSAGE_TAIL,
        REPLACE_EDITED_WITH_ICON,
        SHOW_ONLINE_STATUS,
        HIDE_SHARE_BUTTON,
        SHOW_RESULTS_BEFORE_VOTING,
        MESSAGE_MENU,
        MEDIA,
        GROUPS,
        CHANNELS,
        PRIVATE_CHATS,
        SHOW_FORWARDS_COUNT;

        val id: Int = ordinal + 1
    }

    private lateinit var stickerTimeModes: Array<CharSequence>
    private lateinit var doubleTapActions: Array<CharSequence>
    private lateinit var doubleTapOutActions: Array<CharSequence>
    private lateinit var bottomButtonOptions: Array<CharSequence>
    private lateinit var hideKeyboardOnScrollModes: Array<CharSequence>

    private var stickerSizeCell: SliderPreviewCell? = null
    private var doubleTapCell: DoubleTapCell? = null
    private var stickerShapeCell: StickerShapeCell? = null
    private var messagesPreviewCell: MessagesPreviewCell? = null

    private val replyElements =
        SwitchGroup(this, ChatsItem.REPLY_ELEMENTS, R.string.RepliesTitle, linkAlias = "replyElements").apply {
            onChanged(this@ChatsPreferencesActivity::updateReplySettings)
            add(ChatsItem.REPLY_COLORS, R.string.BackgroundColors, ::replyColors, linkAlias = "replyColors")
            add(ChatsItem.REPLY_EMOJI, R.string.Emoji, ::replyEmoji, linkAlias = "replyEmoji")
            add(ChatsItem.REPLY_BACKGROUND, R.string.ReplyBackground, ::replyBackground, linkAlias = "replyBackground")
        }

    private val hideReactions =
        SwitchGroup(this, ChatsItem.HIDE_REACTIONS, R.string.HideReactions, linkAlias = "hideReactions").apply {
            onChanged { parentLayout.rebuildFragments(0) }
            add(ChatsItem.CHANNELS, R.string.ChannelsTab, ::hideReactionsInChannels, linkAlias = "hideReactionsInChannels")
            add(ChatsItem.GROUPS, R.string.SaveToGalleryGroups, ::hideReactionsInGroups, linkAlias = "hideReactionsInGroups")
            add(ChatsItem.PRIVATE_CHATS, R.string.PrivateChats, ::hideReactionsInPrivateChats, linkAlias = "hideReactionsInPrivateChats")
        }

    private val widePosts =
        SwitchGroup(this, ChatsItem.WIDE_POSTS, R.string.WidePosts, linkAlias = "widePosts").apply {
            onChanged { parentLayout.rebuildFragments(if (AndroidUtilities.isTablet()) REBUILD_FLAG_REBUILD_LAST else 0) }
            add(ChatsItem.WIDE_POSTS_FEED, R.string.Feed, ::widePostsInFeed, linkAlias = "widePostsInFeed")
            add(ChatsItem.WIDE_POSTS_CHANNELS, R.string.ChannelsTab, ::widePostsInChannels, linkAlias = "widePostsInChannels")
        }

    private val aiFeatures =
        SwitchGroup(this, ChatsItem.AI_FEATURES, R.string.TelegramAIFeatures, linkAlias = "aiFeatures").apply {
            onChanged { parentLayout.rebuildFragments(0) }
            add(ChatsItem.AI_FEATURES_EDITOR, R.string.AIFeaturesEditor, ::telegramAiEditor, linkAlias = "telegramAiEditor")
            add(ChatsItem.AI_FEATURES_SUMMARIES, R.string.AIFeaturesSummaries, ::telegramAiSummaries, linkAlias = "telegramAiSummaries")
            add(ChatsItem.AI_FEATURES_INSTANT_VIEW_SUMMARIES, R.string.AIFeaturesInstantViewSummaries, ::telegramAiInstantViewSummaries, linkAlias = "telegramAiInstantViewSummaries")
        }

    private val quickTransitions =
        SwitchGroup(this, ChatsItem.QUICK_TRANSITIONS, R.string.QuickTransitions, linkAlias = "quickTransitions").apply {
            add(ChatsItem.QUICK_TRANSITION_FOR_CHANNELS, R.string.FilterChannels, ::quickTransitionForChannels, linkAlias = "quickTransitionForChannels")
            add(ChatsItem.QUICK_TRANSITION_FOR_TOPICS, R.string.Topics, ::quickTransitionForTopics, linkAlias = "quickTransitionForTopics")
        }

    override fun initializeOptionStrings() {
        stickerTimeModes = arrayOf(
            getString(R.string.Default),
            getString(R.string.StickerTimeSide),
            getString(R.string.StickerTimeHidden)
        )
        doubleTapActions = DoubleTapUtils.getDoubleTapActions(false)
        doubleTapOutActions = DoubleTapUtils.getDoubleTapActions(true)
        bottomButtonOptions = arrayOf(
            getString(R.string.Hide),
            getString(R.string.ChannelMuteNoCaps),
            getString(R.string.ChannelDiscussNoCaps),
            getString(R.string.NewsMenu)
        )
        hideKeyboardOnScrollModes = arrayOf(
            getString(R.string.Disable),
            getString(R.string.HideKeyboardScroll),
            getString(R.string.HideKeyboardOnScrollInteractive)
        )
    }

    override fun createView(context: Context): View {
        val slider = SliderPreviewCell(
            parentLayout, context,
            ChatsItem.STICKER_SIZE.id,
            4, 20,
            stickerSize,
            getString(R.string.StickerSize),
            getString(R.string.StickerSizeLeft),
            getString(R.string.StickerSizeRight),
            false
        )
        slider.seekBar.setDefaultValue(12.0f)
        slider.setListener { p -> stickerSize = p }
        stickerSizeCell = slider

        stickerShapeCell = object : StickerShapeCell(context) {
            override fun updateStickerPreview() {
                parentLayout.rebuildFragments(0)
                stickerSizeCell?.invalidate()
            }
        }
        doubleTapCell = DoubleTapCell(context)
        messagesPreviewCell = MessagesPreviewCell(context, parentLayout, MessagesPreviewCell.TYPE_SINGLE).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        return super.createView(context)
    }

    override fun clearViews() {
        stickerSizeCell = null
        doubleTapCell = null
        stickerShapeCell = null
        messagesPreviewCell = null
        super.clearViews()
    }

    override fun getTitle(): String = getString(R.string.SearchAllChatsShort)

    private fun swipeActionsValue(): CharSequence {
        val enabled = SwipeAction.enabled()
        if (enabled.isEmpty()) return getString(R.string.Disable)
        val value = SpannableStringBuilder()
        val shown = enabled.size.coerceAtMost(SWIPE_ACTIONS_SHOWN)

        for (a in 0 until shown) {
            if (a > 0) value.append(' ')
            val icon = ContextCompat.getDrawable(context, enabled[a].iconRes) ?: continue
            val start = value.length
            value.append('*')
            val span = ColoredImageSpan(icon.mutate())
            span.setSize(AndroidUtilities.dp(18f))
            value.setSpan(span, start, value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        if (enabled.size > shown)
            value.append(" +").append((enabled.size - shown).toString())
        return value
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asCustom(ChatsItem.STICKER_SIZE.id, stickerSizeCell).setLinkAlias("stickerSize", this))
        items.add(uButton(ChatsItem.STICKER_TIME, getString(R.string.StickerTimeMode), value = stickerTimeModes[stickerTimeMode.ordinal], linkAlias = "stickerTime"))
        replyElements.fill(items)
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.StickerShape)))
        items.add(UItem.asCustom(ChatsItem.STICKER_SHAPE.id, stickerShapeCell).setLinkAlias("stickerShape", this))
        items.add(UItem.asShadow())

        items.add(uButton(ChatsItem.AI, getString(R.string.AIChat), R.drawable.ai_chat, subtext = getString(R.string.AIChatInfo), linkAlias = "aiChat"))
        items.add(uButton(ChatsItem.INLINE_MATH_RESULT, getString(R.string.InlineMathResult), R.drawable.msg_calculator, subtext = getString(R.string.InlineMathResultInfo), linkAlias = "inlineMathResult"))
        items.add(uButton(ChatsItem.MESSAGE_MENU, getString(R.string.MessageMenu), R.drawable.msg_list, subtext = getString(R.string.MessageMenuInfo), linkAlias = "messageMenu"))
        items.add(uButton(ChatsItem.MEDIA, getString(R.string.SharedMediaTab2), R.drawable.msg_photos, subtext = getString(R.string.MediaPreferencesInfo), linkAlias = "media"))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.StickersName)))
        items.add(uCheck(ChatsItem.UNLIMITED_RECENT_STICKERS, getString(R.string.UnlimitedRecentStickers), unlimitedRecentStickers, linkAlias = "unlimitedRecentStickers"))
        hideReactions.fill(items)
        items.add(UItem.asShadow(getString(R.string.HideReactionsInfo)))

        items.add(UItem.asHeader(getString(R.string.DoubleTap)))
        items.add(UItem.asCustom(ChatsItem.DOUBLE_TAP.id, doubleTapCell))
        items.add(uButton(ChatsItem.DOUBLE_TAP_ACTION, getString(R.string.DoubleTapIncoming), value = DoubleTapUtils.getDoubleTapActionLabel(doubleTapAction, false), linkAlias = "doubleTapIncoming"))
        items.add(uButton(ChatsItem.DOUBLE_TAP_ACTION_OUT_OWNER, getString(R.string.DoubleTapOutgoing), value = DoubleTapUtils.getDoubleTapActionLabel(doubleTapActionOutOwner, true), linkAlias = "doubleTapOutgoing"))
        items.add(UItem.asShadow(getString(R.string.DoubleTapInfo)))

        items.add(UItem.asHeader(getString(R.string.Gestures)))
        items.add(uButton(ChatsItem.SWIPE_ACTIONS, getString(R.string.SwipeActions), value = swipeActionsValue(), linkAlias = "swipeActions"))
        quickTransitions.fill(items)
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.MessagesChartTitle)))
        items.add(UItem.asCustom(ChatsItem.MESSAGES_PREVIEW.id, messagesPreviewCell))
        items.add(uCheck(ChatsItem.REMOVE_MESSAGE_TAIL, getString(R.string.RemoveMessageTail), removeMessageTail, linkAlias = "removeMessageTail"))
        items.add(uCheck(ChatsItem.REPLACE_EDITED_WITH_ICON, LocaleController.formatString(R.string.ReplaceEditedWithIcon, getString(R.string.EditedMessage)), replaceEditedWithIcon, linkAlias = "replaceEditedWithIcon"))
        items.add(uCheck(ChatsItem.SHOW_ONLINE_STATUS, getString(R.string.ShowOnlineStatus), showOnlineStatus, linkAlias = "showOnlineStatus"))
        items.add(uCheck(ChatsItem.SHOW_FORWARDS_COUNT, getString(R.string.ShowForwardsCount), showForwardsCount, linkAlias = "showForwardsCount"))
        items.add(uCheck(ChatsItem.HIDE_SHARE_BUTTON, LocaleController.formatString(R.string.HideShareButton, getString(R.string.ShareFile)), hideShareButton, linkAlias = "hideShareButton"))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.MessageInput)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            items.add(uButton(ChatsItem.HIDE_KEYBOARD_ON_SCROLL, getString(R.string.HideKeyboard), value = hideKeyboardOnScrollModes[hideKeyboardOnScrollMode.ordinal], linkAlias = "hideKeyboardOnScroll"))
        } else {
            items.add(uCheck(ChatsItem.HIDE_KEYBOARD_ON_SCROLL, getString(R.string.HideKeyboardOnScroll), hideKeyboardOnScrollMode != HideKeyboardOnScrollMode.DISABLED, linkAlias = "hideKeyboardOnScroll"))
        }
        items.add(uCheck(ChatsItem.ADD_COMMA_AFTER_MENTION, getString(R.string.AddCommaAfterMention), addCommaAfterMention, linkAlias = "addCommaAfterMention"))
        items.add(uCheck(ChatsItem.HIDE_SEND_AS_PEER, getString(R.string.HideSendAsPeer), hideSendAsPeer, linkAlias = "hideSendAsPeer"))
        items.add(UItem.asShadow(getString(R.string.HideSendAsPeerInfo)))

        items.add(UItem.asHeader(getString(R.string.ChannelsAndGroups)))
        items.add(uButton(ChatsItem.BOTTOM_BUTTON, getString(R.string.BottomButton), value = bottomButtonOptions[bottomButton], linkAlias = "bottomButton"))
        widePosts.fill(items)
        items.add(uCheck(ChatsItem.ADMIN_SHORTCUTS, getString(R.string.AdminShortcuts), quickAdminShortcuts, linkAlias = "adminShortcuts"))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.LocalOther)))
        aiFeatures.fill(items)
        items.add(uCheck(ChatsItem.DISABLE_GREETING_STICKER, getString(R.string.DisableGreetingSticker), disableGreetingSticker, linkAlias = "disableGreetingSticker"))
        items.add(uCheck(ChatsItem.AUTO_RUN_WIDGETS, getString(R.string.AutoRunWidgets), autoRunWidgets, getString(R.string.AutoRunWidgetsInfo), linkAlias = "autoRunWidgets"))
        items.add(uCheck(ChatsItem.SHOW_RESULTS_BEFORE_VOTING, getString(R.string.ShowPollResultsBeforeVoting), showResultsBeforeVoting, getString(R.string.ShowPollResultsBeforeVotingHint), linkAlias = "showResultsBeforeVoting"))
        items.add(UItem.asShadow())
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > ChatsItem.entries.size) return
        val clickedItem = ChatsItem.entries[item.id - 1]
        when (clickedItem) {
            ChatsItem.STICKER_TIME ->
                showListDialog(item, stickerTimeModes, getString(R.string.StickerTimeMode), stickerTimeMode.ordinal) { i ->
                    stickerTimeMode = StickerTimeMode.entries[i]
                    stickerSizeCell?.invalidate()
                    parentLayout.rebuildFragments(0)
                }
            ChatsItem.REPLY_ELEMENTS, ChatsItem.REPLY_COLORS, ChatsItem.REPLY_EMOJI, ChatsItem.REPLY_BACKGROUND -> replyElements.onClick(item)
            ChatsItem.AI -> presentFragment(AiPreferencesActivity())
            ChatsItem.INLINE_MATH_RESULT -> presentFragment(InlineResultsPreferencesActivity())
            ChatsItem.MESSAGE_MENU -> presentFragment(MessageMenuPreferencesActivity())
            ChatsItem.MEDIA -> presentFragment(MediaPreferencesActivity())
            ChatsItem.UNLIMITED_RECENT_STICKERS ->
                toggleBooleanSettingAndRefresh(item) { unlimitedRecentStickers = it }
            ChatsItem.HIDE_REACTIONS, ChatsItem.CHANNELS, ChatsItem.GROUPS, ChatsItem.PRIVATE_CHATS -> hideReactions.onClick(item)
            ChatsItem.DOUBLE_TAP_ACTION ->
                showListDialog(item, doubleTapActions, DoubleTapUtils.getDoubleTapIcons(false), getString(R.string.DoubleTapIncoming), doubleTapAction,
                    { i ->
                        doubleTapAction = i
                        handleDoubleTapActionButtonClick(false)
                    })
            ChatsItem.DOUBLE_TAP_ACTION_OUT_OWNER ->
                showListDialog(item, doubleTapOutActions, DoubleTapUtils.getDoubleTapIcons(true), getString(R.string.DoubleTapOutgoing), doubleTapActionOutOwner,
                    { i ->
                        doubleTapActionOutOwner = i
                        handleDoubleTapActionButtonClick(true)
                    })
            ChatsItem.SWIPE_ACTIONS -> presentFragment(SwipeActionsPreferencesActivity())
            ChatsItem.BOTTOM_BUTTON ->
                showListDialog(item, bottomButtonOptions, getString(R.string.BottomButton), bottomButton) { i ->
                    bottomButton = i
                    parentLayout.rebuildFragments(0)
                }
            ChatsItem.WIDE_POSTS, ChatsItem.WIDE_POSTS_FEED, ChatsItem.WIDE_POSTS_CHANNELS -> widePosts.onClick(item)
            ChatsItem.AI_FEATURES, ChatsItem.AI_FEATURES_EDITOR, ChatsItem.AI_FEATURES_SUMMARIES, ChatsItem.AI_FEATURES_INSTANT_VIEW_SUMMARIES -> aiFeatures.onClick(item)
            ChatsItem.ADMIN_SHORTCUTS -> toggleBooleanSettingAndRefresh(item) { quickAdminShortcuts = it }
            ChatsItem.QUICK_TRANSITIONS, ChatsItem.QUICK_TRANSITION_FOR_CHANNELS, ChatsItem.QUICK_TRANSITION_FOR_TOPICS -> quickTransitions.onClick(item)
            ChatsItem.DISABLE_GREETING_STICKER -> toggleBooleanSettingAndRefresh(item) { disableGreetingSticker = it }
            ChatsItem.AUTO_RUN_WIDGETS -> toggleBooleanSettingAndRefresh(item) { autoRunWidgets = it }
            ChatsItem.HIDE_KEYBOARD_ON_SCROLL -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    showListDialog(item, hideKeyboardOnScrollModes, getString(R.string.HideKeyboard), hideKeyboardOnScrollMode.ordinal) { i ->
                        hideKeyboardOnScrollMode = HideKeyboardOnScrollMode.entries[i]
                    }
                } else {
                    toggleBooleanSettingAndRefresh(item) {
                        hideKeyboardOnScrollMode = if (it) HideKeyboardOnScrollMode.ON_SCROLL else HideKeyboardOnScrollMode.DISABLED
                    }
                }
            }
            ChatsItem.ADD_COMMA_AFTER_MENTION -> toggleBooleanSettingAndRefresh(item) { addCommaAfterMention = it }
            ChatsItem.HIDE_SEND_AS_PEER -> toggleBooleanSettingAndRefresh(item) { hideSendAsPeer = it }
            ChatsItem.REPLACE_EDITED_WITH_ICON -> {
                toggleBooleanSettingAndRefresh(item) { replaceEditedWithIcon = it }
                messagesPreviewCell?.refreshMessages()
            }
            ChatsItem.SHOW_ONLINE_STATUS -> {
                toggleBooleanSettingAndRefresh(item) { showOnlineStatus = it }
                messagesPreviewCell?.refreshMessages()
            }
            ChatsItem.SHOW_FORWARDS_COUNT -> {
                toggleBooleanSettingAndRefresh(item) { showForwardsCount = it }
                messagesPreviewCell?.refreshMessages()
                parentLayout.rebuildFragments(if (AndroidUtilities.isTablet()) REBUILD_FLAG_REBUILD_LAST else 0)
            }
            ChatsItem.REMOVE_MESSAGE_TAIL -> {
                toggleBooleanSettingAndRefresh(item) { removeMessageTail = it }
                Theme.chat_msgInDrawable = null
                Theme.createChatResources(parentActivity, false)
                messagesPreviewCell?.refreshMessages()
                stickerSizeCell?.invalidate()
                parentLayout.rebuildFragments(0)
            }
            ChatsItem.SHOW_RESULTS_BEFORE_VOTING -> {
                toggleBooleanSettingAndRefresh(item) { showResultsBeforeVoting = it }
                parentLayout.rebuildFragments(0)
            }
            ChatsItem.HIDE_SHARE_BUTTON -> {
                toggleBooleanSettingAndRefresh(item) { hideShareButton = it }
                messagesPreviewCell?.refreshMessages()
            }
            else -> {}
        }
    }

    private fun updateReplySettings() {
        stickerSizeCell?.invalidate()
        parentLayout.rebuildFragments(0)
    }

    private fun handleDoubleTapActionButtonClick(outOwner: Boolean) = doubleTapCell?.apply {
        updateIcons(if (outOwner) 2 else 1, true)
        invalidate()
    }
}
