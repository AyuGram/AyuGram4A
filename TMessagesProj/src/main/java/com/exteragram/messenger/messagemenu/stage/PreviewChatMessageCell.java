/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.stage;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.ChatMessageSharedResources;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.spoilers.SpoilerEffect2;

import java.lang.ref.WeakReference;

@SuppressLint("ViewConstructor")
final class PreviewChatMessageCell extends ChatMessageCell {

    private static final class PreviewForwardingDelegate implements ChatMessageCellDelegate {
        @Nullable
        private WeakReference<ChatMessageCellDelegate> wrappedRef;

        void setWrapped(@Nullable ChatMessageCellDelegate delegate) {
            wrappedRef = delegate != null ? new WeakReference<>(delegate) : null;
        }

        @Nullable
        ChatMessageCellDelegate getWrapped() {
            return wrappedRef != null ? wrappedRef.get() : null;
        }

        @Override
        public boolean canDrawOutboundsContent() {
            return false;
        }

        @Override
        public boolean isReplyOrSelf() {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.isReplyOrSelf();
        }

        @Override
        public int getChatMode() {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null ? d.getChatMode() : ChatActivity.MODE_DEFAULT;
        }

        @Override
        public boolean isAdmin(long uid) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.isAdmin(uid);
        }

        @Override
        public boolean isOwner(long uid) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.isOwner(uid);
        }

        @Override
        public String getAdminRank(long uid) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null ? d.getAdminRank(uid) : null;
        }

        @Override
        public boolean shouldRepeatSticker(MessageObject message) {
            final ChatMessageCellDelegate d = getWrapped();
            return d == null || d.shouldRepeatSticker(message);
        }

        @Override
        public boolean keyboardIsOpened() {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.keyboardIsOpened();
        }

        @Override
        public boolean shouldDrawAvatarOnlineStatus(ChatMessageCell cell) {
            final ChatMessageCellDelegate d = getWrapped();
            return d == null || d.shouldDrawAvatarOnlineStatus(cell);
        }

        @Override
        public boolean isLandscape() {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.isLandscape();
        }

        @Override
        public boolean canShowInlineHighlights() {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.canShowInlineHighlights();
        }

        @Override
        public boolean shouldShowTopicButton(ChatMessageCell cell) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.shouldShowTopicButton(cell);
        }

        @Override
        public boolean shouldShowDialogButton(ChatMessageCell cell) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.shouldShowDialogButton(cell);
        }

        @Override
        public boolean doNotShowLoadingReply(MessageObject msg) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null ? d.doNotShowLoadingReply(msg) : (msg != null && msg.getDialogId() == UserObject.REPLY_BOT);
        }

        @Override
        public boolean allowAddPollOptions() {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null && d.allowAddPollOptions();
        }

        @Override
        public int getAddPollOptionInputFieldHeight(ChatMessageCell cell) {
            final ChatMessageCellDelegate d = getWrapped();
            return d != null ? d.getAddPollOptionInputFieldHeight(cell) : 0;
        }
    }

    private final ViewGroup spoilerHostView;
    private final PreviewForwardingDelegate previewDelegate = new PreviewForwardingDelegate();
    @Nullable
    private Bitmap frozenVideoFrame;
    private float sourceGradientY = Float.NaN;
    private float sourceVisibleTop = Float.NaN;
    private int sourceParentWidth;
    private int sourceParentHeight;
    private int sourceBackgroundHeight;
    private float sourceParentViewTopOffset;
    private int sourceBlurredViewTopOffset;
    private int sourceBlurredViewBottomOffset;

    public PreviewChatMessageCell(
            @NonNull Context context,
            int currentAccount,
            @Nullable ChatMessageSharedResources sharedResources,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            @NonNull ViewGroup spoilerHostView
    ) {
        super(context, currentAccount, true, sharedResources, resourcesProvider);
        this.spoilerHostView = spoilerHostView;
        setDelegate(previewDelegate);
        shouldCheckVisibleOnScreen = false;
    }

    @Override
    protected boolean isMenuPreview() {
        return true;
    }

    @Override
    protected float getBackgroundGradientY() {
        return Float.isFinite(sourceGradientY) ? sourceGradientY : super.getBackgroundGradientY();
    }

    float getSourceGradientY() {
        return sourceGradientY;
    }

    void setSourceGradientY(float y) {
        sourceGradientY = y;
    }

    int getSourceParentWidth(int fallback) {
        return sourceParentWidth > 0 ? sourceParentWidth : fallback;
    }

    int getSourceParentHeight(int fallback) {
        return sourceParentHeight > 0 ? sourceParentHeight : fallback;
    }

    int getSourceBackgroundHeight(int fallback) {
        return sourceBackgroundHeight > 0 ? sourceBackgroundHeight : fallback;
    }

    float getSourceParentViewTopOffset() {
        return sourceParentViewTopOffset;
    }

    int getSourceBlurredViewTopOffset() {
        return sourceBlurredViewTopOffset;
    }

    int getSourceBlurredViewBottomOffset() {
        return sourceBlurredViewBottomOffset;
    }

    float getSourceVisibleTop(float fallback) {
        return Float.isFinite(sourceVisibleTop) ? sourceVisibleTop : fallback;
    }

    @Override
    protected SpoilerEffect2 makeSpoilerEffect() {
        return SpoilerEffect2.getInstance(SpoilerEffect2.TYPE_MESSAGE_MENU, this, spoilerHostView);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyFrozenVideoFrame();
    }

    @Override
    public void setMessageObject(
            MessageObject messageObject,
            MessageObject.GroupedMessages groupedMessages,
            boolean bottomNear,
            boolean topNear,
            boolean firstInChat,
            boolean lastInChatList
    ) {
        super.setMessageObject(messageObject, groupedMessages, bottomNear, topNear, firstInChat, lastInChatList);
        if (isAttachedToWindow()) {
            applyFrozenVideoFrame();
        }
    }

    @Override
    public void setPressed(boolean pressed) {
    }

    @Override
    public boolean isPressed() {
        return false;
    }

    @Override
    public void drawOverlays(Canvas canvas) {
        if (!pollButtons.isEmpty()) {
            firstVisiblePollButton = 0;
            lastVisiblePollButton = pollButtons.size() - 1;
        }
        super.drawOverlays(canvas);
    }

    public void clearFrozenVideoFrame() {
        final Bitmap frame = frozenVideoFrame;
        frozenVideoFrame = null;
        if (frame != null) {
            final ImageReceiver photoImage = getPhotoImage();
            if (photoImage != null && photoImage.getBitmap() == frame) {
                photoImage.setCrossfadeWithOldImage(false);
                photoImage.setImageBitmap((Bitmap) null);
            }
        }
    }

    private void applyFrozenVideoFrame() {
        final Bitmap frame = frozenVideoFrame;
        if (frame == null || frame.isRecycled()) {
            return;
        }
        final ImageReceiver photoImage = getPhotoImage();
        if (photoImage != null) {
            photoImage.setLayerNum(512);
            photoImage.setCrossfadeWithOldImage(false);
            photoImage.setImageBitmap(frame);
        }
    }

    public void bindFromSource(
            @NonNull ChatMessageCell source,
            boolean exactSourceMatch,
            @NonNull MessageObject messageObject,
            @Nullable MessageObject.GroupedMessages group,
            boolean pinnedBottom,
            boolean pinnedTop,
            boolean firstInChat,
            boolean lastInChatList,
            @Nullable Bitmap frozenVideoFrame
    ) {
        previewDelegate.setWrapped(source.getDelegate());
        this.frozenVideoFrame = frozenVideoFrame;
        sourceGradientY = exactSourceMatch ? source.getY() : Float.NaN;
        sourceVisibleTop = exactSourceMatch ? source.visibleTop : Float.NaN;
        sourceParentWidth = source.parentWidth;
        sourceParentHeight = source.parentHeight;
        sourceBackgroundHeight = source.backgroundHeight;
        sourceParentViewTopOffset = source.parentViewTopOffset;
        sourceBlurredViewTopOffset = source.blurredViewTopOffset;
        sourceBlurredViewBottomOffset = source.blurredViewBottomOffset;
        source.copyParamsTo(this);
        source.copyVisiblePartTo(this);
        copySpoilerEffect2AttachIndexFrom(source);
        setShowTopic(true);
        setSpoilersSuppressed(false);
        setInvalidatesParent(group != null);
        setMessageObject(messageObject, group, pinnedBottom, pinnedTop, firstInChat, lastInChatList);
        final ImageReceiver photoImage = getPhotoImage();
        if (photoImage != null) {
            photoImage.setLayerNum(512);
        }
    }
}
