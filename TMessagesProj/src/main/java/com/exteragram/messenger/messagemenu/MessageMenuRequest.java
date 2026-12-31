/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu;

import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManagerFixed;

import com.exteragram.messenger.components.ActionRow;

import org.telegram.messenger.ChatMessageSharedResources;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.EditTextCaption;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.chat.layouts.ChatActivityFadeView;

import java.util.List;

public final class MessageMenuRequest {

    public interface Host {
        boolean canShow();
        void preparePreview(MessageMenuRequest request);
        void onShown();
        void onDismiss();
        void focusFirstItem();
        void getClipBounds(@NonNull int[] outTopBottom);
        void restorePlayingVideo();
        void restoreVisiblePart();
    }

    private GridLayoutManagerFixed layoutManager;
    private boolean wasScrollable;
    private EditTextCaption editField;

    public final Host host;
    final MessageMenuTranslation translation;
    public final View sourceView;
    public final MessageObject messageObject;
    @Nullable public final MessageObject.GroupedMessages groupedMessages;
    public final RecyclerListView chatListView;
    @Nullable public final ChatMessageSharedResources sharedResources;
    @Nullable public final Theme.ResourcesProvider resourcesProvider;
    @Nullable public final ChatActivityFadeView fadeView;
    @Nullable public final View sideControlsView;
    @Nullable public final ViewGroup bulletinContainer;
    public final int currentAccount;
    public final float touchY;
    public final boolean longPress;
    public final View primaryMenuView;
    @Nullable public final ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout;
    @Nullable public final ReactionsContainerLayout reactionsLayout;
    @Nullable public final ActionRow actionRow;
    public final List<View> extraBottomViews;

    public boolean sourceHasStickyAvatar;
    @Nullable public MessageObject stickyAvatarOwnerMessage;
    @Nullable public Bitmap frozenVideoFrame;
    public int frozenVideoMessageId;

    public MessageMenuRequest(
            @NonNull Host host,
            @NonNull MessageMenuTranslation translation,
            @NonNull View sourceView,
            @NonNull MessageObject messageObject,
            @Nullable MessageObject.GroupedMessages groupedMessages,
            @NonNull RecyclerListView chatListView,
            @Nullable ChatMessageSharedResources sharedResources,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            @Nullable ChatActivityFadeView fadeView,
            @Nullable View sideControlsView,
            @Nullable ViewGroup bulletinContainer,
            float touchY,
            boolean longPress,
            @NonNull ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout,
            @Nullable View customOptionsView,
            @Nullable ReactionsContainerLayout reactionsLayout,
            @Nullable ActionRow actionRow,
            @NonNull List<View> extraBottomViews
    ) {
        this.host = host;
        this.translation = translation;
        this.sourceView = sourceView;
        this.messageObject = messageObject;
        this.groupedMessages = groupedMessages;
        this.chatListView = chatListView;
        this.sharedResources = sharedResources;
        this.resourcesProvider = resourcesProvider;
        this.fadeView = fadeView;
        this.sideControlsView = sideControlsView;
        this.bulletinContainer = bulletinContainer;
        this.currentAccount = messageObject.currentAccount;
        this.touchY = touchY;
        this.longPress = longPress;
        this.primaryMenuView = customOptionsView != null ? customOptionsView : popupLayout;
        this.popupLayout = customOptionsView == null ? popupLayout : null;
        this.reactionsLayout = customOptionsView == null ? reactionsLayout : null;
        this.actionRow = actionRow;
        this.extraBottomViews = extraBottomViews;
    }

    void onShown(@Nullable ChatActivityEnterView enterView) {
        if (chatListView.getLayoutManager() instanceof GridLayoutManagerFixed manager) {
            layoutManager = manager;
            wasScrollable = manager.canScrollVertically();
            manager.setCanScrollVertically(false);
        }
        editField = enterView == null ? null : enterView.getEditField();
        if (editField != null) {
            editField.setAllowDrawCursor(false);
        }
        chatListView.stopScroll();
        host.onShown();
    }

    public void onDismiss() {
        translation.cancel();
        host.onDismiss();
        if (layoutManager != null) {
            layoutManager.setCanScrollVertically(wasScrollable);
        }
        if (editField != null) {
            editField.setAllowDrawCursor(true);
        }
    }

    public boolean isOut() {
        return messageObject.isOutOwner();
    }
}
