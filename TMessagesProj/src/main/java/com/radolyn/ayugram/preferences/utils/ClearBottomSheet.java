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

package com.radolyn.ayugram.preferences.utils;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.utils.AyuUtils;

import org.telegram.messenger.AndroidUtilities;
import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.CacheControlActivity;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BottomSheetWithRecyclerListView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CombinedDrawable;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;

import java.util.concurrent.CountDownLatch;

public class ClearBottomSheet extends BottomSheetWithRecyclerListView {

    private CacheControlActivity.ClearCacheButton button;

    CheckBoxCell[] checkBoxes = new CheckBoxCell[3];

    LinearLayout linearLayout;

    private final BaseFragment fragment;
    private final long attachmentsSize;
    private final Runnable recalculateAttachments;

    private long getCurrentSize() {
        var total = 0L;
        if (checkBoxes[0].isChecked()) {
            total += attachmentsSize;
        }
        if (checkBoxes[1].isChecked()) {
            total += AyuData.getAyuDatabaseSize();
        }
        return total;
    }

    private void setButtonSize() {
        if (button != null) {
            long totalSize = getCurrentSize();
            button.setSize(true, totalSize);
            if (totalSize <= 0 && checkBoxes[2].isChecked()) {
                button.setDisabled(false);
            }
        }
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.Clear);
    }

    @Override
    protected RecyclerListView.SelectionAdapter createAdapter(RecyclerListView listView) {
        return new RecyclerListView.SelectionAdapter() {

            @Override
            public boolean isEnabled(RecyclerView.ViewHolder holder) {
                return false;
            }

            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View view;
                if (viewType == 0) {
                    view = linearLayout;
                } else {
                    TextInfoPrivacyCell textInfoPrivacyCell = new TextInfoPrivacyCell(parent.getContext());
                    textInfoPrivacyCell.setFixedSize(12);
                    CombinedDrawable combinedDrawable = new CombinedDrawable(
                            new ColorDrawable(Theme.getColor(Theme.key_windowBackgroundGray)),
                            Theme.getThemedDrawableByKey(parent.getContext(), R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow)
                    );
                    combinedDrawable.setFullsize(true);
                    textInfoPrivacyCell.setBackgroundDrawable(combinedDrawable);
                    view = textInfoPrivacyCell;
                }
                return new RecyclerListView.Holder(view);
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {

            }

            @Override
            public int getItemViewType(int position) {
                return position;
            }

            @Override
            public int getItemCount() {
                return 1;
            }
        };
    }

    public ClearBottomSheet(BaseFragment baseFragment, long attachmentsSize, Runnable recalculateAttachments) {
        super(baseFragment, false, false, false, null);

        this.fragment = baseFragment;
        this.attachmentsSize = attachmentsSize;
        this.recalculateAttachments = recalculateAttachments;

        allowNestedScroll = false;
        updateTitle();
        setAllowNestedScroll(true);
        topPadding = 0.2f;

        Context context = baseFragment.getContext();
        fixNavigationBar();
        setApplyBottomPadding(false);
        linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        CheckBoxCell lastCreatedCheckbox = null;
        for (int a = 0; a < 3; a++) {
            long size;
            String name;
            int color = Theme.key_radioBackgroundChecked;

            if (a == 0) {
                name = getString(R.string.AyuAttachments);
                size = attachmentsSize;
            } else if (a == 1) {
                name = getString(R.string.AyuDatabase);
                size = AyuData.getAyuDatabaseSize();
            } else {
                name = getString(R.string.TelegramCacheDatabase);
                size = 0;
            }
            CheckBoxCell checkBoxCell = new CheckBoxCell(context, 4, 21, null);
            lastCreatedCheckbox = checkBoxCell;
            checkBoxCell.setTag(a);
            checkBoxCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
            linearLayout.addView(checkBoxCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));
            checkBoxCell.setText(name, size == 0 ? (a == 2 ? null : "…") : AndroidUtilities.formatFileSize(size), true, true);
            checkBoxCell.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            checkBoxCell.setCheckBoxColor(color, Theme.key_windowBackgroundWhiteGrayIcon, Theme.key_checkboxCheck);
            var finalA = a;
            checkBoxCell.setOnClickListener(v -> {
                CheckBoxCell cell = (CheckBoxCell) v;
                cell.setChecked(!cell.isChecked(), true);
                AyuConfig.getEditor().putBoolean("clearToggled_" + finalA, cell.isChecked());
                AyuConfig.getEditor().apply();
                setButtonSize();
            });
            checkBoxCell.setChecked(AyuConfig.getPreferences().getBoolean("clearToggled_" + a, false), false);
            checkBoxes[a] = checkBoxCell;
        }
        lastCreatedCheckbox.setNeedDivider(false);
        createButton();
        linearLayout.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 72, Gravity.BOTTOM));

        setButtonSize();
    }

    @Override
    public void onViewCreated(FrameLayout containerView) {
        super.onViewCreated(containerView);
        recyclerListView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (nestedSizeNotifierLayout != null) {
                    setShowShadow(!nestedSizeNotifierLayout.isPinnedToTop());
                }
            }
        });

        if (nestedSizeNotifierLayout != null) {
            createButton();
            containerView.addView(button, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 72, Gravity.BOTTOM));
        }
    }

    @Override
    protected boolean canDismissWithSwipe() {
        return true;
    }

    @Override
    protected boolean canDismissWithTouchOutside() {
        return true;
    }

    private void createButton() {
        button = new CacheControlActivity.ClearCacheButton(getContext());
        button.button.setOnClickListener(v -> {
            dismiss();
            boolean clearAttachments = checkBoxes[0].isChecked();
            boolean clearDatabase = checkBoxes[1].isChecked();
            boolean clearLocal = checkBoxes[2].isChecked();
            AyuMessagesController.getInstance(UserConfig.selectedAccount).executeAsync(() -> {
                if (clearAttachments) {
                    clearAyuAttachments();
                }
                if (clearDatabase) {
                    clearAyuDatabase();
                }
                if (clearLocal) {
                    clearLocalDatabase();
                    AndroidUtilities.runOnUIThread(() -> {
                        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, getString(R.string.UtilityRestartRequired)).show();
                        AndroidUtilities.runOnUIThread(() -> AyuUtils.killApplication(LaunchActivity.instance), 5000);
                    });
                }

                if (!clearLocal) {
                    if (clearAttachments) {
                        recalculateAttachments.run();
                    }

                    AndroidUtilities.runOnUIThread(() -> BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, getString(R.string.Done)).show());
                }
            }, "clearData");
        });
        setButtonSize();
    }

    private void clearAyuAttachments() {
        AyuMessagesController.clearAttachments();
    }

    private void clearAyuDatabase() {
        AyuMessagesController.clear();
    }

    private void clearLocalDatabase() {
        var messagesStorage = MessagesStorage.getInstance(UserConfig.selectedAccount);

        messagesStorage.clearLocalDatabase();

        var countDownLatch = new CountDownLatch(1);
        messagesStorage.getStorageQueue().postRunnable(() -> {
            try {
                messagesStorage.getDatabase().executeFast("DELETE FROM messages_v2").stepThis().dispose();
            } catch (Exception e) {
                AyuLog.e(e);
            }

            try {
                messagesStorage.getDatabase().executeFast("DELETE FROM messages_topics").stepThis().dispose();
            } catch (Exception e) {
                AyuLog.e(e);
            }

            try {
                messagesStorage.getDatabase().executeFast("DELETE FROM messages_holes").stepThis().dispose();
            } catch (Exception e) {
                AyuLog.e(e);
            }

            try {
                messagesStorage.getDatabase().executeFast("DELETE FROM messages_holes_topics").stepThis().dispose();
            } catch (Exception e) {
                AyuLog.e(e);
            }

            try {
                messagesStorage.getDatabase().executeFast("DELETE FROM dialogs").stepThis().dispose();
            } catch (Exception e) {
                AyuLog.e(e);
            }

            countDownLatch.countDown();
        });

        try {
            countDownLatch.await();
        } catch (InterruptedException e) {
        }
    }
}
