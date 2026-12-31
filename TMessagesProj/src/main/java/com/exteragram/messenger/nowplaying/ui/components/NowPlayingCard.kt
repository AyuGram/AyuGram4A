/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.nowplaying.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.exteragram.messenger.DividerStyle
import com.exteragram.messenger.api.dto.GamePresenceDTO
import com.exteragram.messenger.badges.BadgesController
import com.exteragram.messenger.components.SupporterBottomSheet
import com.exteragram.messenger.dividerStyle
import com.exteragram.messenger.getSectionRadiusDp
import com.exteragram.messenger.nowplaying.ServiceEmoji
import com.exteragram.messenger.utils.ui.UIUtil
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.AndroidUtilities.dpf2
import org.telegram.messenger.Emoji
import org.telegram.messenger.ImageLocation
import org.telegram.messenger.LocaleController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.messenger.browser.Browser
import org.telegram.messenger.utils.ViewOutlineProviderImpl
import org.telegram.ui.ActionBar.SimpleTextView
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.PlayPauseDrawable
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.ScaleStateListAnimator
import org.telegram.ui.LaunchActivity

@androidx.annotation.OptIn(UnstableApi::class)
open class NowPlayingCard(
    context: Context, private val resourcesProvider: Theme.ResourcesProvider?
) : FrameLayout(context), Theme.Colorable {

    private val cardLayout: FrameLayout
    private val verticalContainer: LinearLayout
    private val musicRow: LinearLayout
    private val imageView: BackupImageView
    private val albumView: TextView
    private val nameView: SimpleTextView
    private val artistView: SimpleTextView
    private val playPauseButton: ImageView
    private val playPauseDrawable: PlayPauseDrawable
    private val playPauseBackgroundDrawable: ShapeDrawable = Theme.createCircleDrawable(dp(32f), 0)

    private val steamRow: LinearLayout
    private val steamArtwork: FrameLayout
    private val steamCoverView: BackupImageView
    private val steamFallbackIcon: ImageView
    private val steamTitleView: TextView
    private val steamLabelView: TextView
    private val steamArrowView: ImageView

    private var coverRadiusDp = concentricRadiusDp(CARD_CONTENT_PADDING_DP.toFloat(), STEAM_COMBINED_HEIGHT_DP / 2f)
    private val cardRect = RectF()
    private val musicClipPath = Path()
    private val musicRadii = FloatArray(8)
    private val cardBackgroundDrawable: GradientDrawable
    private var noCoverDrawable: Drawable? = null
    private var lastBackgroundColor: Int? = null
    private var segmented = false
    private var appliedSegmented: Boolean? = null
    private var outerRadiusDp = getSectionRadiusDp()
    private var innerRadiusDp = minOf(outerRadiusDp, SEGMENTED_INNER_RADIUS_DP)
    private var outerRadius = dp(outerRadiusDp.toFloat()).toFloat()
    private var innerRadius = dp(innerRadiusDp.toFloat()).toFloat()

    private var nowPlayingCardData: NowPlayingCardData? = null
    private var gamePresence: GamePresenceDTO? = null
    private var lastSteamCoverUrl: String? = null

    private var isPlaying = false
    private var player: ExoPlayer? = null
    private var currentPreviewUrl: String? = null
    private var pendingPaletteData: NowPlayingCardData? = null

    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlaying) {
                    togglePlayPause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                player?.volume = 0.2f
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                player?.volume = 1.0f
            }
        }
    }

    private val emoji: SwapAnimatedEmojiDrawable
    private var currentDocId = -1L

    init {
        clipChildren = false
        clipToPadding = false
        cardBackgroundDrawable = object : GradientDrawable() {
            override fun onBoundsChange(r: Rect) {
                super.onBoundsChange(r)
                gradientRadius = r.width() * 2f
            }
        }.apply {
            setDither(true)
            gradientType = GradientDrawable.RADIAL_GRADIENT
            setGradientCenter(1.0f, 0.5f)
        }

        cardLayout = object : FrameLayout(context) {
            override fun dispatchSetPressed(pressed: Boolean) {}

            override fun dispatchDraw(canvas: Canvas) {
                if (!segmented) {
                    cardRect.set(0f, 0f, width.toFloat(), height.toFloat())
                    if (!drawCardBackground(canvas, this, cardRect, outerRadius, outerRadius)) {
                        RecyclerListView.drawBackgroundRect(canvas, cardRect, outerRadius, outerRadius, 1f, resourcesProvider)
                    }
                }
                super.dispatchDraw(canvas)
                if (!segmented && musicRow.isVisible && steamRow.isVisible && dividerStyle == DividerStyle.LINE) {
                    val dividerY = musicRow.bottom.toFloat()
                    val paint = resourcesProvider?.getPaint(Theme.key_paint_divider) ?: Theme.dividerPaint
                    canvas.drawLine(0f, dividerY, width.toFloat(), dividerY, paint)
                }
            }
        }.apply {
            setWillNotDraw(false)
            clipChildren = false
            clipToPadding = false
        }
        addView(
            cardLayout,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat())
        )

        verticalContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        cardLayout.addView(
            verticalContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat())
        )

        musicRow = object : LinearLayout(context) {
            override fun setPressed(pressed: Boolean) {
                super.setPressed(pressed)
                syncCardPressed()
            }

            override fun dispatchDraw(canvas: Canvas) {
                val data = nowPlayingCardData
                cardRect.set(0f, 0f, width.toFloat(), height.toFloat())
                if (segmented && data?.backgroundColor == null) {
                    if (!drawCardBackground(canvas, this, cardRect, outerRadius, innerRadius)) {
                        RecyclerListView.drawBackgroundRect(canvas, cardRect, outerRadius, innerRadius, 1f, resourcesProvider)
                    }
                }
                if (data?.backgroundColor != null) {
                    cardBackgroundDrawable.setBounds(0, 0, width, height)
                    cardBackgroundDrawable.draw(canvas)
                }
                if (data != null) {
                    canvas.save()
                    musicClipPath.rewind()
                    musicClipPath.addRoundRect(cardRect, musicRadii, Path.Direction.CW)
                    canvas.clipPath(musicClipPath)
                    emoji.color = data.accentColor ?: getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
                    val hasButton = playPauseButton.isVisible && playPauseButton.width > 0
                    val excludeCx = if (hasButton) playPauseButton.x + playPauseButton.width / 2f else 0f
                    val excludeCy = if (hasButton) playPauseButton.y + playPauseButton.height / 2f else 0f
                    val excludeRadius = if (hasButton) playPauseButton.width / 2f + dp(4f) else 0f
                    UIUtil.drawNowPlayingPattern(
                        canvas,
                        emoji,
                        width.toFloat(),
                        height.toFloat(),
                        if (data.coverBitmap == null) 0.4f else 1f,
                        excludeCx,
                        excludeCy,
                        excludeRadius
                    )
                    canvas.restore()
                }
                super.dispatchDraw(canvas)
            }
        }.apply {
            setWillNotDraw(false)
            orientation = LinearLayout.HORIZONTAL
            isClickable = true
            setPadding(
                dp(CARD_CONTENT_PADDING_DP.toFloat()),
                dp(CARD_CONTENT_PADDING_DP.toFloat()),
                dp(CARD_CONTENT_PADDING_DP.toFloat()),
                dp(CARD_CONTENT_PADDING_DP.toFloat())
            )
        }
        verticalContainer.addView(
            musicRow,
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT)
        )

        emoji = SwapAnimatedEmojiDrawable(
            musicRow, false, dp(20f), AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC
        )

        imageView = BackupImageView(context).apply {
            clipToOutline = true
            outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(dpf2(coverRadiusDp))
            getImageReceiver().setDelegate { receiver, set, thumb, _ ->
                if (set && !thumb) {
                    onCoverLoaded(receiver.bitmap)
                }
            }
        }
        musicRow.addView(
            imageView,
            LayoutHelper.createLinear(COVER_SIZE_DP, COVER_SIZE_DP, Gravity.LEFT or Gravity.CENTER_VERTICAL, 0, 0, 12, 0)
        )

        val textLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        musicRow.addView(
            textLayout,
            LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL)
        )

        nameView = SimpleTextView(context).apply {
            setGravity(Gravity.LEFT or Gravity.CENTER_VERTICAL)
            setTypeface(AndroidUtilities.bold())
            setTextSize(15)
            textColor = Color.WHITE
            NotificationCenter.listenEmojiLoading(this)
        }
        textLayout.addView(
            nameView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, 20, 0f, 0f, 0f, 0f
            )
        )

        artistView = SimpleTextView(context).apply {
            setGravity(Gravity.LEFT or Gravity.CENTER_VERTICAL)
            setTypeface(AndroidUtilities.regular())
            setTextSize(14)
            textColor = Color.WHITE
            alpha = 0.72f
            NotificationCenter.listenEmojiLoading(this)
        }
        textLayout.addView(
            artistView,
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 19, 0f, 1f, 0f, 0f)
        )

        albumView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            typeface = AndroidUtilities.regular()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            alpha = .65f
            gravity = Gravity.CENTER_VERTICAL
        }
        textLayout.addView(albumView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 19, 0f, 1f, 0f, 0f))

        playPauseDrawable = PlayPauseDrawable(16).apply {
            setPause(false)
            setColor(Color.WHITE)
        }
        playPauseButton = ImageView(context).apply {
            ScaleStateListAnimator.apply(this)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = LocaleController.getString(R.string.AccActionPlay)
            background = playPauseBackgroundDrawable
            setImageDrawable(playPauseDrawable)
            setOnClickListener {
                togglePlayPause()
            }
        }
        musicRow.addView(
            playPauseButton,
            LayoutHelper.createLinear(32, 32, Gravity.CENTER_VERTICAL, 8, 0, 8, 0)
        )

        steamRow = object : LinearLayout(context) {
            override fun setPressed(pressed: Boolean) {
                super.setPressed(pressed)
                syncCardPressed()
            }

            override fun dispatchDraw(canvas: Canvas) {
                if (segmented) {
                    cardRect.set(0f, 0f, width.toFloat(), height.toFloat())
                    if (!drawCardBackground(canvas, this, cardRect, innerRadius, outerRadius)) {
                        RecyclerListView.drawBackgroundRect(canvas, cardRect, innerRadius, outerRadius, 1f, resourcesProvider)
                    }
                }
                super.dispatchDraw(canvas)
            }
        }.apply {
            setWillNotDraw(false)
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
        }
        verticalContainer.addView(
            steamRow,
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT)
        )

        steamArtwork = FrameLayout(context)
        steamRow.addView(steamArtwork, LayoutHelper.createLinear(COVER_SIZE_DP, STEAM_COMBINED_HEIGHT_DP, Gravity.CENTER_VERTICAL, 0, 0, 12, 0))
        steamFallbackIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setImageResource(R.drawable.msg_gamepad)
        }
        steamArtwork.addView(steamFallbackIcon, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        steamCoverView = BackupImageView(context).apply {
            clipToOutline = true
            outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(dpf2(coverRadiusDp))
            imageReceiver.setDelegate { receiver, set, _, _ ->
                steamFallbackIcon.isVisible = !(set && receiver.hasBitmapImage())
            }
        }
        steamArtwork.addView(steamCoverView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        val steamTextLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        steamTitleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            gravity = Gravity.CENTER_VERTICAL
            typeface = AndroidUtilities.bold()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        steamLabelView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
            typeface = AndroidUtilities.regular()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = LocaleController.getString(R.string.PlayingOnSteam)
        }
        steamTextLayout.addView(steamTitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        steamTextLayout.addView(steamLabelView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 1f, 0f, 0f))
        steamRow.addView(steamTextLayout, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL))

        steamArrowView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageResource(R.drawable.msg_arrowright)
        }
        steamRow.addView(steamArrowView, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL, 8, 0, 0, 0))
    }

    private fun syncCardPressed() {
        if (!segmented) {
            cardLayout.isPressed = musicRow.isPressed || steamRow.isPressed
        }
    }

    private fun applyCardStyle() {
        outerRadiusDp = getSectionRadiusDp()
        innerRadiusDp = minOf(outerRadiusDp, SEGMENTED_INNER_RADIUS_DP)
        outerRadius = dp(outerRadiusDp.toFloat()).toFloat()
        innerRadius = dp(innerRadiusDp.toFloat()).toFloat()
        val newCoverRadiusDp = concentricRadiusDp(CARD_CONTENT_PADDING_DP.toFloat(), STEAM_COMBINED_HEIGHT_DP / 2f)
        if (coverRadiusDp != newCoverRadiusDp) {
            coverRadiusDp = newCoverRadiusDp
            val coverRadiusPx = dpf2(coverRadiusDp)
            imageView.outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(coverRadiusPx)
            steamCoverView.outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(coverRadiusPx)
        }

        val isSegmented = musicRow.isVisible && steamRow.isVisible && dividerStyle == DividerStyle.SEGMENTS
        segmented = isSegmented

        val musicTopR = outerRadius
        val musicBottomR = if (isSegmented) innerRadius else if (steamRow.isVisible) 0f else outerRadius
        musicRadii[0] = musicTopR
        musicRadii[1] = musicTopR
        musicRadii[2] = musicTopR
        musicRadii[3] = musicTopR
        musicRadii[4] = musicBottomR
        musicRadii[5] = musicBottomR
        musicRadii[6] = musicBottomR
        musicRadii[7] = musicBottomR
        cardBackgroundDrawable.cornerRadii = musicRadii

        val lp = steamRow.layoutParams as LinearLayout.LayoutParams
        val targetGap = if (isSegmented) dp(SEGMENTED_GAP_DP.toFloat()) else 0
        if (lp.topMargin != targetGap) {
            lp.topMargin = targetGap
            steamRow.layoutParams = lp
        }

        if (appliedSegmented != isSegmented) {
            appliedSegmented = isSegmented
            if (isSegmented) {
                cardLayout.isPressed = false
                cardLayout.clipToOutline = false
                cardLayout.stateListAnimator = null
                cardLayout.scaleX = 1f
                cardLayout.scaleY = 1f
                ScaleStateListAnimator.apply(musicRow, .03f, 1.5f)
                ScaleStateListAnimator.apply(steamRow, .03f, 1.5f)
            } else {
                musicRow.stateListAnimator = null
                musicRow.scaleX = 1f
                musicRow.scaleY = 1f
                steamRow.stateListAnimator = null
                steamRow.scaleX = 1f
                steamRow.scaleY = 1f
                cardLayout.outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(outerRadius)
                cardLayout.clipToOutline = true
                ScaleStateListAnimator.apply(cardLayout, .03f, 1.5f)
            }
        } else if (!isSegmented) {
            cardLayout.outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(outerRadius)
        }
    }

    private fun onCoverLoaded(bitmap: Bitmap?) {
        val data = nowPlayingCardData ?: return
        if (bitmap == null || bitmap.isRecycled) return
        if (data.backgroundColor != null || data.imageLocation == null || pendingPaletteData === data) return
        pendingPaletteData = data
        Utilities.themeQueue.postRunnable {
            val (backgroundColor, accentColor) = NowPlayingCardData.extractColors(bitmap)
            AndroidUtilities.runOnUIThread {
                if (pendingPaletteData === data) pendingPaletteData = null
                if (!isAttachedToWindow || nowPlayingCardData !== data) return@runOnUIThread
                val coloredData = data.copy(
                    backgroundColor = backgroundColor, accentColor = accentColor, coverBitmap = bitmap
                )
                set(coloredData, gamePresence)
                onCoverColorsExtracted(coloredData)
            }
        }
    }

    fun set(cardData: NowPlayingCardData?, gamePresence: GamePresenceDTO?) {
        this.nowPlayingCardData = cardData
        this.gamePresence = gamePresence
        setPadding(dp(12f), 0, dp(12f), 0)

        val showMusic = cardData != null
        val showSteam = gamePresence != null && gamePresence.isPlaying && !gamePresence.gameName.isNullOrBlank()

        musicRow.isVisible = showMusic
        if (showMusic) {
            bindMusic(cardData)
        } else {
            currentPreviewUrl = null
            releasePlayer()
        }

        steamRow.isVisible = showSteam
        if (showSteam) {
            bindSteam(gamePresence, combined = showMusic)
        } else {
            lastSteamCoverUrl = null
            steamCoverView.clearImage()
        }

        applyCardStyle()
        updateColors()
        cardLayout.invalidate()
        musicRow.invalidate()
        steamRow.invalidate()
    }

    private fun bindMusic(cardData: NowPlayingCardData) {
        val dto = cardData.nowPlayingDTO
        val artists = dto.artists

        val album = dto.albumName?.takeIf { it.isNotBlank() }
        albumView.isVisible = album != null
        albumView.text = album
        artistView.text = if (artists.isNullOrEmpty()) {
            LocaleController.getString(R.string.AudioUnknownArtist)
        } else {
            artists.joinToString(", ")
        }
        nameView.text = Emoji.replaceEmoji(dto.trackName, nameView.paint.fontMetricsInt, false)

        playPauseButton.isVisible = !dto.previewUrl.isNullOrEmpty() && dto.platform != "TELEGRAM"

        val targetDocId =
            if (cardData.userEmoji > 0 && dto.platform == "TELEGRAM") cardData.userEmoji
            else ServiceEmoji.fromString(dto.platform).documentId
        if (targetDocId != currentDocId) {
            currentDocId = targetDocId
            emoji.set(currentDocId, true)
        }

        val hasBadge = BadgesController.hasBadge()
        musicRow.setOnClickListener {
            if (dto.platform == "TELEGRAM") {
                onSavedMusicClick()
            } else {
                val fragment = LaunchActivity.getSafeLastFragment()
                if (hasBadge) {
                    if (!dto.songUrl.isNullOrBlank()) {
                        Browser.openUrl(context, dto.songUrl)
                    }
                } else if (fragment != null) {
                    SupporterBottomSheet.showAlert(fragment)
                }
            }
        }
        musicRow.setOnLongClickListener {
            if (dto.platform == "TELEGRAM") {
                onSavedMusicClick()
            } else if (!dto.songUrl.isNullOrBlank()) {
                Browser.openUrl(context, dto.songUrl)
            }
            true
        }

        val placeholder = cardData.coverBitmap?.takeIf { !it.isRecycled }?.toDrawable(resources)
            ?: getNoCoverDrawable()
        if (cardData.imageLocation != null) {
            imageView.setImage(cardData.imageLocation, null, placeholder, 0, null)
        } else {
            imageView.setImageDrawable(placeholder)
        }

        val newPreviewUrl = dto.previewUrl
        if (newPreviewUrl != currentPreviewUrl) {
            currentPreviewUrl = newPreviewUrl
            releasePlayer()
        }
    }

    private fun bindSteam(presence: GamePresenceDTO, combined: Boolean) {
        steamTitleView.text = presence.gameName
        steamTitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (combined) 14f else 15f)
        steamRow.contentDescription = "${steamLabelView.text}, ${presence.gameName}"

        val pad = dp(CARD_CONTENT_PADDING_DP.toFloat())
        val padEnd = dp(CARD_RIGHT_PADDING_DP.toFloat())
        steamRow.setPadding(pad, pad, padEnd, pad)
        val artH = if (combined) STEAM_COMBINED_HEIGHT_DP else STEAM_STANDALONE_HEIGHT_DP
        steamRow.minimumHeight = dp((artH + CARD_CONTENT_PADDING_DP * 2).toFloat())

        val coverUrl = presence.coverUrl
        val hasCover = !coverUrl.isNullOrBlank()
        val artW = if (combined) COVER_SIZE_DP else if (hasCover) STEAM_STANDALONE_WIDTH_DP else STEAM_STANDALONE_HEIGHT_DP
        val targetW = dp(artW.toFloat())
        val targetH = dp(artH.toFloat())
        val artLp = steamArtwork.layoutParams as LinearLayout.LayoutParams
        if (artLp.width != targetW || artLp.height != targetH) {
            artLp.width = targetW
            artLp.height = targetH
            steamArtwork.layoutParams = artLp
        }
        val iconPadV = dp(if (combined) 6f else 10f)
        steamFallbackIcon.setPadding(dp(8f), iconPadV, dp(8f), iconPadV)

        steamCoverView.isVisible = hasCover
        if (hasCover) {
            if (coverUrl != lastSteamCoverUrl) {
                lastSteamCoverUrl = coverUrl
                steamFallbackIcon.isVisible = true
                steamCoverView.setImage(ImageLocation.getForPath(coverUrl), null, null, 0, null)
            } else {
                steamFallbackIcon.isVisible = !steamCoverView.imageReceiver.hasBitmapImage()
            }
        } else {
            lastSteamCoverUrl = null
            steamCoverView.clearImage()
            steamFallbackIcon.isVisible = true
        }

        val url = presence.gameUrl
        steamArrowView.isVisible = !url.isNullOrBlank()
        steamRow.setOnClickListener(if (!url.isNullOrBlank()) OnClickListener { Browser.openUrl(context, url) } else null)
        steamRow.isClickable = !url.isNullOrBlank()
    }

    private fun initializePlayer(): ExoPlayer? {
        releasePlayer()
        val previewUrl = nowPlayingCardData?.nowPlayingDTO?.previewUrl ?: return null

        return ExoPlayer.Builder(context).build().apply {
            val dataSourceFactory = DefaultDataSource.Factory(context)
            val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(previewUrl.toUri()))

            setMediaSource(mediaSource)
            prepare()
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    this@NowPlayingCard.isPlaying = playing
                    updatePlayPauseButton()
                    if (!playing) {
                        abandonAudioFocus()
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        abandonAudioFocus()
                    }
                }
            })
        }.also { player = it }
    }

    private fun togglePlayPause() {
        if (isPlaying) {
            player?.pause()
            return
        }
        val currentPlayer = player ?: initializePlayer() ?: return
        if (requestAudioFocus()) {
            if (currentPlayer.playbackState == Player.STATE_ENDED) {
                currentPlayer.seekTo(0)
            }
            currentPlayer.play()
        }
    }

    private fun requestAudioFocus(): Boolean {
        val result: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
            result = audioManager.requestAudioFocus(audioFocusRequest!!)
        } else {
            @Suppress("DEPRECATION")
            result = audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            )
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let {
                audioManager.abandonAudioFocusRequest(it)
            }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusChangeListener)
        }
    }

    private fun updatePlayPauseButton() {
        playPauseButton.contentDescription = LocaleController.getString(if (isPlaying) R.string.AccActionPause else R.string.AccActionPlay)
        playPauseDrawable.setPause(isPlaying)
    }

    private fun releasePlayer() {
        player?.release()
        player = null
        isPlaying = false
        updatePlayPauseButton()
        abandonAudioFocus()
    }

    private fun getNoCoverDrawable(): Drawable? {
        return noCoverDrawable ?: ContextCompat.getDrawable(context, R.drawable.nocover)?.mutate()?.also {
            noCoverDrawable = it
        }
    }

    private fun getThemedColor(key: Int) = Theme.getColor(key, resourcesProvider)

    override fun updateColors() {
        applyCardStyle()
        val data = nowPlayingCardData
        val hasCoverBg = data != null && data.backgroundColor != null && musicRow.isVisible

        if (hasCoverBg && data?.backgroundColor != null) {
            val bg = data.backgroundColor
            if (lastBackgroundColor != bg) {
                lastBackgroundColor = bg
                cardBackgroundDrawable.colors = intArrayOf(bg, UIUtil.adjustHsl(bg, 1.5f))
            }
        }

        val musicTextColor = if (hasCoverBg) Color.WHITE else getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
        val primaryColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
        val secondaryColor = getThemedColor(Theme.key_windowBackgroundWhiteGrayText2)

        val accentColor = data?.accentColor
        playPauseBackgroundDrawable.paint.color = accentColor ?: getThemedColor(Theme.key_featuredStickers_addButton)
        playPauseDrawable.setColor(
            if (accentColor != null) Color.WHITE else getThemedColor(Theme.key_featuredStickers_buttonText)
        )
        playPauseButton.invalidate()

        albumView.setTextColor(musicTextColor)
        nameView.textColor = musicTextColor
        artistView.textColor = musicTextColor

        val musicTopRad = outerRadiusDp
        val musicBottomRad = if (segmented) innerRadiusDp else if (steamRow.isVisible) 0 else outerRadiusDp
        val steamTopRad = if (segmented) innerRadiusDp else if (musicRow.isVisible) 0 else outerRadiusDp
        val steamBottomRad = outerRadiusDp

        val selectorColor = getThemedColor(Theme.key_listSelector)
        val musicRippleColor = if (hasCoverBg) ColorUtils.setAlphaComponent(Color.WHITE, 32) else selectorColor
        musicRow.foreground = Theme.createRadSelectorDrawable(musicRippleColor, musicTopRad, musicBottomRad)
        steamRow.foreground = if (steamRow.isClickable) Theme.createRadSelectorDrawable(selectorColor, steamTopRad, steamBottomRad) else null

        steamTitleView.setTextColor(primaryColor)
        steamLabelView.setTextColor(secondaryColor)
        steamFallbackIcon.background = Theme.createRoundRectDrawable(dp(coverRadiusDp), Theme.multAlpha(secondaryColor, .12f))
        steamFallbackIcon.setColorFilter(secondaryColor)
        steamArrowView.setColorFilter(secondaryColor)
        steamArrowView.alpha = .5f

        noCoverDrawable?.let {
            it.colorFilter = PorterDuffColorFilter(musicTextColor, PorterDuff.Mode.MULTIPLY)
            if (!imageView.imageReceiver.hasImageLoaded()) {
                imageView.invalidate()
            }
        }
        cardLayout.invalidate()
        musicRow.invalidate()
        steamRow.invalidate()
    }

    fun invalidateCardBackground() {
        val data = nowPlayingCardData
        if (segmented) {
            steamRow.invalidate()
            if (data == null || data.backgroundColor == null) {
                musicRow.invalidate()
            }
        } else if (data == null || data.backgroundColor == null || steamRow.isVisible) {
            cardLayout.invalidate()
        }
    }

    protected open fun drawCardBackground(canvas: Canvas, view: View, rect: RectF, topRadius: Float, bottomRadius: Float): Boolean = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        emoji.attach()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        emoji.detach()
        releasePlayer()
    }

    protected open fun onSavedMusicClick() {}

    protected open fun onCoverColorsExtracted(coloredData: NowPlayingCardData) {}

    private companion object {
        const val CARD_CONTENT_PADDING_DP = 12
        const val CARD_RIGHT_PADDING_DP = 16
        const val COVER_SIZE_DP = 64
        const val STEAM_COMBINED_HEIGHT_DP = 36
        const val STEAM_STANDALONE_WIDTH_DP = 88
        const val STEAM_STANDALONE_HEIGHT_DP = 44
        const val MIN_INNER_RADIUS_DP = 4f
        const val SEGMENTED_INNER_RADIUS_DP = 4
        const val SEGMENTED_GAP_DP = 2

        fun concentricRadiusDp(insetDp: Float, maxRadiusDp: Float): Float {
            val outer = getSectionRadiusDp()
            if (outer <= 0) return 0f
            val minRadius = minOf(MIN_INNER_RADIUS_DP, outer.toFloat())
            return (outer - insetDp).coerceIn(minRadius, maxRadiusDp)
        }
    }
}
