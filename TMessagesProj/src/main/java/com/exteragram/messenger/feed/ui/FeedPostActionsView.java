package com.exteragram.messenger.feed.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.StateSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.exteragram.messenger.utils.ui.MonetUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.IMessageCell;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.ButtonBounce;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LoadingDrawable;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Arrays;

public class FeedPostActionsView extends View implements IMessageCell, RecyclerListView.HitTestable {

    public interface Delegate {
        void onReactionPressed(FeedPostActionsView view, MessageObject message, TLRPC.ReactionCount reaction);

        void onCommentsPressed(FeedPostActionsView view, MessageObject message);
    }

    private static final int ROW = 16;
    private static final int ICON_GAP = 6;
    private static final int AVATAR_GAP = 5;
    private static final int AVATAR_STEP = 11;
    private static final int ROWS_GAP = 10;
    private static final int INSET_X = 8;
    private static final int INSET_Y = 6;

    private final int currentAccount;
    private final Theme.ResourcesProvider resourcesProvider;
    private final ReactionsLayoutInBubble reactions;
    private final ImageReceiver[] avatars = new ImageReceiver[3];
    private final AvatarDrawable[] avatarDrawables = new AvatarDrawable[3];
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics fontMetrics = new Paint.FontMetrics();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF commentBounds = new RectF();
    private final RectF commentHit = new RectF();
    private final ButtonBounce commentBounce = new ButtonBounce(this);
    private final Drawable commentIcon, arrowIcon;
    private final float[] loadingRadii = new float[8];
    private final int touchSlop;

    private Delegate delegate;
    private MessageObject reactionsMessage, commentsMessage;
    private int avatarsCount;
    private String commentText;
    private CharSequence commentLine;
    private float commentLineWidth;
    private boolean commentUnread;
    private int commentTop;
    private int contentWidth, contentHeight;
    private int iconColor;

    private Drawable selector;
    private int selectorColor;
    private LoadingDrawable loadingDrawable;
    private boolean loading;

    private boolean attached, handling, commentPressed;
    private float downX, downY;
    private ValueAnimator animator;
    private float animationProgress = 1f;

    public FeedPostActionsView(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.currentAccount = currentAccount;
        this.resourcesProvider = resourcesProvider;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        textPaint.setTypeface(AndroidUtilities.regular());
        reactions = new ReactionsLayoutInBubble(this);
        reactions.compactBackgroundKey = MonetUtils.dialogsBackgroundKey();
        for (int i = 0; i < avatars.length; i++) {
            avatars[i] = new ImageReceiver(this);
            avatars[i].setRoundRadius(dp(ROW) / 2);
            avatarDrawables[i] = new AvatarDrawable(resourcesProvider);
        }
        commentIcon = ContextCompat.getDrawable(context, R.drawable.msg_msgbubble).mutate();
        arrowIcon = ContextCompat.getDrawable(context, R.drawable.msg_arrowright).mutate();
    }

    public void setDelegate(Delegate delegate) {
        this.delegate = delegate;
    }

    public int getInsetX() {
        return dp(INSET_X);
    }

    public int getInsetY() {
        return dp(INSET_Y);
    }

    public int getContentHeight() {
        return contentHeight;
    }

    public MessageObject getCommentsMessage() {
        return commentsMessage;
    }

    public void bind(MessageObject reactionsMessage, MessageObject commentsMessage, boolean animated) {
        animated = animated && attached && contentWidth > 0 && this.reactionsMessage == reactionsMessage;
        if (animator != null) {
            animator.cancel();
        }
        if (animated) {
            reactions.recordDrawingState();
        }
        if (this.commentsMessage != commentsMessage) {
            setCommentsLoading(false);
            if (loadingDrawable != null) {
                loadingDrawable.reset();
            }
        }
        this.reactionsMessage = reactionsMessage;
        this.commentsMessage = commentsMessage;
        reactions.setMessage(reactionsMessage, false, false, resourcesProvider);
        bindComments();
        if (contentWidth > 0) {
            layoutContent(contentWidth);
        }
        if (animated && reactions.animateChange()) {
            animationProgress = 0f;
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(250);
            animator.setInterpolator(CubicBezierInterpolator.DEFAULT);
            animator.addUpdateListener(a -> {
                animationProgress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    animator = null;
                    animationProgress = 1f;
                    reactions.resetAnimation();
                    invalidate();
                }
            });
            animator.start();
        } else {
            animationProgress = 1f;
            reactions.resetAnimation();
        }
        requestLayout();
        invalidate();
    }

    private void bindComments() {
        avatarsCount = 0;
        commentUnread = false;
        final TLGen_MessageReplies replies = commentsMessage != null ? commentsMessage.messageOwner.replies : null;
        if (replies == null) {
            commentText = null;
            for (ImageReceiver avatar : avatars) {
                avatar.clearImage();
            }
            return;
        }
        commentText = replies.replies == 0 ? LocaleController.getString(R.string.LeaveAComment) : LocaleController.formatPluralString("CommentsCount", replies.replies);
        commentUnread = replies.read_max_id != 0 && replies.read_max_id < replies.max_id;
        if (replies.replies != 0 && replies.recent_repliers != null) {
            final MessagesController controller = MessagesController.getInstance(currentAccount);
            for (int i = 0; i < replies.recent_repliers.size() && avatarsCount < avatars.length; i++) {
                final long id = DialogObject.getPeerDialogId(replies.recent_repliers.get(i));
                final TLObject peer = controller.getUserOrChat(id);
                if (peer == null) {
                    continue;
                }
                avatarDrawables[avatarsCount].setInfo(currentAccount, peer);
                avatars[avatarsCount].setForUserOrChat(peer, avatarDrawables[avatarsCount]);
                avatarsCount++;
            }
        }
        for (int i = avatarsCount; i < avatars.length; i++) {
            avatars[i].clearImage();
        }
    }

    public void animateReaction(ReactionsLayoutInBubble.VisibleReaction reaction) {
        reactions.animateReaction(reaction);
        invalidate();
    }

    public void setCommentsLoading(boolean loading) {
        if (this.loading == loading) {
            return;
        }
        this.loading = loading;
        if (loading) {
            if (loadingDrawable == null) {
                loadingDrawable = new LoadingDrawable();
                loadingDrawable.setAppearByGradient(true);
                loadingDrawable.setGradientScale(3.5f);
                loadingDrawable.setSpeed(.5f);
                loadingDrawable.strokePaint.setStrokeWidth(dp(1));
                loadingDrawable.setCallback(this);
            }
            loadingDrawable.resetDisappear();
            loadingDrawable.reset();
        } else if (loadingDrawable != null) {
            loadingDrawable.disappear();
        }
        invalidate();
    }

    private float avatarsWidth() {
        return avatarsCount == 0 ? 0 : dp(ROW) + dp(AVATAR_STEP) * (avatarsCount - 1) + dp(AVATAR_GAP);
    }

    private void layoutContent(int width) {
        contentWidth = width;
        reactions.measure(width, LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        reactions.x = dp(INSET_X);
        reactions.y = dp(INSET_Y);
        reactions.totalHeight = reactions.height;
        int height = reactions.isEmpty ? 0 : reactions.height;
        if (commentText != null) {
            if (height > 0) {
                height += dp(ROWS_GAP);
            }
            commentTop = height;
            height += dp(ROW);
            textPaint.setTextSize(dp(Math.max(11, SharedConfig.fontSize - 2)));
            final float available = width - dp(ROW + ICON_GAP) - avatarsWidth() - dp(ROW);
            commentLine = TextUtils.ellipsize(commentText, textPaint, Math.max(0, available), TextUtils.TruncateAt.END);
            commentLineWidth = textPaint.measureText(commentLine, 0, commentLine.length());
            final float rowWidth = dp(ROW + ICON_GAP) + avatarsWidth() + commentLineWidth + dp(ROW);
            final float left = dp(INSET_X) + (LocaleController.isRTL ? width - rowWidth : 0);
            final float top = dp(INSET_Y) + commentTop;
            commentBounds.set(left, top, left + rowWidth, top + dp(ROW));
            commentHit.set(commentBounds.left - dp(6), commentBounds.top - dp(4), commentBounds.right + dp(6), commentBounds.bottom + dp(4));
        } else {
            commentBounds.setEmpty();
            commentHit.setEmpty();
        }
        contentHeight = height;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec);
        layoutContent(Math.max(0, width - dp(INSET_X) * 2));
        setMeasuredDimension(width, contentHeight + dp(INSET_Y) * 2);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        reactions.draw(canvas, animationProgress, null);
        if (commentText == null || commentLine == null) {
            return;
        }
        final int color = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider);
        if (iconColor != color) {
            iconColor = color;
            final PorterDuffColorFilter filter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
            commentIcon.setColorFilter(filter);
            arrowIcon.setColorFilter(filter);
        }
        final int size = dp(ROW);
        final float x = commentBounds.left, y = commentBounds.top;

        canvas.save();
        final float scale = commentBounce.getScale(0.02f);
        canvas.scale(scale, scale, commentBounds.centerX(), commentBounds.centerY());

        final int newSelectorColor = Theme.multAlpha(color, .15f);
        if (selector == null) {
            selector = Theme.createRadSelectorDrawable(selectorColor = newSelectorColor, 6, 6);
            selector.setCallback(this);
        } else if (selectorColor != newSelectorColor) {
            Theme.setSelectorDrawableColor(selector, selectorColor = newSelectorColor, true);
        }
        final int[] state = commentPressed ? new int[] {android.R.attr.state_pressed, android.R.attr.state_enabled} : StateSet.NOTHING;
        if (!Arrays.equals(selector.getState(), state)) {
            selector.setState(state);
        }
        selector.setBounds((int) commentHit.left, (int) commentHit.top, (int) commentHit.right, (int) commentHit.bottom);
        selector.draw(canvas);
        if (loadingDrawable != null && (loading || loadingDrawable.isDisappearing())) {
            loadingDrawable.setColors(Theme.multAlpha(color, .1f), Theme.multAlpha(color, .3f), Theme.multAlpha(color, .3f), Theme.multAlpha(color, 1.25f));
            Arrays.fill(loadingRadii, dp(6));
            loadingDrawable.setBounds(commentHit);
            loadingDrawable.setRadii(loadingRadii);
            loadingDrawable.draw(canvas);
            invalidate();
        }

        commentIcon.setBounds((int) x, (int) y, (int) x + size, (int) y + size);
        commentIcon.draw(canvas);
        float cx = x + size + dp(ICON_GAP);
        if (avatarsCount > 0) {
            paint.setColor(Theme.getColor(MonetUtils.dialogsBackgroundKey(), resourcesProvider));
            for (int i = avatarsCount - 1; i >= 0; i--) {
                final float ax = cx + dp(AVATAR_STEP) * i;
                if (i != avatarsCount - 1) {
                    canvas.drawCircle(ax + size / 2f, y + size / 2f, size / 2f + dp(1.33f), paint);
                }
                avatars[i].setImageCoords(ax, y, size, size);
                avatars[i].draw(canvas);
            }
            cx += avatarsWidth();
        }
        textPaint.setColor(color);
        textPaint.getFontMetrics(fontMetrics);
        canvas.drawText(commentLine, 0, commentLine.length(), cx, y + (size - fontMetrics.ascent - fontMetrics.descent) / 2f, textPaint);
        cx += commentLineWidth;
        arrowIcon.setBounds((int) cx, (int) y, (int) cx + size, (int) y + size);
        arrowIcon.draw(canvas);
        cx += size;
        if (commentUnread) {
            paint.setColor(color);
            canvas.drawCircle(cx + dp(8), y + size / 2f, dp(2.5f), paint);
        }
        canvas.restore();
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == selector || who == loadingDrawable || reactions.verifyDrawable(who) || super.verifyDrawable(who);
    }

    @Override
    public boolean hasClickableNodeAt(float x, float y) {
        if (!commentHit.isEmpty() && commentHit.contains(x, y)) {
            return true;
        }
        if (reactions.isEmpty) {
            return false;
        }
        final float rx = x - reactions.x, ry = y - reactions.y;
        for (int i = 0; i < reactions.reactionButtons.size(); i++) {
            final ReactionsLayoutInBubble.ReactionButton button = reactions.reactionButtons.get(i);
            if (rx > button.x && rx < button.x + button.width && ry > button.y && ry < button.y + button.height) {
                return true;
            }
        }
        return false;
    }

    private void setCommentPressed(boolean pressed) {
        if (commentPressed == pressed) {
            return;
        }
        commentPressed = pressed;
        commentBounce.setPressed(pressed);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            handling = hasClickableNodeAt(event.getX(), event.getY());
            if (!handling) {
                return false;
            }
            downX = event.getX();
            downY = event.getY();
            if (commentHit.contains(downX, downY)) {
                setCommentPressed(true);
                return true;
            }
        }
        if (!handling) {
            return false;
        }
        if (commentPressed) {
            if (action == MotionEvent.ACTION_MOVE) {
                if (Math.abs(event.getX() - downX) > touchSlop || Math.abs(event.getY() - downY) > touchSlop) {
                    setCommentPressed(false);
                }
            } else if (action == MotionEvent.ACTION_UP) {
                setCommentPressed(false);
                if (delegate != null && commentsMessage != null && !loading) {
                    playSoundEffect(SoundEffectConstants.CLICK);
                    delegate.onCommentsPressed(this, commentsMessage);
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                setCommentPressed(false);
            }
        } else {
            reactions.checkTouchEvent(event);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            handling = false;
        }
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        reactions.onAttachToWindow();
        for (ImageReceiver avatar : avatars) {
            avatar.onAttachedToWindow();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        if (animator != null) {
            animator.cancel();
        }
        reactions.onDetachFromWindow();
        for (ImageReceiver avatar : avatars) {
            avatar.onDetachedFromWindow();
        }
    }

    @Override
    public MessageObject getMessageObject() {
        return reactionsMessage;
    }

    @Override
    public ReactionsLayoutInBubble getReactionsLayout() {
        return reactions;
    }

    @Override
    public void didPressReactionFromLayout(TLRPC.ReactionCount reaction, boolean longpress, float x, float y) {
        if (longpress || delegate == null || reactionsMessage == null) {
            return;
        }
        delegate.onReactionPressed(this, reactionsMessage, reaction);
    }

    @Override
    public float getDeltaTop() {
        return 0;
    }

    @Override
    public float getDeltaLeft() {
        return 0;
    }

    @Override
    public float getDeltaBottom() {
        return 0;
    }

    @Override
    public float getDeltaRight() {
        return 0;
    }

    public static MessageObject pickReactionsMessage(ArrayList<MessageObject> album) {
        for (int i = 0; i < album.size(); i++) {
            if (album.get(i).hasReactions()) {
                return album.get(i);
            }
        }
        return album.get(0);
    }

    public static MessageObject pickCommentsMessage(int currentAccount, ArrayList<MessageObject> album) {
        for (int i = 0; i < album.size(); i++) {
            final MessageObject message = album.get(i);
            final TLGen_MessageReplies replies = message.messageOwner.replies;
            if (replies == null || !replies.comments || message.getDialogId() >= 0 || message.getId() <= 0) {
                continue;
            }
            final TLGen_ChatFull full = MessagesController.getInstance(currentAccount).getChatFull(-message.getDialogId());
            if (full != null && full.linked_chat_id != replies.channel_id) {
                return null;
            }
            return message;
        }
        return null;
    }
}
