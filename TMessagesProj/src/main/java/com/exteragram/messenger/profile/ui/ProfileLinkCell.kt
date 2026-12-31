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
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.exteragram.messenger.api.dto.ProfileLinkDTO
import com.exteragram.messenger.getAvatarCorners
import com.exteragram.messenger.profile.ProfileExtrasController
import kotlinx.coroutines.Job
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ChatObject
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.UserObject
import org.telegram.messenger.browser.Browser
import org.telegram.tgnet.TLObject
import org.telegram.tlgen.*
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AlertsCreator
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView
import java.util.Locale

internal val publicUsername = Regex("[a-zA-Z][a-zA-Z0-9_]{2,31}")

internal class ProfileLinkIconView(context: Context) : BackupImageView(context) {
    private var resolveChat: (() -> Unit)? = null
    private var resolveCancel: Runnable? = null
    private var pendingDecode: (() -> Unit)? = null
    private var decodeJob: Job? = null
    private var binding = 0
    private var usesFallback = true
    private var isTelegramAvatar = false
    private var isForumAvatar = false

    fun bind(
        link: ProfileLinkDTO,
        account: Int,
        titleView: TextView,
        fallback: Drawable?,
        accentColor: Int,
        onTitleResolved: ((String) -> Unit)? = null
    ) {
        val token = ++binding
        decodeJob?.cancel()
        decodeJob = null
        pendingDecode = null
        resolveCancel?.run()
        resolveCancel = null
        resolveChat = null
        isTelegramAvatar = false
        isForumAvatar = false
        imageReceiver.currentAccount = account

        val cached = ProfileExtrasController.getCachedLinkIcon(link.url)
        if (cached != null) {
            applyBitmap(cached)
        } else {
            applyFallback(fallback, accentColor)
            val startDecode: () -> Unit = {
                decodeJob?.cancel()
                decodeJob = ProfileExtrasController.decodeLinkIcon(link) { bitmap ->
                    if (binding != token) return@decodeLinkIcon
                    pendingDecode = null
                    if (bitmap == null || isTelegramAvatar) return@decodeLinkIcon
                    applyBitmap(bitmap)
                }
            }
            if (!link.icon.isNullOrBlank()) {
                pendingDecode = startDecode
                startDecode()
            }
        }

        val uri = Uri.parse(link.url)
        val host = uri.host?.lowercase(Locale.ROOT) ?: ""
        if (host.removePrefix("www.") !in telegramDomains || uri.port != -1) return
        val username = uri.pathSegments.singleOrNull()?.lowercase(Locale.ROOT) ?: return
        if (!publicUsername.matches(username)) return

        val controller = MessagesController.getInstance(account)
        fun showPeer(peer: TLObject?) {
            if (binding != token || !isAttachedToWindow || peer == null) return
            val resolvedTitle = when (peer) {
                is TLGen_Chat -> {
                    if (!ChatObject.isPublic(peer)) return
                    val matches = peer.username.equals(username, true) || peer.usernames?.any { it.active && it.username.equals(username, true) } == true
                    if (!matches) return
                    peer.title?.takeIf { it.isNotBlank() }
                }
                is TLGen_User -> {
                    if (UserObject.isDeleted(peer)) return
                    val matches = peer.username.equals(username, true) || peer.usernames?.any { it.active && it.username.equals(username, true) } == true
                    if (!matches) return
                    UserObject.getUserName(peer).takeIf { it.isNotBlank() }
                }
                else -> return
            }
            if (link.title.isNullOrBlank() && resolvedTitle != null) {
                titleView.text = resolvedTitle
                onTitleResolved?.invoke(resolvedTitle)
            }
            isTelegramAvatar = true
            isForumAvatar = peer is TLGen_Chat && peer.forum
            usesFallback = false
            val radius = getAvatarCorners(28f, forum = isForumAvatar)
            setSize(-1, -1)
            setRoundRadius(radius)
            background = null
            val avatar = getAvatarDrawable()
            avatar.setInfo(account, peer)
            avatar.setRoundRadius(radius)
            setForUserOrChat(peer, avatar)
            resolveCancel = null
            resolveChat = null
        }
        resolveChat = {
            resolveCancel?.run()
            resolveCancel = null
            val cachedPeer = controller.getUserOrChat(username)
            if (cachedPeer != null) {
                showPeer(cachedPeer)
            } else {
                resolveCancel = controller.userNameResolver.resolve(username) { id ->
                    resolveCancel = null
                    if (id == null || id == 0L) return@resolve
                    showPeer(if (id < 0) controller.getChat(-id) else controller.getUser(id))
                }
            }
        }
        if (isAttachedToWindow) resolveChat?.invoke()
    }

    private fun applyBitmap(bitmap: Bitmap) {
        usesFallback = false
        setSize(dp(28f), dp(28f))
        setRoundRadius(dp(7f))
        background = null
        setImageDrawable(BitmapDrawable(resources, bitmap))
    }

    private fun applyFallback(fallback: Drawable?, accentColor: Int) {
        usesFallback = true
        setSize(dp(18f), dp(18f))
        setRoundRadius(dp(7f))
        background = Theme.createRoundRectDrawable(dp(7f), Theme.multAlpha(accentColor, .10f))
        setImageDrawable(fallback)
    }

    fun updateFallbackColor(fallback: Drawable?, accentColor: Int) {
        if (usesFallback) {
            background = Theme.createRoundRectDrawable(dp(7f), Theme.multAlpha(accentColor, .10f))
            fallback?.setTint(accentColor)
            invalidate()
        } else if (isTelegramAvatar) {
            val radius = getAvatarCorners(28f, forum = isForumAvatar)
            setRoundRadius(radius)
            getAvatarDrawable().setRoundRadius(radius)
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (decodeJob == null && usesFallback && !isTelegramAvatar) {
            pendingDecode?.invoke()
        }
        resolveChat?.invoke()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        decodeJob?.cancel()
        decodeJob = null
        resolveCancel?.run()
        resolveCancel = null
    }

    companion object {
        private val telegramDomains = setOf("t.me", "telegram.me", "telegram.dog")
    }
}

class ProfileLinkCell @JvmOverloads constructor(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider? = null
) : FrameLayout(context), Theme.Colorable {

    private val iconView = ProfileLinkIconView(context)
    private val fallbackDrawable = ContextCompat.getDrawable(context, R.drawable.msg_link2)?.mutate()
    private val textLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val titleView = TextView(context)
    private val subtitleView = TextView(context)
    private val chevronView = ImageView(context)
    private val optionsView = ImageView(context)

    private var showOptions = false
    private var needDivider = false

    init {
        titleView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            typeface = AndroidUtilities.bold()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = if (LocaleController.isRTL) Gravity.RIGHT else Gravity.LEFT
        }
        subtitleView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            typeface = AndroidUtilities.regular()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = if (LocaleController.isRTL) Gravity.RIGHT else Gravity.LEFT
        }
        textLayout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        textLayout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 1.5f, 0f, 0f))

        addView(iconView, LayoutHelper.createFrameRelatively(28f, 28f, Gravity.CENTER_VERTICAL or Gravity.START, 18f, 0f, 0f, 0f))
        addView(textLayout, LayoutHelper.createFrameRelatively(LayoutHelper.MATCH_PARENT.toFloat(), LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.CENTER_VERTICAL or Gravity.START, 62f, 0f, 44f, 0f))

        chevronView.apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageResource(R.drawable.msg_arrowright)
            alpha = .5f
        }
        addView(chevronView, LayoutHelper.createFrameRelatively(20f, 20f, Gravity.CENTER_VERTICAL or Gravity.END, 0f, 0f, 16f, 0f))

        optionsView.apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageResource(R.drawable.ic_ab_other)
            contentDescription = getString(R.string.AccDescrMoreOptions)
            isVisible = false
        }
        addView(optionsView, LayoutHelper.createFrameRelatively(48f, 48f, Gravity.CENTER_VERTICAL or Gravity.END, 0f, 0f, 6f, 0f))

        updateColors()
    }

    fun setLink(
        link: ProfileLinkDTO,
        account: Int,
        divider: Boolean,
        onOptions: ((View) -> Unit)? = null
    ) {
        needDivider = divider
        setWillNotDraw(!divider)
        showOptions = onOptions != null

        val primaryText = link.displayTitle()
        val secondaryText = link.displayHandle()

        titleView.text = primaryText
        subtitleView.text = secondaryText

        chevronView.isVisible = !showOptions
        optionsView.isVisible = showOptions
        optionsView.setOnClickListener(if (showOptions) OnClickListener { onOptions?.invoke(this) } else null)

        applyLayout()
        val accent = getThemedColor(Theme.key_windowBackgroundWhiteBlueText)
        fallbackDrawable?.setTint(accent)
        contentDescription = "$primaryText, $secondaryText"
        iconView.bind(link, account, titleView, fallbackDrawable, accent) { resolved ->
            contentDescription = "$resolved, $secondaryText"
        }
        invalidate()
    }

    private fun applyLayout() {
        iconView.layoutParams = if (showOptions) {
            LayoutHelper.createFrameRelatively(28f, 28f, Gravity.CENTER_VERTICAL or Gravity.START, 20f, 0f, 0f, 0f)
        } else {
            LayoutHelper.createFrameRelatively(28f, 28f, Gravity.CENTER_VERTICAL or Gravity.START, 18f, 0f, 0f, 0f)
        }
        textLayout.layoutParams = if (showOptions) {
            LayoutHelper.createFrameRelatively(
                LayoutHelper.MATCH_PARENT.toFloat(), LayoutHelper.WRAP_CONTENT.toFloat(),
                Gravity.CENTER_VERTICAL or Gravity.START, 70f, 0f, 58f, 0f
            )
        } else {
            LayoutHelper.createFrameRelatively(
                LayoutHelper.MATCH_PARENT.toFloat(), LayoutHelper.WRAP_CONTENT.toFloat(),
                Gravity.CENTER_VERTICAL or Gravity.START, 62f, 0f, 44f, 0f
            )
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = dp(56f) + if (needDivider) 1 else 0
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
    }

    fun setNeedDivider(divider: Boolean) {
        if (needDivider != divider) {
            needDivider = divider
            setWillNotDraw(!divider)
            requestLayout()
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (needDivider) {
            val inset = dp(if (showOptions) 70f else 62f).toFloat()
            val y = height - 1f
            canvas.drawLine(
                if (LocaleController.isRTL) 0f else inset, y,
                width - if (LocaleController.isRTL) inset else 0f, y,
                resourcesProvider?.getPaint(Theme.key_paint_divider) ?: Theme.dividerPaint
            )
        }
    }

    private fun getThemedColor(key: Int) = Theme.getColor(key, resourcesProvider)

    override fun updateColors() {
        val accent = getThemedColor(Theme.key_windowBackgroundWhiteBlueText)
        val primary = getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
        val secondary = getThemedColor(Theme.key_windowBackgroundWhiteGrayText2)
        titleView.setTextColor(primary)
        subtitleView.setTextColor(secondary)
        chevronView.colorFilter = PorterDuffColorFilter(secondary, PorterDuff.Mode.SRC_IN)
        optionsView.colorFilter = PorterDuffColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.SRC_IN)
        optionsView.background = Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_CIRCLE_20DP)
        iconView.updateFallbackColor(fallbackDrawable, accent)
    }

    class Factory : UItem.UItemFactory<ProfileLinkCell>() {
        override fun createView(context: Context, listView: RecyclerListView?, currentAccount: Int, classGuid: Int, resourcesProvider: Theme.ResourcesProvider?): ProfileLinkCell {
            return ProfileLinkCell(context, resourcesProvider)
        }

        override fun bindView(view: View, item: UItem, divider: Boolean, adapter: UniversalAdapter?, listView: UniversalRecyclerView?) {
            val cell = view as ProfileLinkCell
            val link = item.`object` as? ProfileLinkDTO ?: return
            @Suppress("UNCHECKED_CAST")
            val onOptions = item.object2 as? ((View) -> Unit)
            cell.setLink(link, item.intValue, divider, onOptions = onOptions)
        }

        override fun equals(a: UItem, b: UItem): Boolean {
            if (a.viewType != b.viewType) return false
            val la = a.`object` as? ProfileLinkDTO ?: return false
            val lb = b.`object` as? ProfileLinkDTO ?: return false
            return la.url.equals(lb.url, ignoreCase = true)
        }

        override fun contentsEquals(a: UItem, b: UItem): Boolean {
            return a.`object` == b.`object`
        }

        companion object {
            init {
                setup(Factory())
            }

            fun of(id: Int, link: ProfileLinkDTO, account: Int, onOptions: (View) -> Unit): UItem {
                return UItem.ofFactory(Factory::class.java).apply {
                    this.id = id
                    this.intValue = account
                    this.`object` = link
                    this.object2 = onOptions
                }
            }
        }
    }

    companion object {
        private const val LINK_PROGRESS_DELAY_MS = 150L
        private var activeLinkProgress: Browser.Progress? = null

        @JvmStatic
        fun openLink(fragment: BaseFragment, url: String) {
            val activity = fragment.parentActivity ?: return
            val resourcesProvider = fragment.resourceProvider
            var progressDialog: AlertDialog? = null
            var cancelled = false
            val progress = object : Browser.Progress() {
                override fun init() {
                    val show = Runnable {
                        if (cancelled) return@Runnable
                        if (activeLinkProgress !== this) {
                            activeLinkProgress?.cancel(true)
                            activeLinkProgress = this
                        }
                        if (progressDialog == null && !fragment.isFinished && AndroidUtilities.isSafeToShow(activity)) {
                            val self = this
                            progressDialog = AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER, resourcesProvider).apply {
                                setOnCancelListener { self.cancel() }
                                showDelayed(LINK_PROGRESS_DELAY_MS)
                            }
                        }
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) show.run() else AndroidUtilities.runOnUIThread(show)
                }

                override fun cancel(replaced: Boolean) {
                    cancelled = true
                    super.cancel(replaced)
                }

                override fun end(replaced: Boolean) {
                    val dismiss = Runnable {
                        if (activeLinkProgress === this) {
                            activeLinkProgress = null
                        }
                        try {
                            progressDialog?.dismiss()
                        } catch (_: Throwable) {
                        }
                        progressDialog = null
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) dismiss.run() else AndroidUtilities.runOnUIThread(dismiss)
                }
            }
            AlertsCreator.showOpenUrlAlert(fragment, url, true, true, true, progress, resourcesProvider)
        }

        @JvmStatic
        @JvmOverloads
        fun showLinkMenu(fragment: BaseFragment, anchor: View, link: ProfileLinkDTO, onEdit: Runnable? = null) {
            if (!anchor.isAttachedToWindow) return
            val bg = (anchor.parent as? RecyclerListView)?.getClipBackground(anchor)
            val options = ItemOptions.makeOptions(fragment, anchor)
                .setScrimViewBackground(bg)
                .setDimAlpha(40)
                .add(R.drawable.msg_openin, getString(R.string.OpenLink)) {
                    openLink(fragment, link.url)
                }
                .add(R.drawable.msg_copy, getString(R.string.CopyLink)) {
                    if (AndroidUtilities.addToClipboard(link.url)) {
                        BulletinFactory.of(fragment).createCopyLinkBulletin().show()
                    }
                }
            if (onEdit != null) {
                options.add(R.drawable.msg_edit, getString(R.string.Edit)) { onEdit.run() }
            }
            options.show()
        }
    }
}
