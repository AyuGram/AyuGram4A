/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.chats.components;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.ServiceBackground;
import org.telegram.ui.ActionBar.ServiceType;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;

import java.util.HashMap;
import java.util.Map;

@SuppressLint("ViewConstructor")
public class BubblePreviewMessageCell extends ChatMessageCell {

    static final Theme.ResourcesProvider BUBBLE_FLAG_PROVIDER = new Theme.ResourcesProvider() {
        @Override
        public int getColor(int key) {
            return Theme.getColor(key);
        }

        @Override
        public boolean isCompactMode() {
            return false;
        }
    };

    public BubblePreviewMessageCell(Context context, int currentAccount, BubbleResourcesProvider resourcesProvider) {
        super(context, currentAccount, false, null, resourcesProvider);
    }

    public static MessageObject createMessageObject(int account, TLRPC.Message message) {
        MessageObject object = new MessageObject(account, message, true, false);
        object.forceBubbles = true;
        object.resetLayout();
        return object;
    }

    @Override
    public void setMessageObject(MessageObject messageObject, MessageObject.GroupedMessages groupedMessages, boolean bottomNear, boolean topNear, boolean firstInChat, boolean lastInChatList) {
        if (messageObject != null && !messageObject.forceBubbles) {
            messageObject.forceBubbles = true;
            messageObject.resetLayout();
        }
        super.setMessageObject(messageObject, groupedMessages, bottomNear, topNear, firstInChat, lastInChatList);
    }

    public static final class BubbleResourcesProvider implements Theme.ResourcesProvider {

        private final Context context;
        @Nullable
        private final Theme.ResourcesProvider base;
        private final boolean useMonetBackground;
        private final HashMap<String, Drawable> drawables = new HashMap<>();
        private final HashMap<String, Paint> paints = new HashMap<>();
        private final ServiceBackground serviceBackground = new ServiceBackground();

        private boolean initialized;
        private boolean building;
        private boolean serviceReady;
        private boolean whiteServiceIcons;
        private int serviceColor;
        private int serviceSelectedColor;
        private boolean lastDark;
        private boolean lastMonet;
        private Theme.ThemeInfo lastTheme;
        private int lastAccentId = -1;
        private Drawable lastWallpaper;
        private Drawable lastMsgInDrawable;

        public BubbleResourcesProvider(Context context, @Nullable Theme.ResourcesProvider base, boolean useMonetBackground) {
            this.context = context;
            this.base = base;
            this.useMonetBackground = useMonetBackground;
        }

        public void invalidate() {
            initialized = false;
        }

        private void clear() {
            drawables.clear();
            paints.clear();
            initialized = false;
            serviceReady = false;
        }

        private boolean isStale() {
            Theme.ThemeInfo activeTheme = Theme.getActiveTheme();
            int accentId = activeTheme != null ? activeTheme.currentAccentId : -1;
            return lastDark != isDark()
                    || lastMonet != isMonet()
                    || lastTheme != activeTheme
                    || lastAccentId != accentId
                    || lastWallpaper != Theme.getCachedWallpaperNonBlocking()
                    || lastMsgInDrawable != Theme.chat_msgInDrawable;
        }

        private void ensureResources() {
            if (!SharedConfig.compactMode || building) {
                return;
            }
            if (initialized && !isStale()) {
                return;
            }
            building = true;
            serviceReady = false;
            try {
                lastTheme = Theme.getActiveTheme();
                lastAccentId = lastTheme != null ? lastTheme.currentAccentId : -1;
                lastDark = isDark();
                lastMonet = isMonet();
                lastWallpaper = Theme.getCachedWallpaperNonBlocking();
                lastMsgInDrawable = Theme.chat_msgInDrawable;

                if (Theme.getThemeDrawablesMap().isEmpty()) {
                    Theme.createChatResources(context, false);
                    lastMsgInDrawable = Theme.chat_msgInDrawable;
                }

                if (useMonetBackground && lastMonet) {
                    int[] colors = AndroidUtilities.calcDrawableColor(new ColorDrawable(getRawBubbleColor(Theme.key_windowBackgroundGray)));
                    serviceColor = colors[0];
                    serviceSelectedColor = colors[1];
                    whiteServiceIcons = false;
                } else if (lastWallpaper != null) {
                    whiteServiceIcons = lastWallpaper instanceof MotionBackgroundDrawable || lastWallpaper instanceof BitmapDrawable;
                    if (Theme.serviceMessageColorBackup != 0) {
                        serviceColor = Theme.serviceMessageColorBackup;
                        serviceSelectedColor = Theme.serviceSelectedMessageColorBackup;
                    } else {
                        int[] colors = AndroidUtilities.calcDrawableColor(lastWallpaper);
                        serviceColor = colors[0];
                        serviceSelectedColor = colors[1];
                    }
                } else {
                    whiteServiceIcons = false;
                    serviceColor = Theme.serviceMessageColorBackup != 0 ? Theme.serviceMessageColorBackup : getRawBubbleColor(Theme.key_chat_serviceBackground);
                    serviceSelectedColor = Theme.serviceSelectedMessageColorBackup != 0 ? Theme.serviceSelectedMessageColorBackup : getRawBubbleColor(Theme.key_chat_serviceBackgroundSelected);
                }
                serviceReady = true;

                initDrawables();
                initPaints();
                serviceBackground.setColor(ServiceType.ACTION, serviceColor);
                serviceBackground.setColor(ServiceType.ACTION_SELECTED, serviceSelectedColor);
                serviceBackground.setColor(ServiceType.MESSAGE_SELECTED, Theme.getColor(Theme.key_chat_selectedBackground, this));
                initialized = true;
            } finally {
                building = false;
            }
        }

        private int getRawBubbleColor(int key) {
            SharedConfig.pushBubbles();
            try {
                return base != null ? base.getColor(key) : Theme.getColor(key);
            } finally {
                SharedConfig.popBubbles();
            }
        }

        private void initDrawables() {
            drawables.clear();
            for (Map.Entry<String, Drawable> entry : Theme.getThemeDrawablesMap().entrySet()) {
                Drawable drawable;
                switch (entry.getKey()) {
                    case Theme.key_drawable_msgIn:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, false, false, this);
                        break;
                    case Theme.key_drawable_msgInSelected:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, false, true, this);
                        break;
                    case Theme.key_drawable_msgInMedia:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, false, false, this);
                        break;
                    case Theme.key_drawable_msgInMediaSelected:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, false, true, this);
                        break;
                    case Theme.key_drawable_msgOut:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, true, false, this);
                        break;
                    case Theme.key_drawable_msgOutSelected:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, true, true, this);
                        break;
                    case Theme.key_drawable_msgOutMedia:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, true, false, this);
                        break;
                    case Theme.key_drawable_msgOutMediaSelected:
                        drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, true, true, this);
                        break;
                    default:
                        Drawable.ConstantState state = entry.getValue() != null ? entry.getValue().getConstantState() : null;
                        drawable = state != null ? state.newDrawable().mutate() : null;
                        if (drawable != null) {
                            if (whiteServiceIcons && isServiceDrawable(entry.getKey())) {
                                Theme.setDrawableColor(drawable, 0xffffffff);
                            } else {
                                int colorKey = Theme.getThemeDrawableColorKey(entry.getKey());
                                if (colorKey >= 0) {
                                    Theme.setDrawableColor(drawable, Theme.getColor(colorKey, this));
                                }
                            }
                        }
                }
                if (drawable != null) {
                    drawables.put(entry.getKey(), drawable);
                }
            }
        }

        private void initPaints() {
            paints.clear();
            for (Map.Entry<String, Paint> entry : Theme.getThemePaintsMap().entrySet()) {
                Paint oldPaint = entry.getValue();
                Paint newPaint;
                if (oldPaint instanceof TextPaint) {
                    newPaint = new TextPaint();
                    newPaint.setTextSize(oldPaint.getTextSize());
                    newPaint.setTypeface(oldPaint.getTypeface());
                } else {
                    newPaint = new Paint();
                }
                if ((oldPaint.getFlags() & Paint.ANTI_ALIAS_FLAG) != 0) {
                    newPaint.setFlags(Paint.ANTI_ALIAS_FLAG);
                }
                if (whiteServiceIcons && isServicePaint(entry.getKey())) {
                    newPaint.setColor(0xffffffff);
                } else {
                    int colorKey = Theme.getThemePaintColorKey(entry.getKey());
                    if (colorKey >= 0) {
                        newPaint.setColor(Theme.getColor(colorKey, this));
                    }
                }
                paints.put(entry.getKey(), newPaint);
            }
        }

        @Override
        public int getColor(int key) {
            if (!SharedConfig.compactMode) {
                return base != null ? base.getColor(key) : Theme.getColor(key);
            }
            if (!building) {
                ensureResources();
            }
            if (serviceReady) {
                if (key == Theme.key_chat_serviceBackground) {
                    return serviceColor;
                }
                if (key == Theme.key_chat_serviceBackgroundSelected) {
                    return serviceSelectedColor;
                }
                if (whiteServiceIcons && isServiceTextKey(key)) {
                    return 0xffffffff;
                }
            }
            return getRawBubbleColor(key);
        }

        @Override
        public int getCurrentColor(int key) {
            return base != null ? base.getCurrentColor(key) : Theme.getCurrentColor(key);
        }

        @Override
        public Drawable getDrawable(String drawableKey) {
            if (!SharedConfig.compactMode) {
                if (initialized) {
                    clear();
                }
                return base != null ? base.getDrawable(drawableKey) : null;
            }
            ensureResources();
            return drawables.get(drawableKey);
        }

        @Override
        public Paint getPaint(String paintKey) {
            if (!SharedConfig.compactMode) {
                if (initialized) {
                    clear();
                }
                return base != null ? base.getPaint(paintKey) : Theme.getThemePaint(paintKey);
            }
            ensureResources();
            ServiceType serviceType = Theme.getServiceType(paintKey);
            if (serviceType != null) {
                return serviceBackground.getKeyPaint(serviceType);
            }
            return paints.get(paintKey);
        }

        @Override
        public ServiceBackground getServiceBackground() {
            if (!SharedConfig.compactMode) {
                if (initialized) {
                    clear();
                }
                return base != null ? base.getServiceBackground() : Theme.getServiceBackground();
            }
            ensureResources();
            return serviceBackground;
        }

        @Override
        public boolean hasGradientService() {
            if (SharedConfig.compactMode) {
                return false;
            }
            return base != null ? base.hasGradientService() : Theme.hasGradientService();
        }

        @Override
        public boolean isDark() {
            return base != null ? base.isDark() : Theme.isCurrentThemeDark();
        }

        @Override
        public boolean isMonet() {
            return base != null ? base.isMonet() : Theme.isCurrentThemeMonet();
        }

        @Override
        public ColorFilter getAnimatedEmojiColorFilter() {
            return base != null ? base.getAnimatedEmojiColorFilter() : Theme.chat_animatedEmojiTextColorFilter;
        }

        @Override
        public boolean isCompactMode() {
            return false;
        }

        private static boolean isServiceTextKey(int key) {
            return key == Theme.key_chat_serviceText
                    || key == Theme.key_chat_serviceLink
                    || key == Theme.key_chat_serviceIcon
                    || key == Theme.key_chat_stickerNameText
                    || key == Theme.key_chat_stickerViaBotNameText
                    || key == Theme.key_chat_stickerReplyLine
                    || key == Theme.key_chat_stickerReplyNameText
                    || key == Theme.key_chat_stickerReplyMessageText;
        }

        private static boolean isServiceDrawable(String key) {
            return switch (key) {
                case Theme.key_drawable_msgStickerCheck,
                     Theme.key_drawable_msgStickerClock,
                     Theme.key_drawable_msgStickerHalfCheck,
                     Theme.key_drawable_msgStickerPinned,
                     Theme.key_drawable_msgStickerReplies,
                     Theme.key_drawable_msgStickerViews,
                     Theme.key_drawable_botInline,
                     Theme.key_drawable_botLink,
                     Theme.key_drawable_botLock,
                     Theme.key_drawable_botInvite,
                     Theme.key_drawable_commentSticker,
                     Theme.key_drawable_goIcon,
                     Theme.key_drawable_replyIcon,
                     Theme.key_drawable_shareIcon -> true;
                default -> false;
            };
        }

        private static boolean isServicePaint(String key) {
            return Theme.key_paint_chatActionText.equals(key) || Theme.key_paint_chatBotButton.equals(key);
        }
    }
}
