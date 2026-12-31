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

package com.radolyn.ayugram.ui;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.MessageObject.TYPE_DATE;
import static org.telegram.ui.AvatarPreviewer.MenuItem.OPEN_PROFILE;
import static org.telegram.ui.AvatarPreviewer.MenuItem.SEND_MESSAGE;
import static org.telegram.ui.ChatActivity.PROGRESS_LINK;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.LayoutTransition;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.DatePickerDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.URLSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.collection.LongSparseArray;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.components.MessageDetailsPopupWrapper;
import com.exteragram.messenger.utils.chats.ForwardContext;
import com.exteragram.messenger.utils.chats.ChatUtils;
import com.exteragram.messenger.utils.chats.GlassMenuHelper;
import com.exteragram.messenger.utils.system.VibratorUtils;
import com.exteragram.messenger.utils.ui.ChatHeaderUiHelper;
import org.telegram.ui.AspectRatioFrameLayout;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.entities.AyuMessageBase;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.utils.AyuHistoryHook;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ChatMessageSharedResources;
import org.telegram.messenger.ChatObject;
import org.telegram.utils.code.highlight.CodeHighlighting;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.utils.tlutils.TLKeyboardHelper;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.ServiceFill;
import org.telegram.ui.ActionBar.ServiceType;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ArticleViewer;
import org.telegram.ui.AvatarPreviewer;
import org.telegram.ui.Cells.ChatActionCell;
import org.telegram.ui.Cells.ChatLoadingCell;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.ChatUnreadCell;
import org.telegram.ui.Cells.Messages.ChatItemType;
import org.telegram.ui.Cells.TextSelectionHelper;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.ChatScrimPopupContainerLayout;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EmbedBottomSheet;
import org.telegram.ui.Components.EmojiPacksAlert;
import org.telegram.ui.Components.ForegroundColorSpanThemable;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MessageBackgroundDrawable;
import org.telegram.ui.Components.MessageContainsEmojiButton;
import org.telegram.ui.Components.PhonebookShareAlert;
import org.telegram.ui.Components.RadialProgressView;
import org.telegram.ui.Components.RecyclerAnimationScrollHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.ScrimOptions;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.Components.StickersAlert;
import org.telegram.ui.Components.URLSpanMono;
import org.telegram.ui.Components.URLSpanNoUnderline;
import org.telegram.ui.Components.URLSpanReplacement;
import org.telegram.ui.Components.URLSpanUserMention;
import org.telegram.ui.Components.UndoView;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.DownscaleScrollableNoiseSuppressor;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.positions.GlassPositionsArray;
import org.telegram.utils.glass.positions.GlassPositionsMerger;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.utils.glass.source.GlassSourceWrapped;
import org.telegram.ui.Components.blur3.utils.Blur3Utils;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.Components.chat.WallpaperBitmapProvider;
import org.telegram.ui.Components.chat.buttons.ChatActivityBlurredRoundPageDownButton;
import org.telegram.ui.Components.chat.layouts.ChatActivityFadeView;
import org.telegram.ui.Components.chat.layouts.ChatActivitySideControlsButtonsLayout;
import org.telegram.ui.Components.inset.WindowInsetsStateHolder;
import org.telegram.ui.Components.voip.VoIPHelper;
import org.telegram.ui.ContactAddActivity;
import org.telegram.ui.CountrySelectActivity;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LanguageSelectActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LocationActivity;
import org.telegram.ui.NewContactBottomSheet;
import org.telegram.ui.PhotoViewer;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.ThemePreviewActivity;
import org.telegram.ui.TopicsFragment;
import org.telegram.ui.recyclerview.ChatListItemAnimator;
import org.telegram.ui.recyclerview.LinearSmoothScrollerCustom;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import me.vkryl.core.BitwiseUtils;
import me.vkryl.core.reference.ReferenceList;

public class AyuMessageHistory extends BaseFragment implements NotificationCenter.NotificationCenterDelegate, DialogsActivity.DialogsActivityDelegate, ForwardContext {

    private final static int MODE_EDITS = 1;
    private final static int MODE_DELETED = 2;
    private final static int MODE_FEED = 3;

    private final static int FEED_PAGE_SIZE = 25;

    private final GlassSourceWrapped navbarContentSourceWallpaper;
    private final BlurredBackgroundDrawableViewFactory navbarContentDrawableFactory;

    private final GlassSourceRenderNode glassBackgroundSourceRenderNode;
    private final GlassSourceRenderNode glassBackgroundSourceFrostedRenderNode;

    private final BlurredBackgroundDrawableViewFactory glassBackgroundDrawableFactory;
    private final BlurredBackgroundDrawableViewFactory glassBackgroundDrawableFactoryFrosted;

    private final GlassSourceBitmap scrimBlur3SourceBitmap = new GlassSourceBitmap();
    private final BlurredBackgroundDrawableViewFactory scrimBlur3Factory = new BlurredBackgroundDrawableViewFactory(scrimBlur3SourceBitmap);

    private final ReferenceList<View> glassAttachedViews = new ReferenceList<>();
    private final DownscaleScrollableNoiseSuppressor scrollableViewNoiseSuppressor;
    private final int recommendedAdditionalSizeY;

    private ChatActivityFadeView chatActivityFadeView;

    private final static int OPTION_COPY = 3;
    private final static int OPTION_SAVE_TO_GALLERY = 4;
    private final static int OPTION_APPLY_FILE = 5;
    private final static int OPTION_SHARE = 6;
    private final static int OPTION_SAVE_TO_GALLERY2 = 7;
    private final static int OPTION_SAVE_STICKER = 9;
    private final static int OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC = 10;
    private final static int OPTION_SAVE_TO_GIFS = 11;
    private final static int OPTION_ADD_CONTACT = 15;
    private final static int OPTION_COPY_PHONE = 16;
    private final static int OPTION_CALL = 17;
    private final static int OPTION_SHOW_IN_CHAT = 18;
    private final static int OPTION_DELETE = 19;
    private final static int OPTION_REPLY = 20;
    private final static int OPTION_FORWARD = 21;
    private final static int OPTION_DETAILS = 204;
    private final MessageObject currentMessageObject;
    private final Long topicId;
    private final ArrayList<ChatMessageCell> chatMessageCellsCache = new ArrayList<>();
    private final AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker(new int[]{
            NotificationCenter.chatInfoDidLoad,
            NotificationCenter.dialogsNeedReload,
            NotificationCenter.closeChats,
            NotificationCenter.messagesDidLoad,
            NotificationCenter.botKeyboardDidLoad
    });
    private final LongSparseArray<MessageObject> messagesDict = new LongSparseArray<>();
    private final HashMap<String, ArrayList<MessageObject>> messagesByDays = new HashMap<>();
    public ChatMessageSharedResources sharedResources;
    protected TLGen_Chat currentChat;
    protected TLGen_User currentUser;
    protected TLRPC.EncryptedChat currentEncryptedChat;
    protected ArrayList<MessageObject> messages = new ArrayList<>();
    private final LongSparseArray<MessageObject> selectedMessages = new LongSparseArray<>();
    private final IdentityHashMap<MessageObject, Long> messageHistoryKeys = new IdentityHashMap<>();
    private final ArrayList<MessageObject> forwardingMessages = new ArrayList<>();
    private final ArrayList<View> actionModeViews = new ArrayList<>();
    private final ForwardContext.ForwardParams forwardParams = new ForwardContext.ForwardParams();
    private ChatActivitySideControlsButtonsLayout searchButtonLayout;
    private boolean pagedownHidden;
    private int pagedownScrollAccumulator;
    private FrameLayout progressView;
    private View progressView2;
    private RadialProgressView progressBar;
    private AnimatedTextView selectedMessagesCountTextView;
    private ChatListRecyclerView chatListView;
    private final PhotoViewer.PhotoViewerProvider provider = new PhotoViewer.EmptyPhotoViewerProvider() {

        @Override
        public PhotoViewer.PlaceProviderObject getPlaceForPhoto(MessageObject messageObject, TLRPC.FileLocation fileLocation, int index, boolean needPreview, boolean closing) {
            int count = chatListView.getChildCount();

            for (int a = 0; a < count; a++) {
                ImageReceiver imageReceiver = null;
                View view = chatListView.getChildAt(a);
                if (view instanceof ChatMessageCell cell) {
                    if (messageObject != null) {
                        MessageObject message = cell.getMessageObject();
                        if (message != null && message.getId() == messageObject.getId() && message.getDialogId() == messageObject.getDialogId()) {
                            imageReceiver = cell.getPhotoImage();
                        }
                    }
                } else if (view instanceof ChatActionCell cell) {
                    MessageObject message = cell.getMessageObject();
                    if (message != null) {
                        if (messageObject != null) {
                            if (message.getId() == messageObject.getId()) {
                                imageReceiver = cell.getPhotoImage();
                            }
                        } else if (fileLocation != null && message.photoThumbs != null) {
                            for (int b = 0; b < message.photoThumbs.size(); b++) {
                                TLRPC.PhotoSize photoSize = message.photoThumbs.get(b);
                                if (photoSize.location.volume_id == fileLocation.volume_id && photoSize.location.local_id == fileLocation.local_id) {
                                    imageReceiver = cell.getPhotoImage();
                                    break;
                                }
                            }
                        }
                    }
                }

                if (imageReceiver != null) {
                    int[] coords = new int[2];
                    view.getLocationInWindow(coords);
                    PhotoViewer.PlaceProviderObject object = new PhotoViewer.PlaceProviderObject();
                    object.viewX = coords[0];
                    object.viewY = coords[1];
                    object.parentView = chatListView;
                    object.imageReceiver = imageReceiver;
                    object.thumb = imageReceiver.getBitmapSafe();
                    object.radius = imageReceiver.getRoundRadius(true);
                    object.isEvent = true;
                    return object;
                }
            }
            return null;
        }
    };

    private boolean openArticlePhoto(ChatMessageCell messageCell, TL_iv.PageBlock targetBlock) {
        if (messageCell == null || targetBlock == null || getParentActivity() == null) {
            return false;
        }
        MessageObject messageObject = messageCell.getMessageObject();
        if (messageObject == null || messageObject.messageOwner == null || messageObject.richLayout == null) {
            return false;
        }
        final TLGen_RichMessage richMessage = messageObject.messageOwner.rich_message;
        if (richMessage == null) {
            return false;
        }

        final ArrayList<TL_iv.PageBlock> pageBlocks = new ArrayList<>();
        messageObject.richLayout.collectMediaBlocks(pageBlocks);
        final int index = pageBlocks.indexOf(targetBlock);
        if (index < 0) {
            return false;
        }

        PhotoViewer photoViewer = PhotoViewer.getInstance();
        photoViewer.setParentActivity(this);
        return photoViewer.openPhoto(index,
                new ChatActivity.ChatArticlePageBlocksAdapter(richMessage, pageBlocks, messageObject),
                new ChatArticlePhotoViewerProvider(pageBlocks));
    }

    private class ChatArticlePhotoViewerProvider extends PhotoViewer.EmptyPhotoViewerProvider {
        private final List<TL_iv.PageBlock> blocks;
        private final int[] tempCoords = new int[2];

        ChatArticlePhotoViewerProvider(List<TL_iv.PageBlock> blocks) {
            this.blocks = blocks;
        }

        @Override
        public PhotoViewer.PlaceProviderObject getPlaceForPhoto(MessageObject messageObject, TLRPC.FileLocation fileLocation, int index, boolean needPreview, boolean closing) {
            if (chatListView == null || index < 0 || index >= blocks.size()) {
                return null;
            }
            final TL_iv.PageBlock targetBlock = blocks.get(index);
            for (int a = 0, count = chatListView.getChildCount(); a < count; a++) {
                View view = chatListView.getChildAt(a);
                ImageReceiver imageReceiver = null;
                if (view instanceof ChatMessageCell cell) {
                    final MessageObject mo = cell.getMessageObject();
                    if (mo != null && mo.richLayout != null) {
                        final int[] off = new int[2];
                        imageReceiver = mo.richLayout.findMediaImageReceiver(targetBlock, off);
                        if (imageReceiver != null) {
                            view.getLocationInWindow(tempCoords);
                            tempCoords[0] += cell.getTextX() + off[0];
                            tempCoords[1] += cell.getTextY() + off[1];
                        }
                    }
                }
                if (imageReceiver == null) {
                    continue;
                }
                PhotoViewer.PlaceProviderObject object = new PhotoViewer.PlaceProviderObject();
                object.viewX = tempCoords[0];
                object.viewY = tempCoords[1];
                object.parentView = chatListView;
                object.imageReceiver = imageReceiver;
                object.thumb = imageReceiver.getBitmapSafe();
                object.radius = imageReceiver.getRoundRadius(true);
                object.isEvent = true;
                return object;
            }
            return null;
        }
    }

    private UndoView undoView;
    private LinearLayoutManager chatLayoutManager;
    private RecyclerAnimationScrollHelper chatScrollHelper;
    private int highlightMessageId = Integer.MAX_VALUE;
    private boolean scrollingToHighlight;
    private ChatActivityAdapter chatAdapter;
    private FrameLayout emptyViewContainer;
    private ChatAvatarContainer avatarContainer;
    private TextView emptyView;
    private ChatActionCell floatingDateView;
    private long minEventId;
    private int minRevisionDate;
    private long minRevisionFakeId;
    private FeedCursor feedCursor = FeedCursor.START;
    private final Runnable onRepliesLoaded = () -> {
        saveScrollPosition(false);
        chatAdapter.notifyDataSetChanged();
    };
    private boolean currentFloatingDateOnScreen;
    private boolean currentFloatingTopIsNotMessage;
    private AnimatorSet floatingDateAnimation;
    private boolean scrollingFloatingDate;
    private boolean checkTextureViewPosition;
    private ChatActivityFragmentView contentView;
    private MessageObject selectedObject;
    private FrameLayout roundVideoContainer;
    private AspectRatioFrameLayout aspectRatioFrameLayout;
    private TextureView videoTextureView;
    private int scrollToPositionOnRecreate = -1;
    private int scrollToOffsetOnRecreate = 0;
    private boolean paused = true;
    private boolean wasPaused = false;
    private boolean searchWas;
    private String searchQuery = "";
    private long searchSenderId; // 0 = all
    private boolean selectingSender;
    private AyuSendersListView sendersListView;
    private FrameLayout searchSenderLayout;
    private ChatActivityBlurredRoundPageDownButton searchSenderButton;
    private boolean endReached;
    private boolean loading;
    private boolean pendingReset;
    private ActionBarMenuItem searchItem;
    private ChatListItemAnimator chatListItemAnimator;
    private ActionBarPopupWindow scrimPopupWindow;
    private Paint scrimPaint;
    private Paint rowHighlightPaint;
    private ServiceFill rowSelectionFill;
    private ColorDrawable plainBackground;
    // ColorDrawable.getColor() includes the alpha of a running crossfade
    private int plainBackgroundColor;
    private static final float SCRIM_ALPHA = 0.2f;
    private float scrimPaintAlpha = 0f;
    private AnimatorSet scrimAnimatorSet;
    private View scrimView;
    private AyuMessageHistoryTextSelectionHelper textSelectionHelper;
    private final int mode;
    private final ChatActivity.ThemeDelegate theme;
    private boolean selectionMode;

    private final WindowInsetsStateHolder windowInsetsStateHolder = new WindowInsetsStateHolder(this::checkInsets);

    private ChatActivity chatActivity;

    private class AyuMessageHistoryTextSelectionHelper extends TextSelectionHelper.ChatListTextSelectionHelper {
        @Override
        public int getParentTopPadding() {
            return chatListView == null ? 0 : chatListView.getPaddingTop();
        }

        @Override
        public int getParentBottomPadding() {
            return chatListView == null ? 0 : chatListView.getPaddingBottom();
        }

        @Override
        protected int getThemedColor(int key) {
            return AyuMessageHistory.this.getThemedColor(key);
        }

        @Override
        protected Theme.ResourcesProvider getResourcesProvider() {
            return theme;
        }

        @Override
        protected boolean canShowQuote() {
            return false;
        }
    }

    {
        glassEngine.setGlassInvalidationListener(this::invalidateMergedVisibleBlurredPositionsAndSourcesImpl);
        glassEngine.setPositionsMerger(new GlassPositionsMerger(GlassPositionsMerger.Distance.INFINITE, GlassPositionsMerger.Distance.dp(48)));

        navbarContentSourceWallpaper = new GlassSourceWrapped();
        navbarContentDrawableFactory = new BlurredBackgroundDrawableViewFactory(navbarContentSourceWallpaper);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SharedConfig.chatBlurEnabled()) {
            scrollableViewNoiseSuppressor = new DownscaleScrollableNoiseSuppressor();
            glassEngine.addNoiseSuppressor(scrollableViewNoiseSuppressor);

            glassBackgroundSourceFrostedRenderNode = new GlassSourceRenderNode(navbarContentSourceWallpaper);
            glassBackgroundSourceFrostedRenderNode.setScrollableNoiseSuppressor(scrollableViewNoiseSuppressor, DownscaleScrollableNoiseSuppressor.DRAW_FROSTED_GLASS);
            glassBackgroundSourceFrostedRenderNode.setUnderSource(navbarContentSourceWallpaper);

            glassBackgroundDrawableFactoryFrosted = new BlurredBackgroundDrawableViewFactory(glassBackgroundSourceFrostedRenderNode);
            glassBackgroundDrawableFactoryFrosted.setLiquidGlassEffectAllowed(LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS));

            if (LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS)) {
                glassBackgroundSourceRenderNode = new GlassSourceRenderNode(navbarContentSourceWallpaper);
                glassBackgroundSourceRenderNode.setScrollableNoiseSuppressor(scrollableViewNoiseSuppressor, DownscaleScrollableNoiseSuppressor.DRAW_GLASS);
                glassBackgroundSourceRenderNode.setUnderSource(navbarContentSourceWallpaper);
                glassBackgroundDrawableFactory = new BlurredBackgroundDrawableViewFactory(glassBackgroundSourceRenderNode);
                glassBackgroundDrawableFactory.setLiquidGlassEffectAllowed(LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS));
                recommendedAdditionalSizeY = 0;
            } else {
                glassBackgroundSourceRenderNode = null;
                glassBackgroundDrawableFactory = glassBackgroundDrawableFactoryFrosted;
                recommendedAdditionalSizeY = AndroidUtilities.dp(48);
            }
        } else {
            scrollableViewNoiseSuppressor = null;
            recommendedAdditionalSizeY = 0;

            glassBackgroundSourceRenderNode = null;
            glassBackgroundSourceFrostedRenderNode = null;

            glassBackgroundDrawableFactory = new BlurredBackgroundDrawableViewFactory(navbarContentSourceWallpaper);
            glassBackgroundDrawableFactoryFrosted = new BlurredBackgroundDrawableViewFactory(navbarContentSourceWallpaper);
        }
        navbarContentDrawableFactory.setGlassEngine(glassEngine);
        glassBackgroundDrawableFactory.setGlassEngine(glassEngine);
        glassBackgroundDrawableFactoryFrosted.setGlassEngine(glassEngine);
        scrimBlur3Factory.setGlassEngine(glassEngine);
        navbarContentDrawableFactory.setLinkedViewsRef(glassAttachedViews);
        glassBackgroundDrawableFactory.setLinkedViewsRef(glassAttachedViews);
        glassBackgroundDrawableFactoryFrosted.setLinkedViewsRef(glassAttachedViews);
        scrimBlur3Factory.setLinkedViewsRef(new ReferenceList<>());
    }

    public AyuMessageHistory(ChatActivity chatActivity, TLGen_Chat chat, TLGen_User user, MessageObject messageObject, ChatActivity.ThemeDelegate resourcesProvider) {
        this.chatActivity = chatActivity;
        currentChat = chat;
        currentUser = user;
        currentMessageObject = messageObject;
        topicId = null;
        mode = MODE_EDITS;
        theme = resourcesProvider;
    }

    public AyuMessageHistory(ChatActivity chatActivity, TLGen_Chat chat, TLGen_User user, TLRPC.EncryptedChat encryptedChat, long topic, ChatActivity.ThemeDelegate resourcesProvider) {
        this.chatActivity = chatActivity;
        currentChat = chat;
        currentUser = user;
        currentEncryptedChat = encryptedChat;
        currentMessageObject = null;
        topicId = topic;
        mode = MODE_DELETED;
        theme = resourcesProvider;
    }

    public AyuMessageHistory() {
        currentMessageObject = null;
        topicId = null;
        mode = MODE_FEED;
        theme = null;
    }

    private long getDialogId() {
        if (mode == MODE_EDITS) {
            return currentMessageObject.messageOwner.dialog_id;
        } else if (mode == MODE_DELETED) {
            if (currentEncryptedChat != null) {
                return DialogObject.makeEncryptedDialogId(currentEncryptedChat.id);
            }

            return currentChat != null ? -currentChat.id : currentUser.id;
        } else if (mode == MODE_FEED) {
            return 0;
        }

        throw new IllegalStateException("Unknown mode");
    }

    private long getDialogId(MessageObject message) {
        return mode == MODE_FEED ? message.getDialogId() : getDialogId();
    }

    private TLGen_Chat getChat(MessageObject message) {
        return mode == MODE_FEED && getDialogObject(message.getDialogId()) instanceof TLGen_Chat chat ? chat : currentChat;
    }

    private TLGen_User getUser(MessageObject message) {
        return mode == MODE_FEED && getDialogObject(message.getDialogId()) instanceof TLGen_User user ? user : currentUser;
    }

    private boolean isSameDialog(MessageObject message, MessageObject other) {
        return mode != MODE_FEED || message.getDialogId() == other.getDialogId();
    }

    private TLObject getDialogObject(long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)) {
            var encryptedChat = getMessagesController().getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            return encryptedChat == null ? null : getMessagesController().getUser(encryptedChat.user_id);
        }
        return getMessagesController().getUserOrChat(dialogId);
    }

    private String getFeedName(MessageObject message) {
        var dialogId = message.getDialogId();
        if (dialogId == getUserConfig().getClientUserId()) {
            return LocaleController.getString(R.string.SavedMessages);
        }

        var dialog = getDialogObject(dialogId);
        var dialogName = dialog != null ? DialogObject.getName(dialog) : String.valueOf(dialogId);
        var senderName = "";
        if (message.isOutOwner()) {
            senderName = LocaleController.getString(R.string.FromYou);
        } else if (DialogObject.isChatDialog(dialogId) && message.getFromChatId() != dialogId) {
            senderName = DialogObject.getName(currentAccount, message.getFromChatId());
        }
        return TextUtils.isEmpty(senderName) ? dialogName : senderName + " › " + dialogName;
    }

    private void openChat(MessageObject message) {
        openChat(message.getDialogId(), message.getTopicId(), 0);
    }

    private void openChat(long dialogId, long topicId, int messageId) {
        var args = new Bundle();
        if (DialogObject.isEncryptedDialog(dialogId)) {
            args.putInt("enc_id", DialogObject.getEncryptedChatId(dialogId));
        } else if (DialogObject.isUserDialog(dialogId)) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        if (messageId != 0) {
            args.putInt("message_id", messageId);
        }
        if (!getMessagesController().checkCanOpenChat(args, this)) {
            return;
        }

        ChatActivity fragment = null;
        if (topicId != 0) {
            var topic = getMessagesController().getTopicsController().findTopic(-dialogId, topicId);
            if (topic != null && ChatObject.isForum(currentAccount, dialogId)) {
                fragment = ForumUtilities.getChatActivityForTopic(this, -dialogId, topic, messageId, new Bundle(args));
            } else if (topic != null && ChatObject.isMonoForum(currentAccount, dialogId)) {
                fragment = new ChatActivity(args);
                ForumUtilities.applyTopic(fragment, MessagesStorage.TopicKey.of(dialogId, topicId));
            }
        }
        if (fragment == null) {
            fragment = new ChatActivity(args);
        }
        if (!presentFragment(fragment)) {
            BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.DialogNotAvailable)).show();
        }
    }

    @Override
    public ForwardContext.ForwardParams getForwardParams() {
        return forwardParams;
    }

    @Override
    public ArrayList<MessageObject> getForwardingMessages() {
        if (!forwardingMessages.isEmpty()) {
            return new ArrayList<>(forwardingMessages);
        }
        return getSelectedMessagesSorted();
    }

    private long getHistoryKey(MessageObject message) {
        Long key = messageHistoryKeys.get(message);
        return key == null ? message.getId() : key;
    }

    private boolean isSelectionMode() {
        return selectionMode;
    }

    private boolean isSelectionUiActive() {
        return selectionMode || selectedMessages.size() > 0 || actionBar != null && actionBar.isActionModeShowed();
    }

    private boolean isTextSelectionActive() {
        return textSelectionHelper != null && (textSelectionHelper.isTryingSelect() || textSelectionHelper.isInSelectionMode());
    }

    private boolean isSelectableMessage(MessageObject message) {
        return message != null && !message.isDateObject && message.type != TYPE_DATE;
    }

    private ArrayList<Long> getSelectedKeysSorted() {
        ArrayList<Long> ids = new ArrayList<>();
        for (int i = 0; i < selectedMessages.size(); i++) {
            ids.add(selectedMessages.keyAt(i));
        }
        Collections.sort(ids);
        return ids;
    }

    private ArrayList<MessageObject> getSelectedMessagesSorted() {
        ArrayList<MessageObject> result = new ArrayList<>();
        for (Long key : getSelectedKeysSorted()) {
            MessageObject message = selectedMessages.get(key);
            if (message != null) {
                result.add(message);
            }
        }
        if (mode == MODE_FEED) {
            // keys follow the order of deletion, not of sending
            result.sort(Comparator.<MessageObject>comparingInt(m -> m.messageOwner.date).thenComparingInt(m -> Math.abs(m.getId())));
        }
        return result;
    }

    private MessageObject getMessageAtAdapterPosition(int position) {
        if (chatAdapter == null || position < chatAdapter.messagesStartRow || position >= chatAdapter.messagesEndRow) {
            return null;
        }
        int index = position - chatAdapter.messagesStartRow;
        if (index < 0 || index >= messages.size()) {
            return null;
        }
        return messages.get(index);
    }

    private void createActionMode() {
        if (selectedMessagesCountTextView != null || getContext() == null) {
            return;
        }
        final ActionBarMenu actionMode = actionBar.createActionMode();

        LayoutTransition transition = new LayoutTransition();
        transition.setDuration(380);
        transition.setInterpolator(LayoutTransition.APPEARING, CubicBezierInterpolator.EASE_OUT_QUINT);
        transition.setInterpolator(LayoutTransition.CHANGE_APPEARING, CubicBezierInterpolator.EASE_OUT_QUINT);
        transition.setInterpolator(LayoutTransition.CHANGING, CubicBezierInterpolator.EASE_OUT_QUINT);
        transition.setInterpolator(LayoutTransition.CHANGE_DISAPPEARING, CubicBezierInterpolator.EASE_OUT_QUINT);
        transition.setInterpolator(LayoutTransition.DISAPPEARING, CubicBezierInterpolator.EASE_OUT_QUINT);
        transition.addTransitionListener(new LayoutTransition.TransitionListener() {
            ViewTreeObserver.OnPreDrawListener onPreDrawListener;
            int counter;

            @Override
            public void startTransition(LayoutTransition transition, ViewGroup container, View view, int transitionType) {
                if (counter == 0 && onPreDrawListener == null) {
                    onPreDrawListener = () -> {
                        actionBar.invalidate();
                        return true;
                    };
                    actionMode.getViewTreeObserver().addOnPreDrawListener(onPreDrawListener);
                }
                counter++;
            }

            @Override
            public void endTransition(LayoutTransition transition, ViewGroup container, View view, int transitionType) {
                counter--;
                if (counter == 0 && onPreDrawListener != null) {
                    actionMode.getViewTreeObserver().removeOnPreDrawListener(onPreDrawListener);
                    onPreDrawListener = null;
                }
            }
        });
        actionMode.setLayoutTransition(transition);

        selectedMessagesCountTextView = new AnimatedTextView(actionMode.getContext(), true, true, true);
        selectedMessagesCountTextView.setTextSize(AndroidUtilities.dp(18));
        selectedMessagesCountTextView.setTypeface(AndroidUtilities.bold());
        selectedMessagesCountTextView.setTextColor(getThemedColor(Theme.key_actionBarActionModeDefaultIcon));
        selectedMessagesCountTextView.setOnTouchListener((v, event) -> true);
        selectedMessagesCountTextView.setEllipsizeByGradient(true);
        selectedMessagesCountTextView.setRightPadding(AndroidUtilities.dp(8));
        selectedMessagesCountTextView.getDrawable().setOverrideFullWidth(AndroidUtilities.dp(300));
        actionMode.addView(selectedMessagesCountTextView, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1.0f, 85, 0, 5, 0));
        actionMode.setOnLayoutListener(actionBar::invalidate);

        actionModeViews.add(actionMode.addItemWithWidth(OPTION_FORWARD, R.drawable.msg_forward, AndroidUtilities.dp(48), LocaleController.getString(R.string.Forward)));
        actionModeViews.add(actionMode.addItemWithWidth(OPTION_DELETE, R.drawable.msg_delete, AndroidUtilities.dp(48), LocaleController.getString(R.string.Delete)));
    }

    private void showActionMode() {
        selectionMode = true;
        createActionMode();
        actionBar.showActionMode(true, null, null, null, null, null, 0);
        updateActionModeTitle(false);
    }

    private void hideActionMode() {
        selectionMode = false;
        if (textSelectionHelper != null) {
            textSelectionHelper.clear(true);
        }
        if (actionBar != null && actionBar.isActionModeShowed()) {
            actionBar.hideActionMode();
        }
        selectedMessages.clear();
        updateSelectionVisibleRows();
    }

    private void toggleMessageSelection(MessageObject message) {
        if (!isSelectableMessage(message)) {
            return;
        }
        long key = getHistoryKey(message);
        if (selectedMessages.indexOfKey(key) >= 0) {
            selectedMessages.remove(key);
        } else {
            selectedMessages.put(key, message);
        }
        if (selectedMessages.size() == 0) {
            hideActionMode();
        } else {
            updateActionModeTitle(true);
            updateSelectionVisibleRows();
        }
    }

    private void startSelection(ChatMessageCell cell, float x, float y) {
        MessageObject message = cell == null ? null : cell.getMessageObject();
        if (!isSelectableMessage(message)) {
            return;
        }
        int position = chatListView == null ? RecyclerView.NO_POSITION : chatListView.getChildAdapterPosition(cell);
        if (position != RecyclerView.NO_POSITION && startSelectionAtPosition(cell, position, x, y)) {
            return;
        }
        cell.setLastTouchCoords(x, y);
        if (!isSelectionMode()) {
            showActionMode();
        }
        toggleMessageSelection(message);
    }

    private void processRowSelect(View view, float x, float y) {
        if (textSelectionHelper != null) {
            textSelectionHelper.cancelTextSelectionRunnable();
        }
        MessageObject message = null;
        if (view instanceof ChatMessageCell cell) {
            message = cell.getMessageObject();
            cell.setLastTouchCoords(x, y);
        } else if (view instanceof ChatActionCell cell) {
            message = cell.getMessageObject();
        }
        toggleMessageSelection(message);
    }

    private boolean processCellInteractionInSelectionMode(ChatMessageCell cell, float x, float y) {
        if (!isSelectionMode()) {
            return false;
        }
        if (textSelectionHelper != null && textSelectionHelper.isInSelectionMode()) {
            return true;
        }
        processRowSelect(cell, x, y);
        return true;
    }

    private void updateActionModeTitle(boolean animated) {
        if (selectedMessagesCountTextView != null && selectedMessages.size() != 0) {
            selectedMessagesCountTextView.setText(LocaleController.formatPluralString("MessagesSelected", selectedMessages.size()), animated);
        }
    }

    private void updateAvatarContainerVisibility() {
        if (avatarContainer == null || actionBar == null) {
            return;
        }
        final float factor = 1f - actionBar.getActionModeFactor();
        final float scale = AndroidUtilities.lerp(0.95f, 1f, factor);
        avatarContainer.setScaleX(scale);
        avatarContainer.setScaleY(scale);
        avatarContainer.setAlpha(factor);
        avatarContainer.setVisibility(factor > 0 ? View.VISIBLE : View.GONE);
    }

    private void updateCellSelection(ChatMessageCell cell, boolean animated) {
        MessageObject message = cell.getMessageObject();
        boolean selectionMode = isSelectionMode();
        boolean selected = selectionMode && message != null && selectedMessages.indexOfKey(getHistoryKey(message)) >= 0;
        cell.setCheckBoxVisible(selectionMode, animated);
        cell.setDrawSelectionBackground(selected);
        cell.setChecked(selected, selected, animated);
        cell.setCheckPressed(!selectionMode, selected);
    }

    private void updateSelectionVisibleRows() {
        if (chatListView == null) {
            return;
        }
        int count = chatListView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = chatListView.getChildAt(i);
            if (child instanceof ChatMessageCell cell) {
                updateCellSelection(cell, true);
            }
        }
    }

    private Paint getHistoryThemedPaint(String paintKey) {
        Paint paint = theme == null ? null : theme.getPaint(paintKey);
        return paint != null ? paint : Theme.getThemePaint(paintKey);
    }

    private Paint getRowSelectionPaint(int width, float translationY, float alpha) {
        if (rowSelectionFill == null) {
            rowSelectionFill = new ServiceFill(theme);
        }
        if (contentView != null) {
            rowSelectionFill.setPosition(width, contentView.getBackgroundSizeY(), 0, actionBar.getMeasuredHeight() - contentView.getBackgroundTranslationY() + translationY);
        }
        return rowSelectionFill.getPaint(ServiceType.MESSAGE_SELECTED, alpha);
    }

    private void drawRowSelectionBackground(Canvas canvas, ChatMessageCell cell) {
        MessageBackgroundDrawable backgroundDrawable = cell.getBackgroundDrawable();
        if (backgroundDrawable == null || !backgroundDrawable.isAnimationInProgress() && !cell.isDrawingSelectionBackground()) {
            return;
        }
        int width = chatListView == null ? cell.getMeasuredWidth() : chatListView.getMeasuredWidth();
        int spacing = cell.getCompactMessageSpacing();
        int top = cell.getTop() - spacing;
        int bottom = cell.getBottom();
        if (cell.isHighlighted() || cell.isHighlightedAnimated()) {
            canvas.save();
            if (cell.getTranslationY() != 0) {
                canvas.translate(0, cell.getTranslationY());
            }
            Paint backgroundPaint = getHistoryThemedPaint(Theme.key_paint_chatMessageBackgroundSelected);
            float alpha = cell.getHighlightAlpha() * cell.getAlpha();
            if (Theme.getActiveTheme().isDark() || backgroundPaint == null || isPlainStyle()) {
                if (rowHighlightPaint == null) {
                    rowHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                }
                backgroundPaint = rowHighlightPaint;
                backgroundPaint.setColor(getSelectionColor());
                backgroundPaint.setAlpha((int) (backgroundPaint.getAlpha() * alpha));
            } else {
                backgroundPaint = getRowSelectionPaint(width, cell.getTranslationY(), alpha);
            }
            canvas.drawRect(0, top, width, bottom, backgroundPaint);
            canvas.restore();
        } else {
            int y = (int) cell.getY() - spacing;
            int height = cell.getMeasuredHeight() + spacing;
            canvas.save();
            canvas.clipRect(0, y, width, y + height);
            Paint selectedBackgroundPaint = getHistoryThemedPaint(Theme.key_paint_chatMessageBackgroundSelected);
            if (theme != null && !isPlainStyle() && !Theme.getActiveTheme().isDark() && selectedBackgroundPaint != null && contentView != null) {
                backgroundDrawable.setCustomPaint(getRowSelectionPaint(width, 0, 1f));
            } else {
                backgroundDrawable.setCustomPaint(null);
                backgroundDrawable.setColor(getSelectionColor());
            }
            backgroundDrawable.setBounds(0, y, width, y + height);
            backgroundDrawable.draw(canvas);
            canvas.restore();
        }
    }

    private boolean startSelectionAtPosition(View view, int position, float x, float y) {
        MessageObject message = getMessageAtAdapterPosition(position);
        if (!isSelectableMessage(message)) {
            return false;
        }
        if (!isSelectionMode()) {
            showActionMode();
        }
        if (view instanceof ChatMessageCell cell) {
            cell.setLastTouchCoords(x, y);
            toggleMessageSelection(cell.getMessageObject());
        } else {
            toggleMessageSelection(message);
        }
        startMultiselect(position);
        return true;
    }

    private void startMultiselect(int position) {
        MessageObject message = getMessageAtAdapterPosition(position);
        if (!isSelectableMessage(message)) {
            return;
        }
        final boolean unselect = selectedMessages.indexOfKey(getHistoryKey(message)) < 0;
        LongSparseArray<MessageObject> alreadySelectedMessages = new LongSparseArray<>();
        for (int i = 0; i < selectedMessages.size(); i++) {
            alreadySelectedMessages.put(selectedMessages.keyAt(i), selectedMessages.valueAt(i));
        }
        chatListView.startMultiselect(position, false, new RecyclerListView.onMultiSelectionChanged() {
            @Override
            public void onSelectionChanged(int position, boolean selected, float x, float y) {
                MessageObject messageObject = getMessageAtAdapterPosition(position);
                if (!isSelectableMessage(messageObject)) {
                    return;
                }
                if (unselect) {
                    selected = !selected;
                }
                long key = getHistoryKey(messageObject);
                if (selected && selectedMessages.indexOfKey(key) >= 0) {
                    return;
                }
                if (!selected && selectedMessages.indexOfKey(key) < 0) {
                    return;
                }
                RecyclerView.ViewHolder holder = chatListView.findViewHolderForAdapterPosition(position);
                if (holder != null) {
                    processRowSelect(holder.itemView, x, y);
                } else {
                    toggleMessageSelection(messageObject);
                }
            }

            @Override
            public boolean canSelect(int position) {
                MessageObject messageObject = getMessageAtAdapterPosition(position);
                if (!isSelectableMessage(messageObject)) {
                    return false;
                }
                boolean wasSelected = alreadySelectedMessages.indexOfKey(getHistoryKey(messageObject)) >= 0;
                return !unselect && !wasSelected || unselect && wasSelected;
            }

            @Override
            public int checkPosition(int position, boolean selectionFromTop) {
                return position;
            }

            @Override
            public boolean limitReached() {
                return false;
            }

            @Override
            public void getPaddings(int[] paddings) {
                paddings[0] = chatListView == null ? 0 : chatListView.getPaddingTop();
                paddings[1] = chatListView == null ? 0 : chatListView.getPaddingBottom();
            }

            @Override
            public void scrollBy(int dy) {
                chatListView.scrollBy(0, dy);
            }
        });
    }

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.emojiLoaded);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewWallpapper);
        loadMessages(true);

        return true;
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (textSelectionHelper != null && textSelectionHelper.isInSelectionMode()) {
            if (invoked) {
                textSelectionHelper.clear();
            }
            return false;
        }
        if (isSelectionUiActive()) {
            if (invoked) {
                hideActionMode();
            }
            return false;
        }
        if (actionBar != null && actionBar.isSearchFieldVisible()) {
            if (invoked) actionBar.closeSearchField();
            return false;
        }
        return super.onBackPressed(invoked);
    }

    @Override
    public boolean canBeginSlide() {
        if (isSelectionUiActive() || textSelectionHelper != null && textSelectionHelper.isInSelectionMode()) {
            return false;
        }
        return super.canBeginSlide();
    }

    @Override
    public boolean isSwipeBackEnabled(MotionEvent event) {
        return !isSelectionUiActive() && (textSelectionHelper == null || !textSelectionHelper.isInSelectionMode()) && super.isSwipeBackEnabled(event);
    }

    private void checkInsets() {
        chatListView.setPadding(0,
                recommendedAdditionalSizeY + AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight() + AndroidUtilities.dp(4), 0,
                recommendedAdditionalSizeY + (int) windowInsetsStateHolder.getAnimatedMaxBottomInset());
        updatePagedownButtonPosition();
    }

    private void fillMessagesCount() {
        if (mode == MODE_EDITS) {
            return;
        }

        Utilities.globalQueue.postRunnable(() -> {
            assert mode == MODE_FEED || topicId != null;
            var msgCount = mode == MODE_FEED
                    ? getAyuMessagesController().getDeletedCountForAllDialogs(searchQuery, searchSenderId)
                    : getAyuMessagesController().getDeletedCount(getDialogId(), topicId, searchQuery, searchSenderId);
            var text = LocaleController.formatPluralString("messages", msgCount);
            AndroidUtilities.runOnUIThread(() -> {
                if (avatarContainer != null) {
                    avatarContainer.setSubtitle(text);
                }
            });
        });
    }

    private TLGen_User getUserForHeader(long userId) {
        var user = getMessagesController().getUser(userId);
        if (user == null) {
            user = getMessagesStorage().getUser(userId);
            if (user != null) {
                getMessagesController().putUser(user, true);
            }
        }
        return user;
    }

    private TLGen_Chat getChatForHeader(long chatId) {
        var chat = getMessagesController().getChat(chatId);
        if (chat == null) {
            chat = getMessagesStorage().getChat(chatId);
            if (chat != null) {
                getMessagesController().putChat(chat, true);
            }
        }
        return chat;
    }

    private boolean setupMonoForumDeletedHeader() {
        if (mode != MODE_DELETED || !ChatObject.isMonoForum(currentChat)) {
            return false;
        }

        assert topicId != null;

        if (topicId > 0) {
            var user = getUserForHeader(topicId);
            if (user != null) {
                avatarContainer.setTitle(ContactsController.formatName(user));
                fillMessagesCount();
                avatarContainer.setUserAvatar(user);
                return true;
            }
        } else if (topicId < 0) {
            var chat = getChatForHeader(-topicId);
            if (chat != null) {
                avatarContainer.setTitle(chat.title);
                fillMessagesCount();
                avatarContainer.setChatAvatar(chat);
                return true;
            }
        }

        var chat = currentChat.linked_monoforum_id != 0 ? getChatForHeader(currentChat.linked_monoforum_id) : null;
        if (chat == null) {
            chat = currentChat;
        }
        avatarContainer.setTitle(chat.title);
        fillMessagesCount();
        avatarContainer.setChatAvatar(chat);
        return true;
    }

    public int getThemedColor(int key) {
        return Theme.getColor(key, theme);
    }

    private boolean isPlainStyle() {
        return Theme.isCompactMode(theme);
    }

    private Drawable getPlainBackground() {
        int color = getThemedColor(Theme.key_chat_compact_background);
        if (plainBackground == null || plainBackgroundColor != color) {
            plainBackground = new ColorDrawable(color);
            plainBackgroundColor = color;
        }
        return plainBackground;
    }

    private int getSelectionColor() {
        return isPlainStyle() ? Theme.getCompactSelectionColor(theme) : getThemedColor(Theme.key_chat_selectedBackground);
    }

    private void updateFadeOverlay() {
        chatActivityFadeView.setOverlayColor(isPlainStyle() ? getThemedColor(Theme.key_chat_compact_backgroundGradient) : 0);
    }

    private void updatePlainSpacing(ChatMessageCell cell, int index) {
        MessageObject above = index >= 0 && index + 1 < messages.size() ? messages.get(index + 1) : null;
        cell.setCompactAfterOwn(above != null && !above.isDateObject && above.isOutOwner());
        cell.setCompactAfterService(above == null || above.isDateObject || above.messageOwner instanceof TLRPC.TL_messageService);
    }

    @Override
    public int getNavigationBarColor() {
        return getThemedColor(Theme.key_chat_messagePanelBackground);
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        if (scrimAnimatorSet != null) {
            scrimAnimatorSet.removeAllListeners();
            scrimAnimatorSet.cancel();
        }
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.emojiLoaded);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewWallpapper);
        notificationsLocker.unlock();
        if (textSelectionHelper != null) {
            textSelectionHelper.cancelAllAnimators();
            textSelectionHelper.clear(true);
            textSelectionHelper = null;
        }
        chatActivity = null;
    }

    private void updateEmptyPlaceholder() {
        if (emptyView == null) {
            return;
        }

        emptyView.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(5), AndroidUtilities.dp(8), AndroidUtilities.dp(5));
        emptyView.setText(AndroidUtilities.replaceTags(LocaleController.getString(R.string.NoResult)));
    }

    private boolean canSearchBySender() {
        return mode == MODE_FEED || mode == MODE_DELETED && currentChat != null && !ChatObject.isChannelAndNotMegaGroup(currentChat) && !ChatObject.isMonoForum(currentChat);
    }

    private void showSearchSenderButton(boolean show) {
        AndroidUtilities.updateViewVisibilityAnimated(searchSenderButton, show, 0.7f, true);
    }

    private void startSenderSelection() {
        selectingSender = true;
        searchSenderId = 0;
        showSearchSenderButton(false);
        searchItem.setSearchFieldHint(getString(R.string.SearchMembers));
        searchItem.setSearchFieldCaption(getString(R.string.SearchFrom));
        searchItem.clearSearchText();
        AndroidUtilities.showKeyboard(searchItem.getSearchField());

        Utilities.globalQueue.postRunnable(() -> {
            var senders = loadSenders();
            AndroidUtilities.runOnUIThread(() -> {
                if (selectingSender) {
                    sendersListView.setSenders(senders);
                }
            });
        });
    }

    private void stopSenderSelection() {
        selectingSender = false;
        if (sendersListView != null) {
            sendersListView.hide();
        }
    }

    private ArrayList<TLObject> loadSenders() {
        var ids = mode == MODE_FEED
                ? getAyuMessagesController().getDeletedSendersForAllDialogs()
                : getAyuMessagesController().getDeletedSenders(getDialogId(), topicId);
        var usersToLoad = new ArrayList<Long>();
        var chatsToLoad = new ArrayList<Long>();
        for (var id : ids) {
            if (getMessagesController().getUserOrChat(id) != null) {
                continue;
            }
            if (id > 0) {
                usersToLoad.add(id);
            } else {
                chatsToLoad.add(-id);
            }
        }
        var dicts = AyuHistoryHook.getEntities(getMessagesStorage(), usersToLoad, chatsToLoad).getDicts();

        var senders = new ArrayList<TLObject>();
        for (var id : ids) {
            var sender = getMessagesController().getUserOrChat(id);
            if (sender == null) {
                sender = id > 0 ? dicts.first.get(id) : dicts.second.get(-id);
            }
            if (sender != null) {
                senders.add(sender);
            }
        }
        return senders;
    }

    private void searchBySender(TLObject sender) {
        String name;
        if (sender instanceof TLGen_User user) {
            searchSenderId = user.id;
            name = UserObject.getFirstName(user);
        } else {
            searchSenderId = -((TLGen_Chat) sender).id;
            name = ((TLGen_Chat) sender).title;
        }
        stopSenderSelection();

        var from = getString(R.string.SearchFrom);
        var caption = new SpannableString(from + " " + TextUtils.substring(name, 0, Math.min(name.length(), 10)));
        caption.setSpan(new ForegroundColorSpanThemable(Theme.key_actionBarDefaultSubtitle, getResourceProvider()), from.length() + 1, caption.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        searchItem.setSearchFieldCaption(caption);
        searchItem.setSearchFieldHint(null);
        searchItem.clearSearchText();

        searchWas = true;
        searchQuery = "";
        loadMessages(true);
    }

    private MessageObject createMessageObjectForEdited(AyuMessageBase messageEntity) {
        assert currentMessageObject != null;

        var msg = new TLRPC.TL_message();
        getAyuMapper().map(messageEntity, msg);
        getAyuMapper().mapMedia(messageEntity, msg);

        msg.date = messageEntity.entityCreateDate;
        msg.edit_hide = mode == MODE_EDITS;

        // let file be downloaded
        if (messageEntity.documentType == AyuConstants.DOCUMENT_TYPE_FILE &&
                Objects.equals(messageEntity.mediaPath, FileLoader.getInstance(currentAccount).getPathToMessage(currentMessageObject.messageOwner).getAbsolutePath())
        ) {
            msg.media.document = currentMessageObject.messageOwner.media.document;
        }

        if (currentMessageObject.messageOwner.reply_to != null) {
            msg.replyMessage = currentMessageObject.messageOwner.replyMessage;
            msg.reply_to = currentMessageObject.messageOwner.reply_to;
        }

        msg.id = messageEntity.messageId;
        msg.local_id = messageEntity.messageId;

        var res = new MessageObject(getCurrentAccount(), msg, false, true);
        res.updateTranslation(); // local premium emoji

        return res;
    }

    private ArrayList<AyuLoadedMessage> loadEdits(int beforeDate, long beforeFakeId) {
        assert currentMessageObject != null;

        var messageObjects = new ArrayList<AyuLoadedMessage>();

        var revisions = getAyuMessagesController().getRevisions(getDialogId(), currentMessageObject.getRealId(), beforeDate, beforeFakeId, 25);

        for (var revision : revisions) {
            var messageObject = createMessageObjectForEdited(revision);
            messageObjects.add(new AyuLoadedMessage(messageObject.contentType == ChatItemType.HIDDEN ? null : messageObject, revision.fakeId, revision.entityCreateDate));
        }

        return messageObjects;
    }

    private ArrayList<AyuLoadedMessage> loadDeleted(int beforeId) {
        assert topicId != null;

        var messagesController = getMessagesController();
        var messagesStorage = getMessagesStorage();

        var deletedMessages = getAyuMessagesController().getMessagesForScroll(getDialogId(), topicId, searchQuery, searchSenderId, beforeId, 25);

        if (deletedMessages.isEmpty()) {
            return new ArrayList<>();
        }

        var fakeMessages = new LongSparseArray<TLRPC.Message>();
        var ayuUsersToLoad = new ArrayList<Long>();
        var ayuChatsToLoad = new ArrayList<Long>();

        var emptyKeys = new ArrayList<Long>();
        for (var deletedMessage : deletedMessages) {
            if (AyuHistoryHook.isEmpty(deletedMessage.message)) {
                emptyKeys.add((long) deletedMessage.message.messageId);
                continue;
            }
            var message = AyuHistoryHook.map(deletedMessage, currentAccount);
            MessagesStorage.addUsersAndChatsFromMessage(message, ayuUsersToLoad, ayuChatsToLoad, null);
            fakeMessages.put(deletedMessage.message.messageId, message);
        }

        var entities = AyuHistoryHook.getEntities(messagesStorage, ayuUsersToLoad, ayuChatsToLoad);
        var dicts = entities.getDicts();
        var usersLoaded = entities.getUsers();
        var chatsLoaded = entities.getChats();

        AndroidUtilities.runOnUIThread(() -> {
            if (!usersLoaded.isEmpty()) {
                messagesController.putUsers(usersLoaded, true);
            }
            if (!chatsLoaded.isEmpty()) {
                messagesController.putChats(chatsLoaded, true);
            }
        });

        var resultMessages = new ArrayList<AyuLoadedMessage>();
        var resultMessages2 = new ArrayList<MessageObject>();

        for (int i = 0; i < fakeMessages.size(); i++) {
            var key = fakeMessages.keyAt(i);
            var msg = fakeMessages.get(key);

            var obj = new MessageObject(currentAccount, msg, dicts.first, dicts.second, false, true);
            obj.updateTranslation(); // local premium emoji
            resultMessages.add(new AyuLoadedMessage(obj, key, obj.messageOwner.date));
            resultMessages2.add(obj);
        }
        for (var key : emptyKeys) {
            resultMessages.add(new AyuLoadedMessage(null, key, 0));
        }

        Collections.sort(resultMessages, (o1, o2) -> Long.compare(o2.key, o1.key));

        AyuHistoryHook.fixReplies(currentAccount, resultMessages2, null, getAyuMessagesController(), entities.getDicts(), getMessagesStorage());

        return resultMessages;
    }

    private FeedPage loadFeed(FeedCursor cursor) {
        var rows = new ArrayList<DeletedMessageFull>();
        while (rows.size() < FEED_PAGE_SIZE) {
            var page = getAyuMessagesController().getDeletedMessagesForFeed(searchQuery, searchSenderId, cursor.date, cursor.dialogId, cursor.messageId, FEED_PAGE_SIZE);
            for (var row : page) {
                var next = new FeedCursor(row.message.date, row.message.dialogId, row.message.messageId);
                // a message can be saved more than once, its newest copy goes first
                if (!next.equals(cursor) && !AyuHistoryHook.isEmpty(row.message)) {
                    rows.add(row);
                }
                cursor = next;
            }
            if (page.size() < FEED_PAGE_SIZE) {
                break;
            }
        }

        var result = new ArrayList<AyuLoadedMessage>();
        if (rows.isEmpty()) {
            return new FeedPage(result, cursor);
        }

        var messagesController = getMessagesController();
        var usersToLoad = new ArrayList<Long>();
        var chatsToLoad = new ArrayList<Long>();
        var loadedMessages = new ArrayList<TLRPC.Message>();
        for (var row : rows) {
            var message = AyuHistoryHook.map(row, currentAccount);
            MessagesStorage.addUsersAndChatsFromMessage(message, usersToLoad, chatsToLoad, null);
            loadedMessages.add(message);

            var dialogId = row.message.dialogId;
            if (DialogObject.isEncryptedDialog(dialogId)) {
                messagesController.getEncryptedChatDB(DialogObject.getEncryptedChatId(dialogId), false);
            } else if (DialogObject.isUserDialog(dialogId)) {
                if (!usersToLoad.contains(dialogId)) {
                    usersToLoad.add(dialogId);
                }
            } else if (!chatsToLoad.contains(-dialogId)) {
                chatsToLoad.add(-dialogId);
            }
        }

        var entities = AyuHistoryHook.getEntities(getMessagesStorage(), usersToLoad, chatsToLoad);
        var dicts = entities.getDicts();
        var messageObjects = new ArrayList<MessageObject>();
        for (int i = 0; i < rows.size(); i++) {
            var obj = new MessageObject(currentAccount, loadedMessages.get(i), dicts.first, dicts.second, false, true);
            obj.searchType = ChatActivity.SEARCH_MY_MESSAGES;
            obj.updateTranslation(); // local premium emoji
            messageObjects.add(obj);
            result.add(new AyuLoadedMessage(obj, rows.get(i).message.fakeId, obj.messageOwner.date));
        }
        AyuHistoryHook.fixReplies(currentAccount, messageObjects, null, getAyuMessagesController(), dicts, getMessagesStorage());
        AndroidUtilities.runOnUIThread(() -> {
            messagesController.putUsers(entities.getUsers(), true);
            messagesController.putChats(entities.getChats(), true);
            for (var message : messageObjects) {
                message.customName = getFeedName(message);
            }
        });

        return new FeedPage(result, cursor);
    }

    public record DebugGroup(String label, ArrayList<MessageObject> messages) {
    }

    /** Messages to show in place of the saved ones, oldest first, or null (see DeletedMessagesDebugActivity). */
    protected ArrayList<DebugGroup> createDebugGroups() {
        return null;
    }

    private ArrayList<AyuLoadedMessage> loadDebug(ArrayList<DebugGroup> groups) {
        var result = new ArrayList<AyuLoadedMessage>();
        for (var group : groups) {
            var date = group.messages.get(0).messageOwner.date;
            var label = new TLRPC.TL_message();
            label.message = group.label;
            label.date = date;
            var labelObject = new MessageObject(currentAccount, label, false, false);
            labelObject.type = TYPE_DATE;
            labelObject.contentType = ChatItemType.ACTION;
            result.add(new AyuLoadedMessage(labelObject, result.size() + 1, date));
            for (var message : group.messages) {
                message.messageOwner.ayuDeleted = true;
                var object = new MessageObject(currentAccount, message.messageOwner, message.replyMessageObject, false, true);
                object.loadingCancelled = true;
                if (mode == MODE_FEED) {
                    object.searchType = ChatActivity.SEARCH_MY_MESSAGES;
                    object.customName = getFeedName(object);
                }
                result.add(new AyuLoadedMessage(object, result.size() + 1, date));
            }
        }
        Collections.reverse(result);
        return result;
    }

    private LongSparseArray<MessageObject> buildLoadedReplyIndex() {
        var result = new LongSparseArray<MessageObject>();
        for (var message : messages) {
            if (message == null || message.messageOwner == null || message.contentType == ChatItemType.ACTION || message.isDateObject) {
                continue;
            }
            int messageId = message.getRealId();
            if (messageId > 0) {
                result.put(messageId, message);
            }
        }
        return result;
    }

    private boolean hasResolvedReply(MessageObject message) {
        return message.replyMessageObject != null || message.messageOwner.replyMessage != null;
    }

    private MessageObject findLoadedReply(LongSparseArray<MessageObject> loadedReplyIndex, MessageObject message) {
        var replyTo = message.messageOwner.reply_to;
        if (replyTo == null || replyTo.reply_to_peer_id != null || replyTo.reply_to_msg_id <= 0) {
            return null;
        }
        var replyMessage = mode == MODE_DELETED ? messagesDict.get(replyTo.reply_to_msg_id) : loadedReplyIndex == null ? null : loadedReplyIndex.get(replyTo.reply_to_msg_id);
        return replyMessage == message ? null : replyMessage;
    }

    private void attachLoadedReply(MessageObject message, MessageObject replyMessage) {
        if (message == null || message.messageOwner == null || message.messageOwner.reply_to == null || replyMessage == null) {
            return;
        }
        message.messageOwner.replyMessage = replyMessage.messageOwner;
        if (message.messageOwner.reply_to.reply_to_peer_id == null) {
            message.messageOwner.reply_to.reply_to_peer_id = replyMessage.messageOwner.peer_id;
        }
        message.replyMessageObject = replyMessage;
        message.applyTimestampsHighlightForReplyMsg();
    }

    private ArrayList<MessageObject> collectMissingReplies(int startIndex) {
        var missingReplies = new ArrayList<MessageObject>();
        LongSparseArray<MessageObject> loadedReplyIndex = null;

        for (int i = startIndex; i < messages.size(); ++i) {
            var message = messages.get(i);
            if (message == null || message.messageOwner == null || message.messageOwner.reply_to == null || message.isReplyToStory()) {
                continue;
            }
            if (hasResolvedReply(message)) {
                continue;
            }

            // in the feed, messages of different chats can have the same id
            if (mode != MODE_FEED && message.messageOwner.reply_to.reply_to_peer_id == null) {
                if (mode != MODE_DELETED && loadedReplyIndex == null) {
                    loadedReplyIndex = buildLoadedReplyIndex();
                }
                var replyMessage = findLoadedReply(loadedReplyIndex, message);
                if (replyMessage != null) {
                    attachLoadedReply(message, replyMessage);
                    continue;
                }
            }

            missingReplies.add(message);
        }

        return missingReplies;
    }

    private String getDateKey(AyuLoadedMessage msg) {
        Calendar rightNow = new GregorianCalendar();
        rightNow.setTimeInMillis((long) (msg.dateKey) * 1000);
        int dateDay = rightNow.get(Calendar.DAY_OF_YEAR);
        int dateYear = rightNow.get(Calendar.YEAR);
        int dateMonth = rightNow.get(Calendar.MONTH);
        return String.format("%d_%02d_%02d", dateYear, dateMonth, dateDay);
    }

    private String getDateKey(MessageObject msg) {
        Calendar rightNow = new GregorianCalendar();
        rightNow.setTimeInMillis((long) (msg.messageOwner.date) * 1000);
        int dateDay = rightNow.get(Calendar.DAY_OF_YEAR);
        int dateYear = rightNow.get(Calendar.YEAR);
        int dateMonth = rightNow.get(Calendar.MONTH);
        return String.format("%d_%02d_%02d", dateYear, dateMonth, dateDay);
    }

    private void loadMessages(boolean reset) {
        if (loading) {
            if (reset) {
                pendingReset = true;
            }
            return;
        }
        loading = true;

        if (reset) {
            endReached = false;
            minEventId = Long.MAX_VALUE;
            minRevisionDate = Integer.MAX_VALUE;
            minRevisionFakeId = Long.MAX_VALUE;
            feedCursor = FeedCursor.START;
            if (progressView != null) {
                AndroidUtilities.updateViewVisibilityAnimated(progressView, true, 0.3f, true);
                emptyViewContainer.setVisibility(View.INVISIBLE);
                chatListView.setEmptyView(null);
            }
            messagesDict.clear();
            messageHistoryKeys.clear();
            messages.clear();
            messagesByDays.clear();
            selectedMessages.clear();
            selectionMode = false;
            if (textSelectionHelper != null) {
                textSelectionHelper.clear(true);
            }

            fillMessagesCount();
        }

        updateEmptyPlaceholder();

        if (reset && chatAdapter != null) {
            chatAdapter.notifyDataSetChanged();
        }

        int minId;
        int beforeRevisionDate;
        long beforeRevisionFakeId;
        if (!reset && !messages.isEmpty()) {
            minId = (int) minEventId;
            beforeRevisionDate = minRevisionDate;
            beforeRevisionFakeId = minRevisionFakeId;
        } else {
            minId = Integer.MAX_VALUE;
            beforeRevisionDate = Integer.MAX_VALUE;
            beforeRevisionFakeId = Long.MAX_VALUE;
        }

        var beforeFeedCursor = feedCursor;

        ChatUtils.utilsQueue.postRunnable(() -> {
            var debugGroups = createDebugGroups();
            var feedPage = debugGroups == null && mode == MODE_FEED ? loadFeed(beforeFeedCursor) : null;
            var loaded = debugGroups != null ? loadDebug(debugGroups) : feedPage != null ? feedPage.messages : mode == MODE_EDITS ? loadEdits(beforeRevisionDate, beforeRevisionFakeId) : loadDeleted(minId);
            AndroidUtilities.runOnUIThread(() -> {
                if (pendingReset) {
                    pendingReset = false;
                    loading = false;
                    loadMessages(true);
                    return;
                }
                if (feedPage != null) {
                    feedCursor = feedPage.cursor;
                }
                chatListItemAnimator.setShouldAnimateEnterFromBottom(false);
                boolean added = false;
                int oldRowsCount = messages.size();
                MessageObject oldTopMessage = messages.isEmpty() ? null : messages.get(oldRowsCount - 1);
                for (var message : loaded) {
                    if (messagesDict.indexOfKey(message.key) >= 0) {
                        continue;
                    }
                    if (mode == MODE_EDITS) {
                        if (message.dateKey < minRevisionDate || message.dateKey == minRevisionDate && message.key < minRevisionFakeId) {
                            minRevisionDate = message.dateKey;
                            minRevisionFakeId = message.key;
                        }
                    } else {
                        minEventId = Math.min(minEventId, message.key);
                    }
                    added = true;
                    if (message.messageObject == null || message.messageObject.contentType == ChatItemType.HIDDEN) {
                        continue;
                    }
                    messagesDict.put(message.key, message.messageObject);
                    messageHistoryKeys.put(message.messageObject, message.key);

                    var dateKey = getDateKey(message);
                    ArrayList<MessageObject> dayArray = messagesByDays.get(dateKey);
                    if (dayArray == null) {
                        dayArray = new ArrayList<>();
                        messagesByDays.put(dateKey, dayArray);
                        TLRPC.TL_message dateMsg = new TLRPC.TL_message();
                        dateMsg.message = LocaleController.formatDateChat(message.dateKey);
                        dateMsg.id = 0;
                        dateMsg.date = message.dateKey;
                        MessageObject dateObj = new MessageObject(currentAccount, dateMsg, false, false);
                        dateObj.type = TYPE_DATE;
                        dateObj.contentType = ChatItemType.ACTION;
                        dateObj.isDateObject = true;

                        messages.add(message.messageObject);
                        messages.add(dateObj);
                    } else if (!messages.isEmpty() && messages.get(messages.size() - 1).isDateObject) {
                        var dateObj = messages.get(messages.size() - 1);
                        messages.remove(messages.size() - 1);

                        messages.add(message.messageObject);
                        messages.add(dateObj);
                    } else {
                        messages.add(message.messageObject);
                    }

                    dayArray.add(message.messageObject);
                }

                var missingReplies = new HashMap<Long, ArrayList<MessageObject>>();
                for (var message : collectMissingReplies(oldRowsCount)) {
                    missingReplies.computeIfAbsent(getDialogId(message), k -> new ArrayList<>()).add(message);
                }
                missingReplies.forEach((dialogId, replies) -> MediaDataController.getInstance(currentAccount).loadReplyMessagesForMessages(replies, dialogId, ChatActivity.MODE_DEFAULT, 0, () -> {
                    // chats of the feed answer one by one
                    AndroidUtilities.cancelRunOnUIThread(onRepliesLoaded);
                    AndroidUtilities.runOnUIThread(onRepliesLoaded, mode == MODE_FEED ? 100 : 0);
                }, getClassGuid(), null));

                int newRowsCount = messages.size() - oldRowsCount;
                loading = false;
                if (!added) {
                    endReached = true;
                }
                AndroidUtilities.updateViewVisibilityAnimated(progressView, false, 0.3f, true);
                chatListView.setEmptyView(emptyViewContainer);
                boolean hadLoadingRow = chatAdapter.getItemCount() > oldRowsCount;
                if (oldTopMessage != null && messages.get(oldRowsCount - 1) != oldTopMessage) {
                    chatAdapter.notifyItemChanged(oldRowsCount - 1);
                }
                if (newRowsCount != 0) {
                    chatAdapter.notifyItemRangeInserted(oldRowsCount, newRowsCount);
                }
                if (endReached && hadLoadingRow) {
                    chatAdapter.notifyItemRemoved(messages.size());
                } else if (!endReached && !hadLoadingRow) {
                    chatAdapter.notifyItemInserted(messages.size());
                }
                if (added) {
                    glassEngine.invalidate();
                }
            });
        });
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.emojiLoaded) {
            if (chatListView != null) {
                chatListView.invalidateViews();
            }
        } else if (id == NotificationCenter.messagePlayingDidStart) {
            MessageObject messageObject = (MessageObject) args[0];

            if (messageObject.isRoundVideo()) {
                MediaController.getInstance().setTextureView(createTextureView(true), aspectRatioFrameLayout, roundVideoContainer, true);
                updateTextureViewPosition();
            }

            if (chatListView != null) {
                int count = chatListView.getChildCount();
                for (int a = 0; a < count; a++) {
                    View view = chatListView.getChildAt(a);
                    if (view instanceof ChatMessageCell cell) {
                        MessageObject messageObject1 = cell.getMessageObject();
                        if (messageObject1 != null) {
                            if (messageObject1.isVoice() || messageObject1.isMusic()) {
                                cell.updateButtonState(false, true, false);
                            } else if (messageObject1.isRoundVideo()) {
                                cell.checkVideoPlayback(!messageObject.equals(messageObject1), null);
                                if (!MediaController.getInstance().isPlayingMessage(messageObject1)) {
                                    if (messageObject1.audioProgress != 0) {
                                        messageObject1.resetPlayingProgress();
                                        cell.invalidate();
                                    }
                                }
                                int position = chatListView.getChildAdapterPosition(cell);
                                if (position >= 0) {
                                    if (MediaController.getInstance().isPlayingMessage(messageObject1)) {
                                        int offset = (chatListView.getMeasuredHeight() - chatListView.getPaddingTop() - chatListView.getPaddingBottom()) / 2 - AndroidUtilities.roundPlayingMessageSize(false, false) / 2;
                                        chatLayoutManager.scrollToPositionWithOffset(position, offset, false);
                                    }
                                    chatAdapter.notifyItemChanged(position);
                                }
                            }
                        }
                    }
                }
            }
        } else if (id == NotificationCenter.messagePlayingDidReset || id == NotificationCenter.messagePlayingPlayStateChanged) {
            if (chatListView != null) {
                int count = chatListView.getChildCount();
                for (int a = 0; a < count; a++) {
                    View view = chatListView.getChildAt(a);
                    if (view instanceof ChatMessageCell cell) {
                        MessageObject messageObject = cell.getMessageObject();
                        if (messageObject != null) {
                            if (messageObject.isVoice() || messageObject.isMusic()) {
                                cell.updateButtonState(false, true, false);
                            } else if (messageObject.isRoundVideo()) {
                                if (!MediaController.getInstance().isPlayingMessage(messageObject)) {
                                    cell.checkVideoPlayback(true, null);
                                }
                            }
                        }
                    }
                }
            }
        } else if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            Integer mid = (Integer) args[0];
            if (chatListView != null) {
                int count = chatListView.getChildCount();
                for (int a = 0; a < count; a++) {
                    View view = chatListView.getChildAt(a);
                    if (view instanceof ChatMessageCell cell) {
                        MessageObject playing = cell.getMessageObject();
                        if (playing != null && playing.getId() == mid && (mode != MODE_FEED || MediaController.getInstance().isPlayingMessage(playing))) {
                            MessageObject player = MediaController.getInstance().getPlayingMessageObject();
                            if (player != null) {
                                playing.audioProgress = player.audioProgress;
                                playing.audioProgressSec = player.audioProgressSec;
                                playing.audioPlayerDuration = player.audioPlayerDuration;
                                cell.updatePlayingMessageProgress();
                            }
                            break;
                        }
                    }
                }
            }
        } else if (id == NotificationCenter.didSetNewWallpapper) {
            if (fragmentView != null) {
                contentView.setBackgroundImage(isPlainStyle() ? getPlainBackground() : Theme.getCachedWallpaper(), !isPlainStyle() && Theme.isWallpaperMotion());
                progressView2.invalidate();
                if (emptyView != null) {
                    emptyView.invalidate();
                }
                chatListView.invalidateViews();
            }
        }
    }

    @Override
    public View createView(Context context) {
        scrimPaint = new Paint();
        scrimPaint.setColor(0xFF000000);

        sharedResources = new ChatMessageSharedResources(context);
        textSelectionHelper = new AyuMessageHistoryTextSelectionHelper();

        if (chatMessageCellsCache.isEmpty()) {
            for (int a = 0; a < 8; a++) {
                chatMessageCellsCache.add(new ChatMessageCell(context, currentAccount));
            }
        }

        searchWas = false;
        selectingSender = false;
        hasOwnBackground = true;

        Theme.createChatResources(context, false);

        actionBar.setAddToContainer(false);
        actionBar.setCastShadows(false);
        actionBar.setBackground(null);
        actionBar.setOccupyStatusBar(!AndroidUtilities.isTablet());
        actionBar.setBackButtonDrawable(new BackDrawable(false));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(final int id) {
                if (id == -1) {
                    if (isSelectionMode()) {
                        hideActionMode();
                    } else {
                        finishFragment();
                    }
                } else if (id == OPTION_FORWARD) {
                    openForward(getSelectedMessagesSorted());
                } else if (id == OPTION_DELETE) {
                    deleteSelectedMessages();
                }
            }
        });

        avatarContainer = new ChatAvatarContainer(context, null, false, theme) {
            @Override
            protected boolean canSearch() {
                return TextUtils.isEmpty(searchQuery) && mode != MODE_EDITS;
            }

            @Override
            protected void openSearch() {
                searchItem.openSearch(true);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        };
        ChatHeaderUiHelper.setupGlassAvatarContainer(avatarContainer);
        avatarContainer.setOccupyStatusBar(!AndroidUtilities.isTablet());
        avatarContainer.setEnabled(false);
        actionBar.addView(avatarContainer, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT, ChatHeaderUiHelper.getAvatarContainerLeftMargin(false), 0, 52, 0));
        actionBar.setOnActionModeFactorChangeListener(this::updateAvatarContainerVisibility);

        if (mode != MODE_EDITS) {
            ActionBarMenu menu = actionBar.createMenu();
            searchItem = menu.addItem(0, R.drawable.outline_header_search).setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {

                @Override
                public void onSearchCollapse() {
                    searchQuery = "";
                    searchSenderId = 0;
                    stopSenderSelection();
                    searchItem.setSearchFieldHint(getString(R.string.Search));
                    searchItem.setSearchFieldCaption(null);
                    showSearchSenderButton(false);
                    avatarContainer.setVisibility(View.VISIBLE);
                    if (searchWas) {
                        searchWas = false;
                        loadMessages(true);
                    }
                }

                @Override
                public void onSearchExpand() {
                    avatarContainer.setVisibility(View.GONE);
                    showSearchSenderButton(true);
                }

                @Override
                public void onTextChanged(EditText editText) {
                    var text = editText.getText().toString();
                    if (selectingSender) {
                        sendersListView.search(text);
                    } else if (searchSenderId == 0 && canSearchBySender() && text.equals(getString(R.string.SearchFrom))) {
                        startSenderSelection();
                    }
                }

                @Override
                public void onCaptionCleared() {
                    if (!selectingSender) {
                        startSenderSelection();
                        return;
                    }
                    stopSenderSelection();
                    showSearchSenderButton(true);
                    searchItem.setSearchFieldHint(getString(R.string.Search));
                    if (searchWas) {
                        searchWas = false;
                        searchQuery = "";
                        loadMessages(true);
                    }
                }

                @Override
                public boolean forceShowClear() {
                    return selectingSender;
                }

                @Override
                public void onSearchPressed(EditText editText) {
                    if (selectingSender) {
                        return;
                    }
                    searchWas = true;
                    searchQuery = editText.getText().toString();
                    loadMessages(true);
                }
            });
            searchItem.setSearchFieldHint(LocaleController.getString(R.string.Search));
            searchItem.setSearchPaddingStart(7);
        }

        var headerConfigured = setupMonoForumDeletedHeader();
        if (!headerConfigured && currentChat != null) {
            avatarContainer.setTitle(currentChat.title);

            if (mode == MODE_EDITS) {
                assert currentMessageObject != null;

                var subtitle = ContactsController.formatName(getMessagesController().getUserOrChat(currentMessageObject.getSenderId()));
                if (Objects.equals(subtitle, currentChat.title)) {
                    if (!TextUtils.isEmpty(currentMessageObject.messageOwner.post_author)) {
                        subtitle = currentMessageObject.messageOwner.post_author;
                    } else {
                        subtitle = LocaleController.formatDateTime(currentMessageObject.messageOwner.date, true);
                    }
                }

                avatarContainer.setSubtitle(subtitle + " (" + currentMessageObject.getRealId() + ")");
            } else if (mode == MODE_DELETED) {
                fillMessagesCount();
            }

            avatarContainer.setChatAvatar(currentChat);
        } else if (!headerConfigured && currentUser != null) {
            avatarContainer.setTitle(UserObject.isUserSelf(currentUser) ? LocaleController.getString(R.string.SavedMessages) : ContactsController.formatName(currentUser));

            if (mode == MODE_EDITS) {
                assert currentMessageObject != null;
                avatarContainer.setSubtitle(LocaleController.formatDateTime(currentMessageObject.messageOwner.date, true));
            } else if (mode == MODE_DELETED) {
                fillMessagesCount();
            }

            avatarContainer.setUserAvatar(currentUser);
        } else if (mode == MODE_FEED) {
            avatarContainer.setTitle(LocaleController.getString(R.string.EventLogFilterDeletedMessages));
            fillMessagesCount();

            var icon = context.getResources().getDrawable(R.drawable.msg_delete_filled).mutate();
            ThemeBind.drawableColorFilter(avatarContainer.getAvatarImageView(), icon, Theme.key_avatar_text, PorterDuff.Mode.SRC_IN);
            var avatarDrawable = new AvatarDrawable();
            avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_SAVED);
            avatarDrawable.setCustomIcon(icon);
            avatarContainer.getAvatarImageView().setImageDrawable(avatarDrawable);
        }

        fragmentView = new ChatActivityFragmentView(context) {

            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
                if (messageObject != null && messageObject.isRoundVideo() && messageObject.getDialogId() == getDialogId(messageObject) && messages.contains(messageObject)) {
                    MediaController.getInstance().setTextureView(createTextureView(false), aspectRatioFrameLayout, roundVideoContainer, true);
                }
            }

            @Override
            protected boolean isActionBarVisible() {
                return false;
            }

            @Override
            protected boolean isStatusBarVisible() {
                return false;
            }

            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int allHeight;
                int widthSize = MeasureSpec.getSize(widthMeasureSpec);
                int heightSize = MeasureSpec.getSize(heightMeasureSpec);

                if (navbarContentSourceWallpaper.getSource() instanceof GlassSourceBitmap) {
                    ((GlassSourceBitmap) navbarContentSourceWallpaper.getSource())
                            .setParentSize(widthSize, heightSize);
                }

                setMeasuredDimension(widthSize, heightSize);
                heightSize -= getPaddingTop();

                measureChildWithMargins(actionBar, widthMeasureSpec, 0, heightMeasureSpec, 0);
                int actionBarHeight = actionBar.getMeasuredHeight();
                if (actionBar.getVisibility() == VISIBLE) {
                    heightSize -= actionBarHeight;
                }

                int childCount = getChildCount();

                for (int i = 0; i < childCount; i++) {
                    View child = getChildAt(i);
                    if (child == null || child.getVisibility() == GONE || child == actionBar) {
                        continue;
                    }
                    if (child == chatListView || child == progressView || child instanceof TextSelectionHelper.TextSelectionOverlay) {
                        int contentWidthSpec = MeasureSpec.makeMeasureSpec(widthSize, MeasureSpec.EXACTLY);
                        int contentHeightSpec = MeasureSpec.makeMeasureSpec(recommendedAdditionalSizeY * 2 + Math.max(AndroidUtilities.dp(10), MeasureSpec.getSize(heightMeasureSpec)), MeasureSpec.EXACTLY);
                        child.measure(contentWidthSpec, contentHeightSpec);
                    } else if (child == emptyViewContainer) {
                        int contentWidthSpec = MeasureSpec.makeMeasureSpec(widthSize, MeasureSpec.EXACTLY);
                        int contentHeightSpec = MeasureSpec.makeMeasureSpec(heightSize, MeasureSpec.EXACTLY);
                        child.measure(contentWidthSpec, contentHeightSpec);
                    } else {
                        measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0);
                    }
                }
            }

            private final WallpaperBitmapProvider wallpaperBitmapProvider = new WallpaperBitmapProvider();

            @Override
            public void onUpdateBackgroundDrawable(Drawable drawable) {
                super.onUpdateBackgroundDrawable(drawable);

                final GlassSource source = wallpaperBitmapProvider.updateSourceFromBackgroundViewDrawable(drawable);
                navbarContentSourceWallpaper.setSource(source);
                if (chatActivityFadeView != null) {
                    updateFadeOverlay();
                    chatActivityFadeView.invalidate();
                }
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                final int count = getChildCount();

                for (int i = 0; i < count; i++) {
                    final View child = getChildAt(i);
                    if (child.getVisibility() == GONE) {
                        continue;
                    }
                    final LayoutParams lp = (LayoutParams) child.getLayoutParams();

                    final int width = child.getMeasuredWidth();
                    final int height = child.getMeasuredHeight();

                    int childLeft;
                    int childTop;

                    int gravity = lp.gravity;
                    if (gravity == -1) {
                        gravity = Gravity.TOP | Gravity.LEFT;
                    }

                    final int absoluteGravity = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
                    final int verticalGravity = gravity & Gravity.VERTICAL_GRAVITY_MASK;

                    switch (absoluteGravity & Gravity.HORIZONTAL_GRAVITY_MASK) {
                        case Gravity.CENTER_HORIZONTAL:
                            childLeft = (r - l - width) / 2 + lp.leftMargin - lp.rightMargin;
                            break;
                        case Gravity.RIGHT:
                            childLeft = r - width - lp.rightMargin;
                            break;
                        case Gravity.LEFT:
                        default:
                            childLeft = lp.leftMargin;
                    }

                    switch (verticalGravity) {
                        case Gravity.TOP:
                            childTop = lp.topMargin + getPaddingTop();
                            if (child != actionBar && actionBar.getVisibility() == VISIBLE) {
                                childTop += actionBar.getMeasuredHeight();
                            }
                            break;
                        case Gravity.CENTER_VERTICAL:
                            childTop = (b - t - height) / 2 + lp.topMargin - lp.bottomMargin;
                            break;
                        case Gravity.BOTTOM:
                            childTop = (b - t) - height - lp.bottomMargin;
                            break;
                        default:
                            childTop = lp.topMargin;
                    }

                    if (child == emptyViewContainer) {
                        childTop -= AndroidUtilities.dp(24) - (actionBar.getVisibility() == VISIBLE ? actionBar.getMeasuredHeight() / 2 : 0);
                    } else if (child == actionBar) {
                        childTop -= getPaddingTop();
                    } else if (child == backgroundView || child == chatActivityFadeView) {
                        childTop = 0;
                    } else if (child == chatListView || child instanceof TextSelectionHelper.TextSelectionOverlay) {
                        childTop = -recommendedAdditionalSizeY;
                    }
                    child.layout(childLeft, childTop, childLeft + width, childTop + height);
                }

                updateMessagesVisiblePart();
                notifyHeightChanged();
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (AvatarPreviewer.hasVisibleInstance()) {
                    AvatarPreviewer.getInstance().onTouchEvent(ev);
                    return true;
                }
                if (textSelectionHelper != null) {
                    TextSelectionHelper.TextSelectionOverlay selectionOverlay = textSelectionHelper.getOverlayView(getContext());
                    ev.offsetLocation(-selectionOverlay.getX(), -selectionOverlay.getY());
                    if (textSelectionHelper.isInSelectionMode() && selectionOverlay.onTouchEvent(ev)) {
                        return true;
                    } else {
                        ev.offsetLocation(selectionOverlay.getX(), selectionOverlay.getY());
                    }

                    if (selectionOverlay.checkOnTap(ev)) {
                        ev.setAction(MotionEvent.ACTION_CANCEL);
                    }
                }
                return super.dispatchTouchEvent(ev);
            }

            @Override
            protected Drawable getNewDrawable() {
                if (isPlainStyle()) {
                    return getPlainBackground();
                }
                Drawable drawable = theme == null ? null : theme.getWallpaperDrawable();
                return drawable != null ? drawable : super.getNewDrawable();
            }

            @Override
            protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                if (scrimPaintAlpha > 0) {
                    scrimPaint.setAlpha((int) (0xFF * scrimPaintAlpha));
                    canvas.drawRect(0, 0, getMeasuredWidth(), getMeasuredHeight(), scrimPaint);

                    if (scrimView != null) {
                        int count = chatListView.getChildCount();
                        for (int i = 0; i < count; i++) {
                            View child = chatListView.getChildAt(i);
                            if (child == scrimView) {
                                int c = canvas.save();
                                canvas.clipRect(
                                        chatListView.getLeft(),
                                        chatListView.getY() + chatListView.getPaddingTop() - AndroidUtilities.dp(4),
                                        chatListView.getRight(),
                                        chatListView.getBottom()
                                );
                                canvas.translate(chatListView.getX() + child.getX(), chatListView.getY() + child.getY());
                                if (child instanceof ChatMessageCell cell) {
                                    cell.drawCompactScrimRow(canvas, scrimPaintAlpha / SCRIM_ALPHA);
                                }
                                child.draw(canvas);
                                if (child instanceof ChatMessageCell cell && cell.hasOutboundsContent()) {
                                    canvas.translate(0, cell.getPaddingTopAnimated());
                                    cell.drawOutboundsContent(canvas);
                                } else if (child instanceof ChatActionCell actionCell) {
                                    actionCell.drawOutboundsContent(canvas);
                                }
                                canvas.restoreToCount(c);
                                break;
                            }
                        }
                    }

                    if (searchButtonLayout != null && searchButtonLayout.getAlpha() > 0) {
                        int c = canvas.saveLayerAlpha(
                                searchButtonLayout.getX(),
                                searchButtonLayout.getY(),
                                searchButtonLayout.getX() + searchButtonLayout.getWidth(),
                                searchButtonLayout.getY() + searchButtonLayout.getHeight(),
                                (int) (searchButtonLayout.getAlpha() * 255),
                                Canvas.ALL_SAVE_FLAG
                        );
                        canvas.translate(searchButtonLayout.getX(), searchButtonLayout.getY());
                        searchButtonLayout.draw(canvas);
                        canvas.restoreToCount(c);
                    }
                }
            }
        };

        contentView = (ChatActivityFragmentView) fragmentView;

        final ViewPositionWatcher viewPositionWatcher = new ViewPositionWatcher(contentView);

        glassBackgroundDrawableFactory.setSourceRootView(viewPositionWatcher, contentView);
        glassBackgroundDrawableFactoryFrosted.setSourceRootView(viewPositionWatcher, contentView);
        navbarContentDrawableFactory.setSourceRootView(viewPositionWatcher, contentView);
        scrimBlur3Factory.setSourceRootView(viewPositionWatcher, contentView);

        contentView.setOccupyStatusBar(!AndroidUtilities.isTablet());
        if (isPlainStyle()) {
            contentView.setBackgroundImage(getPlainBackground(), false);
        } else if (theme != null) {
            contentView.setBackgroundImage(theme.getWallpaperDrawable(), theme.isWallpaperMotion());
        } else {
            contentView.setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
        }

        actionBar.setupGlass(glassBackgroundDrawableFactory, BlurredBackgroundProviderImpl.topPanelChatActivity(theme), ChatObject.isForum(currentChat));
        ChatHeaderUiHelper.applyChatHeaderGlassStyle(actionBar);

        emptyViewContainer = new FrameLayout(context);
        emptyViewContainer.setVisibility(View.INVISIBLE);
        contentView.addView(emptyViewContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        emptyViewContainer.setOnTouchListener((v, event) -> true);

        emptyView = new TextView(context);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextColor(getThemedColor(isPlainStyle() ? Theme.key_chat_compact_actionText : Theme.key_chat_serviceText));
        emptyView.setBackground(Theme.createServiceDrawable(AndroidUtilities.dp(6), emptyView, contentView));
        emptyView.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(16), AndroidUtilities.dp(16), AndroidUtilities.dp(16));
        emptyViewContainer.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 16, 0, 16, 0));

        chatListView = new ChatListRecyclerView(context, theme) {

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                applyScrolledPosition();
                super.onLayout(changed, l, t, r, b);
            }

            @Override
            public void setTranslationY(float translationY) {
                if (translationY != getTranslationY()) {
                    super.setTranslationY(translationY);
                    updateMessagesVisiblePart();
                }
            }

            @Override
            public boolean drawChild(Canvas canvas, View child, long drawingTime) {
                if (child instanceof ChatMessageCell cell) {
                    drawRowSelectionBackground(canvas, cell);
                }
                boolean result = super.drawChild(canvas, child, drawingTime);
                if (child instanceof ChatMessageCell cell && cell.hasOutboundsContent()) {
                    canvas.save();
                    canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTopAnimated());
                    cell.drawOutboundsContent(canvas);
                    canvas.restore();
                } else if (child instanceof ChatActionCell actionCell) {
                    canvas.save();
                    canvas.translate(actionCell.getX(), actionCell.getY());
                    actionCell.drawOutboundsContent(canvas);
                    canvas.restore();
                }
                if (child instanceof ChatMessageCell cell2 && cell2.shouldDrawBoundsAnimationInParent()) {
                    MessageObject.GroupedMessagePosition position = cell2.getCurrentPosition();
                    float alpha = cell2.shouldDrawAlphaLayer() ? cell2.getAlpha() : 1f;
                    boolean selectionOnly = position != null && (position.flags & MessageObject.POSITION_FLAG_LEFT) == 0;
                    canvas.save();
                    canvas.translate(cell2.getLeft(), cell2.getY());
                    cell2.drawTime(canvas, alpha, true);
                    if (position == null || position.minX == 0 && position.minY == 0 && cell2.hasNameLayout()) {
                        cell2.drawNamesLayout(canvas, alpha);
                    }
                    cell2.drawCaptionLayout(canvas, selectionOnly, cell2.shouldDrawAlphaLayer() ? cell2.getCaptionAlpha() : 1f);
                    if (!selectionOnly) {
                        cell2.drawReactionsLayout(canvas, cell2.shouldDrawAlphaLayer() ? cell2.getGroupAlpha() : 1f, null);
                    }
                    canvas.restore();
                }
                if (child instanceof ChatMessageCell cell) {
                    if (child.getTranslationY() != 0) {
                        canvas.save();
                        canvas.translate(0, child.getTranslationY());
                    }
                    cell.drawCheckBox(canvas);
                    if (child.getTranslationY() != 0) {
                        canvas.restore();
                    }
                }
                if (child instanceof ChatMessageCell chatMessageCell) {
                    ImageReceiver imageReceiver = chatMessageCell.getAvatarImage();
                    if (imageReceiver != null) {
                        if (chatMessageCell.getMessageObject().deleted) {
                            imageReceiver.setVisible(false, false);
                            return result;
                        }

                        int top = (int) child.getY();
                        if (chatMessageCell.drawPinnedBottom()) {
                            int p;

                            ViewHolder holder = chatListView.getChildViewHolder(child);
                            p = holder.getAdapterPosition();


                            if (p >= 0) {
                                int nextPosition = p - 1;

                                holder = chatListView.findViewHolderForAdapterPosition(nextPosition);
                                if (holder != null) {
                                    imageReceiver.setVisible(false, false);
                                    return result;
                                }
                            }
                        }
                        float tx = chatMessageCell.getSlidingOffsetX() + chatMessageCell.getCheckBoxTranslation();


                        int y = (int) child.getY() + chatMessageCell.getLayoutHeight();
                        int maxY = chatListView.getMeasuredHeight() - chatListView.getPaddingBottom();
                        if (y > maxY) {
                            y = maxY;
                        }

                        if (chatMessageCell.drawPinnedTop()) {
                            int p;

                            ViewHolder holder = chatListView.getChildViewHolder(child);
                            p = holder.getAdapterPosition();

                            if (p >= 0) {
                                int tries = 0;
                                while (true) {
                                    if (tries >= 20) {
                                        break;
                                    }
                                    tries++;

                                    int prevPosition = p + 1;

                                    holder = chatListView.findViewHolderForAdapterPosition(prevPosition);
                                    if (holder != null) {
                                        top = holder.itemView.getTop();
                                        if (holder.itemView instanceof ChatMessageCell) {
                                            chatMessageCell = (ChatMessageCell) holder.itemView;
                                            if (!chatMessageCell.drawPinnedTop()) {
                                                break;
                                            } else {
                                                p = prevPosition;
                                            }
                                        } else {
                                            break;
                                        }
                                    } else {
                                        break;
                                    }
                                }
                            }
                        }
                        if (y - AndroidUtilities.dp(48) < top) {
                            y = top + AndroidUtilities.dp(48);
                        }
                        if (!chatMessageCell.drawPinnedBottom()) {
                            int cellBottom = (int) (chatMessageCell.getY() + chatMessageCell.getMeasuredHeight());
                            if (y > cellBottom) {
                                y = cellBottom;
                            }
                        }
                        canvas.save();
                        if (tx != 0) {
                            canvas.translate(tx, 0);
                        }
                        if (chatMessageCell.getCurrentMessagesGroup() != null) {
                            if (chatMessageCell.getCurrentMessagesGroup().transitionParams.backgroundChangeBounds) {
                                y -= chatMessageCell.getTranslationY();
                            }
                        }
                        imageReceiver.setImageY(y - AndroidUtilities.dp(44));
                        if (chatMessageCell.shouldDrawAlphaLayer()) {
                            imageReceiver.setAlpha(chatMessageCell.getAlpha());
                            canvas.scale(
                                    chatMessageCell.getScaleX(), chatMessageCell.getScaleY(),
                                    chatMessageCell.getX() + chatMessageCell.getPivotX(), chatMessageCell.getY() + (chatMessageCell.getHeight() >> 1)
                            );
                        } else {
                            imageReceiver.setAlpha(1f);
                        }
                        imageReceiver.setVisible(true, false);
                        imageReceiver.draw(canvas);
                        canvas.restore();
                    }
                }
                return result;
            }
        };
        chatListView.setOnItemClickListener((view, position, x, y) -> {
            if (textSelectionHelper != null && textSelectionHelper.isInSelectionMode()) {
                return;
            }
            if (textSelectionHelper != null) {
                textSelectionHelper.cancelTextSelectionRunnable();
            }
            if (isSelectionMode()) {
                processRowSelect(view, x, y);
                return;
            }
            createMenu(view, x, y);
        });
        chatListView.setOnItemLongClickListener((view, position, x, y) -> !isTextSelectionActive() && startSelectionAtPosition(view, position, x, y));
        chatListView.setTag(1);
        chatListView.setVerticalScrollBarEnabled(!SharedConfig.chatBlurEnabled());
        chatListView.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        chatListView.setDisableHighlightState(true);
        chatListView.setAdapter(chatAdapter = new ChatActivityAdapter(context));
        chatListView.setClipToPadding(false);
        chatListView.setPadding(0,
                recommendedAdditionalSizeY + AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight() + AndroidUtilities.dp(4), 0,
                recommendedAdditionalSizeY + AndroidUtilities.dp(3));
        chatListView.setItemAnimator(chatListItemAnimator = new ChatListItemAnimator(null, chatListView, theme) {

            int scrollAnimationIndex = -1;
            Runnable finishRunnable;

            public void onAnimationStart() {
                if (scrollAnimationIndex == -1) {
                    scrollAnimationIndex = getNotificationCenter().setAnimationInProgress(scrollAnimationIndex, null, false);
                }
                if (finishRunnable != null) {
                    AndroidUtilities.cancelRunOnUIThread(finishRunnable);
                    finishRunnable = null;
                }
                if (BuildVars.LOGS_ENABLED) {
                    AyuLog.d("admin logs chatItemAnimator disable notifications");
                }

                updateMessagesVisiblePart();
            }

            @Override
            protected void onAllAnimationsDone() {
                super.onAllAnimationsDone();
                if (finishRunnable != null) {
                    AndroidUtilities.cancelRunOnUIThread(finishRunnable);
                }
                AndroidUtilities.runOnUIThread(finishRunnable = () -> {
                    if (scrollAnimationIndex != -1) {
                        getNotificationCenter().onAnimationFinish(scrollAnimationIndex);
                        scrollAnimationIndex = -1;
                    }
                    if (BuildVars.LOGS_ENABLED) {
                        AyuLog.d("admin logs chatItemAnimator enable notifications");
                    }
                    updateMessagesVisiblePart();
                });
            }
        });
        chatListView.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(@androidx.annotation.NonNull View view) {
                if (view instanceof ChatMessageCell cell) {
                    updateCellSelection(cell, false);
                }
            }

            @Override
            public void onChildViewDetachedFromWindow(@androidx.annotation.NonNull View view) {
            }
        });
        chatListView.setLayoutAnimation(null);
        chatLayoutManager = new LinearLayoutManager(context) {
            @Override
            public boolean supportsPredictiveItemAnimations() {
                return true;
            }

            @Override
            protected void calculateExtraLayoutSpace(RecyclerView.State state, int[] extraLayoutSpace) {
                super.calculateExtraLayoutSpace(state, extraLayoutSpace);
                extraLayoutSpace[0] = Math.max(extraLayoutSpace[0], ActionBar.getCurrentActionBarHeight() + AndroidUtilities.statusBarHeight);
            }

            @Override
            public void smoothScrollToPosition(RecyclerView recyclerView, RecyclerView.State state, int position) {
                LinearSmoothScrollerCustom linearSmoothScroller = new LinearSmoothScrollerCustom(recyclerView.getContext(), LinearSmoothScrollerCustom.POSITION_END);
                linearSmoothScroller.setTargetPosition(position);
                startSmoothScroll(linearSmoothScroller);
            }
        };
        chatLayoutManager.setOrientation(LinearLayoutManager.VERTICAL);
        chatLayoutManager.setReverseLayout(true);
        chatListView.setLayoutManager(chatLayoutManager);
        chatScrollHelper = new RecyclerAnimationScrollHelper(chatListView, chatLayoutManager);
        contentView.addView(chatListView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        textSelectionHelper.setCallback(new TextSelectionHelper.Callback() {
            @Override
            public void onStateChanged(boolean isSelected) {
                updatePagedownButtonVisibility(true);
            }

            @Override
            public void onTextCopied() {
                hideActionMode();
                if (undoView != null) {
                    undoView.showWithAction(0, UndoView.ACTION_TEXT_COPIED, null);
                }
            }
        });
        View textSelectionOverlay = textSelectionHelper.getOverlayView(context);
        if (textSelectionOverlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) textSelectionOverlay.getParent()).removeView(textSelectionOverlay);
        }
        contentView.addView(textSelectionOverlay);
        textSelectionHelper.setParentView(chatListView);
        chatListView.setOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    scrollingFloatingDate = true;
                    checkTextureViewPosition = true;
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    scrollingFloatingDate = false;
                    checkTextureViewPosition = false;
                    hideFloatingDateView(true);
                    if (textSelectionHelper != null) {
                        textSelectionHelper.stopScrolling();
                    }
                }
            }

            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                chatListView.invalidate();
                if (dy != 0 && scrollingFloatingDate && !currentFloatingTopIsNotMessage) {
                    if (floatingDateView.getTag() == null) {
                        if (floatingDateAnimation != null) {
                            floatingDateAnimation.cancel();
                        }
                        floatingDateView.setTag(1);
                        floatingDateAnimation = new AnimatorSet();
                        floatingDateAnimation.setDuration(150);
                        floatingDateAnimation.playTogether(ObjectAnimator.ofFloat(floatingDateView, "alpha", 1.0f));
                        floatingDateAnimation.addListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                if (animation.equals(floatingDateAnimation)) {
                                    floatingDateAnimation = null;
                                }
                            }
                        });
                        floatingDateAnimation.start();
                    }
                }
                if (textSelectionHelper != null) {
                    textSelectionHelper.onParentScrolled();
                }
                if (dy > 0) {
                    pagedownScrollAccumulator = 0;
                    pagedownHidden = false;
                    updatePagedownButtonVisibility(true);
                } else if (dy < 0) {
                    pagedownScrollAccumulator -= dy;
                    if (pagedownScrollAccumulator > AndroidUtilities.dp(42)) {
                        pagedownHidden = true;
                        updatePagedownButtonVisibility(true);
                    }
                }
                checkScrollForLoad(true);
                updateMessagesVisiblePart();
                if (isSelectionMode()) {
                    updateSelectionVisibleRows();
                }
            }
        });
        glassEngine.addScrolledView(chatListView);
        chatListView.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(Rect outRect, View view, RecyclerView parent, RecyclerView.State state) {
                outRect.setEmpty();
                if (!isPlainStyle()) {
                    return;
                }
                if (view instanceof ChatActionCell) {
                    outRect.top = outRect.bottom = AndroidUtilities.dp(ChatActivity.PLAIN_SERVICE_GAP);
                } else if (view instanceof ChatMessageCell cell) {
                    updatePlainSpacing(cell, parent.getChildAdapterPosition(view) - chatAdapter.messagesStartRow);
                    outRect.top = cell.getCompactMessageSpacing();
                }
            }
        });
        if (scrollToPositionOnRecreate != -1) {
            chatLayoutManager.scrollToPositionWithOffset(scrollToPositionOnRecreate, scrollToOffsetOnRecreate);
            scrollToPositionOnRecreate = -1;
        }

        chatActivityFadeView = new ChatActivityFadeView(context);
        chatActivityFadeView.setup(navbarContentDrawableFactory);
        updateFadeOverlay();
        ChatHeaderUiHelper.setupChatTopFade(chatActivityFadeView, actionBar, getThemedColor(ChatHeaderUiHelper.getChatFadeColorKey()), AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight() + AndroidUtilities.dp(2));
        chatActivityFadeView.setFadeZoneBottom(AndroidUtilities.navigationBarHeight);
        chatActivityFadeView.setFadeHeightBottom(AndroidUtilities.dp(60));
        contentView.addView(chatActivityFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        progressView = new FrameLayout(context);
        progressView.setVisibility(View.INVISIBLE);
        contentView.addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));

        progressView2 = new View(context);
        progressView2.setBackground(Theme.createServiceDrawable(AndroidUtilities.dp(18), progressView2, contentView));
        progressView.addView(progressView2, LayoutHelper.createFrame(36, 36, Gravity.CENTER));

        progressBar = new RadialProgressView(context, theme);
        progressBar.setSize(AndroidUtilities.dp(28));
        progressBar.setProgressColor(getThemedColor(isPlainStyle() ? Theme.key_chat_compact_progress : Theme.key_chat_serviceText));
        progressView.addView(progressBar, LayoutHelper.createFrame(32, 32, Gravity.CENTER));

        floatingDateView = new ChatActionCell(context, false, theme);
        floatingDateView.setAlpha(0.0f);
        floatingDateView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        contentView.addView(floatingDateView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 4, 0, 0));

        var pagedownSourceColor = new GlassSourceColor();
        pagedownSourceColor.setColor(Color.TRANSPARENT);
        var pagedownBackgroundDrawableFactory = new BlurredBackgroundDrawableViewFactory(pagedownSourceColor);
        var pagedownColorProvider = new BlurredBackgroundColorProviderThemed(getResourceProvider(), Theme.key_chat_messagePanelBackground);
        searchButtonLayout = new ChatActivitySideControlsButtonsLayout(context, getResourceProvider(), pagedownColorProvider, pagedownBackgroundDrawableFactory);
        searchButtonLayout.setOnClickListener((buttonId, v) -> {
            if (buttonId == ChatActivitySideControlsButtonsLayout.BUTTON_PAGE_DOWN) {
                onPageDownClicked();
            }
        });
        searchButtonLayout.setClipChildren(false);
        searchButtonLayout.setClipToPadding(false);
        contentView.setClipChildren(false);
        contentView.setClipToPadding(false);
        contentView.addView(searchButtonLayout, LayoutHelper.createFrame(57, 300, Gravity.RIGHT | Gravity.BOTTOM, 0, 0, 0, 0));
        if (canSearchBySender()) {
            searchSenderButton = ChatActivityBlurredRoundPageDownButton.create(context, 56, 48, getResourceProvider(), pagedownBackgroundDrawableFactory, pagedownColorProvider, R.drawable.msg_usersearch);
            searchSenderButton.setContentDescription(getString(R.string.AccDescrSearchByUser));
            searchSenderButton.setVisibility(View.GONE);
            searchSenderButton.setOnClickListener(v -> startSenderSelection());
            searchSenderButton.setPivotX(AndroidUtilities.dp(28));
            searchSenderButton.setPivotY(AndroidUtilities.dp(36));
            // the container moves and the button scales: with both on one view the pressed button slips from under the finger on some devices
            searchSenderLayout = new FrameLayout(context);
            searchSenderLayout.setClipChildren(false);
            searchSenderLayout.addView(searchSenderButton, LayoutHelper.createFrame(56, 64));
            contentView.addView(searchSenderLayout, LayoutHelper.createFrame(56, 64, Gravity.LEFT | Gravity.BOTTOM));

            sendersListView = new AyuSendersListView(context, getResourceProvider(), this::searchBySender);
            contentView.addView(sendersListView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM, 7, 0, 7, 7));
        }
        updatePagedownButtonPosition();

        contentView.addView(actionBar);

        chatAdapter.updateRows();
        if (loading && messages.isEmpty()) {
            AndroidUtilities.updateViewVisibilityAnimated(progressView, true, 0.3f, true);
            chatListView.setEmptyView(null);
        } else {
            AndroidUtilities.updateViewVisibilityAnimated(progressView, false, 0.3f, true);
            chatListView.setEmptyView(emptyViewContainer);
        }
        chatListView.setAnimateEmptyView(true, RecyclerListView.EMPTY_VIEW_ANIMATION_TYPE_ALPHA_SCALE);

        undoView = new UndoView(context, null, false, theme);
        contentView.addView(undoView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT, 8, 0, 8, 8));

        updateEmptyPlaceholder();

        return fragmentView;
    }

    private void closeMenu() {
        if (scrimPopupWindow != null) {
            scrimPopupWindow.dismiss();
        }
        dimBehindView(null, false);
    }

    private void dimBehindView(View view, boolean enable) {
        if (enable) {
            scrimView = view;
        }
        contentView.invalidate();
        chatListView.invalidate();

        if (scrimAnimatorSet != null) {
            scrimAnimatorSet.removeAllListeners();
            scrimAnimatorSet.cancel();
        }

        float targetAlpha = enable ? SCRIM_ALPHA : 0f;

        scrimAnimatorSet = new AnimatorSet();
        ValueAnimator alphaAnimator = ValueAnimator.ofFloat(scrimPaintAlpha, targetAlpha);
        alphaAnimator.addUpdateListener(a -> {
            scrimPaintAlpha = (float) a.getAnimatedValue();
            if (contentView != null) {
                contentView.invalidate();
            }
        });

        if (searchButtonLayout != null) {
            ObjectAnimator buttonAnimator = ObjectAnimator.ofFloat(searchButtonLayout, View.ALPHA, enable ? 0f : 1f);
            scrimAnimatorSet.playTogether(alphaAnimator, buttonAnimator);
        } else {
            scrimAnimatorSet.playTogether(alphaAnimator);
        }
        scrimAnimatorSet.setInterpolator(CubicBezierInterpolator.DEFAULT);
        scrimAnimatorSet.setDuration(enable ? 150 : 220);
        scrimAnimatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!enable) {
                    scrimView = null;
                    contentView.invalidate();
                    chatListView.invalidate();
                }
            }
        });
        scrimAnimatorSet.start();
    }

    private boolean createMenu(View v) {
        return createMenu(v, 0, 0);
    }

    private boolean createMenu(View v, float x, float y) {
        MessageObject message = null;
        if (v instanceof ChatMessageCell) {
            message = ((ChatMessageCell) v).getMessageObject();
        } else if (v instanceof ChatActionCell) {
            message = ((ChatActionCell) v).getMessageObject();
        }
        if (message == null) {
            return false;
        }
        if (message.type == TYPE_DATE) {
            return false;
        }
        final int type = getMessageType(message);
        selectedObject = message;
        if (getParentActivity() == null) {
            return false;
        }
        if (scrimPopupWindow != null) {
            closeMenu();
            return false;
        }

        ArrayList<CharSequence> items = new ArrayList<>();
        final ArrayList<Integer> options = new ArrayList<>();
        final ArrayList<Integer> icons = new ArrayList<>();

        if (chatActivity != null && chatActivity.canSendMessage()) {
            items.add(LocaleController.getString(R.string.Reply));
            options.add(OPTION_REPLY);
            icons.add(R.drawable.menu_reply);
        }

        items.add(LocaleController.getString(R.string.Forward));
        options.add(OPTION_FORWARD);
        icons.add(R.drawable.msg_forward);

        if (selectedObject.type == MessageObject.TYPE_TEXT || selectedObject.caption != null) {
            items.add(LocaleController.getString(R.string.Copy));
            icons.add(R.drawable.msg_copy);
            options.add(OPTION_COPY);
        }
        if (type == 3) {
            if (selectedObject.messageOwner.media instanceof TLRPC.TL_messageMediaWebPage && MessageObject.isNewGifDocument(selectedObject.messageOwner.media.webpage.document)) {
                items.add(LocaleController.getString(R.string.SaveToGIFs));
                icons.add(R.drawable.msg_gif);
                options.add(OPTION_SAVE_TO_GIFS);
            }
        } else if (type == 4) {
            if (selectedObject.isVideo()) {
                items.add(LocaleController.getString(R.string.SaveToGallery));
                icons.add(R.drawable.msg_gallery);
                options.add(OPTION_SAVE_TO_GALLERY);
                items.add(LocaleController.getString(R.string.ShareFile));
                icons.add(R.drawable.msg_share);
                options.add(OPTION_SHARE);
            } else if (selectedObject.isMusic()) {
                items.add(LocaleController.getString(R.string.SaveToMusic));
                icons.add(R.drawable.msg_download);
                options.add(OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC);
                items.add(LocaleController.getString(R.string.ShareFile));
                icons.add(R.drawable.msg_share);
                options.add(OPTION_SHARE);
            } else if (selectedObject.getDocument() != null) {
                if (MessageObject.isNewGifDocument(selectedObject.getDocument())) {
                    items.add(LocaleController.getString(R.string.SaveToGIFs));
                    icons.add(R.drawable.msg_gif);
                    options.add(OPTION_SAVE_TO_GIFS);
                }
                items.add(LocaleController.getString(R.string.SaveToDownloads));
                icons.add(R.drawable.msg_download);
                options.add(OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC);
                items.add(LocaleController.getString(R.string.ShareFile));
                icons.add(R.drawable.msg_share);
                options.add(OPTION_SHARE);
            } else {
                items.add(LocaleController.getString(R.string.SaveToGallery));
                icons.add(R.drawable.msg_gallery);
                options.add(OPTION_SAVE_TO_GALLERY);
            }
        } else if (type == 5) {
            items.add(LocaleController.getString(R.string.ApplyLocalizationFile));
            icons.add(R.drawable.msg_language);
            options.add(OPTION_APPLY_FILE);
            items.add(LocaleController.getString(R.string.SaveToDownloads));
            icons.add(R.drawable.msg_download);
            options.add(OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC);
            items.add(LocaleController.getString(R.string.ShareFile));
            icons.add(R.drawable.msg_share);
            options.add(OPTION_SHARE);
        } else if (type == 10) {
            items.add(LocaleController.getString(R.string.ApplyThemeFile));
            icons.add(R.drawable.msg_theme);
            options.add(OPTION_APPLY_FILE);
            items.add(LocaleController.getString(R.string.SaveToDownloads));
            icons.add(R.drawable.msg_download);
            options.add(OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC);
            items.add(LocaleController.getString(R.string.ShareFile));
            icons.add(R.drawable.msg_share);
            options.add(OPTION_SHARE);
        } else if (type == 6) {
            items.add(LocaleController.getString(R.string.SaveToGallery));
            icons.add(R.drawable.msg_gallery);
            options.add(OPTION_SAVE_TO_GALLERY2);
            items.add(LocaleController.getString(R.string.SaveToDownloads));
            icons.add(R.drawable.msg_download);
            options.add(OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC);
            items.add(LocaleController.getString(R.string.ShareFile));
            icons.add(R.drawable.msg_share);
            options.add(OPTION_SHARE);
        } else if (type == 7) {
            if (selectedObject.isMask()) {
                items.add(LocaleController.getString(R.string.AddToMasks));
            } else {
                items.add(LocaleController.getString(R.string.AddToStickers));
            }
            icons.add(R.drawable.msg_sticker);
            options.add(OPTION_SAVE_STICKER);
        } else if (type == 8) {
            long uid = selectedObject.messageOwner.media.user_id;
            TLGen_User user = null;
            if (uid != 0) {
                user = MessagesController.getInstance(currentAccount).getUser(uid);
            }
            if (user != null && user.id != UserConfig.getInstance(currentAccount).getClientUserId() && ContactsController.getInstance(currentAccount).contactsDict.get(user.id) == null) {
                items.add(LocaleController.getString(R.string.AddContactTitle));
                icons.add(R.drawable.msg_addcontact);
                options.add(OPTION_ADD_CONTACT);
            }
            if (!TextUtils.isEmpty(selectedObject.messageOwner.media.phone_number)) {
                items.add(LocaleController.getString(R.string.Copy));
                icons.add(R.drawable.msg_copy);
                options.add(OPTION_COPY_PHONE);
                items.add(LocaleController.getString(R.string.Call));
                icons.add(R.drawable.msg_calls);
                options.add(OPTION_CALL);
            }
        }

        if (mode != MODE_EDITS) {
            if (selectedObject.messageOwner != null
                    && (selectedObject.isEdited() || selectedObject.messageOwner.edit_date != 0)
                    && getAyuMessagesController().hasAnyRevisions(getDialogId(selectedObject), selectedObject.messageOwner.id)) {
                items.add(LocaleController.getString(R.string.EditsHistoryMenuText));
                options.add(AyuConstants.OPTION_EDITS_HISTORY);
                icons.add(R.drawable.msg_log);
            }

            items.add(LocaleController.getString(R.string.ShowInChat));
            options.add(OPTION_SHOW_IN_CHAT);
            icons.add(R.drawable.msg_view_file);

            items.add(LocaleController.getString(R.string.Delete));
            options.add(OPTION_DELETE);
            icons.add(R.drawable.msg_delete);
        }

        items.add(LocaleController.getString(R.string.Details));
        options.add(OPTION_DETAILS);
        icons.add(R.drawable.msg_info);

        Runnable proceed = () -> {
            if (options.isEmpty()) {
                return;
            }

            ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(getParentActivity(), R.drawable.popup_fixed_alert, theme, ActionBarPopupWindow.ActionBarPopupWindowLayout.FLAG_USE_SWIPEBACK);
            popupLayout.setMinimumWidth(AndroidUtilities.dp(200));
            Rect backgroundPaddings = new Rect();
            Drawable shadowDrawable = getParentActivity().getResources().getDrawable(R.drawable.popup_fixed_alert).mutate();
            shadowDrawable.getPadding(backgroundPaddings);
            popupLayout.setBackgroundColor(getThemedColor(Theme.key_actionBarDefaultSubmenuBackground));
            final boolean glassMenu = GlassMenuHelper.isEnabled(currentAccount, theme);
            final int menuSeparatorColor = GlassMenuHelper.separatorColor(glassMenu, theme);
            if (glassMenu) {
                GlassMenuHelper.applyToPopup(scrimBlur3Factory, theme, popupLayout);
            }

            for (int a = 0, N = items.size(); a < N; ++a) {
                if (options.get(a) == null) {
                    popupLayout.addView(new ActionBarPopupWindow.GapView(getContext(), theme), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
                } else {
                    ActionBarMenuSubItem cell = new ActionBarMenuSubItem(getParentActivity(), a == 0, a == N - 1, theme);
                    cell.setMinimumWidth(AndroidUtilities.dp(200));
                    cell.setTextAndIcon(items.get(a), icons.get(a));
                    final Integer option = options.get(a);
                    popupLayout.addView(cell);
                    final int i = a;
                    cell.setOnClickListener(v1 -> {
                        if (selectedObject == null || i >= options.size()) {
                            return;
                        }
                        processSelectedOption(option, options, popupLayout, cell);
                    });
                    if (option == OPTION_DETAILS) {
                        MessageDetailsPopupWrapper messageDetailsPopup = new MessageDetailsPopupWrapper(this, popupLayout.getSwipeBack(), selectedObject, theme) {
                            @Override
                            protected void copy(String text) {
                                if (AndroidUtilities.addToClipboard(text)) {
                                    BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(LocaleController.getString(R.string.TextCopied)).show();
                                }
                            }
                        };
                        int foregroundIndex = popupLayout.addViewToSwipeBack(messageDetailsPopup.swipeBack);
                        cell.setRightIcon(R.drawable.msg_arrowright);
                        cell.setOnClickListener(view -> {
                            if (selectedObject == null || getParentActivity() == null) {
                                return;
                            }
                            popupLayout.getSwipeBack().openForeground(foregroundIndex);
                        });
                    }
                }
            }

            if (selectedObject.contentType == ChatItemType.MESSAGE) {
                AnimatedEmojiSpan[] animatedEmojiSpans1 = selectedObject.messageText instanceof Spanned ? ((Spanned) selectedObject.messageText).getSpans(0, selectedObject.messageText.length(), AnimatedEmojiSpan.class) : null;
                CharSequence caption = selectedObject.caption;
                AnimatedEmojiSpan[] animatedEmojiSpans2 = caption instanceof Spanned ? ((Spanned) caption).getSpans(0, caption.length(), AnimatedEmojiSpan.class) : null;
                int animatedEmojiCount = (animatedEmojiSpans1 == null ? 0 : animatedEmojiSpans1.length) + (animatedEmojiSpans2 == null ? 0 : animatedEmojiSpans2.length);
                if (animatedEmojiCount > 0) {
                    ArrayList<TLGen_InputStickerSet> stickerSets = new ArrayList<>();
                    int firstCount = (animatedEmojiSpans1 == null ? 0 : animatedEmojiSpans1.length);
                    for (int i = 0; i < animatedEmojiCount; ++i) {
                        AnimatedEmojiSpan span = i < firstCount ? animatedEmojiSpans1[i] : animatedEmojiSpans2[i - firstCount];
                        if (span == null || span.standard) {
                            continue;
                        }
                        TLRPC.Document document = span.document == null ? AnimatedEmojiDrawable.findDocument(currentAccount, span.documentId) : span.document;
                        TLGen_InputStickerSet stickerSet = MessageObject.getInputStickerSet(document);
                        if (stickerSet == null) {
                            continue;
                        }
                        boolean found = false;
                        for (int j = 0; j < stickerSets.size(); ++j) {
                            if (stickerSets.get(j).id == stickerSet.id) {
                                found = true;
                                break;
                            }
                        }
                        if (!found) {
                            stickerSets.add(stickerSet);
                        }
                    }

                    if (!stickerSets.isEmpty() && !getMessagesController().premiumFeaturesBlocked()) {
                        ActionBarPopupWindow.GapView gap = new ActionBarPopupWindow.GapView(contentView.getContext(), theme);
                        gap.setDividerVisible(false);
                        popupLayout.addView(gap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));

                        View button = new MessageContainsEmojiButton(currentAccount, contentView.getContext(), theme, stickerSets, MessageContainsEmojiButton.EMOJI_TYPE);
                        button.setOnClickListener(e -> {
                            EmojiPacksAlert alert = new EmojiPacksAlert(AyuMessageHistory.this, getParentActivity(), theme, stickerSets);
                            closeMenu();
                            showDialog(alert);
                        });
                        popupLayout.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                        popupLayout.precalculateHeight();
                    }
                }
            }

            if (glassMenu) {
                GlassMenuHelper.applyToGaps(popupLayout, menuSeparatorColor);
            }

            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setOnClickListener(e -> closeMenu());
            }

            ChatScrimPopupContainerLayout scrimPopupContainerLayout = new ChatScrimPopupContainerLayout(contentView.getContext()) {
                @Override
                public boolean dispatchKeyEvent(KeyEvent event) {
                    if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getRepeatCount() == 0) {
                        closeMenu();
                    }
                    return super.dispatchKeyEvent(event);
                }

                @Override
                public boolean dispatchTouchEvent(MotionEvent ev) {
                    boolean b = super.dispatchTouchEvent(ev);
                    if (ev.getAction() == MotionEvent.ACTION_DOWN && !b) {
                        closeMenu();
                    }
                    return b;
                }
            };
            scrimPopupContainerLayout.addView(popupLayout, LayoutHelper.createLinearRelatively(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT, 0, 0, 0, 0));
            scrimPopupContainerLayout.setPopupWindowLayout(popupLayout);

            scrimPopupWindow = new ActionBarPopupWindow(scrimPopupContainerLayout, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT) {
                @Override
                public void dismiss() {
                    super.dismiss();
                    if (scrimPopupWindow != this) {
                        return;
                    }
                    Bulletin.hideVisible();
                    scrimPopupWindow = null;
                    dimBehindView(null, false);
                }
            };
            scrimPopupWindow.setPauseNotifications(true);
            scrimPopupWindow.setDismissAnimationDuration(220);
            scrimPopupWindow.setOutsideTouchable(true);
            scrimPopupWindow.setClippingEnabled(true);
            scrimPopupWindow.setAnimationStyle(R.style.PopupContextAnimation);
            scrimPopupWindow.setFocusable(true);
            scrimPopupContainerLayout.measure(View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(1000), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(1000), View.MeasureSpec.AT_MOST));
            scrimPopupWindow.setInputMethodMode(ActionBarPopupWindow.INPUT_METHOD_NOT_NEEDED);
            scrimPopupWindow.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            scrimPopupWindow.getContentView().setFocusableInTouchMode(true);
            popupLayout.setFitItems(true);

            int popupX = v.getLeft() + (int) x - scrimPopupContainerLayout.getMeasuredWidth() + backgroundPaddings.left - AndroidUtilities.dp(28);
            if (popupX < AndroidUtilities.dp(6)) {
                popupX = AndroidUtilities.dp(6);
            } else if (popupX > chatListView.getMeasuredWidth() - AndroidUtilities.dp(6) - scrimPopupContainerLayout.getMeasuredWidth()) {
                popupX = chatListView.getMeasuredWidth() - AndroidUtilities.dp(6) - scrimPopupContainerLayout.getMeasuredWidth();
            }
            if (AndroidUtilities.isTablet()) {
                int[] location = new int[2];
                fragmentView.getLocationInWindow(location);
                popupX += location[0];
            }
            int totalHeight = contentView.getHeight();
            int height = scrimPopupContainerLayout.getMeasuredHeight() + AndroidUtilities.dp(48);
            int keyboardHeight = contentView.measureKeyboardHeight();
            if (keyboardHeight > AndroidUtilities.dp(20)) {
                totalHeight += keyboardHeight;
            }
            int popupY;
            if (height < totalHeight) {
                popupY = (int) (chatListView.getY() + v.getTop() + y);
                if (height - backgroundPaddings.top - backgroundPaddings.bottom > AndroidUtilities.dp(240)) {
                    popupY += AndroidUtilities.dp(240) - height;
                }
                if (popupY < chatListView.getY() + AndroidUtilities.dp(24)) {
                    popupY = (int) (chatListView.getY() + AndroidUtilities.dp(24));
                } else if (popupY > totalHeight - height - AndroidUtilities.dp(8)) {
                    popupY = totalHeight - height - AndroidUtilities.dp(8);
                }
            } else {
                popupY = inBubbleMode ? 0 : AndroidUtilities.statusBarHeight;
            }
            final int finalPopupX = popupX;
            final int finalPopupY = popupY;
            scrimPopupContainerLayout.setMaxHeight(totalHeight - popupY);
            if (glassMenu) {
                GlassMenuHelper.captureBlur(currentAccount, theme, scrimBlur3SourceBitmap, scrimBlur3Factory, fragmentView);
            }
            scrimPopupWindow.showAtLocation(chatListView, Gravity.LEFT | Gravity.TOP, finalPopupX, finalPopupY);
            dimBehindView(v, true);
        };
        proceed.run();

        return true;
    }

    private TextureView createTextureView(boolean add) {
        if (parentLayout == null) {
            return null;
        }
        if (roundVideoContainer == null) {
            roundVideoContainer = new FrameLayout(getParentActivity()) {
                @Override
                public void setTranslationY(float translationY) {
                    super.setTranslationY(translationY);
                    contentView.invalidate();
                }
            };
            roundVideoContainer.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, AndroidUtilities.roundPlayingMessageSize(false, false), AndroidUtilities.roundPlayingMessageSize(false, false));
                }
            });
            roundVideoContainer.setClipToOutline(true);
            roundVideoContainer.setWillNotDraw(false);

            aspectRatioFrameLayout = new AspectRatioFrameLayout(getParentActivity());
            aspectRatioFrameLayout.setBackgroundColor(0);
            if (add) {
                roundVideoContainer.addView(aspectRatioFrameLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));
            }

            videoTextureView = new TextureView(getParentActivity());
            videoTextureView.setOpaque(false);
            aspectRatioFrameLayout.addView(videoTextureView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
        if (roundVideoContainer.getParent() == null) {
            contentView.addView(roundVideoContainer, 1, new FrameLayout.LayoutParams(AndroidUtilities.roundPlayingMessageSize(false, false), AndroidUtilities.roundPlayingMessageSize(false, false)));
        }
        aspectRatioFrameLayout.setDrawingReady(false);
        return videoTextureView;
    }

    private void openForward(ArrayList<MessageObject> messagesToForward) {
        if (messagesToForward == null || messagesToForward.isEmpty()) {
            return;
        }
        forwardingMessages.clear();
        boolean hasInvoice = false;
        int hasPoll = 0;
        for (MessageObject message : messagesToForward) {
            message.messageOwner.ayuDeleted = true;
            forwardingMessages.add(message);
            if (message.isTodo()) {
                hasPoll = 3;
            } else if (message.isPoll()) {
                hasPoll = message.isPublicPoll() ? 2 : 1;
            }
            if (message.isInvoice()) {
                hasInvoice = true;
            }
        }

        Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
        args.putInt("messagesCount", forwardingMessages.size());
        args.putInt("hasPoll", hasPoll);
        if (ChatObject.isMonoForum(currentChat) && ChatObject.canManageMonoForum(currentAccount, currentChat) && currentChat.linked_monoforum_id != 0) {
            args.putLong("forward_into_channel", -currentChat.linked_monoforum_id);
        }
        args.putBoolean("hasInvoice", hasInvoice);
        args.putBoolean("canSelectTopics", true);
        writeForwardParams(args);
        DialogsActivity fragment = new DialogsActivity(args);
        fragment.setDelegate(this);
        presentFragment(fragment);
    }

    private void deleteSelectedMessages() {
        ArrayList<Long> keys = getSelectedKeysSorted();
        if (keys.isEmpty()) {
            return;
        }
        var feedMessages = mode == MODE_FEED ? getSelectedMessagesSorted() : null;
        var dialogId = getDialogId();
        var controller = getAyuMessagesController();
        var deletedMode = mode == MODE_DELETED;
        hideActionMode();
        ChatUtils.utilsQueue.postRunnable(() -> {
            if (feedMessages != null) {
                var wrapper = controller.wrapDelete();
                for (var message : feedMessages) {
                    wrapper.deleteMessage(message.getDialogId(), message.getId());
                }
                wrapper.commit();
            } else if (deletedMode) {
                var wrapper = controller.wrapDelete();
                for (Long key : keys) {
                    wrapper.deleteMessage(dialogId, key.intValue());
                }
                wrapper.commit();
            } else {
                for (Long key : keys) {
                    controller.deleteRevision(dialogId, key);
                }
            }
            AndroidUtilities.runOnUIThread(() -> loadMessages(true));
        });
    }

    private void removeMessage(MessageObject message) {
        int index = messages.indexOf(message);
        if (index < 0) {
            return;
        }
        messages.remove(index);
        Long key = messageHistoryKeys.remove(message);
        if (key != null) {
            messagesDict.remove(key);
        }
        chatAdapter.notifyItemRemoved(chatAdapter.messagesStartRow + index);

        var dateKey = getDateKey(message);
        var dayMessages = messagesByDays.get(dateKey);
        if (dayMessages != null) {
            dayMessages.remove(message);
            if (dayMessages.isEmpty()) {
                messagesByDays.remove(dateKey);
                if (index < messages.size() && messages.get(index).isDateObject) {
                    messages.remove(index);
                    chatAdapter.notifyItemRemoved(chatAdapter.messagesStartRow + index);
                }
            }
        }
        if (mode == MODE_FEED && index > 0) {
            // the name may have been on the removed message
            chatAdapter.notifyItemChanged(chatAdapter.messagesStartRow + index - 1);
        }
        fillMessagesCount();
    }

    @Override
    public boolean didSelectDialogs(DialogsActivity fragment, ArrayList<MessagesStorage.TopicKey> dids, CharSequence message, boolean param, boolean notify, int scheduleDate, int scheduleRepeatPeriod, TopicsFragment topicsFragment) {
        ArrayList<MessageObject> fmessages = getForwardingMessages();
        if (dids == null || dids.isEmpty() || fmessages.isEmpty()) {
            return false;
        }
        for (int j = 0; j < dids.size(); j++) {
            TLGen_Chat chat = getMessagesController().getChat(-dids.get(j).dialogId);
            if (chat != null) {
                for (int i = 0; i < fmessages.size(); i++) {
                    int sendError = SendMessagesHelper.canSendMessageToChat(chat, fmessages.get(i));
                    if (sendError != 0) {
                        AlertsCreator.showSendMediaAlert(sendError, fragment, null);
                        return false;
                    }
                }
            }
        }

        return !AlertsCreator.ensurePaidMessagesMultiConfirmationTopicKeys(currentAccount, dids, fmessages.size() + (TextUtils.isEmpty(message) ? 0 : 1), prices -> {
            finishForwardSelection();
            for (int a = 0; a < dids.size(); a++) {
                long did = dids.get(a).dialogId;
                Long price = prices == null ? 0L : prices.get(did);
                if (!TextUtils.isEmpty(message)) {
                    SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(message.toString(), did, null, null, null, true, null, null, null, notify, scheduleDate, scheduleRepeatPeriod, null, false);
                    params.payStars = price == null ? 0 : price;
                    getSendMessagesHelper().sendMessage(params);
                }
                getSendMessagesHelper().sendMessage(fmessages, did, false, false, notify, scheduleDate, scheduleRepeatPeriod, null, -1, price == null ? 0 : price, 0, null);
            }
            fragment.finishFragment();
            showForwardedUndo(dids, fmessages.size());
        });
    }

    private void finishForwardSelection() {
        forwardingMessages.clear();
        if (isSelectionMode()) {
            hideActionMode();
        }
    }

    private void showForwardedUndo(ArrayList<MessagesStorage.TopicKey> dids, int count) {
        if (undoView == null) {
            return;
        }
        if (dids.size() == 1) {
            if (!BulletinFactory.of(AyuMessageHistory.this).showForwardedBulletinWithTag(dids.get(0).dialogId, count)) {
                undoView.showWithAction(dids.get(0).dialogId, UndoView.ACTION_FWD_MESSAGES, count);
            }
        } else {
            undoView.showWithAction(0, UndoView.ACTION_FWD_MESSAGES, count, dids.size(), null, null);
        }
    }

    private void processSelectedOption(int option, ArrayList<Integer> options, ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout, ActionBarMenuSubItem cell) {
        if (selectedObject == null) {
            return;
        }
        switch (option) {
            case AyuConstants.OPTION_EDITS_HISTORY: {
                presentFragment(new AyuMessageHistory(chatActivity, getChat(selectedObject), getUser(selectedObject), selectedObject, theme));
                break;
            }
            case OPTION_COPY: {
                AndroidUtilities.addToClipboard(ChatUtils.getInstance().getMessageText(selectedObject, null));
                BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(LocaleController.getString(R.string.MessageCopied)).show();
                break;
            }
            case OPTION_SAVE_TO_GALLERY: {
                String path = selectedObject.messageOwner.attachPath;
                if (path != null && path.length() > 0) {
                    File temp = new File(path);
                    if (!temp.exists()) {
                        path = null;
                    }
                }
                if (path == null || path.length() == 0) {
                    path = getFileLoader().getPathToMessage(selectedObject.messageOwner).toString();
                }
                if (selectedObject.type == MessageObject.TYPE_VIDEO || selectedObject.type == MessageObject.TYPE_PHOTO) {
                    if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE) && getParentActivity().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        getParentActivity().requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
                        selectedObject = null;
                        return;
                    }
                    MediaController.saveFile(path, getParentActivity(), selectedObject.type == MessageObject.TYPE_VIDEO ? 1 : 0, null, null);
                }
                break;
            }
            case OPTION_APPLY_FILE: {
                File locFile = null;
                if (selectedObject.messageOwner.attachPath != null && selectedObject.messageOwner.attachPath.length() != 0) {
                    File f = new File(selectedObject.messageOwner.attachPath);
                    if (f.exists()) {
                        locFile = f;
                    }
                }
                if (locFile == null) {
                    File f = getFileLoader().getPathToMessage(selectedObject.messageOwner);
                    if (f.exists()) {
                        locFile = f;
                    }
                }
                if (locFile != null) {
                    if (locFile.getName().toLowerCase().endsWith("attheme")) {
                        if (chatLayoutManager != null) {
                            int firstPosition = chatLayoutManager.findFirstVisibleItemPosition();
                            if (firstPosition > 0) {
                                scrollToPositionOnRecreate = firstPosition;
                                RecyclerListView.Holder holder = (RecyclerListView.Holder) chatListView.findViewHolderForAdapterPosition(scrollToPositionOnRecreate);
                                if (holder != null) {
                                    scrollToOffsetOnRecreate = getScrollingOffsetForView(holder.itemView);
                                } else {
                                    scrollToPositionOnRecreate = -1;
                                }
                            } else {
                                scrollToPositionOnRecreate = -1;
                            }
                        }
                        Theme.ThemeInfo themeInfo = Theme.applyThemeFile(locFile, selectedObject.getDocumentName(), null, true);
                        if (themeInfo != null) {
                            presentFragment(new ThemePreviewActivity(themeInfo));
                        } else {
                            scrollToPositionOnRecreate = -1;
                            if (getParentActivity() == null) {
                                selectedObject = null;
                                return;
                            }
                            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                            builder.setTitle(LocaleController.getString(R.string.AppName));
                            builder.setMessage(LocaleController.getString(R.string.IncorrectTheme));
                            builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
                            showDialog(builder.create());
                        }
                    } else {
                        if (LocaleController.getInstance().applyLanguageFile(locFile, currentAccount)) {
                            presentFragment(new LanguageSelectActivity());
                        } else {
                            if (getParentActivity() == null) {
                                selectedObject = null;
                                return;
                            }
                            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                            builder.setTitle(LocaleController.getString(R.string.AppName));
                            builder.setMessage(LocaleController.getString(R.string.IncorrectLocalization));
                            builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
                            showDialog(builder.create());
                        }
                    }
                }
                break;
            }
            case OPTION_SHARE: {
                String path = selectedObject.messageOwner.attachPath;
                if (path != null && path.length() > 0) {
                    File temp = new File(path);
                    if (!temp.exists()) {
                        path = null;
                    }
                }
                if (path == null || path.length() == 0) {
                    path = getFileLoader().getPathToMessage(selectedObject.messageOwner).toString();
                }
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType(selectedObject.getDocument().mime_type);
                if (Build.VERSION.SDK_INT >= 24) {
                    try {
                        intent.putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(getParentActivity(), ApplicationLoader.getApplicationId() + ".provider", new File(path)));
                        intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (Exception ignore) {
                        intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(new File(path)));
                    }
                } else {
                    intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(new File(path)));
                }
                try {
                    getParentActivity().startActivityForResult(Intent.createChooser(intent, LocaleController.getString(R.string.ShareFile)), 500);
                } catch (Exception e) {

                }
                break;
            }
            case OPTION_SAVE_TO_GALLERY2: {
                String path = selectedObject.messageOwner.attachPath;
                if (path != null && path.length() > 0) {
                    File temp = new File(path);
                    if (!temp.exists()) {
                        path = null;
                    }
                }
                if (path == null || path.length() == 0) {
                    path = getFileLoader().getPathToMessage(selectedObject.messageOwner).toString();
                }
                if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE) && getParentActivity().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    getParentActivity().requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
                    selectedObject = null;
                    return;
                }
                MediaController.saveFile(path, getParentActivity(), 0, null, null);
                break;
            }
            case OPTION_SAVE_STICKER: {
                showDialog(new StickersAlert(getParentActivity(), this, selectedObject.getInputStickerSet(), null, null, false));
                break;
            }
            case OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC: {
                if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE) && getParentActivity().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    getParentActivity().requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
                    selectedObject = null;
                    return;
                }
                String fileName = FileLoader.getDocumentFileName(selectedObject.getDocument());
                if (TextUtils.isEmpty(fileName)) {
                    fileName = selectedObject.getFileName();
                }
                String path = selectedObject.messageOwner.attachPath;
                if (path != null && path.length() > 0) {
                    File temp = new File(path);
                    if (!temp.exists()) {
                        path = null;
                    }
                }
                if (path == null || path.length() == 0) {
                    path = getFileLoader().getPathToMessage(selectedObject.messageOwner).toString();
                }
                MediaController.saveFile(path, getParentActivity(), selectedObject.isMusic() ? 3 : 2, fileName, selectedObject.getDocument() != null ? selectedObject.getDocument().mime_type : "");
                break;
            }
            case OPTION_SAVE_TO_GIFS: {
                TLRPC.Document document = selectedObject.getDocument();
                MessagesController.getInstance(currentAccount).saveGif(selectedObject, document);
                break;
            }
            case OPTION_ADD_CONTACT: {
                Bundle args = new Bundle();
                args.putLong("user_id", selectedObject.messageOwner.media.user_id);
                args.putString("phone", selectedObject.messageOwner.media.phone_number);
                args.putBoolean("addContact", true);
                presentFragment(new ContactAddActivity(args));
                break;
            }
            case OPTION_COPY_PHONE: {
                AndroidUtilities.addToClipboard(selectedObject.messageOwner.media.phone_number);
                BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(LocaleController.getString(R.string.PhoneCopied)).show();
                break;
            }
            case OPTION_CALL: {
                try {
                    Intent intent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + selectedObject.messageOwner.media.phone_number));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getParentActivity().startActivityForResult(intent, 500);
                } catch (Exception e) {
                    AyuLog.e(e);
                }
                break;
            }
            case OPTION_SHOW_IN_CHAT: {
                if (mode == MODE_FEED) {
                    openChat(selectedObject.getDialogId(), selectedObject.getTopicId(), selectedObject.getId());
                    break;
                }
                var messageId = selectedObject.getId();
                var chatActivitySaved = this.chatActivity;
                if (chatActivitySaved == null) {
                    break;
                }
                AndroidUtilities.runOnUIThread(() -> {
                    finishFragment();
                    chatActivitySaved.scrollToMessageId(messageId, 0, true, 0, true, 0);
                }, 300);
                finishPreviewFragment();
                break;
            }
            case OPTION_DELETE: {
                var message = selectedObject;
                var dialogId = getDialogId(message);
                var controller = getAyuMessagesController();
                ChatUtils.utilsQueue.postRunnable(() -> {
                    controller.wrapDelete().deleteMessage(dialogId, message.getId()).commit();
                    AndroidUtilities.runOnUIThread(() -> removeMessage(message));
                });
                break;
            }
            case OPTION_REPLY: {
                var message = selectedObject;
                var chatActivitySaved = this.chatActivity;
                if (chatActivitySaved == null) {
                    break;
                }
                AndroidUtilities.runOnUIThread(() -> {
                    finishFragment();
                    message.messageOwner.ayuDeleted = true;
                    chatActivitySaved.showFieldPanelForReply(message);
                }, 300);
                finishPreviewFragment();
                break;
            }
            case OPTION_FORWARD: {
                ArrayList<MessageObject> messagesToForward = new ArrayList<>();
                messagesToForward.add(selectedObject);
                openForward(messagesToForward);
                break;
            }
        }

        if (option != OPTION_DETAILS) {
            closeMenu();
            selectedObject = null;
        }
    }

    private int getMessageType(MessageObject messageObject) {
        if (messageObject == null) {
            return -1;
        }
        if (messageObject.type == 6) {
            return -1;
        } else if (messageObject.type == 10 || messageObject.type == MessageObject.TYPE_ACTION_PHOTO || messageObject.type == MessageObject.TYPE_PHONE_CALL) {
            if (messageObject.getId() == 0) {
                return -1;
            }
            return 1;
        } else {
            if (messageObject.isVoice()) {
                return 2;
            } else if (messageObject.isSticker() || messageObject.isAnimatedSticker()) {
                TLGen_InputStickerSet inputStickerSet = messageObject.getInputStickerSet();
                if (inputStickerSet instanceof TLGen_InputStickerSet_inputStickerSetID) {
                    if (!MediaDataController.getInstance(currentAccount).isStickerPackInstalled(inputStickerSet.id)) {
                        return 7;
                    }
                } else if (inputStickerSet instanceof TLGen_InputStickerSet_inputStickerSetShortName) {
                    if (!MediaDataController.getInstance(currentAccount).isStickerPackInstalled(inputStickerSet.short_name)) {
                        return 7;
                    }
                }
            } else if ((!messageObject.isRoundVideo() || messageObject.isRoundVideo() && BuildVars.DEBUG_VERSION) && (messageObject.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto || messageObject.getDocument() != null || messageObject.isMusic() || messageObject.isVideo())) {
                boolean canSave = false;
                if (messageObject.messageOwner.attachPath != null && messageObject.messageOwner.attachPath.length() != 0) {
                    File f = new File(messageObject.messageOwner.attachPath);
                    if (f.exists()) {
                        canSave = true;
                    }
                }
                if (!canSave) {
                    File f = getFileLoader().getPathToMessage(messageObject.messageOwner);
                    if (f.exists()) {
                        canSave = true;
                    }
                }
                if (canSave) {
                    if (messageObject.getDocument() != null) {
                        String mime = messageObject.getDocument().mime_type;
                        if (mime != null) {
                            if (messageObject.getDocumentName().toLowerCase().endsWith("attheme")) {
                                return 10;
                            } else if (mime.endsWith("/xml")) {
                                return 5;
                            } else if (mime.endsWith("/png") || mime.endsWith("/jpg") || mime.endsWith("/jpeg")) {
                                return 6;
                            }
                        }
                    }
                    return 4;
                }
            } else if (messageObject.type == MessageObject.TYPE_CONTACT) {
                return 8;
            } else if (messageObject.isMediaEmpty()) {
                return 3;
            }
            return 2;
        }
    }

    @Override
    public void onRemoveFromParent() {
        MediaController.getInstance().setTextureView(videoTextureView, null, null, false);
    }

    private void hideFloatingDateView(boolean animated) {
        if (floatingDateView.getTag() != null && !currentFloatingDateOnScreen && (!scrollingFloatingDate || currentFloatingTopIsNotMessage)) {
            floatingDateView.setTag(null);
            if (animated) {
                floatingDateAnimation = new AnimatorSet();
                floatingDateAnimation.setDuration(150);
                floatingDateAnimation.playTogether(ObjectAnimator.ofFloat(floatingDateView, "alpha", 0.0f));
                floatingDateAnimation.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (animation.equals(floatingDateAnimation)) {
                            floatingDateAnimation = null;
                        }
                    }
                });
                floatingDateAnimation.setStartDelay(500);
                floatingDateAnimation.start();
            } else {
                if (floatingDateAnimation != null) {
                    floatingDateAnimation.cancel();
                    floatingDateAnimation = null;
                }
                floatingDateView.setAlpha(0.0f);
            }
        }
    }

    private void checkScrollForLoad(boolean scroll) {
        if (chatLayoutManager == null || paused) {
            return;
        }
        int lastVisibleItem = chatLayoutManager.findLastVisibleItemPosition();
        if (lastVisibleItem != RecyclerView.NO_POSITION) {
            int checkLoadCount;
            if (scroll) {
                checkLoadCount = 25;
            } else {
                checkLoadCount = 5;
            }
            if (lastVisibleItem >= chatLayoutManager.getItemCount() - checkLoadCount && !loading && !endReached && !scrollingToHighlight) {
                loadMessages(false);
            }
        }
    }

    private void positionRoundVideoTexture(ChatMessageCell messageCell) {
        ImageReceiver imageReceiver = messageCell.getPhotoImage();
        int playingSize = AndroidUtilities.roundPlayingMessageSize(false, false);
        roundVideoContainer.setTranslationX(imageReceiver.getImageX() + messageCell.getX());
        float translationY = messageCell.getY() + messageCell.getPaddingTop() + imageReceiver.getImageY() + chatListView.getY() - roundVideoContainer.getTop();
        roundVideoContainer.setTranslationY(translationY);
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) roundVideoContainer.getLayoutParams();
        if (layoutParams.width != playingSize || layoutParams.height != playingSize) {
            layoutParams.width = layoutParams.height = playingSize;
            aspectRatioFrameLayout.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            roundVideoContainer.setLayoutParams(layoutParams);
        }
        float scale = (playingSize + AndroidUtilities.roundMessageInset * 2) / (float) playingSize;
        float transitionScale = imageReceiver.getImageWidth() / playingSize;
        roundVideoContainer.setPivotX(0);
        roundVideoContainer.setPivotY(0);
        roundVideoContainer.setScaleX(transitionScale);
        roundVideoContainer.setScaleY(transitionScale);
        videoTextureView.setScaleX(scale);
        videoTextureView.setScaleY(scale);
        fragmentView.invalidate();
        roundVideoContainer.invalidate();
    }

    private void updateTextureViewPosition() {
        boolean foundTextureViewMessage = false;
        int count = chatListView.getChildCount();
        for (int a = 0; a < count; a++) {
            View view = chatListView.getChildAt(a);
            if (view instanceof ChatMessageCell messageCell) {
                MessageObject messageObject = messageCell.getMessageObject();
                if (roundVideoContainer != null && messageObject.isRoundVideo() && MediaController.getInstance().isPlayingMessage(messageObject)) {
                    positionRoundVideoTexture(messageCell);
                    foundTextureViewMessage = true;
                    break;
                }
            }
        }
        if (roundVideoContainer != null) {
            MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
            if (!foundTextureViewMessage) {
                roundVideoContainer.setTranslationY(-AndroidUtilities.roundPlayingMessageSize(false, false) - 100);
                fragmentView.invalidate();
                if (messageObject != null && messageObject.isRoundVideo()) {
                    if (checkTextureViewPosition || MediaController.getInstance().isPiPShown()) {
                        MediaController.getInstance().setCurrentVideoVisible(false);
                    }
                }
            } else {
                MediaController.getInstance().setCurrentVideoVisible(true);
            }
        }
    }

    private void updateMessagesVisiblePart() {
        if (chatListView == null) {
            return;
        }
        int count = chatListView.getChildCount();
        int height = chatListView.getMeasuredHeight();
        int minPositionHolder = Integer.MAX_VALUE;
        int minPositionDateHolder = Integer.MAX_VALUE;
        View minDateChild = null;
        View minChild = null;
        View minMessageChild = null;
        boolean foundTextureViewMessage = false;
        for (int a = 0; a < count; a++) {
            View view = chatListView.getChildAt(a);
            if (view instanceof ChatMessageCell messageCell) {
                int top = messageCell.getTop();
                int bottom = messageCell.getBottom();
                int viewTop = top >= 0 ? 0 : -top;
                int viewBottom = messageCell.getMeasuredHeight();
                if (viewBottom > height) {
                    viewBottom = viewTop + height;
                }
                messageCell.setVisiblePart(viewTop, viewBottom - viewTop, contentView.getHeightWithKeyboard() - chatListView.getTop(), 0, view.getY() + actionBar.getMeasuredHeight() - contentView.getBackgroundTranslationY(), contentView.getMeasuredWidth(), contentView.getBackgroundSizeY(), 0, 0, 0);

                messageCell.invalidate();

                MessageObject messageObject = messageCell.getMessageObject();
                if (roundVideoContainer != null && messageObject.isRoundVideo() && MediaController.getInstance().isPlayingMessage(messageObject)) {
                    positionRoundVideoTexture(messageCell);
                    foundTextureViewMessage = true;
                }
            } else if (view instanceof ChatActionCell cell) {
                cell.setVisiblePart(view.getY() + actionBar.getMeasuredHeight() - contentView.getBackgroundTranslationY(), contentView.getBackgroundSizeY());
                if (cell.hasGradientService()) {
                    cell.invalidate();
                }
            }
            if (view.getBottom() <= chatListView.getPaddingTop()) {
                continue;
            }
            int position = view.getBottom();
            if (position < minPositionHolder) {
                minPositionHolder = position;
                if (view instanceof ChatMessageCell || view instanceof ChatActionCell) {
                    minMessageChild = view;
                }
                minChild = view;
            }
            if (chatListItemAnimator == null || (!chatListItemAnimator.willRemoved(view) && !chatListItemAnimator.willAddedFromAlpha(view))) {
                if (view instanceof ChatActionCell && ((ChatActionCell) view).getMessageObject().isDateObject) {
                    if (view.getAlpha() != 1.0f) {
                        view.setAlpha(1.0f);
                    }
                    if (position < minPositionDateHolder) {
                        minPositionDateHolder = position;
                        minDateChild = view;
                    }
                }
            }
        }
        if (roundVideoContainer != null) {
            if (!foundTextureViewMessage) {
                roundVideoContainer.setTranslationY(-AndroidUtilities.roundPlayingMessageSize(false, false) - 100);
                fragmentView.invalidate();
                MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
                if (messageObject != null && messageObject.isRoundVideo() && checkTextureViewPosition) {
                    MediaController.getInstance().setCurrentVideoVisible(false);
                }
            } else {
                MediaController.getInstance().setCurrentVideoVisible(true);
            }
        }
        if (minMessageChild != null) {
            MessageObject messageObject;
            if (minMessageChild instanceof ChatMessageCell) {
                messageObject = ((ChatMessageCell) minMessageChild).getMessageObject();
            } else {
                messageObject = ((ChatActionCell) minMessageChild).getMessageObject();
            }
            floatingDateView.setCustomDate(messageObject.messageOwner.date, false, true);
        }
        currentFloatingDateOnScreen = false;
        currentFloatingTopIsNotMessage = !(minChild instanceof ChatMessageCell || minChild instanceof ChatActionCell);
        if (minDateChild != null) {
            if (minDateChild.getTop() > chatListView.getPaddingTop() || currentFloatingTopIsNotMessage) {
                if (minDateChild.getAlpha() != 1.0f) {
                    minDateChild.setAlpha(1.0f);
                }
                hideFloatingDateView(!currentFloatingTopIsNotMessage);
            } else {
                if (minDateChild.getAlpha() != 0.0f) {
                    minDateChild.setAlpha(0.0f);
                }
                if (floatingDateAnimation != null) {
                    floatingDateAnimation.cancel();
                    floatingDateAnimation = null;
                }
                if (floatingDateView.getTag() == null) {
                    floatingDateView.setTag(1);
                }
                if (floatingDateView.getAlpha() != 1.0f) {
                    floatingDateView.setAlpha(1.0f);
                }
                currentFloatingDateOnScreen = true;
            }
            int offset = minDateChild.getBottom() - chatListView.getPaddingTop();
            if (offset > floatingDateView.getMeasuredHeight() && offset < floatingDateView.getMeasuredHeight() * 2) {
                floatingDateView.setTranslationY(-floatingDateView.getMeasuredHeight() * 2 + offset);
            } else {
                floatingDateView.setTranslationY(0);
            }
        } else {
            hideFloatingDateView(true);
            floatingDateView.setTranslationY(0);
        }
    }

    private void updatePagedownButtonPosition() {
        if (searchButtonLayout == null) {
            return;
        }
        searchButtonLayout.setTranslationY(-windowInsetsStateHolder.getAnimatedMaxBottomInset());
        if (searchSenderLayout != null) {
            searchSenderLayout.setTranslationY(searchButtonLayout.getTranslationY());
            sendersListView.setTranslationY(searchButtonLayout.getTranslationY());
        }
    }

    private void updatePagedownButtonVisibility(boolean animated) {
        if (searchButtonLayout == null || chatListView == null) {
            return;
        }
        boolean canScrollDown = !messages.isEmpty() && chatListView.canScrollVertically(1);
        if (!canScrollDown) {
            pagedownHidden = false;
        }
        boolean show = canScrollDown && !pagedownHidden;
        searchButtonLayout.showButton(ChatActivitySideControlsButtonsLayout.BUTTON_PAGE_DOWN, show, animated);
    }

    private Runnable unselectRunnable;

    private void highlightMessageOnScreen(int msgId) {
        for (int i = 0; i < chatListView.getChildCount(); i++) {
            View child = chatListView.getChildAt(i);
            if (child instanceof ChatMessageCell msgCell) {
                MessageObject msg = msgCell.getMessageObject();
                if (msg != null && msg.getId() == msgId) {
                    msgCell.setHighlighted(true);
                    startMessageUnhighlight();
                    return;
                }
            }
        }
    }

    private void startMessageUnhighlight() {
        if (unselectRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(unselectRunnable);
        }
        unselectRunnable = () -> {
            highlightMessageId = Integer.MAX_VALUE;
            for (int i = 0; i < chatListView.getChildCount(); i++) {
                View child = chatListView.getChildAt(i);
                if (child instanceof ChatMessageCell) {
                    ((ChatMessageCell) child).setHighlighted(false);
                }
            }
            unselectRunnable = null;
        };
        AndroidUtilities.runOnUIThread(unselectRunnable, 1000);
    }

    private void onPageDownClicked() {
        if (chatListView == null || chatAdapter == null || messages.isEmpty()) {
            return;
        }
        pagedownHidden = true;
        updatePagedownButtonVisibility(true);
        chatScrollHelper.setScrollDirection(RecyclerAnimationScrollHelper.SCROLL_DIRECTION_DOWN);
        chatScrollHelper.scrollToPosition(0, 0, true, true);
    }

    @Override
    public void onTransitionAnimationStart(boolean isOpen, boolean backward) {
        if (isOpen) {
            notificationsLocker.lock();
        }
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        if (isOpen) {
            notificationsLocker.unlock();
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        if (contentView != null) {
            contentView.onResume();
        }
        paused = false;
        checkScrollForLoad(false);
        if (wasPaused) {
            wasPaused = false;
            if (chatAdapter != null) {
                chatAdapter.notifyDataSetChanged();
            }
        }
        Bulletin.addDelegate(this, new Bulletin.Delegate() {
            @Override
            public int getBottomOffset(int tag) {
                return windowInsetsStateHolder.getCurrentNavigationBarInset();
            }
        });
    }

    @Override
    public void onPause() {
        super.onPause();
        dimBehindView(null, false);
        if (contentView != null) {
            contentView.onPause();
        }
        if (undoView != null) {
            undoView.hide(true, 0);
        }
        paused = true;
        wasPaused = true;
        if (AvatarPreviewer.hasVisibleInstance()) {
            AvatarPreviewer.getInstance().close();
        }
        Bulletin.removeDelegate(this);
    }

    @Override
    public void onBecomeFullyHidden() {
        if (undoView != null) {
            undoView.hide(true, 0);
        }
    }

    public void openVCard(TLGen_User user, String vcard, String first_name, String last_name) {
        try {
            File f = AndroidUtilities.getSharingDirectory();
            f.mkdirs();
            f = new File(f, "vcard.vcf");
            BufferedWriter writer = new BufferedWriter(new FileWriter(f));
            writer.write(vcard);
            writer.close();
            showDialog(new PhonebookShareAlert(this, null, user, null, f, first_name, last_name));
        } catch (Exception e) {
            AyuLog.e(e);
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        if (visibleDialog instanceof DatePickerDialog) {
            visibleDialog.dismiss();
        }
    }

    private void alertUserOpenError(MessageObject message) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(LocaleController.getString(R.string.AppName));
        builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
        if (message.type == MessageObject.TYPE_VIDEO) {
            builder.setMessage(LocaleController.getString(R.string.NoPlayerInstalled));
        } else {
            builder.setMessage(LocaleController.formatString(R.string.NoHandleAppInstalled, message.getDocument().mime_type));
        }
        showDialog(builder.create());
    }

    public void showOpenUrlAlert(final String url, boolean ask) {
        if (Browser.isInternalUrl(url, null) || !ask) {
            Browser.openUrl(getParentActivity(), url, true);
        } else {
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle(LocaleController.getString(R.string.OpenUrlTitle));
            builder.setMessage(LocaleController.formatString(R.string.OpenUrlAlert2, url));
            builder.setPositiveButton(LocaleController.getString(R.string.Open), (dialogInterface, i) -> Browser.openUrl(getParentActivity(), url, true));
            builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
            showDialog(builder.create());
        }
    }

    private record FeedCursor(int date, long dialogId, int messageId) {
        static final FeedCursor START = new FeedCursor(Integer.MAX_VALUE, 0, 0);
    }

    private record FeedPage(ArrayList<AyuLoadedMessage> messages, FeedCursor cursor) {
    }

    record AyuLoadedMessage(MessageObject messageObject, long key, int dateKey) {
        AyuLoadedMessage(MessageObject messageObject, long key, int dateKey) {
            this.messageObject = messageObject;
            this.key = key;
            this.dateKey = dateKey;

            if (messageObject != null) {
                messageObject.skipAyuFiltering = true;
            }
        }
    }

    public class ChatActivityAdapter extends RecyclerView.Adapter {

        private final Context mContext;
        private int rowCount;
        private int loadingUpRow;
        private int messagesStartRow;
        private int messagesEndRow;

        public ChatActivityAdapter(Context context) {
            mContext = context;
        }

        public void updateRows() {
            rowCount = 0;
            if (!messages.isEmpty()) {
                messagesStartRow = rowCount;
                rowCount += messages.size();
                messagesEndRow = rowCount;
                if (!endReached) {
                    loadingUpRow = rowCount++;
                } else {
                    loadingUpRow = -1;
                }
            } else {
                loadingUpRow = -1;
                messagesStartRow = -1;
                messagesEndRow = -1;
            }
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public long getItemId(int i) {
            return RecyclerListView.NO_ID;
        }

        public MessageObject getMessageObject(int position) {
            if (position >= messagesStartRow && position < messagesEndRow) {
                return messages.get(position - messagesStartRow);
            }
            return null;
        }

        private int progressDialogAtMessageId;
        private int progressDialogAtMessageType;
        private CharacterStyle progressDialogLinkSpan;
        private String progressDialogBotButtonUrl;
        private Browser.Progress progressDialogCurrent;

        private void resetProgressDialogLoading() {
            progressDialogLinkSpan = null;
            progressDialogAtMessageId = 0;
            progressDialogAtMessageType = -1;
            progressDialogBotButtonUrl = null;
            progressDialogCurrent = null;
        }

        private Browser.Progress makeProgressForLink(ChatMessageCell cell, CharacterStyle span) {
            if (progressDialogCurrent != null) {
                progressDialogCurrent.cancel(true);
                progressDialogCurrent = null;
            }
            if (span == null || cell == null || cell.getMessageObject() == null) {
                return progressDialogCurrent = null;
            }
            final int id = cell.getMessageObject().getId();
            return progressDialogCurrent = new Browser.Progress() {
                @Override
                public void init() {
                    progressDialogAtMessageId = id;
                    progressDialogAtMessageType = PROGRESS_LINK;
                    progressDialogLinkSpan = span;

                    cell.invalidate();
                }

                @Override
                public void end(boolean replaced) {
                    if (!replaced) {
                        AndroidUtilities.runOnUIThread(() -> {
                            if (progressDialogAtMessageId == id) {
                                resetProgressDialogLoading();
                            }
                        }, 240);
                    }
                }
            };
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            final ChatItemType type = ChatItemType.of(viewType);
            View view;
            if (type == ChatItemType.MESSAGE) {
                if (!chatMessageCellsCache.isEmpty()) {
                    view = chatMessageCellsCache.get(0);
                    chatMessageCellsCache.remove(0);
                } else {
                    view = new ChatMessageCell(mContext, currentAccount);
                }
                ChatMessageCell chatMessageCell = (ChatMessageCell) view;
                chatMessageCell.setIgnoreDeletedAlpha(true);
                chatMessageCell.setResourcesProvider(theme);
                chatMessageCell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {

                    @Override
                    public boolean canDrawOutboundsContent() {
                        return false;
                    }

                    @Override
                    public boolean canPerformReply() {
                        return true;
                    }

                    @Override
                    public void didPressReplyMessage(ChatMessageCell cell, int id, float x, float y, boolean longpress) {
                        if (processCellInteractionInSelectionMode(cell, x, y)) {
                            return;
                        }
                        if (longpress) {
                            return;
                        }

                        MessageObject messageObject = cell.getMessageObject();
                        if (messageObject == null || messageObject.messageOwner == null || messageObject.messageOwner.reply_to == null) {
                            return;
                        }

                        long targetDialogId = getDialogId(messageObject);
                        if (messageObject.messageOwner.reply_to.reply_to_peer_id != null) {
                            targetDialogId = DialogObject.getPeerDialogId(messageObject.messageOwner.reply_to.reply_to_peer_id);
                        }

                        if (mode == MODE_FEED) {
                            if (DialogObject.isEncryptedDialog(messageObject.getDialogId())) {
                                targetDialogId = messageObject.getDialogId();
                            }
                            openChat(targetDialogId, targetDialogId == messageObject.getDialogId() ? messageObject.getTopicId() : 0, id);
                            return;
                        }

                        if (targetDialogId != getDialogId()) {
                            if (LaunchActivity.instance != null) {
                                LaunchActivity.instance.openMessage(targetDialogId, id, null, null, messageObject.getId(), -1, null, null);
                            }
                            return;
                        }

                        int targetIndex = -1;
                        for (int i = 0; i < messages.size(); i++) {
                            if (messages.get(i).getId() == id) {
                                targetIndex = i;
                                break;
                            }
                        }

                        if (targetIndex >= 0) {
                            highlightMessageId = id;
                            int adapterPosition = chatAdapter.messagesStartRow + targetIndex;

                            boolean found = false;
                            for (int i = 0; i < chatListView.getChildCount(); i++) {
                                View child = chatListView.getChildAt(i);
                                if (child instanceof ChatMessageCell messageCell) {
                                    MessageObject msg = messageCell.getMessageObject();
                                    if (msg != null && msg.getId() == id) {
                                        found = true;
                                        messageCell.setHighlighted(true);
                                        int yOffset = (chatListView.getMeasuredHeight() - chatListView.getPaddingTop() - chatListView.getPaddingBottom() - child.getHeight()) / 2;
                                        int scrollY = child.getTop() - chatListView.getPaddingTop() - yOffset;
                                        if (scrollY != 0) {
                                            chatListView.smoothScrollBy(0, scrollY);
                                        }
                                        break;
                                    }
                                }
                            }

                            if (!found) {
                                scrollingToHighlight = true;
                                LinearSmoothScrollerCustom scroller = new LinearSmoothScrollerCustom(chatListView.getContext(), LinearSmoothScrollerCustom.POSITION_MIDDLE);
                                scroller.setTargetPosition(adapterPosition);
                                chatLayoutManager.startSmoothScroll(scroller);
                                chatListView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                                    @Override
                                    public void onScrollStateChanged(@androidx.annotation.NonNull RecyclerView recyclerView, int newState) {
                                        if (newState != RecyclerView.SCROLL_STATE_IDLE) return;
                                        chatListView.removeOnScrollListener(this);
                                        scrollingToHighlight = false;
                                        highlightMessageOnScreen(id);
                                    }
                                });
                            } else {
                                startMessageUnhighlight();
                            }
                        } else {
                            var chatActivitySaved = chatActivity;
                            if (chatActivitySaved == null) return;
                            AndroidUtilities.runOnUIThread(() -> {
                                finishFragment();
                                chatActivitySaved.scrollToMessageId(id, 0, true, 0, true, 0);
                            }, 300);
                            finishPreviewFragment();
                        }
                    }

                    @Override
                    public void forceUpdate(ChatMessageCell cell, boolean anchorScroll) {
                        if (isSelectionMode()) {
                            return;
                        }
                        if (cell == null) return;
                        MessageObject messageObject = cell.getPrimaryMessageObject();
                        if (messageObject == null) return;

                        messageObject.forceUpdate = true;
                        updateMessageAnimatedInternal(messageObject, false);
                    }

                    @Override
                    public void didPressCodeCopy(ChatMessageCell cell, MessageObject.TextLayoutBlock block) {
                        if (processCellInteractionInSelectionMode(cell, 0, 0)) {
                            return;
                        }
                        if (block == null || block.textLayout == null || block.textLayout.getText() == null) {
                            return;
                        }

                        String string = block.textLayout.getText().toString();
                        SpannableString code = new SpannableString(string);
                        code.setSpan(new CodeHighlighting.Span(false, 0, null, block.language, string), 0, code.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        AndroidUtilities.addToClipboard(code);
                        BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(LocaleController.getString(R.string.CodeCopied)).show();
                    }

                    @Override
                    public void didPressSideButton(ChatMessageCell cell) {
                        if (processCellInteractionInSelectionMode(cell, 0, 0)) {
                            return;
                        }
                        if (getParentActivity() == null) {
                            return;
                        }
                        var messageObject = cell.getMessageObject();
                        var was = messageObject.messageOwner.ayuDeleted;
                        messageObject.messageOwner.ayuDeleted = true;
                        var chat = getChat(messageObject);
                        var dialog = ShareAlert.createShareAlert(mContext, messageObject, null, ChatObject.isChannel(chat) && !chat.megagroup, null, false);
                        showDialog(dialog);

                        Runnable r = () -> messageObject.messageOwner.ayuDeleted = was;
                        dialog.setOnDismissListener(dialogInterface -> AndroidUtilities.runOnUIThread(r));
                        dialog.setOnHideListener(dialogInterface -> AndroidUtilities.runOnUIThread(r));
                        dialog.setOnCancelListener(dialogInterface -> AndroidUtilities.runOnUIThread(r));
                    }

                    @Override
                    public boolean needPlayMessage(ChatMessageCell cell, MessageObject messageObject, boolean muted) {
                        if (isSelectionMode()) {
                            return false;
                        }
                        if (messageObject.isVoice() || messageObject.isRoundVideo()) {
                            boolean result = MediaController.getInstance().playMessage(messageObject, muted);
                            MediaController.getInstance().setVoiceMessagesPlaylist(null, false);
                            return result;
                        } else if (messageObject.isMusic()) {
                            return MediaController.getInstance().setPlaylist(messages, messageObject, 0);
                        }
                        return false;
                    }

                    @Override
                    public void didPressChannelAvatar(ChatMessageCell cell, TLGen_Chat chat, int postId, float touchX, float touchY, boolean asForward) {
                        if (processCellInteractionInSelectionMode(cell, touchX, touchY)) {
                            return;
                        }
                        if (mode == MODE_FEED && !asForward) {
                            openChat(cell.getMessageObject());
                            return;
                        }
                        if (chat != null && chat != currentChat) {
                            Bundle args = new Bundle();
                            args.putLong("chat_id", chat.id);
                            if (postId != 0) {
                                args.putInt("message_id", postId);
                            }
                            if (MessagesController.getInstance(currentAccount).checkCanOpenChat(args, AyuMessageHistory.this)) {
                                presentFragment(new ChatActivity(args), mode != MODE_FEED);
                            }
                        }
                    }

                    @Override
                    public void didPressOther(ChatMessageCell cell, float x, float y) {
                        if (isSelectionMode()) {
                            processRowSelect(cell, x, y);
                        } else {
                            createMenu(cell);
                        }
                    }

                    @Override
                    public void didLongPress(ChatMessageCell cell, float x, float y) {
                        if (isTextSelectionActive()) {
                            return;
                        }
                        startSelection(cell, x, y);
                    }

                    @Override
                    public void didPressUserAvatar(ChatMessageCell cell, TLGen_User user, float touchX, float touchY, boolean asForward) {
                        if (processCellInteractionInSelectionMode(cell, touchX, touchY)) {
                            return;
                        }
                        if (mode == MODE_FEED && !asForward) {
                            openChat(cell.getMessageObject());
                            return;
                        }
                        if (user != null && user.id != UserConfig.getInstance(currentAccount).getClientUserId()) {
                            openProfile(user);
                        }
                    }

                    @Override
                    public boolean didLongPressUserAvatar(ChatMessageCell cell, TLGen_User user, float touchX, float touchY) {
                        if (isSelectionMode()) {
                            return true;
                        }
                        if (user != null && user.id != UserConfig.getInstance(currentAccount).getClientUserId()) {
                            final AvatarPreviewer.MenuItem[] menuItems = {OPEN_PROFILE, SEND_MESSAGE};
                            final TLGen_UserFull userFull = getMessagesController().getUserFull(user.id);
                            final AvatarPreviewer.Data data;
                            if (userFull != null) {
                                data = AvatarPreviewer.Data.of(user, userFull, menuItems);
                            } else {
                                data = AvatarPreviewer.Data.of(user, classGuid, menuItems);
                            }
                            if (AvatarPreviewer.canPreview(data)) {
                                AvatarPreviewer.getInstance().show((ViewGroup) fragmentView, theme, data, item -> {
                                    switch (item) {
                                        case SEND_MESSAGE:
                                            openDialog(cell, user);
                                            break;
                                        case OPEN_PROFILE:
                                            openProfile(user);
                                            break;
                                    }
                                });
                                return true;
                            }
                        }
                        return false;
                    }

                    private void openProfile(TLGen_User user) {
                        Bundle args = new Bundle();
                        args.putLong("user_id", user.id);
                        ProfileActivity fragment = new ProfileActivity(args);
                        fragment.setPlayProfileAnimation(0);
                        presentFragment(fragment);
                    }

                    private void openDialog(ChatMessageCell cell, TLGen_User user) {
                        if (user != null) {
                            Bundle args = new Bundle();
                            args.putLong("user_id", user.id);
                            if (getMessagesController().checkCanOpenChat(args, AyuMessageHistory.this)) {
                                presentFragment(new ChatActivity(args));
                            }
                        }
                    }

                    @Override
                    public boolean canPerformActions() {
                        return !isSelectionMode();
                    }

                    @Override
                    public TextSelectionHelper.ChatListTextSelectionHelper getTextSelectionHelper() {
                        return textSelectionHelper;
                    }

                    @Override
                    public boolean hasSelectedMessages() {
                        return selectedMessages.size() > 0;
                    }

                    @Override
                    public void didPressUrl(ChatMessageCell cell, final CharacterStyle url, boolean longPress) {
                        if (processCellInteractionInSelectionMode(cell, 0, 0)) {
                            return;
                        }
                        if (url == null) {
                            return;
                        }
                        MessageObject messageObject = cell.getMessageObject();
                        if (url instanceof URLSpanMono) {
                            ((URLSpanMono) url).copyToClipboard();
                            if (AndroidUtilities.shouldShowClipboardToast()) {
                                try { Toast.makeText(getParentActivity(), LocaleController.getString(R.string.TextCopied), Toast.LENGTH_SHORT).show(); } catch (Exception ignored) {}
                            }
                        } else if (url instanceof URLSpanUserMention) {
                            long peerId = Utilities.parseLong(((URLSpanUserMention) url).getURL());
                            if (peerId > 0) {
                                TLGen_User user = MessagesController.getInstance(currentAccount).getUser(peerId);
                                if (user != null) {
                                    MessagesController.getInstance(currentAccount).openChatOrProfileWith(user, null, AyuMessageHistory.this, 0, false);
                                }
                            } else {
                                TLGen_Chat chat = MessagesController.getInstance(currentAccount).getChat(-peerId);
                                if (chat != null) {
                                    MessagesController.getInstance(currentAccount).openChatOrProfileWith(null, chat, AyuMessageHistory.this, 0, false);
                                }
                            }
                        } else if (url instanceof URLSpanNoUnderline) {
                            String str = ((URLSpanNoUnderline) url).getURL();
                            if (str != null && str.startsWith("tel:")) {
                                didPressPhoneNumber(cell, url, str.substring(4));
                                if (longPress && cell != null) {
                                    cell.resetPressedLink(-1);
                                }
                            } else if (str.startsWith("@")) {
                                MessagesController.getInstance(currentAccount).openByUserName(str.substring(1), AyuMessageHistory.this, 0);
                            } else if (str.startsWith("#")) {
                                DialogsActivity fragment = new DialogsActivity(null);
                                fragment.setSearchString(str);
                                presentFragment(fragment);
                            }
                        } else {
                            final String urlFinal = ((URLSpan) url).getURL();
                            if (longPress) {
                                BottomSheet.Builder builder = new BottomSheet.Builder(getParentActivity());
                                builder.setTitle(urlFinal);
                                builder.setItems(new CharSequence[]{LocaleController.getString(R.string.Open), LocaleController.getString(R.string.Copy)}, (dialog, which) -> {
                                    if (which == 0) {
                                        Browser.openUrl(getParentActivity(), urlFinal, true);
                                    } else if (which == 1) {
                                        String url1 = urlFinal;
                                        if (url1.startsWith("mailto:")) {
                                            url1 = url1.substring(7);
                                        } else if (url1.startsWith("tel:")) {
                                            url1 = url1.substring(4);
                                        }
                                        AndroidUtilities.addToClipboard(url1);
                                    }
                                });
                                showDialog(builder.create());
                            } else {
                                if (url instanceof URLSpanReplacement) {
                                    showOpenUrlAlert(((URLSpanReplacement) url).getURL(), true);
                                } else {
                                    if (messageObject.messageOwner.media instanceof TLRPC.TL_messageMediaWebPage && messageObject.messageOwner.media.webpage != null && messageObject.messageOwner.media.webpage.cached_page != null) {
                                        String lowerUrl = urlFinal.toLowerCase();
                                        String lowerUrl2 = messageObject.messageOwner.media.webpage.url.toLowerCase();
                                        if ((Browser.isTelegraphUrl(lowerUrl, false) || lowerUrl.contains("t.me/iv")) && (lowerUrl.contains(lowerUrl2) || lowerUrl2.contains(lowerUrl))) {
                                            ArticleViewer.getInstance().setParentActivity(getParentActivity(), AyuMessageHistory.this);
                                            ArticleViewer.getInstance().open(messageObject);
                                            return;
                                        }
                                    }
                                    Browser.openUrl(getParentActivity(), urlFinal, true);
                                }
                            }
                        }
                        if (longPress) {
                            cell.resetPressedLink(-1);
                        }
                    }

                    public void didPressPhoneNumber(ChatMessageCell cell, CharacterStyle link, String phone) {
                        if (processCellInteractionInSelectionMode(cell, 0, 0)) {
                            return;
                        }
                        final Browser.Progress progress = makeProgressForLink(cell, link);
                        final TLGen_Contact contact = getContactsController().contactsByPhone.get(PhoneFormat.stripExceptNumbers(phone));
                        Utilities.Callback<TLGen_User> open = user -> {
                            TLGen_UserFull userInfo = user != null ? getMessagesController().getUserFull(user.id) : null;

                            final ItemOptions options = ItemOptions.makeOptions(AyuMessageHistory.this, cell, true);
                            final ScrimOptions dialog = new ScrimOptions(getContext(), theme);
                            options.setOnDismiss(dialog::dismiss);

                            Utilities.Callback<Boolean> addToContacts = asNew -> {
                                if (getParentActivity() == null) return;
                                Intent intent;
                                if (asNew) {
                                    intent = new Intent(ContactsContract.Intents.Insert.ACTION);
                                    intent.setType(ContactsContract.RawContacts.CONTENT_TYPE);
                                } else {
                                    intent = new Intent(Intent.ACTION_INSERT_OR_EDIT);
                                    intent.setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE);
                                }
                                if (user != null) {
                                    intent.putExtra(ContactsContract.Intents.Insert.NAME, ContactsController.formatName(user.first_name, user.last_name));
                                }
                                ArrayList<ContentValues> data = new ArrayList<>();
                                ContentValues row = new ContentValues();
                                row.put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE);
                                String thisPhone = phone;
                                if (!thisPhone.startsWith("+")) {
                                    TLGen_User myself = getUserConfig().getCurrentUser();
                                    HashMap<String, List<CountrySelectActivity.Country>> codesMap = new HashMap<>();
                                    try {
                                        BufferedReader reader = new BufferedReader(new InputStreamReader(ApplicationLoader.applicationContext.getResources().getAssets().open("countries.txt")));
                                        String line;
                                        while ((line = reader.readLine()) != null) {
                                            String[] args = line.split(";");
                                            CountrySelectActivity.Country countryWithCode = new CountrySelectActivity.Country();
                                            countryWithCode.name = args[2];
                                            countryWithCode.code = args[0];
                                            countryWithCode.shortname = args[1];
                                            List<CountrySelectActivity.Country> countryList = codesMap.get(args[0]);
                                            if (countryList == null) {
                                                codesMap.put(args[0], countryList = new ArrayList<>());
                                            }
                                            countryList.add(countryWithCode);
                                        }
                                        reader.close();
                                    } catch (Exception e) {
                                        AyuLog.e(e);
                                    }
                                    boolean foundCountry = false;
                                    String myphone = myself.phone;
                                    for (int a = 4; a >= 1; a--) {
                                        String sub = myphone.substring(0, a);
                                        List<CountrySelectActivity.Country> country = codesMap.get(sub);
                                        if (country != null && country.size() > 0) {
                                            final String regionCode = country.get(0).code;
                                            if (regionCode.endsWith("0") && thisPhone.startsWith("0")) {
                                                thisPhone = thisPhone.substring(1);
                                            }
                                            thisPhone = "+" + regionCode + thisPhone;
                                            foundCountry = true;
                                            break;
                                        }
                                    }
                                    if (!foundCountry && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                        final Context ctx = ApplicationLoader.applicationContext;
                                        final String regionCode = (ctx != null) ? ctx.getSystemService(TelephonyManager.class).
                                                getSimCountryIso().toUpperCase(Locale.US) : Locale.getDefault().getCountry();
                                        if (regionCode.endsWith("0") && thisPhone.startsWith("0")) {
                                            thisPhone = thisPhone.substring(1);
                                        }
                                        thisPhone = "+" + regionCode + thisPhone;
                                    }
                                }
                                row.put(ContactsContract.CommonDataKinds.Phone.NUMBER, thisPhone);
                                row.put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE);
                                data.add(row);
                                intent.putExtra("finishActivityOnSaveCompleted", true);
                                intent.putParcelableArrayListExtra(ContactsContract.Intents.Insert.DATA, data);
                                getParentActivity().startActivity(intent);
                            };
                            ItemOptions subOptions = options.makeSwipeback();
                            subOptions.add(R.drawable.ic_ab_back, getString(R.string.Back), options::closeSwipeback);
                            subOptions.addGap();
                            subOptions.add(R.drawable.msg_addbot, getString(R.string.CreateNewContact), () -> {
                                options.dismiss();
                                NewContactBottomSheet sheet = new NewContactBottomSheet(AyuMessageHistory.this, getContext()).setInitialPhoneNumber(phone, false);
                                sheet.show();
                            });
                            subOptions.add(R.drawable.menu_contact_existing, getString(R.string.AddToExistingContact), () -> addToContacts.run(false));

                            if (contact == null && (user == null || !getContactsController().contactsDict.containsKey(user.id))) {
                                options.add(R.drawable.msg_contact_add, getString(R.string.AddToContacts), () -> options.openSwipeback(subOptions));
                                options.addGap();
                            }
                            if (user == null) {
                                options.add(R.drawable.menu_invit_telegram, getString(R.string.InviteToTelegramShort), () -> {
                                    if (getParentActivity() == null) return;
                                    try {
                                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.fromParts("sms", phone, null));
                                        intent.putExtra("sms_body", ContactsController.getInstance(currentAccount).getInviteText(1));
                                        getParentActivity().startActivityForResult(intent, 500);
                                    } catch (Exception e) {
                                        AyuLog.e(e);
                                    }
                                });
                                options.add(R.drawable.msg_calls_regular, getString(R.string.VoiceCallViaCarrier), () -> {
                                    Browser.openUrl(getContext(), "tel:" + phone);
                                });
                                options.add(R.drawable.msg_copy, getString(R.string.CopyNumber), () -> {
                                    AndroidUtilities.addToClipboard(phone);
                                    BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(LocaleController.getString(R.string.PhoneCopied)).show();
                                });
                                options.addGap();
                                options.addText(getString(R.string.NumberNotOnTelegram), 13);
                            } else {
                                options.add(R.drawable.msg_discussion, getString(R.string.SendMessage), () -> presentFragment(ChatActivity.of(user.id)));
                                if (!UserObject.isUserSelf(user)) {
                                    options.add(R.drawable.msg_calls, getString(R.string.VoiceCallViaTelegram), () -> {
                                        VoIPHelper.startCall(user, false, userInfo != null && userInfo.video_calls_available, getParentActivity(), userInfo, getAccountInstance());
                                    });
                                    options.add(R.drawable.msg_videocall, getString(R.string.VideoCallViaTelegram), () -> {
                                        VoIPHelper.startCall(user, true, userInfo != null && userInfo.video_calls_available, getParentActivity(), userInfo, getAccountInstance());
                                    });
                                }
                                options.add(R.drawable.msg_calls_regular, getString(R.string.VoiceCallViaCarrier), () -> {
                                    Browser.openUrl(getContext(), "tel:" + phone);
                                });
                                options.add(R.drawable.msg_copy, getString(R.string.CopyNumber), () -> {
                                    AndroidUtilities.addToClipboard(phone);
                                    BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(LocaleController.getString(R.string.PhoneCopied)).show();
                                });
                                options.addGap();
                                options.addProfile(user, getString(R.string.ViewProfile), () -> {
                                    dialog.dismiss();
                                    presentFragment(ProfileActivity.of(user.id));
                                });
                            }

                            dialog.setItemOptions(options);
                            dialog.setScrim(cell, link, null);
                            showDialog(dialog);
                        };
                        if (contact != null) {
                            TLGen_User user = getMessagesController().getUser(contact.user_id);
                            if (user != null) {
                                open.run(user);
                            } else {
                                getMessagesStorage().getStorageQueue().postRunnable(() -> {
                                    TLGen_User user2 = getMessagesStorage().getUser(contact.user_id);
                                    AndroidUtilities.runOnUIThread(() -> open.run(user2));
                                });
                            }
                        } else {
                            TLMethod_contacts_resolvePhone req = new TLMethod_contacts_resolvePhone();
                            req.phone = PhoneFormat.stripExceptNumbers(phone);
                            int reqId = getConnectionsManager().sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                                TLGen_User user = null;
                                if (res instanceof TLGen_contacts_ResolvedPeer r) {
                                    getMessagesController().putUsers(r.users, false);
                                    getMessagesController().putChats(r.chats, false);

                                    long did = DialogObject.getPeerDialogId(r.peer);
                                    if (did >= 0) {
                                        user = getMessagesController().getUser(did);
                                    }
                                }

                                if (user == null) {
                                    var id = Utilities.parseLong(phone);
                                    if (id != 0) {
                                        ChatUtils.getInstance().searchUserById(id, finalUser -> {
                                            progress.end();
                                            open.run(finalUser);
                                        });
                                        return;
                                    }
                                }

                                progress.end();
                                open.run(user);
                            }));
                            progress.onCancel(() -> getConnectionsManager().cancelRequest(reqId, true));
                            progress.init();
                        }
                    }

                    @Override
                    public void needOpenWebView(MessageObject message, String url, String title, String description, String originalUrl, int w, int h) {
                        if (isSelectionMode()) {
                            return;
                        }
                        EmbedBottomSheet.show(AyuMessageHistory.this, message, provider, title, description, originalUrl, url, w, h, false);
                    }

                    @Override
                    public boolean openArticlePhoto(ChatMessageCell cell, TL_iv.PageBlock block) {
                        return AyuMessageHistory.this.openArticlePhoto(cell, block);
                    }

                    @Override
                    public void didPressImage(ChatMessageCell cell, float x, float y, boolean fullPreview) {
                        if (processCellInteractionInSelectionMode(cell, x, y)) {
                            return;
                        }
                        MessageObject message = cell.getMessageObject();
                        if (message.getInputStickerSet() != null) {
                            showDialog(new StickersAlert(getParentActivity(), AyuMessageHistory.this, message.getInputStickerSet(), null, null, false));
                        } else if (message.isVideo() || message.type == MessageObject.TYPE_PHOTO || message.type == MessageObject.TYPE_TEXT && !message.isWebpageDocument() || message.isGif()) {
                            PhotoViewer.getInstance().setParentActivity(AyuMessageHistory.this);
                            PhotoViewer.getInstance().openPhoto(message, null, 0, 0, 0, provider);
                        } else if (message.type == MessageObject.TYPE_VIDEO) {
                            try {
                                File f = null;
                                if (message.messageOwner.attachPath != null && message.messageOwner.attachPath.length() != 0) {
                                    f = new File(message.messageOwner.attachPath);
                                }
                                if (f == null || !f.exists()) {
                                    f = getFileLoader().getPathToMessage(message.messageOwner);
                                }
                                Intent intent = new Intent(Intent.ACTION_VIEW);
                                if (Build.VERSION.SDK_INT >= 24) {
                                    intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    intent.setDataAndType(FileProvider.getUriForFile(getParentActivity(), ApplicationLoader.getApplicationId() + ".provider", f), "video/mp4");
                                } else {
                                    intent.setDataAndType(Uri.fromFile(f), "video/mp4");
                                }
                                getParentActivity().startActivityForResult(intent, 500);
                            } catch (Exception e) {
                                alertUserOpenError(message);
                            }
                        } else if (message.type == MessageObject.TYPE_GEO) {
                            if (!AndroidUtilities.isMapsInstalled(AyuMessageHistory.this)) {
                                return;
                            }
                            LocationActivity fragment = new LocationActivity(0);
                            fragment.setMessageObject(message);
                            presentFragment(fragment);
                        } else if (message.type == MessageObject.TYPE_FILE || message.type == MessageObject.TYPE_TEXT) {
                            if (message.getDocumentName().toLowerCase().endsWith("attheme")) {
                                File locFile = null;
                                if (message.messageOwner.attachPath != null && message.messageOwner.attachPath.length() != 0) {
                                    File f = new File(message.messageOwner.attachPath);
                                    if (f.exists()) {
                                        locFile = f;
                                    }
                                }
                                if (locFile == null) {
                                    File f = getFileLoader().getPathToMessage(message.messageOwner);
                                    if (f.exists()) {
                                        locFile = f;
                                    }
                                }
                                if (chatLayoutManager != null) {
                                    int firstPosition = chatLayoutManager.findFirstVisibleItemPosition();
                                    if (firstPosition > 0) {
                                        scrollToPositionOnRecreate = firstPosition;
                                        RecyclerListView.Holder holder = (RecyclerListView.Holder) chatListView.findViewHolderForAdapterPosition(scrollToPositionOnRecreate);
                                        if (holder != null) {
                                            scrollToOffsetOnRecreate = getScrollingOffsetForView(holder.itemView);
                                        } else {
                                            scrollToPositionOnRecreate = -1;
                                        }
                                    } else {
                                        scrollToPositionOnRecreate = -1;
                                    }
                                }
                                Theme.ThemeInfo themeInfo = Theme.applyThemeFile(locFile, message.getDocumentName(), null, true);
                                if (themeInfo != null) {
                                    presentFragment(new ThemePreviewActivity(themeInfo));
                                    return;
                                } else {
                                    scrollToPositionOnRecreate = -1;
                                }
                            }
                            try {
                                AndroidUtilities.openForView(message, getParentActivity(), null, false);
                            } catch (Exception e) {
                                alertUserOpenError(message);
                            }
                        }
                    }

                    @Override
                    public void didPressInstantButton(ChatMessageCell cell, int type) {
                        if (processCellInteractionInSelectionMode(cell, 0, 0)) {
                            return;
                        }
                        MessageObject messageObject = cell.getMessageObject();
                        if (type == 0) {
                            if (messageObject.messageOwner.media != null && messageObject.messageOwner.media.webpage != null && messageObject.messageOwner.media.webpage.cached_page != null) {
                                ArticleViewer.getInstance().setParentActivity(getParentActivity(), AyuMessageHistory.this);
                                ArticleViewer.getInstance().open(messageObject);
                            }
                        } else if (type == 5) {
                            openVCard(getMessagesController().getUser(messageObject.messageOwner.media.user_id), messageObject.messageOwner.media.vcard, messageObject.messageOwner.media.first_name, messageObject.messageOwner.media.last_name);
                        } else {
                            if (messageObject.messageOwner.media != null && messageObject.messageOwner.media.webpage != null) {
                                Browser.openUrl(getParentActivity(), messageObject.messageOwner.media.webpage.url);
                            }
                        }
                    }

                    @Override
                    public boolean didPressAnimatedEmoji(ChatMessageCell cell, AnimatedEmojiSpan span) {
                        if (processCellInteractionInSelectionMode(cell, 0, 0)) {
                            return true;
                        }
                        if (getMessagesController().premiumFeaturesBlocked() || span == null || span.standard) {
                            return false;
                        }
                        final long documentId = span.getDocumentId();
                        final TLRPC.Document document = span.document == null ? AnimatedEmojiDrawable.findDocument(currentAccount, documentId) : span.document;
                        if (document == null) return false;
                        final TLGen_InputStickerSet inputStickerSet = MessageObject.getInputStickerSet(document);
                        if (inputStickerSet == null) return false;
                        final ArrayList<TLGen_InputStickerSet> inputSets = new ArrayList<>(1);
                        inputSets.add(inputStickerSet);
                        final EmojiPacksAlert alert = new EmojiPacksAlert(AyuMessageHistory.this, getParentActivity(), theme, inputSets);
                        alert.setPreviewEmoji(document);
                        alert.setCalcMandatoryInsets(contentView.getKeyboardHeight() > AndroidUtilities.dp(20));
                        showDialog(alert);
                        return true;
                    }

                    @Override
                    public void didLongPressBotButton(ChatMessageCell cell, TL_keyboard.KeyboardButtonProto button) {
                        if (isSelectionMode()) {
                            return;
                        }

                        final TL_keyboard.TL_inlineButtonTypeCopy buttonTypeCopy = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeCopy.class);
                        final TL_keyboard.TL_inlineButtonTypeCallback buttonTypeCallback = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeCallback.class);
                        final TL_keyboard.TL_inlineButtonTypeSwitchInline buttonTypeSwitchInline = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeSwitchInline.class);
                        final TL_keyboard.TL_inlineButtonTypeUserProfile buttonTypeUserProfile = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeUserProfile.class);
                        if (
                                buttonTypeCopy == null && buttonTypeCallback == null &&
                                        buttonTypeSwitchInline == null && buttonTypeUserProfile == null &&
                                        !TLKeyboardHelper.isType(button, TL_keyboard.TL_inlineButtonTypeGame.class) &&
                                        !TLKeyboardHelper.isType(button, TL_keyboard.TL_inlineButtonTypeUrl.class) &&
                                        !TLKeyboardHelper.isType(button, TL_keyboard.TL_inlineButtonTypeBuy.class) &&
                                        !TLKeyboardHelper.isType(button, TL_keyboard.TL_inlineButtonTypeUrlAuth.class) &&
                                        !TLKeyboardHelper.isType(button, TL_keyboard.TL_inlineButtonTypeWebView.class)) {
                            return;
                        }

                        if (buttonTypeCopy != null) {
                            didLongPressCopyButton(buttonTypeCopy.copy_text);
                            return;
                        }

                        final String buttonText = button.getText();
                        final String buttonUrl = button.getUrl();
                        BottomSheet.Builder builder = new BottomSheet.Builder(getParentActivity(), false, theme);
                        builder.setTitle(buttonText);
                        builder.setItems(new CharSequence[]{
                                LocaleController.getString(R.string.CopyTitle),
                                buttonTypeCallback != null && buttonTypeCallback.data != null ? LocaleController.getString(R.string.CopyCallback) : null,
                                !TextUtils.isEmpty(buttonUrl) ? LocaleController.getString(R.string.CopyLink) : null,
                                buttonTypeSwitchInline != null && buttonTypeSwitchInline.query != null ? LocaleController.getString(R.string.CopyInlineQuery) : null,
                                buttonTypeUserProfile != null && buttonTypeUserProfile.user_id != 0 ? LocaleController.getString(R.string.CopyID) : null
                        }, (dialog, which) -> {
                            if (which == 0) {
                                AndroidUtilities.addToClipboard(buttonText);
                            } else if (which == 1) {
                                AndroidUtilities.addToClipboard(ChatUtils.getInstance().getTextFromCallback(buttonTypeCallback.data));
                            } else if (which == 2) {
                                AndroidUtilities.addToClipboard(buttonUrl);
                            } else if (which == 3) {
                                AndroidUtilities.addToClipboard(buttonTypeSwitchInline.query);
                            } else if (which == 4) {
                                AndroidUtilities.addToClipboard(String.valueOf(buttonTypeUserProfile.user_id));
                            }

                            if (undoView != null) {
                                undoView.showWithAction(0, UndoView.ACTION_TEXT_COPIED, null);
                            }
                        });

                        showDialog(builder.create());

                        try {
                            cell.performHapticFeedback(VibratorUtils.getType(HapticFeedbackConstants.LONG_PRESS), HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                        } catch (Exception ignore) {
                        }
                    }

                    public void didLongPressCopyButton(String text) {
                        if (isSelectionMode()) {
                            return;
                        }
                        BottomSheet.Builder builder = new BottomSheet.Builder(getParentActivity(), false, theme);
                        builder.setTitle(text);
                        builder.setTitleMultipleLines(true);
                        builder.setItems(new CharSequence[]{getString(R.string.Copy)}, (dialog, which) -> {
                            AndroidUtilities.addToClipboard(text);
                            BulletinFactory.of(AyuMessageHistory.this).createCopyBulletin(formatString(R.string.ExactTextCopied, text)).show();
                        });
                        showDialog(builder.create());
                    }
                });
                chatMessageCell.setAllowAssistant(true);
            } else if (type.isAction()) {
                view = ChatActionCell.create(mContext, type, false, theme);
                ((ChatActionCell) view).setAlwaysVisibleToUser(true);
                ((ChatActionCell) view).setDelegate(new ChatActionCell.ChatActionCellDelegate() {
                    @Override
                    public void rebindCell(ChatActionCell cell) {
                        if (chatListView == null || cell.getParent() != chatListView) {
                            return;
                        }
                        int position = chatListView.getChildAdapterPosition(cell);
                        if (position != RecyclerView.NO_POSITION) {
                            chatAdapter.notifyItemChanged(position);
                        }
                    }

                    @Override
                    public void didClickImage(ChatActionCell cell) {
                        if (isSelectionMode()) {
                            processRowSelect(cell, 0, 0);
                            return;
                        }
                        MessageObject message = cell.getMessageObject();
                        PhotoViewer.getInstance().setParentActivity(AyuMessageHistory.this);
                        TLRPC.PhotoSize photoSize = FileLoader.getClosestPhotoSizeWithSize(message.photoThumbs, 640);
                        if (photoSize != null) {
                            ImageLocation imageLocation = ImageLocation.getForPhoto(photoSize, message.messageOwner.action.photo);
                            PhotoViewer.getInstance().openPhoto(photoSize.location, imageLocation, provider);
                        } else {
                            PhotoViewer.getInstance().openPhoto(message, null, 0, 0, 0, provider);
                        }
                    }

                    @Override
                    public boolean didLongPress(ChatActionCell cell, float x, float y) {
                        if (isSelectionMode()) {
                            processRowSelect(cell, x, y);
                            return true;
                        }
                        return createMenu(cell);
                    }

                    @Override
                    public void needOpenUserProfile(long uid) {
                        if (uid < 0) {
                            Bundle args = new Bundle();
                            args.putLong("chat_id", -uid);
                            if (MessagesController.getInstance(currentAccount).checkCanOpenChat(args, AyuMessageHistory.this)) {
                                presentFragment(new ChatActivity(args), true);
                            }
                        } else if (uid != UserConfig.getInstance(currentAccount).getClientUserId()) {
                            Bundle args = new Bundle();
                            args.putLong("user_id", uid);
                            ProfileActivity fragment = new ProfileActivity(args);
                            fragment.setPlayProfileAnimation(0);
                            presentFragment(fragment);
                        }
                    }

                    @Override
                    public BaseFragment getBaseFragment() {
                        return AyuMessageHistory.this;
                    }

                    @Override
                    public long getDialogId() {
                        return AyuMessageHistory.this.getDialogId();
                    }

                    @Override
                    public void didPressReplyMessage(ChatActionCell cell, int id) {

                    }

                    @Override
                    public void didPressBotButton(MessageObject messageObject, TL_keyboard.KeyboardButtonProto button) {

                    }
                });
            } else if (type == ChatItemType.UNREAD) {
                view = new ChatUnreadCell(mContext, theme);
            } else {
                view = new ChatLoadingCell(mContext, contentView, theme);
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            if (position == loadingUpRow) {
                ChatLoadingCell loadingCell = (ChatLoadingCell) holder.itemView;
                loadingCell.setProgressVisible(false);
            } else if (position >= messagesStartRow && position < messagesEndRow) {
                MessageObject message = messages.get(position - messagesStartRow);
                View view = holder.itemView;

                if (view instanceof ChatMessageCell messageCell) {
                    var user = getUser(message);
                    messageCell.isChat = mode == MODE_FEED || mode == MODE_DELETED && currentChat != null;
                    messageCell.isBot = user != null && user.bot;
                    int nextPosition = position - 1;
                    int prevPosition = position + 1;
                    int nextType = getItemViewType(nextPosition);
                    int prevType = getItemViewType(prevPosition);
                    // in the plain style only a header shows the time and the deleted icon
                    boolean separateHeader = isPlainStyle() && !message.isOutOwner();
                    boolean pinnedBottom;
                    boolean pinnedTop;
                    if (!(message.messageOwner.reply_markup instanceof TLRPC.TL_replyInlineMarkup) && nextType == holder.getItemViewType()) {
                        MessageObject nextMessage = messages.get(nextPosition - messagesStartRow);
                        pinnedBottom = isSameDialog(message, nextMessage) && nextMessage.isOutOwner() == message.isOutOwner() && (nextMessage.getFromChatId() == message.getFromChatId()) && !separateHeader && Math.abs(nextMessage.messageOwner.date - message.messageOwner.date) <= 5 * 60;
                    } else {
                        pinnedBottom = false;
                    }
                    if (prevType == holder.getItemViewType()) {
                        MessageObject prevMessage = messages.get(prevPosition - messagesStartRow);
                        pinnedTop = isSameDialog(message, prevMessage) && !(prevMessage.messageOwner.reply_markup instanceof TLRPC.TL_replyInlineMarkup) && prevMessage.isOutOwner() == message.isOutOwner() && (prevMessage.getFromChatId() == message.getFromChatId()) && !separateHeader && Math.abs(prevMessage.messageOwner.date - message.messageOwner.date) <= 5 * 60;
                    } else {
                        pinnedTop = false;
                    }
                    messageCell.setMessageObject(message, null, pinnedBottom, pinnedTop, false);
                    messageCell.setHighlighted(highlightMessageId != Integer.MAX_VALUE && message.getId() == highlightMessageId);
                    messageCell.setHighlightedText(null);
                    updateCellSelection(messageCell, false);
                } else if (view instanceof ChatActionCell actionCell) {
                    actionCell.setMessageObject(message);
                    actionCell.setAlpha(1.0f);
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position >= messagesStartRow && position < messagesEndRow) {
                return ChatItemType.of(messages.get(position - messagesStartRow)).viewType();
            }
            return ChatItemType.LOADING.viewType();
        }

        @Override
        public void onViewAttachedToWindow(RecyclerView.ViewHolder holder) {
            if (holder.itemView instanceof ChatMessageCell || holder.itemView instanceof ChatActionCell) {
                View view = holder.itemView;
                holder.itemView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        view.getViewTreeObserver().removeOnPreDrawListener(this);

                        int height = chatListView.getMeasuredHeight();
                        int top = view.getTop();
                        int bottom = view.getBottom();
                        int viewTop = top >= 0 ? 0 : -top;
                        int viewBottom = view.getMeasuredHeight();
                        if (viewBottom > height) {
                            viewBottom = viewTop + height;
                        }

                        if (holder.itemView instanceof ChatMessageCell) {
                            ((ChatMessageCell) view).setVisiblePart(viewTop, viewBottom - viewTop, contentView.getHeightWithKeyboard() - chatListView.getTop(), 0, view.getY() + actionBar.getMeasuredHeight() - contentView.getBackgroundTranslationY(), contentView.getMeasuredWidth(), contentView.getBackgroundSizeY(), 0, 0, 0);
                        } else if (holder.itemView instanceof ChatActionCell) {
                            if (actionBar != null && contentView != null) {
                                ((ChatActionCell) view).setVisiblePart(view.getY() + actionBar.getMeasuredHeight() - contentView.getBackgroundTranslationY(), contentView.getBackgroundSizeY());
                            }
                        }

                        updateMessagesVisiblePart();

                        return true;
                    }
                });
            }
            if (holder.itemView instanceof ChatMessageCell messageCell) {
                messageCell.setBackgroundDrawable(null);
                messageCell.setCheckPressed(true, false);
                updateCellSelection(messageCell, false);
            }
        }

        public void updateRowWithMessageObject(MessageObject messageObject) {
            int index = messages.indexOf(messageObject);
            if (index == -1) {
                return;
            }
            notifyItemChanged(messagesStartRow + index);
        }

        @Override
        public void notifyDataSetChanged() {
            updateRows();
            try {
                super.notifyDataSetChanged();
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemChanged(int position) {
            updateRows();
            try {
                super.notifyItemChanged(position);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemRangeChanged(int positionStart, int itemCount) {
            updateRows();
            try {
                super.notifyItemRangeChanged(positionStart, itemCount);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemInserted(int position) {
            updateRows();
            try {
                super.notifyItemInserted(position);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemMoved(int fromPosition, int toPosition) {
            updateRows();
            try {
                super.notifyItemMoved(fromPosition, toPosition);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemRangeInserted(int positionStart, int itemCount) {
            updateRows();
            try {
                super.notifyItemRangeInserted(positionStart, itemCount);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemRemoved(int position) {
            updateRows();
            try {
                super.notifyItemRemoved(position);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }

        @Override
        public void notifyItemRangeRemoved(int positionStart, int itemCount) {
            updateRows();
            try {
                super.notifyItemRangeRemoved(positionStart, itemCount);
            } catch (Exception e) {
                AyuLog.e(e);
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private void updateMessageAnimatedInternal(MessageObject message, boolean updateReactions) {
        if (chatAdapter == null) {
            return;
        }
        if (fragmentView == null) {
            return;
        }
        if (updateReactions) {
            message.forceUpdate = true;
            message.reactionsChanged = true;
        }
        int index = messages.indexOf(message);
        if (index >= 0) {
            chatAdapter.notifyItemChanged(chatAdapter.messagesStartRow + index);
        }
    }

    private long savedScrollMsgId;
    private int savedScrollPosition = -1;
    private int savedScrollOffset;

    public void saveScrollPosition(boolean fromTop) {
        if (chatListView != null && chatLayoutManager != null && chatListView.getChildCount() > 0) {
            View view = null;
            int position = -1;
            int top = fromTop ? Integer.MAX_VALUE : Integer.MIN_VALUE;
            for (int i = 0; i < chatListView.getChildCount(); i++) {
                View child = chatListView.getChildAt(i);
                int childPosition = chatListView.getChildAdapterPosition(child);
                if (childPosition >= 0 && (fromTop ? child.getTop() < top : child.getTop() > top)) {
                    view = child;
                    position = childPosition;
                    top = child.getTop();
                }
            }
            if (view != null) {
                long msgId = 0;
                if (view instanceof ChatMessageCell) {
                    msgId = getHistoryKey(((ChatMessageCell) view).getMessageObject());
                } else if (view instanceof ChatActionCell) {
                    msgId = getHistoryKey(((ChatActionCell) view).getMessageObject());
                }
                savedScrollMsgId = msgId;
                savedScrollPosition = position;
                savedScrollOffset = getScrollingOffsetForView(view);
            }
        }
    }

    private int getScrollingOffsetForView(View v) {
        return chatListView.getMeasuredHeight() - v.getBottom() - chatListView.getPaddingBottom();
    }

    public void applyScrolledPosition() {
        if (chatListView != null && chatLayoutManager != null && savedScrollPosition >= 0) {
            int adaptedPosition = savedScrollPosition;
            if (savedScrollMsgId != 0) {
                for (int i = 0; i < chatAdapter.getItemCount(); ++i) {
                    MessageObject msg = chatAdapter.getMessageObject(i);
                    if (msg != null && getHistoryKey(msg) == savedScrollMsgId) {
                        adaptedPosition = i;
                        break;
                    }
                }
            }
            chatLayoutManager.scrollToPositionWithOffset(adaptedPosition, savedScrollOffset, true);
            savedScrollPosition = -1;
            savedScrollMsgId = 0;
        }
    }

    @Override
    public WindowInsetsCompat onInsetsInternal(View view, WindowInsetsCompat windowInsets) {
        windowInsetsStateHolder.setInsets(windowInsets);
        return WindowInsetsCompat.CONSUMED;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    private final RectF tmpViewRectF = new RectF();

    private void invalidateMergedVisibleBlurredPositionsAndSourcesImpl(int flags) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || scrollableViewNoiseSuppressor == null || contentView == null || chatListView == null) {
            return;
        }

        if (BitwiseUtils.hasFlag(flags, GlassEngine.FLAG_INVALIDATED_POSITIONS)) {
            GlassPositionsArray glassPositionsArray = glassEngine.getAllVisibleDrawablesWithDisplayListPositionsMerged();
            glassPositionsArray.clip(0, chatListView.getY(), contentView.getWidth(), chatListView.getY() + chatListView.getHeight());
            scrollableViewNoiseSuppressor.setupRenderNodes(glassPositionsArray);
        }

        final boolean hasChanges = scrollableViewNoiseSuppressor.invalidateResultRenderNodes(contentView::drawList, contentView.getWidth(), contentView.getHeight());
        if (hasChanges) {
            if (glassBackgroundSourceRenderNode != null) {
                glassBackgroundSourceRenderNode.invalidateDisplayListForDrawables();
            }
            if (glassBackgroundSourceFrostedRenderNode != null) {
                glassBackgroundSourceFrostedRenderNode.invalidateDisplayListForDrawables();
            }
            if (actionBar != null) {
                actionBar.invalidate();
            }
            invalidateAllGlassAttachedViews();
        }
    }

    private void invalidateAllGlassAttachedViews() {
        contentView.invalidate();
        for (View v : glassAttachedViews) {
            v.invalidate();
        }
    }

    private boolean quickRejectChild(View child, RectF position) {
        if (position == null || chatListView == null || child == null) {
            return false;
        }

        tmpViewRectF.set(child.getX(), child.getY() + chatListView.getY(), child.getX() + child.getWidth(), child.getY() + chatListView.getY() + child.getHeight());
        return !tmpViewRectF.intersect(position);
    }

    public class ChatActivityFragmentView extends SizeNotifierFrameLayout {
        public ChatActivityFragmentView(Context context) {
            super(context);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            Blur3Utils.checkBitmapSourceMatrixScale(scrimBlur3SourceBitmap, fragmentView);
            scrimBlur3Factory.invalidateAllLinkedViews();
        }

        public void drawList(Canvas blurCanvas, RectF position) {
            final long drawingTime = SystemClock.uptimeMillis();

            if (chatListView.hasActiveEdgeEffects()) {
                blurCanvas.save();
                blurCanvas.clipRect(position);
                drawChild(blurCanvas, chatListView, drawingTime);
                blurCanvas.restore();
                return;
            }

            blurCanvas.save();
            blurCanvas.clipRect(position);
            blurCanvas.translate(0, chatListView.getY());
            chatListView.drawChatBackgroundElements(blurCanvas, position);
            for (int i = 0; i < chatListView.getChildCount(); i++) {
                View child = chatListView.getChildAt(i);
                if (quickRejectChild(child, position)) {
                    continue;
                }

                if (child instanceof ChatMessageCell) {
                    blurCanvas.save();
                    blurCanvas.translate(child.getX(), child.getY());
                    ChatMessageCell cell = (ChatMessageCell) child;
                    if (cell.drawBackgroundInParent()) {
                        blurCanvas.save();
                        blurCanvas.translate(0, cell.starsPriceTopPadding);
                        cell.drawBackgroundInternal(blurCanvas, true);
                        blurCanvas.restore();
                    }
                    blurCanvas.restore();
                    chatListView.drawChild(blurCanvas, child, drawingTime);
                    if (cell.hasOutboundsContent()) {
                        blurCanvas.save();
                        blurCanvas.translate(cell.getX(), cell.getY());
                        cell.drawOutboundsContent(blurCanvas);
                        blurCanvas.restore();
                    }
                } else if (child instanceof ChatActionCell) {
                    ChatActionCell cell = (ChatActionCell) child;
                    chatListView.drawChild(blurCanvas, child, drawingTime);
                    blurCanvas.save();
                    blurCanvas.translate(child.getX(), child.getY());
                    cell.drawOutboundsContent(blurCanvas);
                    blurCanvas.restore();
                } else {
                    chatListView.drawChild(blurCanvas, child, drawingTime);
                }
            }
            chatListView.drawChatForegroundElements(blurCanvas, position);
            blurCanvas.restore();
        }
    }

    private abstract class ChatListRecyclerView extends RecyclerListView {

        public ChatListRecyclerView(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context, resourcesProvider);
        }

        void drawChatBackgroundElements(Canvas canvas, RectF position) {

        }

        void drawChatForegroundElements(Canvas canvas, RectF position) {

        }
    }
}
