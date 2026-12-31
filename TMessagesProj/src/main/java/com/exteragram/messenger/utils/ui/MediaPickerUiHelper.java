/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.RecyclerListView;

import java.util.function.IntFunction;

public abstract class MediaPickerUiHelper {
    public static final int TAB_EMOJI = 0;
    public static final int TAB_GIFS = 1;
    public static final int TAB_STICKERS = 2;

    private final ViewGroup panel;
    private final MediaGridTransition mediaGridTransition;
    private final int[] mediaPickerLevels = {
            ExteraConfig.getEmojiPickerDensity(), ExteraConfig.getGifPickerDensity(), ExteraConfig.getStickerPickerDensity()
    };

    private final class MediaResizeSession extends RecyclerView.AdapterDataObserver {
        final int tab;
        final int startLevel;
        final int width;
        final int height;
        final RecyclerListView grid;
        final RecyclerView.Adapter<?> adapter;
        final MediaGridPinch.Anchor anchor;
        boolean applyingLayout;
        int dataVersion;
        MediaGridTransition.Visible pendingGeometry;

        MediaResizeSession(int tab, RecyclerListView grid, MediaGridPinch.Anchor anchor) {
            this.tab = tab;
            this.grid = grid;
            this.anchor = anchor;
            adapter = grid.getAdapter();
            startLevel = mediaPickerLevels[tab];
            width = grid.getWidth();
            height = grid.getHeight();
        }

        @Override
        public void onChanged() {
            if (!applyingLayout) {
                dataVersion++;
            }
        }

        @Override
        public void onItemRangeChanged(int start, int count) {
            onChanged();
        }

        @Override
        public void onItemRangeChanged(int start, int count, Object payload) {
            onChanged();
        }

        @Override
        public void onItemRangeInserted(int start, int count) {
            onChanged();
        }

        @Override
        public void onItemRangeRemoved(int start, int count) {
            onChanged();
        }

        @Override
        public void onItemRangeMoved(int from, int to, int count) {
            onChanged();
        }

        boolean isValid() {
            return !isFrozen() && dataVersion == 0 && currentMediaTab() == tab && grid.isShown()
                    && grid.getAdapter() == adapter && grid.getWidth() == width && grid.getHeight() == height;
        }
    }

    private MediaResizeSession mediaPinch;
    private int dirtyPickerLayouts;

    protected MediaPickerUiHelper(ViewGroup panel, MediaGridTransition transition) {
        this.panel = panel;
        mediaGridTransition = transition;
    }

    protected abstract boolean isFrozen();
    protected abstract int currentMediaTab();
    protected abstract GridLayoutManager mediaLayout(int tab);
    protected abstract IntFunction<Object> mediaKeys(int tab, RecyclerView.Adapter<?> adapter);
    protected abstract void updateMediaDensityLayout(int tab);

    public int level(int tab) {
        return mediaPickerLevels[tab];
    }

    public ItemOptions showSizeOptions(View button, RecyclerListView grid, int tab, Theme.ResourcesProvider resourcesProvider) {
        syncDensity();
        int level = level(tab);
        ViewGroup popupRoot = button.getRootView() instanceof ViewGroup root ? root : panel;
        int menuWidth = Math.min(208, (int) (popupRoot.getWidth() / AndroidUtilities.density) - 16);
        ItemOptions options = ItemOptions.makeOptions(popupRoot, resourcesProvider, button, false, true)
                .setGravity(Gravity.LEFT)
                .forceTop(true)
                .translate(-dp(8), 0)
                .setDimAlpha(0)
                .setDrawScrim(false)
                .setMinWidth(menuWidth);
        options.addChecked(level == 2, LocaleController.getString(R.string.EmojiPickerSizeSmall), () -> selectLevel(grid, tab, 2));
        options.addChecked(level == 1, LocaleController.getString(R.string.EmojiPickerSizeDefault), () -> selectLevel(grid, tab, 1));
        options.addChecked(level == 0, LocaleController.getString(R.string.EmojiPickerSizeLarge), () -> selectLevel(grid, tab, 0));
        var note = PopupUtils.addPopupNote(options, LocaleController.getString(R.string.EmojiPickerPinchHint),
                Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider));
        note.setTag(R.id.fit_width_tag, null);
        note.getLayoutParams().width = dp(menuWidth);
        options.show();
        return options;
    }

    private void selectLevel(RecyclerListView grid, int tab, int target) {
        if (mediaPinch != null || isFrozen() || currentMediaTab() != tab || !grid.isShown() || level(tab) == target) {
            return;
        }
        RecyclerView.Adapter<?> adapter = grid.getAdapter();
        if (adapter == null) {
            return;
        }
        grid.stopScroll();
        GridLayoutManager layout = mediaLayout(tab);
        IntFunction<Object> keyAt = mediaKeys(tab, adapter);
        MediaGridPinch.Anchor anchor = null;
        for (int position = layout.findFirstVisibleItemPosition(), last = layout.findLastVisibleItemPosition();
                position >= 0 && position <= last; position++) {
            View item = layout.findViewByPosition(position);
            if (item != null && keyAt.apply(position) != null) {
                anchor = MediaGridPinch.Anchor.capture(keyAt, position, layout.getDecoratedTop(item) - grid.getPaddingTop());
                break;
            }
        }
        mediaGridTransition.cancel(grid);
        mediaGridTransition.setFocus(panel, grid, panel.getWidth() / 2f, panel.getHeight() / 2f);
        changeMediaLevel(new MediaResizeSession(tab, grid, anchor), target, SharedConfig.animationsEnabled(), anchor != null);
        saveLevel(tab, target);
    }

    public boolean hasDirtyLayouts() {
        return dirtyPickerLayouts != 0;
    }

    public boolean begin(int tab, RecyclerListView grid, View item, int position, float x, float y) {
        GridLayoutManager layout = mediaLayout(tab);
        MediaGridPinch.Anchor anchor = MediaGridPinch.Anchor.capture(mediaKeys(tab, grid.getAdapter()), position,
                layout.getDecoratedTop(item) - grid.getPaddingTop());
        if (anchor == null) {
            return false;
        }
        mediaPinch = new MediaResizeSession(tab, grid, anchor);
        mediaPinch.adapter.registerAdapterDataObserver(mediaPinch);
        mediaGridTransition.setFocus(panel, grid, x, y);
        return true;
    }

    public void move(float travel) {
        MediaResizeSession pinch = mediaPinch;
        if (pinch == null) {
            return;
        }
        if (!pinch.isValid()) {
            finish(travel, true);
            return;
        }
        int level = mediaPickerLevels[pinch.tab];
        float desired = pinch.startLevel + travel;
        int next = MediaGridPinch.previewLevel(level, desired);
        if (next != level && !pinch.grid.hasPendingAdapterUpdates()) {
            previewMedia(pinch, level, next);
            changeMediaLevel(pinch, next, SharedConfig.animationsEnabled(), true);
        }
        previewMedia(pinch, mediaPickerLevels[pinch.tab], desired);
    }

    public void finish(float travel, boolean cancelled) {
        MediaResizeSession pinch = mediaPinch;
        if (pinch == null) {
            return;
        }
        boolean keepAnchor = pinch.isValid();
        boolean commit = !cancelled && keepAnchor;
        int level = mediaPickerLevels[pinch.tab];
        int target = commit ? MediaGridPinch.settledLevel(level, pinch.startLevel + travel) : pinch.startLevel;
        boolean animate = SharedConfig.animationsEnabled() && pinch.grid.isShown();
        if (target != level) {
            changeMediaLevel(pinch, target, animate, keepAnchor);
        } else {
            mediaGridTransition.settlePreview(pinch.grid, animate);
        }
        if (commit) {
            saveLevel(pinch.tab, target);
        }
        pinch.adapter.unregisterAdapterDataObserver(pinch);
        mediaPinch = null;
        if (panel.getParent() != null) {
            panel.getParent().requestDisallowInterceptTouchEvent(false);
        }
    }

    private static void saveLevel(int tab, int level) {
        switch (tab) {
            case TAB_EMOJI:
                ExteraConfig.setEmojiPickerDensity(level);
                break;
            case TAB_GIFS:
                ExteraConfig.setGifPickerDensity(level);
                break;
            case TAB_STICKERS:
                ExteraConfig.setStickerPickerDensity(level);
                break;
        }
    }

    private void previewMedia(MediaResizeSession pinch, int level, float desired) {
        mediaGridTransition.preview(pinch.grid, MediaGridPinch.previewScale(level, desired, l -> mediaImageSize(pinch.tab, l)));
    }

    public int mediaImageSize(int tab, int level) {
        switch (tab) {
            case TAB_EMOJI:
                return dp(emojiCellWidthDp(level));
            case TAB_GIFS:
                return gifRowHeight(level);
            default:
                return dp(MediaGridPinch.imageSizeDp(level));
        }
    }

    private static float emojiDensityScale(int level) {
        return level == 0 ? 1.25f : level == 2 ? 0.8f : 1f;
    }

    public float staticEmojiScale(int availableSize) {
        int level = level(TAB_EMOJI);
        if (level == 1 || availableSize <= 0) {
            return 1f;
        }
        return Math.min(emojiDensityScale(level), (float) availableSize / Emoji.bigImgSize);
    }

    public static int emojiCellWidthDp(int level) {
        int normal = AndroidUtilities.isTablet() ? 60 : 45;
        return Math.round(normal * emojiDensityScale(level));
    }

    public static int gifRowHeight(int level) {
        return dp(level == 0 ? 128 : level == 2 ? 80 : 100);
    }

    private void changeMediaLevel(MediaResizeSession pinch, int level, boolean animate, boolean keepAnchor) {
        RecyclerView.Adapter<?> adapter = pinch.grid.getAdapter();
        IntFunction<Object> keyAt = mediaKeys(pinch.tab, adapter);
        MediaGridTransition.Visible previous = animate && !isFrozen()
                ? pinch.grid.hasPendingAdapterUpdates() ? pinch.pendingGeometry
                : mediaGridTransition.capture(pinch.grid, keyAt, mediaImageSize(pinch.tab, mediaPickerLevels[pinch.tab]))
                : null;
        mediaGridTransition.cancel(pinch.grid);
        mediaPickerLevels[pinch.tab] = level;
        if (isFrozen()) {
            dirtyPickerLayouts |= 1 << pinch.tab;
            return;
        }
        pinch.applyingLayout = true;
        try {
            updateMediaDensityLayout(pinch.tab);
        } finally {
            pinch.applyingLayout = false;
        }
        if (keepAnchor) {
            int position = pinch.anchor.findIn(keyAt, adapter.getItemCount());
            if (position != RecyclerView.NO_POSITION) {
                mediaLayout(pinch.tab).scrollToPositionWithOffset(position, pinch.anchor.offset);
            }
        }
        pinch.pendingGeometry = previous;
        if (previous != null) {
            int version = pinch.dataVersion;
            mediaGridTransition.startAfterLayout(pinch.grid, previous, keyAt, mediaImageSize(pinch.tab, level),
                    () -> version == pinch.dataVersion && currentMediaTab() == pinch.tab);
        }
    }

    public void syncDensity() {
        if (mediaPinch != null) {
            return;
        }
        syncMediaDensity(TAB_EMOJI, ExteraConfig.getEmojiPickerDensity());
        syncMediaDensity(TAB_GIFS, ExteraConfig.getGifPickerDensity());
        syncMediaDensity(TAB_STICKERS, ExteraConfig.getStickerPickerDensity());
        if (dirtyPickerLayouts != 0 && !isFrozen()) {
            panel.requestLayout();
        }
    }

    private void syncMediaDensity(int tab, int level) {
        if (mediaPickerLevels[tab] != level) {
            mediaPickerLevels[tab] = level;
            dirtyPickerLayouts |= 1 << tab;
        }
    }

    public void applyDirtyLayouts() {
        if (isFrozen() || dirtyPickerLayouts == 0) {
            return;
        }
        int dirty = dirtyPickerLayouts;
        dirtyPickerLayouts = 0;
        for (int tab = 0; tab < mediaPickerLevels.length; tab++) {
            if ((dirty & 1 << tab) != 0) {
                updateMediaDensityLayout(tab);
            }
        }
    }

    public void detach() {
        if (mediaPinch != null) {
            mediaPinch.adapter.unregisterAdapterDataObserver(mediaPinch);
            mediaPickerLevels[mediaPinch.tab] = mediaPinch.startLevel;
            dirtyPickerLayouts |= 1 << mediaPinch.tab;
            mediaPinch = null;
        }
    }
}
