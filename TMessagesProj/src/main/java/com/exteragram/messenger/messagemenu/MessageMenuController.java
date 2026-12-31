/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Region;
import android.os.Build;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.messagemenu.stage.MenuVideoOverlay;
import com.exteragram.messenger.messagemenu.ui.ElevatedMessageMenuDialog;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.AspectRatioFrameLayout;
import org.telegram.ui.Cells.ChatActionCell;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ContentPreviewViewer;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.PhotoViewer;

public final class MessageMenuController {

    public static final int LIST_DRAW_NORMAL = 0;
    public static final int LIST_DRAW_SKIP = 1;
    public static final int LIST_DRAW_CLIP_OUT = 2;

    private final ListEdgeClip edgeClip = new ListEdgeClip();

    public static final class ListEdgeClip {
        public float cutTop;
        public float cutBottom;
        public float translateY;
        public float scale = 1f;
        public float pivotX;
        public float pivotY;
    }

    @Nullable
    private ElevatedMessageMenuDialog activeDialog;

    public static void computeClipBounds(
            @NonNull View chatListView,
            @NonNull View contentView,
            float topInsetPx,
            float bottomInsetPx,
            @NonNull int[] outTopBottom
    ) {
        chatListView.getLocationOnScreen(outTopBottom);
        final int top = Math.round(outTopBottom[1] + topInsetPx);
        contentView.getLocationOnScreen(outTopBottom);
        outTopBottom[1] = Math.round(outTopBottom[1] + contentView.getMeasuredHeight() - bottomInsetPx);
        outTopBottom[0] = top;
    }

    private static void resolveStickyAvatar(@NonNull MessageMenuRequest request) {
        request.sourceHasStickyAvatar = false;
        request.stickyAvatarOwnerMessage = null;
        if (request.groupedMessages != null || !(request.sourceView instanceof ChatMessageCell cell)) {
            return;
        }
        if (cell.getAvatarImage() == null || !cell.drawPinnedBottom()) {
            return;
        }
        final RecyclerListView chatListView = request.chatListView;
        final int pos = chatListView.getChildAdapterPosition(request.sourceView);
        if (pos < 0) {
            return;
        }
        final int listBottom = chatListView.getHeight() - chatListView.getPaddingBottom();
        RecyclerView.ViewHolder next = chatListView.findViewHolderForAdapterPosition(pos - 1);
        if (next == null) {
            request.sourceHasStickyAvatar = true;
            return;
        }
        if (next.itemView.getY() < listBottom) {
            return;
        }
        request.sourceHasStickyAvatar = true;
        int walkPos = pos - 1;
        for (int tries = 0; tries < 20 && next != null; tries++) {
            if (!(next.itemView instanceof ChatMessageCell nextCell)) {
                break;
            }
            if (!nextCell.drawPinnedBottom()) {
                request.stickyAvatarOwnerMessage = nextCell.getMessageObject();
                return;
            }
            walkPos--;
            final RecyclerView.ViewHolder after = chatListView.findViewHolderForAdapterPosition(walkPos);
            if (after == null) {
                request.stickyAvatarOwnerMessage = nextCell.getMessageObject();
                return;
            }
            next = after;
        }
    }

    public static void capturePlayingVideoFrame(
            @NonNull MessageMenuRequest request,
            @Nullable TextureView videoTextureView,
            @Nullable AspectRatioFrameLayout aspectRatioFrameLayout,
            @Nullable View videoPlayerContainer
    ) {
        if (videoTextureView == null || !videoTextureView.isAvailable()
                || aspectRatioFrameLayout == null || !aspectRatioFrameLayout.isDrawingReady()
                || videoPlayerContainer == null || videoPlayerContainer.getTag() == null) {
            return;
        }
        final MediaController mediaController = MediaController.getInstance();
        if (!mediaController.isVideoDrawingReady() || mediaController.isPiPShown()) {
            return;
        }
        final MessageObject playing = mediaController.getPlayingMessageObject();
        if (playing == null || (!playing.isVideo() && !playing.isRoundVideo())) {
            return;
        }
        if (!containsMessage(request, playing)) {
            return;
        }
        final Bitmap bitmap = MenuVideoOverlay.captureFrame(videoTextureView);
        if (bitmap != null && !bitmap.isRecycled()) {
            request.frozenVideoMessageId = playing.getId();
            request.frozenVideoFrame = bitmap;
        }
    }

    public boolean isShowing() {
        return activeDialog != null && activeDialog.isActive();
    }

    public boolean isShowing(@NonNull ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout) {
        return isShowing() && activeDialog.request.popupLayout == popupLayout;
    }

    public boolean isShowingReactions(@Nullable ReactionsContainerLayout reactions, @NonNull MessageObject message) {
        if (reactions == null || !isShowing() || activeDialog.request.reactionsLayout != reactions) {
            return false;
        }
        final MessageObject.GroupedMessages group = activeDialog.request.groupedMessages;
        return isSameMessage(activeDialog.request.messageObject, message)
                || (group != null && isSameMessage(group.findPrimaryMessageObject(), message));
    }

    public boolean hasAnyWindow() {
        return activeDialog != null && activeDialog.isShowing();
    }

    public void onMenuContentChanged(@NonNull ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout) {
        if (isShowing(popupLayout)) {
            activeDialog.onMenuContentChanged();
        }
    }

    public void show(@NonNull ChatActivity chat, @NonNull MessageMenuRequest request) {
        dismissImmediate();
        final Activity activity = chat.getParentActivity();
        final View fragmentView = chat.getFragmentView();
        if (!AndroidUtilities.isActivityRunning(activity) || chat.isPaused()
                || fragmentView == null || !fragmentView.isAttachedToWindow()
                || chat.getChatListView() != request.chatListView || chat.getCurrentAccount() != request.currentAccount
                || chat.getActionBar() == null || chat.getActionBar().isActionModeShowed() || chat.isReport()
                || chat.hasShownSheet() || chat.hasTextSelection() || !request.host.canShow()
                || PhotoViewer.hasInstance() && PhotoViewer.getInstance().isVisible()
                || ContentPreviewViewer.hasInstance() && ContentPreviewViewer.getInstance().isVisible()
                || chat.getVisibleDialog() != null && chat.getVisibleDialog().isShowing()
                || !request.chatListView.isAttachedToWindow() || !request.sourceView.isShown()
                || !request.sourceView.isAttachedToWindow()
                || isRemoved(request.messageObject) || !isSourceBound(request)) {
            request.onDismiss();
            return;
        }
        resolveStickyAvatar(request);
        request.host.preparePreview(request);
        showNow(chat, request);
    }

    private void showNow(@NonNull ChatActivity chat, @NonNull MessageMenuRequest request) {
        final ElevatedMessageMenuDialog dialog = new ElevatedMessageMenuDialog(chat.getParentActivity(), request, () -> {
            if (activeDialog != null && activeDialog.request == request) {
                activeDialog = null;
            }
        });
        activeDialog = dialog;
        dialog.show();
        if (activeDialog == dialog) {
            if (dialog.isActive()) {
                request.onShown(chat.getChatActivityEnterView());
            } else {
                dismissImmediate();
            }
        }
    }

    public boolean closeToComposer(@NonNull Runnable showComposer) {
        if (!isShowing()) {
            return false;
        }
        activeDialog.dismiss(true, showComposer);
        return true;
    }

    public boolean close(boolean animateReturn) {
        if (activeDialog == null) {
            return false;
        }
        activeDialog.dismiss(animateReturn);
        return true;
    }

    public boolean onBackPressed(boolean invoked) {
        if (!isShowing()) {
            return false;
        }
        if (invoked) {
            activeDialog.handleBackPress();
        }
        return true;
    }

    public void makeFocusable() {
        if (activeDialog != null) {
            activeDialog.makeFocusable();
        }
    }

    public void dismissImmediate() {
        if (activeDialog != null) {
            final ElevatedMessageMenuDialog dialog = activeDialog;
            activeDialog = null;
            dialog.dismissImmediate();
        }
    }

    public static boolean isSourceBound(@NonNull MessageMenuRequest request) {
        return isSameMessage(getBoundMessage(request.sourceView), request.messageObject);
    }

    @Nullable
    public static MessageObject getBoundMessage(@Nullable View view) {
        if (view instanceof ChatMessageCell) {
            return ((ChatMessageCell) view).getMessageObject();
        } else if (view instanceof ChatActionCell) {
            return ((ChatActionCell) view).getMessageObject();
        }
        return null;
    }

    /** Saved deleted messages stay in the chat, although Telegram may have marked the shared object as deleted. */
    public static boolean isRemoved(@NonNull MessageObject message) {
        return message.deleted && !message.messageOwner.ayuDeleted;
    }

    public static boolean isSameMessage(@Nullable MessageObject bound, @NonNull MessageObject message) {
        return bound != null && !isRemoved(bound) && bound.currentAccount == message.currentAccount && bound.equals(message);
    }

    public static boolean isSameGroup(@Nullable MessageObject.GroupedMessages group, @Nullable MessageObject.GroupedMessages source) {
        return group != null && source != null
                && (group == source || (group.groupId != 0 && group.groupId == source.groupId));
    }

    private boolean shouldSkipListDraw(@Nullable View child, @Nullable MessageObject.GroupedMessages group) {
        if (activeDialog == null || !activeDialog.isSourceHiddenInList()) {
            return false;
        }
        return isSameGroup(group, activeDialog.request.groupedMessages)
                || isSameMessage(getBoundMessage(child), activeDialog.request.messageObject);
    }

    public boolean shouldSkipAvatarDraw(@Nullable View child) {
        if (activeDialog == null || !activeDialog.isSourceHiddenInList()) {
            return false;
        }
        final MessageObject owner = activeDialog.request.stickyAvatarOwnerMessage;
        return owner != null && isSameMessage(getBoundMessage(child), owner);
    }

    public int resolveListDrawMode(
            @Nullable View child,
            @Nullable MessageObject.GroupedMessages group,
            @NonNull View chatListView
    ) {
        if (!shouldSkipListDraw(child, group)) {
            return LIST_DRAW_NORMAL;
        }
        if (activeDialog.fillListEdgeClip(chatListView, edgeClip)) {
            return LIST_DRAW_CLIP_OUT;
        }
        return LIST_DRAW_SKIP;
    }

    @SuppressWarnings("deprecation")
    public int saveListClip(@NonNull Canvas canvas, int viewWidth, int drawMode) {
        if (drawMode != LIST_DRAW_CLIP_OUT) {
            return -1;
        }
        final ListEdgeClip clip = edgeClip;
        final int save = canvas.save();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutRect(0f, clip.cutTop, viewWidth, clip.cutBottom);
        } else {
            canvas.clipRect(0f, clip.cutTop, viewWidth, clip.cutBottom, Region.Op.DIFFERENCE);
        }
        if (clip.translateY != 0f) {
            canvas.translate(0f, clip.translateY);
        }
        if (clip.scale != 1f) {
            canvas.scale(clip.scale, clip.scale, clip.pivotX, clip.pivotY);
        }
        return save;
    }

    public boolean shouldSkipPlayingVideoDraw(@Nullable MessageObject playing) {
        return playing != null && activeDialog != null && activeDialog.isSourceHiddenInList()
                && containsMessage(activeDialog.request, playing);
    }

    @Nullable
    public TextureView getPlayingVideoTextureView() {
        return activeDialog != null ? activeDialog.getPlayingVideoTextureView() : null;
    }

    public void onPlayingVideoChanged() {
        if (activeDialog != null) {
            activeDialog.onPlayingVideoChanged();
        }
    }

    public void onThemeColorsChanged() {
        if (hasAnyWindow()) {
            activeDialog.updateThemeColors();
        }
    }

    public void onMessageDeleted(@Nullable MessageObject deletedMessage) {
        if (deletedMessage == null) {
            return;
        }
        if (isShowing() && containsMessage(activeDialog.request, deletedMessage)) {
            activeDialog.dismiss(false);
        }
    }

    private static boolean containsMessage(@Nullable MessageMenuRequest request, @NonNull MessageObject message) {
        if (request == null || request.currentAccount != message.currentAccount || request.messageObject.getDialogId() != message.getDialogId()) {
            return false;
        }
        return request.messageObject.getId() == message.getId()
                || request.groupedMessages != null && request.groupedMessages.contains(message.getId());
    }
}
