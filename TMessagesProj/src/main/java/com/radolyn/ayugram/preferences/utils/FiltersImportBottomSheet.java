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

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.radolyn.ayugram.utils.filters.AyuFilterUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.StickerImageView;

public class FiltersImportBottomSheet extends BottomSheet {

    public FiltersImportBottomSheet(BaseFragment fragment, AyuFilterUtils.ApplyChanges changes, Runnable rebuild) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());

        Activity activity = fragment.getParentActivity();

        fixNavigationBar();

        var str = new StringBuilder();
        if (!changes.newFilters.isEmpty()) {
            str.append(LocaleController.formatPluralString("FiltersSheetNewFilters", changes.newFilters.size())).append("\n");
        }
        if (!changes.removeFiltersById.isEmpty()) {
            str.append(LocaleController.formatPluralString("FiltersSheetRemovedFilters", changes.removeFiltersById.size())).append("\n");
        }
        if (!changes.filtersOverrides.isEmpty()) {
            str.append(LocaleController.formatPluralString("FiltersSheetUpdatedFilters", changes.filtersOverrides.size())).append("\n");
        }
        if (!changes.newExclusions.isEmpty()) {
            str.append(LocaleController.formatPluralString("FiltersSheetNewExclusions", changes.newExclusions.size())).append("\n");
        }
        if (!changes.removeExclusions.isEmpty()) {
            str.append(LocaleController.formatPluralString("FiltersSheetRemovedExclusions", changes.removeExclusions.size())).append("\n");
        }
        if (!changes.peersToBeResolved.isEmpty()) {
            str.append(LocaleController.formatPluralString("FiltersSheetDialogsToResolve", changes.peersToBeResolved.size())).append("\n");
        }

        FrameLayout frameLayout = new FrameLayout(activity);
        LinearLayout linearLayout = new LinearLayout(activity);
        linearLayout.setOrientation(LinearLayout.VERTICAL);
        frameLayout.addView(linearLayout);

        StickerImageView imageView = new StickerImageView(activity, currentAccount);
        imageView.setStickerPackName("exteraGramPlaceholders");
        imageView.setStickerNum(6);
        imageView.getImageReceiver().setAutoRepeat(1);
        imageView.getImageReceiver().setAutoRepeatCount(1);
        linearLayout.addView(imageView, LayoutHelper.createLinear(144, 144, Gravity.CENTER_HORIZONTAL, 0, 16, 0, 0));

        TextView title = new TextView(activity);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        title.setText(LocaleController.getString(R.string.FiltersSheetTitle));
        linearLayout.addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 40, 20, 40, 0));

        TextView description = new TextView(activity);
        description.setGravity(Gravity.CENTER_HORIZONTAL);
        description.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        description.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        description.setText(AndroidUtilities.replaceTags(str.toString()));
        linearLayout.addView(description, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 21, 15, 21, 8));

        TextView buttonTextView = new TextView(activity);
        ScaleStateListAnimator.apply(buttonTextView, 0.02f, 1.5f);
        buttonTextView.setPadding(AndroidUtilities.dp(34), 0, AndroidUtilities.dp(34), 0);
        buttonTextView.setGravity(Gravity.CENTER);
        buttonTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        buttonTextView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        buttonTextView.setText(LocaleController.getString(R.string.ImportConfirm));
        buttonTextView.setOnClickListener(view -> {
            dismiss();

            try {
                AyuFilterUtils.applyChanges(changes);
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, LocaleController.getString(R.string.FiltersToastSuccess)).show();
            } catch (Exception e) {
                BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.FiltersToastFailImport)).show();
            } finally {
                rebuild.run();
            }
        });
        buttonTextView.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
        buttonTextView.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(8), getThemedColor(Theme.key_featuredStickers_addButton), ColorUtils.setAlphaComponent(getThemedColor(Theme.key_windowBackgroundWhite), 120)));
        linearLayout.addView(buttonTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, 0, 16, 15, 16, 8));

        TextView textView = new TextView(activity);
        ScaleStateListAnimator.apply(textView, 0.02f, 1.5f);
        textView.setGravity(Gravity.CENTER);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        textView.setText(LocaleController.getString(R.string.CancelConfirm));
        textView.setTextColor(getThemedColor(Theme.key_featuredStickers_addButton));
        textView.setOnClickListener(view -> dismiss());
        linearLayout.addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, 0, 16, 0, 16, 0));

        ScrollView scrollView = new ScrollView(activity);
        scrollView.addView(frameLayout);
        setCustomView(scrollView);
    }
}