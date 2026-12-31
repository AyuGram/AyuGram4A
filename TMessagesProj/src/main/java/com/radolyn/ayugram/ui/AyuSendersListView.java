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

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.MentionCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

@SuppressLint("ViewConstructor")
class AyuSendersListView extends FrameLayout {
    private static final int CELL_HEIGHT = 36;
    private static final float MAX_VISIBLE_CELLS = 6.5f;

    private final RecyclerListView listView;
    private final ArrayList<TLObject> senders = new ArrayList<>();
    private final ArrayList<TLObject> found = new ArrayList<>();
    private String query = "";

    AyuSendersListView(Context context, Theme.ResourcesProvider resourcesProvider, Utilities.Callback<TLObject> onSelected) {
        super(context);

        setBackground(Theme.createRoundRectDrawable(dp(18), Theme.getColor(Theme.key_chat_messagePanelBackground, resourcesProvider)));
        setClipToOutline(true);
        setVisibility(GONE);

        listView = new RecyclerListView(context, resourcesProvider);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setItemAnimator(null);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(6), 0, dp(6));
        listView.setAdapter(new RecyclerListView.SelectionAdapter() {
            @Override
            public boolean isEnabled(RecyclerView.ViewHolder holder) {
                return true;
            }

            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                return new RecyclerListView.Holder(new MentionCell(context, resourcesProvider));
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                var cell = (MentionCell) holder.itemView;
                if (found.get(position) instanceof TLGen_User user) {
                    cell.setUser(user);
                } else {
                    cell.setChat((TLGen_Chat) found.get(position));
                }
            }

            @Override
            public int getItemCount() {
                return found.size();
            }
        });
        listView.setOnItemClickListener((view, position) -> {
            if (position >= 0 && position < found.size()) {
                onSelected.run(found.get(position));
            }
        });
        addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int height = Math.min(MeasureSpec.getSize(heightMeasureSpec), dp(CELL_HEIGHT * MAX_VISIBLE_CELLS));
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
    }

    void setSenders(ArrayList<TLObject> newSenders) {
        senders.clear();
        senders.addAll(newSenders);
        search(query);
    }

    @SuppressLint("NotifyDataSetChanged")
    void search(String text) {
        query = text;
        var normalized = text.trim().toLowerCase();
        if (normalized.startsWith("@")) {
            normalized = normalized.substring(1);
        }

        found.clear();
        for (var sender : senders) {
            if (matches(sender, normalized)) {
                found.add(sender);
            }
        }
        listView.getAdapter().notifyDataSetChanged();
        listView.scrollToPosition(0);
        AndroidUtilities.updateViewVisibilityAnimated(this, !found.isEmpty(), 1f, true);
    }

    void hide() {
        senders.clear();
        query = "";
        AndroidUtilities.updateViewVisibilityAnimated(this, false, 1f, true);
    }

    private static boolean matches(TLObject sender, String query) {
        if (query.isEmpty()) {
            return true;
        }
        String name;
        String username;
        if (sender instanceof TLGen_User user) {
            name = ContactsController.formatName(user);
            username = UserObject.getPublicUsername(user);
        } else {
            name = ((TLGen_Chat) sender).title;
            username = ChatObject.getPublicUsername((TLGen_Chat) sender);
        }
        if (!TextUtils.isEmpty(username) && username.toLowerCase().startsWith(query)) {
            return true;
        }
        if (TextUtils.isEmpty(name)) {
            return false;
        }
        name = name.toLowerCase();
        return hasWordPrefix(name, query) || hasWordPrefix(LocaleController.getInstance().getTranslitString(name), query);
    }

    private static boolean hasWordPrefix(String name, String query) {
        return name != null && (name.startsWith(query) || name.contains(" " + query));
    }
}
