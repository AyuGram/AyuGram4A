/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import com.exteragram.messenger.squareFab
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ChatObject
import org.telegram.messenger.DialogObject
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessagesController
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.messenger.browser.Browser
import org.telegram.tgnet.TLObject
import org.telegram.tlgen.*
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.RippleDrawableSafe
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Components.ScaleStateListAnimator
import org.telegram.ui.DialogsActivity
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

object UIUtil {

    @JvmStatic
    fun createBottomFade(@ColorInt color: Int): GradientDrawable =
        createFade(color, GradientDrawable.Orientation.TOP_BOTTOM)

    @JvmStatic
    fun createTopFade(@ColorInt color: Int): GradientDrawable =
        createFade(color, GradientDrawable.Orientation.BOTTOM_TOP)

    private fun createFade(
        @ColorInt color: Int,
        orientation: GradientDrawable.Orientation
    ): GradientDrawable = GradientDrawable(
        orientation,
        intArrayOf(
            ColorUtils.setAlphaComponent(color, 0),
            ColorUtils.setAlphaComponent(color, 60),
            color
        )
    )

    private const val FAB_SIZE_DEFAULT = 56
    private const val FAB_SIZE_MINI = 40
    private const val FAB_SQUARE_CORNER_RADIUS_FACTOR = 16
    private const val RIPPLE_PRESS_GAP = 4f

    private val scaleAnimatorRelayoutListeners = WeakHashMap<View, View.OnLayoutChangeListener>()

    @JvmStatic
    @JvmOverloads
    fun applyScaleStateListAnimator(
        view: View,
        selectorRad: Float = 12f,
        top: Boolean = false,
        bottom: Boolean = false,
        basePadding: Int = 3,
        scale: Float = 0.04f,
        tension: Float = 1.5f
    ) {
        scaleAnimatorRelayoutListeners.remove(view)?.let(view::removeOnLayoutChangeListener)
        view.stateListAnimator?.jumpToCurrentState()

        val appliedWidth = view.width
        val appliedHeight = view.height
        val relayout = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.width != appliedWidth || v.height != appliedHeight) {
                applyScaleStateListAnimator(v, selectorRad, top, bottom, basePadding, scale, tension)
            }
        }
        view.addOnLayoutChangeListener(relayout)
        scaleAnimatorRelayoutListeners[view] = relayout

        val appliedLargestDp = max(appliedWidth, appliedHeight) / AndroidUtilities.density
        val effectiveScale = if (appliedLargestDp > 0f) {
            min(scale, 2f * RIPPLE_PRESS_GAP / appliedLargestDp)
        } else {
            scale
        }

        val updateRipple: (Float) -> Unit = { aFloat ->
            (view.background as? RippleDrawableSafe)?.let { b ->
                (b.mask as? Theme.RippleRadMaskDrawable)?.let { m ->
                    val widthDp = view.width / AndroidUtilities.density
                    val heightDp = view.height / AndroidUtilities.density

                    val shrink = 1f - effectiveScale * aFloat
                    val padH = ((RIPPLE_PRESS_GAP - widthDp * effectiveScale / 2f) * aFloat / shrink).coerceAtLeast(0f)
                    val padV = ((RIPPLE_PRESS_GAP - heightDp * effectiveScale / 2f) * aFloat / shrink).coerceAtLeast(0f)
                    m.setPadding(padH, padV, padH, padV)

                    val outerRadius = (selectorRad - basePadding * aFloat) / shrink
                    val innerRadius = (selectorRad - basePadding) * aFloat / shrink
                    m.setRadius(
                        if (top) outerRadius else innerRadius,
                        if (bottom) outerRadius else innerRadius
                    )
                }
            }
        }
        ScaleStateListAnimator.apply(view, effectiveScale, tension, updateRipple, updateRipple)
        view.stateListAnimator?.jumpToCurrentState()
        updateRipple(if (view.isPressed) 1f else 0f)
    }

    @JvmStatic
    fun removeScaleStateListAnimator(view: View) {
        scaleAnimatorRelayoutListeners.remove(view)?.let(view::removeOnLayoutChangeListener)
        view.stateListAnimator = null
    }

    @JvmStatic
    fun getFabSquareCornerRadiusDp(size: Int): Float =
        ceil(FAB_SQUARE_CORNER_RADIUS_FACTOR * size / FAB_SIZE_DEFAULT.toFloat())

    @JvmStatic
    @JvmOverloads
    fun createFabBackground(
        size: Int = FAB_SIZE_DEFAULT,
        @ColorInt color: Int = Theme.getColor(Theme.key_chats_actionBackground),
        @ColorInt pressedColor: Int = Theme.getColor(Theme.key_chats_actionPressedBackground)
    ): Drawable {
        val (finalColor, finalPressedColor) = when (size) {
            FAB_SIZE_MINI -> {
                val blended = ColorUtils.blendARGB(
                    Theme.getColor(Theme.key_windowBackgroundWhite),
                    Color.WHITE,
                    0.1f
                )
                val pressed = Theme.blendOver(
                    Theme.getColor(Theme.key_windowBackgroundWhite), Theme.getColor(
                        Theme.key_listSelector
                    )
                )
                blended to pressed
            }
            else -> color to pressedColor
        }

        val cornerRadiusDp = if (squareFab) {
            getFabSquareCornerRadiusDp(size)
        } else {
            (size / 2f)
        }

        return Theme.createSimpleSelectorRoundRectDrawable(
            AndroidUtilities.dp(cornerRadiusDp),
            finalColor,
            finalPressedColor
        )
    }

    @JvmStatic
    fun drawableToBitmap(drawable: Drawable, width: Int, height: Int): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun adjustHsl(color: Int, luminance: Float, saturation: Float = -1.0f): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        if (saturation > 0.0f) {
            hsl[1] = (hsl[1] * saturation).coerceAtMost(1.0f)
        }
        hsl[2] = (hsl[2] * luminance).coerceAtMost(1.0f)
        return ColorUtils.HSLToColor(hsl)
    }

    private val nowPlayingPattern: FloatArray = floatArrayOf(
        // 1
        -5.5f, 20f, 20f, 0.350f,
        -5.5f, -20f, 20f, 0.350f,

        // 2
        -36f, -42f, 22f, 0.375f,
        -36f, 0f, 25f, 0.425f,
        -36f, 42f, 22f, 0.375f,

        // 3
        -70f, 22f, 23f, 0.350f,
        -70f, -22f, 23f, 0.350f,

        // 4
        -99f, 46f, 21f, 0.275f,
        -99f, 0f, 22f, 0.325f,
        -99f, -46f, 21f, 0.275f,

        // 5
        -128f, -23f, 20f, 0.225f,
        -128f, 23f, 20f, 0.225f,
    )

    @JvmOverloads
    fun drawNowPlayingPattern(
        canvas: Canvas,
        pattern: Drawable,
        w: Float,
        h: Float,
        alpha: Float,
        excludeCx: Float = 0f,
        excludeCy: Float = 0f,
        excludeRadius: Float = 0f
    ) {
        if (alpha <= 0.0f) return

        var i = 0
        while (i < nowPlayingPattern.size) {
            val x = nowPlayingPattern[i]
            val y = nowPlayingPattern[i + 1]
            val size = nowPlayingPattern[i + 2]
            val thisAlpha = nowPlayingPattern[i + 3]
            val cx = w + AndroidUtilities.dpf2(x)
            val cy = h / 2f + AndroidUtilities.dpf2(y)
            val half = AndroidUtilities.dpf2(size) / 2.0f
            if (excludeRadius > 0f) {
                val dx = cx - excludeCx
                val dy = cy - excludeCy
                val minDist = excludeRadius + half
                if (dx * dx + dy * dy < minDist * minDist) {
                    i += 4
                    continue
                }
            }

            pattern.setBounds(
                (cx - half).toInt(),
                (cy - half).toInt(),
                (cx + half).toInt(),
                (cy + half).toInt()
            )
            pattern.alpha = (0xFF * alpha * thisAlpha).toInt()
            pattern.draw(canvas)
            i += 4
        }
    }

    @JvmOverloads
    fun getAdaptedSurfaceColor(provider: Theme.ResourcesProvider? = null): Int {
        val surface = Theme.getColor(Theme.key_windowBackgroundWhite, provider)

        if (surface != Theme.getColor(Theme.key_windowBackgroundGray, provider)) {
            return surface
        }

        return adaptColor(surface) { hsv ->
            hsv[2] = if (hsv[2] > 0.5f) (hsv[2] - 0.03f).coerceAtLeast(0f)
            else (hsv[2] + 0.03f).coerceAtMost(1f)
        }
    }

    fun adaptColor(
        color: Int,
        transform: (hsv: FloatArray) -> Unit
    ): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        transform(hsv)
        return Color.HSVToColor(Color.alpha(color), hsv)
    }
}

class SearchQuickAction private constructor(private val query: String, private val url: String, private val account: Int) {
    fun bind(cell: TextCell) {
        cell.setTextAndIcon(LocaleController.formatString(R.string.SearchOpenTarget, query), R.drawable.msg_link2, false)
    }

    fun open(fragment: BaseFragment) {
        if (fragment.isFinished || fragment.currentAccount != account || UserConfig.selectedAccount != account) return
        val activity = fragment.parentActivity ?: return
        Browser.openUrl(activity, Uri.parse(url).normalizeScheme())
    }

    companion object {
        private val telegramLink = Regex("""(https?://)?(t\.me|telegram\.me|telegram\.dog)/(\S+)""", RegexOption.IGNORE_CASE)
        private val profilePath = Regex("""([A-Za-z0-9_]+)/*(?:#\S*)?""")
        private val deepLink = Regex("""tg://\S+""", RegexOption.IGNORE_CASE)
        private val peerId = Regex("-?[0-9]{1,19}")

        @JvmStatic
        fun peerQuery(query: String): String {
            val link = telegramLink.matchEntire(query) ?: return query
            return profilePath.matchEntire(link.groupValues[3])?.groupValues?.get(1) ?: query
        }

        @JvmStatic
        fun forLink(query: String, account: Int): SearchQuickAction? {
            if (deepLink.matches(query)) return SearchQuickAction(query, query, account)
            val match = telegramLink.matchEntire(query) ?: return null
            if (profilePath.matches(match.groupValues[3])) return null
            val url = if (match.groups[1] == null) "https://$query" else query
            return SearchQuickAction(query, url, account)
        }

        @JvmStatic
        fun mergeCachedPeersOnStorageQueue(
            query: String,
            account: Int,
            globalSearch: Boolean,
            dialogsType: Int,
            filterDialogIds: List<Long>?,
            results: MutableList<Any>,
            names: MutableList<CharSequence>
        ) {
            if (!peerId.matches(query)) return
            val id = query.toLongOrNull() ?: return
            if (id == 0L || id == Long.MIN_VALUE || id < 0 && !globalSearch) return
            val controller = MessagesController.getInstance(account)

            fun addPeer(dialogId: Long): Boolean {
                if (results.any { it is TLObject && DialogObject.getDialogId(it) == dialogId }) return true
                val peer = controller.getUserOrChat(dialogId) ?: run {
                    if (!globalSearch) return false
                    val storage = MessagesStorage.getInstance(account)
                    if (dialogId > 0) storage.getUser(dialogId) else storage.getChat(-dialogId)
                } ?: return false
                val allowed = when (dialogsType) {
                    DialogsActivity.DIALOGS_TYPE_BOT_REQUEST_PEER -> filterDialogIds?.contains(dialogId) == true
                    DialogsActivity.DIALOGS_TYPE_USERS_ONLY -> peer is TLGen_User && peer.id != UserConfig.getInstance(account).clientUserId
                    DialogsActivity.DIALOGS_TYPE_IMPORT_HISTORY_USERS -> peer is TLGen_User
                    DialogsActivity.DIALOGS_TYPE_ADD_USERS_TO -> peer is TLGen_Chat
                    DialogsActivity.DIALOGS_TYPE_CHANNELS_ONLY -> peer is TLGen_Chat && ChatObject.isChannelAndNotMegaGroup(peer)
                    DialogsActivity.DIALOGS_TYPE_GROUPS_ONLY,
                    DialogsActivity.DIALOGS_TYPE_IMPORT_HISTORY_GROUPS -> peer is TLGen_Chat && !ChatObject.isChannelAndNotMegaGroup(peer)
                    else -> true
                }
                if (!allowed) return false
                val name = when (peer) {
                    is TLGen_User -> UserObject.getUserName(peer)
                    is TLGen_Chat -> {
                        if (peer.migrated_to != null || ChatObject.isKickedFromChat(peer)) return false
                        if (peer.left && !(ChatObject.isChannel(peer) && ChatObject.isPublic(peer))) return false
                        peer.title.orEmpty()
                    }
                    else -> return false
                }
                results.add(0, peer)
                names.add(0, name)
                return true
            }

            if (id > 0) {
                addPeer(id)
                addPeer(-id)
            } else if (!addPeer(id) && query.startsWith("-100")) {
                val chatId = query.drop(4).toLongOrNull() ?: return
                if (chatId > 0) addPeer(-chatId)
            }
        }
    }
}
