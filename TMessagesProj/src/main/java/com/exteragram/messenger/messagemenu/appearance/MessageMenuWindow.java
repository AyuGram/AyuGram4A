/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.appearance;

import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.telegram.messenger.AndroidUtilities;

@SuppressWarnings("deprecation")
public final class MessageMenuWindow {
    private MessageMenuWindow() {
    }

    public static void configureLayout(WindowManager.LayoutParams params) {
        params.flags |= WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS;
        AndroidUtilities.applyEdgeToEdgeLayoutParams(params);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
        }
    }

    private static int lightBarFlags(Window source) {
        final View decor = source.getDecorView();
        final WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(source, decor);
        int flags = decor.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (controller.isAppearanceLightStatusBars()) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            flags |= decor.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (controller.isAppearanceLightNavigationBars()) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        return flags;
    }

    public static void copyBarAppearance(Window source, Window target) {
        final int flags = lightBarFlags(source);
        final WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(target, target.getDecorView());
        controller.setAppearanceLightStatusBars((flags & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0);
        controller.setAppearanceLightNavigationBars((flags & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0);
    }

    public static void configureReactionOverlay(Window source, View overlay, WindowManager.LayoutParams params) {
        configureLayout(params);
        final int flags = lightBarFlags(source);
        overlay.setSystemUiVisibility(flags);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            OneShotPreDrawListener.add(overlay, () -> {
                final WindowInsetsController controller = overlay.getWindowInsetsController();
                if (controller != null) {
                    int appearance = 0;
                    if ((flags & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0) {
                        appearance |= WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                    }
                    if ((flags & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0) {
                        appearance |= WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    }
                    controller.setSystemBarsAppearance(appearance, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            });
        }
    }
}
