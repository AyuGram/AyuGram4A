/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.plugins.Plugin;
import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.utils.text.LocaleUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.ColoredImageSpan;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SettingsLinkPreviewHelper {

    public record PreviewData(
            String siteName,
            String title,
            CharSequence description,
            String buttonText,
            @DrawableRes int iconRes,
            long emojiId,
            boolean needsWarmUp,
            boolean needsPluginRefresh
    ) {
    }

    private record PendingCell(WeakReference<ChatMessageCell> cellRef, MessageObject messageObject) {
    }

    private static final String EXTERA_SITE_NAME = "exteraGram";

    private static final ArrayList<PendingCell> pendingPluginCells = new ArrayList<>();
    private static boolean pluginObserverRegistered;
    private static final NotificationCenter.NotificationCenterDelegate pluginObserver = (id, account, args) -> {
        if (id == NotificationCenter.pluginsUpdated || id == NotificationCenter.pluginSettingsRegistered) {
            flushPendingPluginCells();
        }
    };

    private SettingsLinkPreviewHelper() {
    }

    @Nullable
    public static PreviewData resolve(@Nullable MessageObject messageObject, @Nullable TLGen_WebPage webpage) {
        Uri uri = extractUri(messageObject, webpage);
        if (uri == null) {
            return null;
        }
        String alias = uri.getQueryParameter(SettingsRegistry.deeplinkSettingQueryKey);
        String pluginId = uri.getQueryParameter(SettingsRegistry.deeplinkPluginIdQueryKey);
        if (TextUtils.isEmpty(alias) && TextUtils.isEmpty(pluginId)) {
            return null;
        }

        String siteName = isAyuSettingsUri(uri) ? LocaleController.getString(R.string.exteraAppName) : EXTERA_SITE_NAME;
        if (!TextUtils.isEmpty(pluginId)) {
            return resolvePluginPreview(siteName, pluginId, alias);
        }
        return resolveSettingPreview(siteName, alias);
    }

    public static void open(@Nullable MessageObject messageObject) {
        if (messageObject == null) {
            return;
        }
        TLRPC.MessageMedia media = MessageObject.getMedia(messageObject.messageOwner);
        TLGen_WebPage webpage = media != null ? media.webpage : null;
        Uri uri = extractUri(messageObject, webpage);
        if (uri == null) {
            return;
        }
        SettingsRegistry.getInstance().handleLink(
                uri.getQueryParameter(SettingsRegistry.deeplinkSettingQueryKey),
                uri.getQueryParameter(SettingsRegistry.deeplinkPluginIdQueryKey)
        );
    }

    public static void scheduleCellRefresh(@Nullable ChatMessageCell cell, @Nullable MessageObject messageObject) {
        if (cell == null || messageObject == null) {
            return;
        }
        WeakReference<ChatMessageCell> cellRef = new WeakReference<>(cell);
        SettingsRegistry.getInstance().warmUpAsync(() -> refreshCell(cellRef.get(), messageObject));
    }

    public static void schedulePluginRefresh(@Nullable ChatMessageCell cell, @Nullable MessageObject messageObject) {
        if (cell == null || messageObject == null) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (PluginsController.getInstance().isInitialized()) {
                refreshCell(cell, messageObject);
                return;
            }
            for (int i = pendingPluginCells.size() - 1; i >= 0; i--) {
                ChatMessageCell existing = pendingPluginCells.get(i).cellRef.get();
                if (existing == null || existing == cell) {
                    pendingPluginCells.remove(i);
                }
            }
            pendingPluginCells.add(new PendingCell(new WeakReference<>(cell), messageObject));
            if (!pluginObserverRegistered) {
                pluginObserverRegistered = true;
                NotificationCenter.getGlobalInstance().addObserver(pluginObserver, NotificationCenter.pluginsUpdated);
                NotificationCenter.getGlobalInstance().addObserver(pluginObserver, NotificationCenter.pluginSettingsRegistered);
            }
        });
    }

    private static void flushPendingPluginCells() {
        if (pendingPluginCells.isEmpty()) {
            unregisterPluginObserver();
            return;
        }
        ArrayList<PendingCell> snapshot = new ArrayList<>(pendingPluginCells);
        pendingPluginCells.clear();
        boolean keepObserving = false;
        for (int i = 0; i < snapshot.size(); i++) {
            PendingCell entry = snapshot.get(i);
            ChatMessageCell target = entry.cellRef.get();
            if (target == null || target.getMessageObject() != entry.messageObject || !AndroidUtilities.isContextSafe(target.getContext())) {
                continue;
            }
            refreshCell(target, entry.messageObject);
            if (!PluginsController.getInstance().isInitialized()) {
                pendingPluginCells.add(entry);
                keepObserving = true;
            }
        }
        if (!keepObserving && pendingPluginCells.isEmpty()) {
            unregisterPluginObserver();
        }
    }

    private static void unregisterPluginObserver() {
        if (pluginObserverRegistered) {
            pluginObserverRegistered = false;
            NotificationCenter.getGlobalInstance().removeObserver(pluginObserver, NotificationCenter.pluginsUpdated);
            NotificationCenter.getGlobalInstance().removeObserver(pluginObserver, NotificationCenter.pluginSettingsRegistered);
        }
    }

    private static void refreshCell(@Nullable ChatMessageCell target, @Nullable MessageObject messageObject) {
        if (target == null || messageObject == null || target.getMessageObject() != messageObject || !AndroidUtilities.isContextSafe(target.getContext())) {
            return;
        }
        target.forceResetMessageObject();
        if (target.isAttachedToWindow()) {
            target.requestLayout();
            target.invalidate();
        }
    }

    @Nullable
    public static Drawable createIconDrawable(
            @Nullable ChatMessageCell cell,
            @DrawableRes int iconRes,
            boolean isOut,
            @Nullable Theme.ResourcesProvider resourcesProvider
    ) {
        Context context = cell != null ? cell.getContext() : null;
        if (context == null || iconRes == 0) {
            return null;
        }
        Drawable icon = ContextCompat.getDrawable(context, iconRes);
        if (icon == null) {
            return null;
        }
        return new SettingIconDrawable(cell, icon.mutate(), isOut, resourcesProvider);
    }

    private static Locale getAppLocale() {
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        return locale != null ? locale : Locale.getDefault();
    }

    private static PreviewData resolveSettingPreview(String siteName, String alias) {
        String buttonText = LocaleController.getString(R.string.OpenSetting).toUpperCase(getAppLocale());
        SettingsRegistry registry = SettingsRegistry.getInstance();
        if (!registry.isSearchIndexReady()) {
            return new PreviewData(
                    siteName,
                    alias,
                    LocaleController.getString(R.string.Preferences),
                    buttonText,
                    R.drawable.msg_settings,
                    0L,
                    true,
                    false
            );
        }

        SettingsRegistry.Entry entry = registry.getEntryByAlias(alias);
        if (entry == null) {
            return new PreviewData(
                    siteName,
                    alias,
                    LocaleController.getString(R.string.NoSuchSetting),
                    buttonText,
                    R.drawable.msg_help,
                    0L,
                    false,
                    false
            );
        }

        boolean hasTitle = !TextUtils.isEmpty(entry.title());
        boolean hasSubtext = !TextUtils.isEmpty(entry.subtext());
        String title = hasTitle ? entry.title() : (hasSubtext ? entry.subtext() : alias);
        CharSequence description = (hasTitle && hasSubtext)
                ? buildBreadcrumb(LocaleController.getString(R.string.Settings), entry.subtext(), entry.groupTitle())
                : LocaleController.getString(R.string.Preferences);
        int iconRes = entry.icon() != 0 && entry.icon() != R.drawable.extera_outline
                ? entry.icon()
                : R.drawable.msg_settings;
        return new PreviewData(siteName, title, description, buttonText, iconRes, 0L, false, false);
    }

    private static PreviewData resolvePluginPreview(String siteName, String pluginId, @Nullable String alias) {
        String pluginsLabel = LocaleController.getString(R.string.Plugins);
        String buttonText = LocaleController.getString(R.string.OpenPluginSettings).toUpperCase(getAppLocale());

        if (!PluginsController.isPluginEngineSupported()) {
            return new PreviewData(
                    pluginsLabel,
                    pluginId,
                    LocaleController.getString(R.string.PluginsLiteNotSupported).replace("exteraGram", "AyuGram"),
                    buttonText,
                    R.drawable.msg_plugins,
                    0L,
                    false,
                    false
            );
        }

        PluginsController controller = PluginsController.getInstance();
        boolean pluginsPending = ExteraConfig.getPluginsEngine() && !controller.isInitialized();
        Plugin plugin = controller.getPlugins().get(pluginId);
        if (plugin == null) {
            if (pluginsPending) {
                return new PreviewData(
                        pluginsLabel,
                        pluginId,
                        null,
                        buttonText,
                        R.drawable.msg_plugins,
                        0L,
                        false,
                        true
                );
            }
            String description = !ExteraConfig.getPluginsEngine()
                    ? LocaleController.getString(R.string.PluginEngineDisabled)
                    : LocaleController.getString(R.string.PluginNotInstalled);
            return new PreviewData(pluginsLabel, pluginId, description, buttonText, R.drawable.msg_plugins, 0L, false, false);
        }

        String pluginName = !TextUtils.isEmpty(plugin.getName()) ? plugin.getName() : pluginId;
        if (!TextUtils.isEmpty(alias)) {
            String settingTitle = controller.getPluginSettingTitle(pluginId, alias);
            String title = !TextUtils.isEmpty(settingTitle) ? settingTitle : alias;
            CharSequence description = buildBreadcrumb(pluginsLabel, pluginName);
            boolean needsRefresh = TextUtils.isEmpty(settingTitle) && pluginsPending;
            return new PreviewData(
                    siteName,
                    title,
                    description,
                    buttonText,
                    R.drawable.msg_plugins,
                    plugin.getEmojiId(),
                    false,
                    needsRefresh
            );
        }

        CharSequence description = !TextUtils.isEmpty(plugin.getDescription())
                ? formatPluginDescription(plugin.getDescription())
                : null;
        if (description == null) {
            description = buildBreadcrumb(LocaleController.getString(R.string.Settings), pluginsLabel);
        }
        return new PreviewData(pluginsLabel, pluginName, description, buttonText, R.drawable.msg_plugins, plugin.getEmojiId(), false, false);
    }

    private static CharSequence buildBreadcrumb(String... parts) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        String last = null;
        for (String part : parts) {
            if (TextUtils.isEmpty(part) || TextUtils.equals(last, part)) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" > ");
                ColoredImageSpan arrow = new ColoredImageSpan(R.drawable.settings_arrow, ColoredImageSpan.ALIGN_CENTER);
                arrow.translate(0, AndroidUtilities.dpf2(0.5f));
                if (LocaleController.isRTL) {
                    arrow.rotate = 180f;
                }
                sb.setSpan(arrow, sb.length() - 2, sb.length() - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            sb.append(part);
            last = part;
        }
        return sb;
    }

    @Nullable
    private static String formatPluginDescription(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        int paragraphEnd = text.indexOf("\n\n");
        if (paragraphEnd > 0) {
            text = text.substring(0, paragraphEnd).trim();
        }
        String formatted = LocaleUtils.fullyFormatText(text).toString().trim();
        return formatted.isEmpty() ? null : formatted;
    }

    @Nullable
    private static Uri extractUri(@Nullable MessageObject messageObject, @Nullable TLGen_WebPage webpage) {
        if (webpage == null || TextUtils.isEmpty(webpage.url) || !containsSettingsPrefix(webpage.url)) {
            return null;
        }

        Uri parsed = parseSettingsUri(webpage.url);
        if (parsed == null) {
            return null;
        }
        if (hasSettingsQuery(parsed)) {
            return parsed;
        }

        if (messageObject == null || messageObject.messageOwner == null || messageObject.messageOwner.entities == null) {
            return null;
        }

        String text = messageObject.messageOwner.message;
        List<TLRPC.MessageEntity> entities = messageObject.messageOwner.entities;
        for (int i = 0, size = entities.size(); i < size; i++) {
            TLRPC.MessageEntity entity = entities.get(i);
            String candidate = null;
            if (entity instanceof TLRPC.TL_messageEntityTextUrl) {
                candidate = entity.url;
            } else if (entity instanceof TLRPC.TL_messageEntityUrl && text != null) {
                int start = entity.offset;
                int end = start + entity.length;
                if (start >= 0 && end <= text.length() && start < end) {
                    candidate = text.substring(start, end);
                }
            }
            if (candidate != null && containsSettingsPrefix(candidate)) {
                Uri entityUri = parseSettingsUri(candidate);
                if (entityUri != null && hasSettingsQuery(entityUri) && isAyuSettingsUri(entityUri) == isAyuSettingsUri(parsed)) {
                    return entityUri;
                }
            }
        }
        return null;
    }

    @Nullable
    private static Uri parseSettingsUri(String rawUrl) {
        String url = rawUrl;
        if (!url.contains("://")) {
            url = "https://" + url;
        }
        Uri uri;
        try {
            uri = Uri.parse(url);
        } catch (Exception e) {
            return null;
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null) {
            return null;
        }
        if (!"tg".equalsIgnoreCase(scheme) && !isTelegramHost(host)) {
            return null;
        }
        return SettingsRegistry.deeplinkPrefix.equalsIgnoreCase(getUriPrefix(uri)) || isAyuSettingsUri(uri) ? uri : null;
    }

    @Nullable
    private static String getUriPrefix(Uri uri) {
        if ("tg".equalsIgnoreCase(uri.getScheme())) {
            return uri.getHost();
        }
        List<String> segments = uri.getPathSegments();
        return segments != null && !segments.isEmpty() ? segments.get(0) : null;
    }

    private static boolean isAyuSettingsUri(Uri uri) {
        return SettingsRegistry.deeplinkPrefixAyu.equalsIgnoreCase(getUriPrefix(uri));
    }

    private static boolean containsSettingsPrefix(String url) {
        return containsIgnoreCase(url, SettingsRegistry.deeplinkPrefix) || containsIgnoreCase(url, SettingsRegistry.deeplinkPrefixAyu);
    }

    private static boolean hasSettingsQuery(Uri uri) {
        return !TextUtils.isEmpty(uri.getQueryParameter(SettingsRegistry.deeplinkSettingQueryKey))
                || !TextUtils.isEmpty(uri.getQueryParameter(SettingsRegistry.deeplinkPluginIdQueryKey));
    }

    private static boolean isTelegramHost(String host) {
        return "t.me".equalsIgnoreCase(host)
                || "www.t.me".equalsIgnoreCase(host)
                || "telegram.me".equalsIgnoreCase(host)
                || "www.telegram.me".equalsIgnoreCase(host)
                || "telegram.dog".equalsIgnoreCase(host)
                || "www.telegram.dog".equalsIgnoreCase(host);
    }

    private static boolean containsIgnoreCase(String haystack, String needle) {
        int needleLen = needle.length();
        int max = haystack.length() - needleLen;
        for (int i = 0; i <= max; i++) {
            if (haystack.regionMatches(true, i, needle, 0, needleLen)) {
                return true;
            }
        }
        return false;
    }

    private static final class SettingIconDrawable extends Drawable {

        private final WeakReference<ChatMessageCell> cellRef;
        private final Drawable icon;
        private final boolean isOut;
        @Nullable
        private final Theme.ResourcesProvider resourcesProvider;
        private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF backgroundRect = new RectF();
        private final float cornerRadius = AndroidUtilities.dpf2(8);
        private final int intrinsicSize = AndroidUtilities.dp(45);
        private final int iconSize = AndroidUtilities.dp(24);
        private int alpha = 255;
        private int lastAccentColor;
        private int lastBubbleColor;
        private int lastAlpha = -1;
        private boolean hasCachedColors;
        private PorterDuffColorFilter cachedIconFilter;
        @Nullable
        private ColorFilter externalColorFilter;

        SettingIconDrawable(
                ChatMessageCell cell,
                Drawable icon,
                boolean isOut,
                @Nullable Theme.ResourcesProvider resourcesProvider
        ) {
            this.cellRef = new WeakReference<>(cell);
            this.icon = icon;
            this.isOut = isOut;
            this.resourcesProvider = resourcesProvider;
        }

        private void syncColors() {
            int accentColor = 0;
            if (!isOut) {
                ChatMessageCell cell = cellRef.get();
                if (cell != null && cell.linkLine != null) {
                    accentColor = cell.linkLine.getColor();
                }
            }
            if (accentColor == 0) {
                accentColor = Theme.getColor(
                        isOut ? Theme.key_chat_outPreviewLine : Theme.key_chat_inPreviewLine,
                        resourcesProvider
                );
            }
            int bubbleColor = ColorUtils.setAlphaComponent(
                    Theme.getColor(isOut ? Theme.key_chat_outBubble : Theme.key_chat_inBubble, resourcesProvider),
                    255
            );
            if (hasCachedColors && accentColor == lastAccentColor && bubbleColor == lastBubbleColor && alpha == lastAlpha) {
                return;
            }
            boolean accentChanged = !hasCachedColors || accentColor != lastAccentColor;
            lastAccentColor = accentColor;
            lastBubbleColor = bubbleColor;
            lastAlpha = alpha;
            hasCachedColors = true;

            int backgroundColor = Theme.blendOver(bubbleColor, Theme.multAlpha(accentColor, 0.22f));
            backgroundPaint.setColor(ColorUtils.setAlphaComponent(backgroundColor, alpha));
            if (accentChanged) {
                cachedIconFilter = new PorterDuffColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
            }
            icon.setColorFilter(externalColorFilter != null ? externalColorFilter : cachedIconFilter);
            icon.setAlpha(alpha);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            syncColors();
            Rect bounds = getBounds();
            backgroundRect.set(bounds);
            canvas.drawRoundRect(backgroundRect, cornerRadius, cornerRadius, backgroundPaint);

            int cx = bounds.centerX();
            int cy = bounds.centerY();
            int half = Math.min(iconSize, Math.min(bounds.width(), bounds.height())) / 2;
            icon.setBounds(cx - half, cy - half, cx + half, cy + half);
            icon.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            externalColorFilter = colorFilter;
            backgroundPaint.setColorFilter(colorFilter);
            icon.setColorFilter(colorFilter != null ? colorFilter : cachedIconFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return intrinsicSize;
        }

        @Override
        public int getIntrinsicHeight() {
            return intrinsicSize;
        }
    }
}
