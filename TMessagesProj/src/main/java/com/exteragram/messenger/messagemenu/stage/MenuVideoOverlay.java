/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.stage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.AspectRatioFrameLayout;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.utils.roundvideo.RoundVideoRenderer;
import org.telegram.utils.roundvideo.RoundVideoTimebase;
import org.telegram.utils.roundvideo.RoundVideoTimeline;

public final class MenuVideoOverlay {

    private static final int MAX_CAPTURE_SIZE = 384;

    private final MessageObject message;
    private final Runnable restoreHostVideo;
    private final Runnable onInvalidateHost;
    private final FrameLayout videoContainer;
    private final AspectRatioFrameLayout aspectRatioFrameLayout;
    private final TextureView textureView;
    private final Paint frozenPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect frozenDstRect = new Rect();
    private final int[] outlineRadii = new int[4];

    @Nullable
    private Bitmap frozenFrame;
    @Nullable
    private RoundVideoRenderer roundShadowRenderer;
    private boolean ownsFrozenBitmap;
    private boolean isRoundVideo;
    private int roundFullSize;
    private boolean ownsTextureView;
    private boolean hasLiveFrame;
    private boolean holdingFrameForReturn;
    private boolean released;

    public MenuVideoOverlay(
            @NonNull Context context,
            @NonNull MessageObject message,
            @Nullable Bitmap initialFrozenFrame,
            @NonNull Runnable restoreHostVideo,
            @NonNull Runnable onInvalidateHost
    ) {
        this.message = message;
        this.frozenFrame = initialFrozenFrame;
        this.restoreHostVideo = restoreHostVideo;
        this.onInvalidateHost = onInvalidateHost;

        videoContainer = new FrameLayout(context) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                if (!hasLiveFrame && frozenFrame != null && !frozenFrame.isRecycled()) {
                    frozenDstRect.set(0, 0, getWidth(), getHeight());
                    canvas.drawBitmap(frozenFrame, null, frozenDstRect, frozenPaint);
                }
            }
        };
        videoContainer.setWillNotDraw(false);
        videoContainer.setClipToOutline(true);
        videoContainer.setVisibility(View.GONE);
        videoContainer.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (isRoundVideo) {
                    final int size = roundFullSize > 0 ? roundFullSize : Math.min(view.getMeasuredWidth(), view.getMeasuredHeight());
                    outline.setOval(0, 0, size, size);
                } else {
                    int maxRad = 0;
                    for (int i = 0; i < 4; i++) {
                        if (outlineRadii[i] > maxRad) {
                            maxRad = outlineRadii[i];
                        }
                    }
                    outline.setRoundRect(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight(), maxRad);
                }
            }
        });

        aspectRatioFrameLayout = new AspectRatioFrameLayout(context) {
            @Override
            public void setDrawingReady(boolean value) {
                super.setDrawingReady(value);
                videoContainer.invalidate();
                onInvalidateHost.run();
            }
        };
        aspectRatioFrameLayout.setBackgroundColor(0);
        videoContainer.addView(aspectRatioFrameLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));

        textureView = new TextureView(context) {
            @Nullable
            private SurfaceTextureListener delegateListener;

            private final SurfaceTextureListener wrappedListener = new SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int width, int height) {
                    if (delegateListener != null) {
                        delegateListener.onSurfaceTextureAvailable(surface, width, height);
                    }
                    videoContainer.invalidate();
                }

                @Override
                public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surface, int width, int height) {
                    if (delegateListener != null) {
                        delegateListener.onSurfaceTextureSizeChanged(surface, width, height);
                    }
                }

                @Override
                public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
                    hasLiveFrame = false;
                    return delegateListener == null || delegateListener.onSurfaceTextureDestroyed(surface);
                }

                @Override
                public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {
                    if (delegateListener != null) {
                        delegateListener.onSurfaceTextureUpdated(surface);
                    }
                    if (ownsTextureView && !hasLiveFrame) {
                        hasLiveFrame = true;
                        clearFrozenFrame();
                        videoContainer.invalidate();
                        onInvalidateHost.run();
                    }
                }
            };

            @Override
            public void setSurfaceTextureListener(@Nullable SurfaceTextureListener listener) {
                delegateListener = listener;
                super.setSurfaceTextureListener(listener == null ? null : wrappedListener);
            }

            @Nullable
            @Override
            public SurfaceTextureListener getSurfaceTextureListener() {
                return delegateListener;
            }
        };
        textureView.setOpaque(false);
        aspectRatioFrameLayout.addView(textureView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
    }

    @NonNull
    public FrameLayout getContainer() {
        return videoContainer;
    }

    public boolean isUnderlay() {
        return message.type == MessageObject.TYPE_ROUND_VIDEO;
    }

    public boolean isActive() {
        return !released && videoContainer.getVisibility() == View.VISIBLE && (ownsTextureView || holdingFrameForReturn);
    }

    @Nullable
    public TextureView getTextureView() {
        return ownsTextureView && textureView.isAvailable() ? textureView : null;
    }

    public boolean canAttach() {
        if (released || holdingFrameForReturn) {
            return false;
        }
        if (!message.isRoundVideo() && !message.isVideo()) {
            return false;
        }
        if (message.isVoiceTranscriptionOpen()) {
            return false;
        }
        final MediaController mediaController = MediaController.getInstance();
        return mediaController.isPlayingMessage(message) && !mediaController.isPiPShown();
    }

    public void syncWithCell(@Nullable ChatMessageCell cell) {
        if (released) {
            return;
        }
        if (holdingFrameForReturn) {
            if (cell != null) {
                applyGeometry(cell);
            }
            return;
        }
        if (cell == null || !canAttach()) {
            if (ownsTextureView || videoContainer.getVisibility() == View.VISIBLE) {
                final MediaController mediaController = MediaController.getInstance();
                detach(mediaController.isPlayingMessage(message) && !mediaController.isPiPShown());
            }
            return;
        }
        if (!ownsTextureView) {
            attachToPlayer(cell);
        }
        applyGeometry(cell);
    }

    private void attachToPlayer(@NonNull ChatMessageCell cell) {
        isRoundVideo = message.isRoundVideo();
        hasLiveFrame = false;
        videoContainer.setVisibility(View.VISIBLE);
        aspectRatioFrameLayout.setResizeMode(isRoundVideo ? AspectRatioFrameLayout.RESIZE_MODE_FIT : AspectRatioFrameLayout.RESIZE_MODE_FILL);
        aspectRatioFrameLayout.setDrawingReady(true);
        videoContainer.setTag(1);
        applyGeometry(cell);
        MediaController.getInstance().setTextureView(textureView, aspectRatioFrameLayout, videoContainer, true);
        ownsTextureView = true;
        onInvalidateHost.run();
    }

    private void applyGeometry(@NonNull ChatMessageCell cell) {
        final ImageReceiver imageReceiver = cell.getPhotoImage();
        if (imageReceiver == null) {
            return;
        }
        final float imgW = imageReceiver.getImageWidth();
        final float imgH = imageReceiver.getImageHeight();
        if (imgW <= 0f || imgH <= 0f) {
            return;
        }
        isRoundVideo = message.isRoundVideo();
        videoContainer.setTranslationX(imageReceiver.getImageX());
        videoContainer.setTranslationY(cell.getPaddingTop() + imageReceiver.getImageY());
        final ViewGroup.LayoutParams lp = videoContainer.getLayoutParams();
        if (isRoundVideo) {
            final int fullSize = AndroidUtilities.roundPlayingMessageSize(cell.isSideMenued, cell.isCompactMode());
            final boolean sizeChanged = roundFullSize != fullSize || lp.width != fullSize || lp.height != fullSize;
            roundFullSize = fullSize;
            if (sizeChanged) {
                lp.width = fullSize;
                lp.height = fullSize;
                videoContainer.setLayoutParams(lp);
                videoContainer.measure(
                        View.MeasureSpec.makeMeasureSpec(fullSize, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(fullSize, View.MeasureSpec.EXACTLY)
                );
                videoContainer.layout(0, 0, fullSize, fullSize);
                videoContainer.invalidateOutline();
            }
            final float insetScale = (fullSize + AndroidUtilities.roundMessageInset * 2) / (float) fullSize;
            final float transitionScale = imgW / (float) fullSize;
            final boolean shaped = message.hasRoundVideoDisplay();
            videoContainer.setPivotX(0f);
            videoContainer.setPivotY(0f);
            videoContainer.setScaleX(transitionScale);
            videoContainer.setScaleY(transitionScale);
            videoContainer.setClipToOutline(!shaped);
            textureView.setScaleX(shaped ? 1f : insetScale);
            textureView.setScaleY(shaped ? 1f : insetScale);
        } else {
            videoContainer.setClipToOutline(true);
            final int targetW = Math.round(imgW);
            final int targetH = Math.round(imgH);
            boolean outlineChanged = false;
            final int[] rad = imageReceiver.getRoundRadius();
            if (rad != null && rad.length >= 4) {
                for (int i = 0; i < 4; i++) {
                    if (outlineRadii[i] != rad[i]) {
                        outlineRadii[i] = rad[i];
                        outlineChanged = true;
                    }
                }
            }
            if (lp.width != targetW || lp.height != targetH) {
                lp.width = targetW;
                lp.height = targetH;
                videoContainer.setLayoutParams(lp);
                videoContainer.measure(
                        View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY)
                );
                videoContainer.layout(0, 0, targetW, targetH);
                outlineChanged = true;
            }
            if (outlineChanged) {
                videoContainer.invalidateOutline();
            }
            videoContainer.setPivotX(0f);
            videoContainer.setPivotY(0f);
            videoContainer.setScaleX(1f);
            videoContainer.setScaleY(1f);
            textureView.setScaleX(1f);
            textureView.setScaleY(1f);
        }
    }

    public void handoffBackForReturn() {
        if (released || !ownsTextureView) {
            return;
        }
        captureCurrentFrame();
        holdingFrameForReturn = true;
        hasLiveFrame = false;
        ownsTextureView = false;
        videoContainer.invalidate();
        restoreHostVideo.run();
    }

    @Nullable
    public static Bitmap captureFrame(@Nullable TextureView view) {
        if (view == null || !view.isAvailable()) {
            return null;
        }
        final int w = view.getWidth();
        final int h = view.getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }
        final int maxDim = Math.max(w, h);
        try {
            if (maxDim <= MAX_CAPTURE_SIZE) {
                return view.getBitmap();
            }
            final float scale = MAX_CAPTURE_SIZE / (float) maxDim;
            final int targetW = Math.max(1, Math.round(w * scale));
            final int targetH = Math.max(1, Math.round(h * scale));
            return view.getBitmap(targetW, targetH);
        } catch (RuntimeException | OutOfMemoryError e) {
            FileLog.e(e);
            return null;
        }
    }

    @Nullable
    public Bitmap captureCurrentFrame() {
        if (!ownsTextureView || !textureView.isAvailable()) {
            return frozenFrame;
        }
        final Bitmap latest = captureFrame(textureView);
        if (latest != null && !latest.isRecycled()) {
            clearFrozenFrame();
            frozenFrame = latest;
            ownsFrozenBitmap = true;
        }
        return frozenFrame;
    }

    private void clearFrozenFrame() {
        if (ownsFrozenBitmap && frozenFrame != null && !frozenFrame.isRecycled()) {
            frozenFrame.recycle();
        }
        frozenFrame = null;
        ownsFrozenBitmap = false;
    }

    public void detach(boolean restoreHost) {
        holdingFrameForReturn = false;
        hasLiveFrame = false;
        final boolean wasOwner = ownsTextureView;
        ownsTextureView = false;
        videoContainer.setTag(null);
        aspectRatioFrameLayout.setDrawingReady(false);
        videoContainer.setVisibility(View.GONE);
        if (wasOwner && restoreHost) {
            restoreHostVideo.run();
        }
    }

    public void release() {
        if (released) {
            return;
        }
        detach(true);
        released = true;
        clearFrozenFrame();
    }

    public void drawRoundShadowIfNeeded(@NonNull Canvas canvas, @Nullable ChatMessageCell cell) {
        if (!isActive() || !isUnderlay() || cell == null || Theme.chat_roundVideoShadow == null) {
            return;
        }
        final int size = roundFullSize > 0
                ? roundFullSize
                : AndroidUtilities.roundPlayingMessageSize(cell.isSideMenued, cell.isCompactMode());
        canvas.save();
        canvas.scale(videoContainer.getScaleX(), videoContainer.getScaleY(), videoContainer.getX(), videoContainer.getY());
        Theme.chat_roundVideoShadow.setAlpha(255);
        final TLRPC.Document document = message.getDocument();
        final RoundVideoTimeline timeline = document != null
                ? message.getRoundVideoTimeline(RoundVideoTimebase.get(document.id))
                : null;
        if (timeline != null) {
            if (roundShadowRenderer == null) {
                roundShadowRenderer = new RoundVideoRenderer();
            }
            roundShadowRenderer.setTime(timeline, Math.max(0, MediaController.getInstance().getShownFrameMs(message)));
            Theme.chat_roundVideoShadow.draw(canvas, roundShadowRenderer.getInsetOutline(videoContainer.getX(), videoContainer.getY(), size, AndroidUtilities.dp(1)));
        } else {
            final int x = (int) videoContainer.getX() - AndroidUtilities.dp(3);
            final int y = (int) videoContainer.getY() - AndroidUtilities.dp(2);
            Theme.chat_roundVideoShadow.setBounds(x, y, x + size + AndroidUtilities.dp(6), y + size + AndroidUtilities.dp(6));
            Theme.chat_roundVideoShadow.draw(canvas);
        }
        canvas.restore();
    }

    public void drawVideoTopOverlaysIfNeeded(@NonNull Canvas canvas, @Nullable ChatMessageCell cell) {
        if (!isActive() || isUnderlay() || cell == null) {
            return;
        }
        canvas.save();
        canvas.translate(0f, cell.getPaddingTop());
        if (isRoundVideo) {
            cell.drawRoundProgress(canvas);
        } else {
            cell.drawOverlays(canvas);
            if (cell.needDrawTime()) {
                cell.drawTime(canvas, cell.getAlpha(), true);
            }
        }
        canvas.restore();
    }
}
