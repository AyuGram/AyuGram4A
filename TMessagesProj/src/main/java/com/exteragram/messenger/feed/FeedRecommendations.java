/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.feed;

import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLMethod;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public final class FeedRecommendations {

    private static final FeedRecommendations[] instances = new FeedRecommendations[UserConfig.MAX_ACCOUNT_COUNT];
    private static final Object[] locks = new Object[UserConfig.MAX_ACCOUNT_COUNT];

    static {
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            locks[i] = new Object();
        }
    }

    public static FeedRecommendations getInstance(int num) {
        FeedRecommendations local = instances[num];
        if (local == null) {
            synchronized (locks[num]) {
                local = instances[num];
                if (local == null) {
                    instances[num] = local = new FeedRecommendations(num);
                }
            }
        }
        return local;
    }

    public final int currentAccount;

    private final ArrayList<TLGen_feed_InterestCategory> interests = new ArrayList<>();
    private final HashSet<Integer> selectedInterests = new HashSet<>();
    private final ArrayList<Utilities.Callback<Boolean>> interestsCallbacks = new ArrayList<>();
    private boolean interestsLoading;
    private boolean interestsPromptPending;
    private boolean interestsPromptShown;
    private Runnable interestsPromptListener;

    private FeedRecommendations(int currentAccount) {
        this.currentAccount = currentAccount;
    }

    public boolean isAvailable() {
        return UserConfig.getInstance(currentAccount).isPremium() && MessagesController.getInstance(currentAccount).newsFeedAvailable();
    }

    public ArrayList<TLGen_feed_InterestCategory> getInterests() {
        return interests;
    }

    public HashSet<Integer> getSelectedInterests() {
        return selectedInterests;
    }

    public void loadInterests(Utilities.Callback<Boolean> onLoaded) {
        if (onLoaded != null) {
            interestsCallbacks.add(onLoaded);
        }
        if (interestsLoading) {
            return;
        }
        interestsLoading = true;
        ConnectionsManager.getInstance(currentAccount).sendRequest(new TLMethod_feed_getInterestCategories(), (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            interestsLoading = false;
            boolean loaded = response instanceof TLGen_feed_InterestCategories_interestCategories;
            if (loaded) {
                TLGen_feed_InterestCategories_interestCategories result = (TLGen_feed_InterestCategories_interestCategories) response;
                interests.clear();
                interests.addAll(result.categories);
                selectedInterests.clear();
                selectedInterests.addAll(result.selected);
            }
            ArrayList<Utilities.Callback<Boolean>> callbacks = new ArrayList<>(interestsCallbacks);
            interestsCallbacks.clear();
            for (int i = 0; i < callbacks.size(); i++) {
                callbacks.get(i).run(loaded);
            }
        }));
    }

    public void saveInterests(Set<Integer> ids, Utilities.Callback<Boolean> onSaved) {
        TLMethod_feed_setInterestCategories req = new TLMethod_feed_setInterestCategories();
        req.category_ids.addAll(ids);
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            boolean saved = TLGen_Bool.boolTrue.is(response);
            if (saved) {
                selectedInterests.clear();
                selectedInterests.addAll(req.category_ids);
                interestsPromptPending = false;
                interestsPromptShown = true;
            }
            if (onSaved != null) {
                onSaved.run(saved);
            }
        }));
    }

    public void setInterestsPromptListener(Runnable listener) {
        interestsPromptListener = listener;
    }

    public void removeInterestsPromptListener(Runnable listener) {
        if (interestsPromptListener == listener) {
            interestsPromptListener = null;
        }
    }

    void requestInterestsPrompt() {
        if (interestsPromptShown) {
            return;
        }
        interestsPromptPending = true;
        if (interestsPromptListener != null) {
            interestsPromptListener.run();
        }
    }

    public boolean consumeInterestsPrompt() {
        if (!interestsPromptPending || interestsPromptShown) {
            return false;
        }
        interestsPromptPending = false;
        interestsPromptShown = true;
        return true;
    }

    public void sendFeedback(BaseFragment fragment, MessageObject message, MessageObject.GroupedMessages group,
                             boolean interesting, Utilities.Callback<ArrayList<Integer>> onDeletedRows) {
        if (fragment == null || message == null) {
            return;
        }
        long dialogId = message.getDialogId();
        ArrayList<Integer> realIds = new ArrayList<>();
        int postId = message.getRealId();
        if (group != null && !group.messages.isEmpty()) {
            for (int i = 0; i < group.messages.size(); i++) {
                int realId = group.messages.get(i).getRealId();
                realIds.add(realId);
                postId = Math.min(postId, realId);
            }
        } else {
            realIds.add(postId);
        }
        TLGen_InputPeer peer = MessagesController.getInstance(currentAccount).getInputPeer(dialogId);
        TLMethod<?> request;
        if (interesting) {
            TLMethod_feed_likePost req = new TLMethod_feed_likePost();
            req.peer = peer;
            req.msg_id = postId;
            request = req;
        } else {
            TLMethod_feed_dislikePost req = new TLMethod_feed_dislikePost();
            req.peer = peer;
            req.msg_id = postId;
            request = req;
        }
        ConnectionsManager.getInstance(currentAccount).sendRequest(request, null);
        if (!interesting && onDeletedRows != null) {
            onDeletedRows.run(FeedController.getInstance(currentAccount).deleteMessages(dialogId, realIds));
        }
        Drawable icon = fragment.getContext() == null ? null : ContextCompat.getDrawable(fragment.getContext(), interesting ? R.drawable.msg_rate_up : R.drawable.msg_rate_down);
        if (icon != null) {
            BulletinFactory.of(fragment).createSimpleBulletin(icon.mutate(),
                    LocaleController.getString(interesting ? R.string.NewsInterestingDone : R.string.NewsNotInterestedDone)).show();
        }
    }
}
