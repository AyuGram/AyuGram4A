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

import com.exteragram.messenger.ExteraConfig;

import org.telegram.ui.Cells.ThemesHorizontalListCell;
import org.telegram.ui.Components.ThemeSmallPreviewView;

public final class ThemePreviewUiHelper {

    private static final int COLOR_ROW_TOP_DP = 8;
    private static final int CUSTOM_ROW_TOP_DP = 11;
    private static final int STROKE_INSET_DP = 1;
    private static final int PREVIEW_INSET_DP = 4;
    private static final int MIN_STROKE_RADIUS_DP = 8;
    private static final int MIN_PREVIEW_RADIUS_DP = 6;

    private ThemePreviewUiHelper() {
    }

    public static void applySectionCorners(ThemeSmallPreviewView view) {
        final int sectionRadius = dp(ExteraConfig.getSectionRadiusDp());
        view.setCornerRadii(
            Math.max(dp(MIN_STROKE_RADIUS_DP), sectionRadius - dp(COLOR_ROW_TOP_DP + STROKE_INSET_DP)),
            Math.max(dp(MIN_PREVIEW_RADIUS_DP), sectionRadius - dp(COLOR_ROW_TOP_DP + PREVIEW_INSET_DP))
        );
    }

    public static void applySectionCorners(ThemesHorizontalListCell cell) {
        cell.setPreviewRadius(Math.max(dp(MIN_PREVIEW_RADIUS_DP), dp(ExteraConfig.getSectionRadiusDp()) - dp(CUSTOM_ROW_TOP_DP)));
    }
}
