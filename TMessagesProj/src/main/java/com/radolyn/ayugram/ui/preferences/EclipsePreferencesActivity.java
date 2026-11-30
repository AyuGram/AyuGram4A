package com.radolyn.ayugram.ui.preferences;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.preferences.BasePreferencesActivity;
import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.RecyclerListView;

/** The focused Eclipse privacy panel: ghost controls and deleted-message recovery only. */
public class EclipsePreferencesActivity extends BasePreferencesActivity {
    private int privacyHeaderRow;
    private int ghostModeRow;
    private int readReceiptsRow;
    private int onlineStatusRow;
    private int uploadStatusRow;
    private int offlineAfterOnlineRow;
    private int privacyFooterRow;
    private int deletedHeaderRow;
    private int saveDeletedRow;
    private int deletedFooterRow;

    @Override
    protected void updateRowsId() {
        super.updateRowsId();
        privacyHeaderRow = newRow();
        ghostModeRow = newRow();
        readReceiptsRow = newRow();
        onlineStatusRow = newRow();
        uploadStatusRow = newRow();
        offlineAfterOnlineRow = newRow();
        privacyFooterRow = newRow();
        deletedHeaderRow = newRow();
        saveDeletedRow = newRow();
        deletedFooterRow = newRow();
    }

    @Override
    protected String getTitle() {
        return LocaleController.getString(R.string.EclipsePreferences);
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new BaseListAdapter(context) {
            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean payload) {
                if (position == privacyHeaderRow || position == deletedHeaderRow) {
                    HeaderCell header = (HeaderCell) holder.itemView;
                    header.setText(LocaleController.getString(position == privacyHeaderRow
                            ? R.string.EclipsePrivacy : R.string.EclipseDeletedMessages));
                    header.setTextSize(13);
                    header.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
                    header.setTopMargin(12);
                } else if (position == privacyFooterRow || position == deletedFooterRow) {
                    TextInfoPrivacyCell footer = (TextInfoPrivacyCell) holder.itemView;
                    footer.setText(LocaleController.getString(position == privacyFooterRow
                            ? R.string.EclipsePrivacyHint : R.string.EclipseDeletedMessagesHint));
                } else {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (position == ghostModeRow) {
                        cell.setTextAndCheck(LocaleController.getString(R.string.GhostModeToggle), AyuConfig.isGhostModeActive(), true);
                    } else if (position == readReceiptsRow) {
                        cell.setTextAndCheck(LocaleController.getString(R.string.EclipseSendReadReceipts), AyuConfig.sendReadPackets, true);
                    } else if (position == onlineStatusRow) {
                        cell.setTextAndCheck(LocaleController.getString(R.string.EclipseSendOnlineStatus), AyuConfig.sendOnlinePackets, true);
                    } else if (position == uploadStatusRow) {
                        cell.setTextAndCheck(LocaleController.getString(R.string.EclipseSendUploadStatus), AyuConfig.sendUploadProgress, true);
                    } else if (position == offlineAfterOnlineRow) {
                        cell.setTextAndCheck(LocaleController.getString(R.string.EclipseOfflineAfterOnline), AyuConfig.sendOfflinePacketAfterOnline, false);
                    } else if (position == saveDeletedRow) {
                        cell.setTextAndCheck(LocaleController.getString(R.string.EclipseSaveDeletedMessages), AyuConfig.saveDeletedMessages, false);
                    }
                    applyInsetCard(cell, position);
                }
            }

            @Override
            public int getItemViewType(int position) {
                if (position == privacyHeaderRow || position == deletedHeaderRow) return 3;
                if (position == privacyFooterRow || position == deletedFooterRow) return 8;
                return 5;
            }

            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View view;
                if (viewType == 3) {
                    view = new HeaderCell(mContext);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
                } else if (viewType == 8) {
                    view = new org.telegram.ui.Cells.TextInfoPrivacyCell(mContext);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
                } else {
                    view = new TextCheckCell(mContext);
                }
                view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
        };
    }

    private void applyInsetCard(TextCheckCell cell, int position) {
        int white = Theme.getColor(Theme.key_windowBackgroundWhite);
        float radius = AndroidUtilities.dp(14);
        float[] corners = new float[8];
        if (position == ghostModeRow || position == saveDeletedRow) {
            for (int i = 0; i < corners.length; i++) corners[i] = radius;
        } else if (position == readReceiptsRow || position == onlineStatusRow || position == uploadStatusRow) {
            corners[0] = corners[1] = corners[2] = corners[3] = radius;
        } else if (position == offlineAfterOnlineRow) {
            corners[4] = corners[5] = corners[6] = corners[7] = radius;
        }
        GradientDrawable background = new GradientDrawable();
        background.setColor(white);
        background.setCornerRadii(corners);
        cell.setBackground(background);

        RecyclerView.LayoutParams params = (RecyclerView.LayoutParams) cell.getLayoutParams();
        params.setMargins(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
        cell.setLayoutParams(params);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == ghostModeRow) {
            AyuConfig.toggleGhostMode();
            ((TextCheckCell) view).setChecked(AyuConfig.isGhostModeActive());
            listAdapter.notifyItemChanged(readReceiptsRow);
            listAdapter.notifyItemChanged(onlineStatusRow);
            listAdapter.notifyItemChanged(uploadStatusRow);
            listAdapter.notifyItemChanged(offlineAfterOnlineRow);
        } else if (position == readReceiptsRow) {
            AyuConfig.editor.putBoolean("sendReadPackets", AyuConfig.sendReadPackets ^= true).apply();
            ((TextCheckCell) view).setChecked(AyuConfig.sendReadPackets);
        } else if (position == onlineStatusRow) {
            AyuConfig.editor.putBoolean("sendOnlinePackets", AyuConfig.sendOnlinePackets ^= true).apply();
            ((TextCheckCell) view).setChecked(AyuConfig.sendOnlinePackets);
        } else if (position == uploadStatusRow) {
            AyuConfig.editor.putBoolean("sendUploadProgress", AyuConfig.sendUploadProgress ^= true).apply();
            ((TextCheckCell) view).setChecked(AyuConfig.sendUploadProgress);
        } else if (position == offlineAfterOnlineRow) {
            AyuConfig.editor.putBoolean("sendOfflinePacketAfterOnline", AyuConfig.sendOfflinePacketAfterOnline ^= true).apply();
            ((TextCheckCell) view).setChecked(AyuConfig.sendOfflinePacketAfterOnline);
        } else if (position == saveDeletedRow) {
            AyuConfig.editor.putBoolean("saveDeletedMessages", AyuConfig.saveDeletedMessages ^= true).apply();
            ((TextCheckCell) view).setChecked(AyuConfig.saveDeletedMessages);
        }
    }
}
