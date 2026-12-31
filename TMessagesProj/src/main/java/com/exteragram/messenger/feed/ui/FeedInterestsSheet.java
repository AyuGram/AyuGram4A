/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.feed.ui;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.exteragram.messenger.feed.FeedRecommendations;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.FeedCategoriesCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.util.HashSet;

public class FeedInterestsSheet extends BottomSheet {

    private final BaseFragment fragment;
    private final FeedRecommendations recommendations;
    private final HashSet<Integer> selected = new HashSet<>();
    private final FeedCategoriesCell categoriesCell;
    private final ButtonWithCounterView saveButton;
    private final Runnable onSaved;
    private boolean touched;
    private boolean loading;
    private boolean saving;

    public FeedInterestsSheet(BaseFragment fragment, Runnable onSaved) {
        super(fragment.getContext(), false, fragment.getResourceProvider());
        this.fragment = fragment;
        this.onSaved = onSaved;
        currentAccount = fragment.getCurrentAccount();
        recommendations = FeedRecommendations.getInstance(currentAccount);
        selected.addAll(recommendations.getSelectedInterests());
        fixNavigationBar(getThemedColor(Theme.key_dialogBackground));
        setApplyTopPadding(false);

        Context context = fragment.getContext();
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText(LocaleController.getString(R.string.NewsInterests));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        layout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 18, 20, 0));

        TextView subtitleView = new TextView(context);
        subtitleView.setText(LocaleController.getString(R.string.FeedInterestsInfo));
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitleView.setTextColor(getThemedColor(Theme.key_dialogTextGray2));
        layout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 6, 20, 0));

        categoriesCell = new FeedCategoriesCell(context, currentAccount, resourcesProvider);
        categoriesCell.getChildAt(0).setVisibility(View.GONE);
        categoriesCell.setWillNotDraw(true);
        layout.addView(categoriesCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 6, -18, 6, 0));

        saveButton = new ButtonWithCounterView(context, resourcesProvider).setRound();
        saveButton.setText(LocaleController.getString(R.string.NewsSaveInterests), false);
        saveButton.setShowZero(true);
        saveButton.setOnClickListener(v -> save());
        layout.addView(saveButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 14, 8, 14, 14));

        setCustomView(layout);

        loading = true;
        bindCategories();
        updateButton(false);
        recommendations.loadInterests(this::onInterestsLoaded);
    }

    private void bindCategories() {
        UItem item = FeedCategoriesCell.Factory.of(recommendations.getInterests(), selected, this::toggle);
        UItem.getFactory(FeedCategoriesCell.Factory.class).bindView(categoriesCell, item, false, null, null);
    }

    private void onInterestsLoaded(boolean loaded) {
        loading = false;
        if (!isShown()) {
            return;
        }
        if (!loaded && recommendations.getInterests().isEmpty()) {
            dismiss();
            BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.UnknownError)).show();
            return;
        }
        if (!touched) {
            selected.clear();
            selected.addAll(recommendations.getSelectedInterests());
        }
        bindCategories();
        updateButton(true);
    }

    private void toggle(int id) {
        if (saving) {
            return;
        }
        touched = true;
        if (!selected.remove(id)) {
            selected.add(id);
        }
        bindCategories();
        updateButton(true);
    }

    private void updateButton(boolean animated) {
        saveButton.setLoading(loading && recommendations.getInterests().isEmpty() || saving);
        saveButton.setCount(selected.size(), animated);
        saveButton.setEnabled(!saving && !selected.isEmpty() && !selected.equals(recommendations.getSelectedInterests()));
    }

    private void save() {
        if (saving || selected.isEmpty()) {
            return;
        }
        saving = true;
        updateButton(true);
        recommendations.saveInterests(new HashSet<>(selected), saved -> {
            saving = false;
            if (saved) {
                dismiss();
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, LocaleController.getString(R.string.NewsInterestsSaved)).show();
                if (onSaved != null) {
                    onSaved.run();
                }
            } else {
                updateButton(true);
                BulletinFactory.of(container, resourcesProvider).createErrorBulletin(LocaleController.getString(R.string.NewsInterestsError)).show();
            }
        });
    }
}
