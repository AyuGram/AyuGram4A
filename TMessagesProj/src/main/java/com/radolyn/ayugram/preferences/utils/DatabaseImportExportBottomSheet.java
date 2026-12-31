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

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.AyuDatabaseCompat;
import com.radolyn.ayugram.database.AyuDatabaseMerger;
import com.radolyn.ayugram.utils.AyuLog;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.RadioCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DatabaseImportExportBottomSheet extends BottomSheet {

    private static final int EXPORT_DB_PICKER = 6970;
    private static final int IMPORT_DB_PICKER = 6971;

    private static NotificationCenter.NotificationCenterDelegate pendingResultObserver;

    private final BaseFragment fragment;
    private final boolean export;

    private final List<AyuDatabaseCompat.Entry> compatTargets = AyuDatabaseCompat.recentTargets();
    private final List<RadioCell> optionCells = new ArrayList<>();

    private int selectedExportIndex = 0;
    private boolean mergeMode = false;

    private TextView exportHeaderText;
    private ImageView exportChevron;
    private LinearLayout exportOptionsContainer;
    private boolean exportExpanded = false;
    private ValueAnimator exportAnimator;

    public DatabaseImportExportBottomSheet(BaseFragment fragment, boolean export) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());

        this.fragment = fragment;
        this.export = export;

        Activity activity = fragment.getParentActivity();

        fixNavigationBar();

        FrameLayout frameLayout = new FrameLayout(activity);
        LinearLayout linearLayout = new LinearLayout(activity);
        linearLayout.setOrientation(LinearLayout.VERTICAL);
        frameLayout.addView(linearLayout);

        TextView title = new TextView(activity);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        title.setText(LocaleController.getString(export ? R.string.ExportDataTitle : R.string.ImportDataTitle));
        linearLayout.addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 20, 20, 20, 0));

        TextView description = new TextView(activity);
        description.setGravity(Gravity.CENTER_HORIZONTAL);
        description.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        description.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        description.setText(LocaleController.getString(export ? R.string.ExportDataDescription : R.string.ImportDataDescription));
        linearLayout.addView(description, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 21, 6, 21, 4));

        LinearLayout optionsLayout = new LinearLayout(activity);
        optionsLayout.setOrientation(LinearLayout.VERTICAL);
        if (export) {
            buildExportOptions(activity, optionsLayout);
        } else {
            buildImportOptions(activity, optionsLayout);
        }
        linearLayout.addView(optionsLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 4, 4, 8));

        TextView buttonTextView = new TextView(activity);
        ScaleStateListAnimator.apply(buttonTextView, 0.02f, 1.5f);
        buttonTextView.setPadding(AndroidUtilities.dp(34), 0, AndroidUtilities.dp(34), 0);
        buttonTextView.setGravity(Gravity.CENTER);
        buttonTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        buttonTextView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        buttonTextView.setText(LocaleController.getString(export ? R.string.ExportDataConfirm : R.string.ImportDataConfirm));
        buttonTextView.setOnClickListener(view -> {
            dismiss();
            if (export) {
                startExportPicker(compatTargets.get(selectedExportIndex));
            } else {
                startImportPicker(mergeMode);
            }
        });
        buttonTextView.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
        buttonTextView.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(8), getThemedColor(Theme.key_featuredStickers_addButton), ColorUtils.setAlphaComponent(getThemedColor(Theme.key_windowBackgroundWhite), 120)));
        linearLayout.addView(buttonTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, 0, 16, 8, 16, 6));

        TextView textView = new TextView(activity);
        ScaleStateListAnimator.apply(textView, 0.02f, 1.5f);
        textView.setGravity(Gravity.CENTER);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        textView.setText(LocaleController.getString(export ? R.string.ExportDataCancel : R.string.ImportDataCancel));
        textView.setTextColor(getThemedColor(Theme.key_featuredStickers_addButton));
        textView.setOnClickListener(view -> dismiss());
        linearLayout.addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, 0, 16, 0, 16, 0));

        ScrollView scrollView = new ScrollView(activity);
        scrollView.addView(frameLayout);
        setCustomView(scrollView);
    }

    private void buildExportOptions(Activity activity, LinearLayout container) {
        FrameLayout header = new FrameLayout(activity);
        header.setBackground(Theme.getSelectorDrawable(false));
        header.setOnClickListener(v -> setExportExpanded(!exportExpanded));

        exportHeaderText = new TextView(activity);
        exportHeaderText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        exportHeaderText.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        exportHeaderText.setSingleLine(true);
        exportHeaderText.setEllipsize(TextUtils.TruncateAt.END);
        exportHeaderText.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        exportHeaderText.setText(compatTargets.get(selectedExportIndex).label);
        header.addView(exportHeaderText, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT), LocaleController.isRTL ? 52 : 21, 0, LocaleController.isRTL ? 21 : 52, 0));

        exportChevron = new ImageView(activity);
        exportChevron.setScaleType(ImageView.ScaleType.CENTER);
        exportChevron.setImageResource(R.drawable.arrow_more);
        exportChevron.setColorFilter(new PorterDuffColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN));
        header.addView(exportChevron, LayoutHelper.createFrame(24, 24, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL,
                LocaleController.isRTL ? 20 : 0, 0, LocaleController.isRTL ? 0 : 20, 0));

        container.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));

        exportOptionsContainer = new LinearLayout(activity);
        exportOptionsContainer.setOrientation(LinearLayout.VERTICAL);
        exportOptionsContainer.setVisibility(View.GONE);
        container.addView(exportOptionsContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        for (int i = 0; i < compatTargets.size(); i++) {
            AyuDatabaseCompat.Entry entry = compatTargets.get(i);

            RadioCell cell = new RadioCell(activity);
            cell.setText(entry.label, i == selectedExportIndex, i != compatTargets.size() - 1);
            int index = i;
            cell.setOnClickListener(v -> {
                selectedExportIndex = index;
                refreshOptionCells();
                setExportExpanded(false);
            });
            optionCells.add(cell);
            exportOptionsContainer.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    private void setExportExpanded(boolean expanded) {
        if (exportExpanded == expanded) {
            return;
        }
        exportExpanded = expanded;

        exportChevron.animate().cancel();
        exportChevron.animate().rotation(expanded ? 180 : 0).setDuration(240).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();

        exportHeaderText.setText(expanded
                ? LocaleController.getString(R.string.ExportDataCompatHeader)
                : compatTargets.get(selectedExportIndex).label);

        animateExportContainer(expanded);
    }

    private void animateExportContainer(boolean expand) {
        if (exportAnimator != null) {
            exportAnimator.cancel();
        }

        var lp = exportOptionsContainer.getLayoutParams();
        int parentWidth = ((View) exportOptionsContainer.getParent()).getWidth();
        exportOptionsContainer.measure(
                View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int fullHeight = exportOptionsContainer.getMeasuredHeight();

        if (parentWidth == 0 || fullHeight == 0) {
            lp.height = expand ? LinearLayout.LayoutParams.WRAP_CONTENT : 0;
            exportOptionsContainer.setVisibility(expand ? View.VISIBLE : View.GONE);
            exportOptionsContainer.setLayoutParams(lp);
            return;
        }

        exportOptionsContainer.setVisibility(View.VISIBLE);
        exportAnimator = ValueAnimator.ofInt(expand ? 0 : fullHeight, expand ? fullHeight : 0);
        exportAnimator.addUpdateListener(a -> {
            lp.height = (int) a.getAnimatedValue();
            exportOptionsContainer.setLayoutParams(lp);
        });
        exportAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (expand) {
                    lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                    exportOptionsContainer.setLayoutParams(lp);
                } else {
                    exportOptionsContainer.setVisibility(View.GONE);
                }
            }
        });
        exportAnimator.setDuration(240);
        exportAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        exportAnimator.start();
    }

    private void buildImportOptions(Activity activity, LinearLayout container) {
        RadioCell replace = new RadioCell(activity);
        replace.setText(LocaleController.getString(R.string.ImportModeReplace), true, true);
        replace.setOnClickListener(v -> {
            mergeMode = false;
            refreshOptionCells();
        });
        optionCells.add(replace);
        container.addView(replace, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        RadioCell merge = new RadioCell(activity);
        merge.setText(LocaleController.getString(R.string.ImportModeMerge), false, false);
        merge.setOnClickListener(v -> {
            mergeMode = true;
            refreshOptionCells();
        });
        optionCells.add(merge);
        container.addView(merge, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private void refreshOptionCells() {
        for (int i = 0; i < optionCells.size(); i++) {
            boolean checked = export ? (i == selectedExportIndex) : (mergeMode == (i == 1));
            optionCells.get(i).setChecked(checked, true);
        }
    }

    private void startExportPicker(AyuDatabaseCompat.Entry target) {
        WeakReference<BaseFragment> fragmentRef = new WeakReference<>(fragment);
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, suggestedExportName());
        launchPicker(intent, EXPORT_DB_PICKER, uri -> runExport(fragmentRef, uri, target));
    }

    private void startImportPicker(boolean merge) {
        WeakReference<BaseFragment> fragmentRef = new WeakReference<>(fragment);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        launchPicker(intent, IMPORT_DB_PICKER, uri -> runImport(fragmentRef, uri, merge));
    }

    private void launchPicker(Intent intent, int requestCode, Utilities.Callback<Uri> onPicked) {
        if (pendingResultObserver != null) {
            NotificationCenter.getGlobalInstance().removeObserver(pendingResultObserver, NotificationCenter.onActivityResultReceived);
            pendingResultObserver = null;
        }

        NotificationCenter.NotificationCenterDelegate observer = new NotificationCenter.NotificationCenterDelegate() {
            @Override
            public void didReceivedNotification(int id, int account, Object... args) {
                int request = (int) args[0];
                if (request != requestCode) {
                    return;
                }
                NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.onActivityResultReceived);
                if (pendingResultObserver == this) {
                    pendingResultObserver = null;
                }

                int result = (int) args[1];
                Intent data = (Intent) args[2];
                if (result == Activity.RESULT_OK && data != null && data.getData() != null) {
                    onPicked.run(data.getData());
                }
            }
        };

        pendingResultObserver = observer;
        NotificationCenter.getGlobalInstance().addObserver(observer, NotificationCenter.onActivityResultReceived);

        try {
            if (fragment.getParentLayout() != null) {
                fragment.startActivityForResult(intent, requestCode);
            } else {
                Activity activity = fragment.getParentActivity();
                if (activity == null) {
                    throw new IllegalStateException("No parent activity for picker");
                }
                activity.startActivityForResult(intent, requestCode);
            }
        } catch (Exception e) {
            NotificationCenter.getGlobalInstance().removeObserver(observer, NotificationCenter.onActivityResultReceived);
            if (pendingResultObserver == observer) {
                pendingResultObserver = null;
            }
            AyuLog.e(e);
        }
    }

    private static String suggestedExportName() {
        String date = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        return "ayugram-db-" + date + ".sqlite";
    }

    private static File copyUriToTemp(Uri uri) {
        try {
            File temp = new File(ApplicationLoader.applicationContext.getCacheDir(), "ayu-import-" + System.currentTimeMillis() + ".sqlite");
            try (InputStream input = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(temp)) {
                if (input == null || !AndroidUtilities.copyFile(input, out)) {
                    temp.delete();
                    return null;
                }
            }
            return temp;
        } catch (Exception e) {
            AyuLog.e(e);
            return null;
        }
    }

    private static BulletinFactory bulletinFactory(WeakReference<BaseFragment> fragmentRef) {
        BaseFragment f = fragmentRef.get();
        if (BulletinFactory.canShowBulletin(f)) {
            return BulletinFactory.of(f);
        }
        return BulletinFactory.global();
    }

    private static void runExport(WeakReference<BaseFragment> fragmentRef, Uri uri, AyuDatabaseCompat.Entry target) {
        AyuMessagesController.getInstance(UserConfig.selectedAccount).executeAsync(() -> {
            boolean res = false;
            File temp = null;
            try {
                temp = AyuData.exportToTemp(target);
                try (FileInputStream input = new FileInputStream(temp);
                     OutputStream out = ApplicationLoader.applicationContext.getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) {
                        throw new Exception("Failed to open output stream");
                    }
                    res = AndroidUtilities.copyFile(input, out);
                }
            } catch (Exception e) {
                AyuLog.e(e);
            } finally {
                if (temp != null) {
                    temp.delete();
                }
            }

            boolean finalRes = res;
            AndroidUtilities.runOnUIThread(() -> {
                if (finalRes) {
                    bulletinFactory(fragmentRef).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.ExportDataSuccess)).show();
                } else {
                    bulletinFactory(fragmentRef).createErrorBulletin(LocaleController.getString(R.string.ExportDataFailure)).show();
                }
            });
        }, "runExport");
    }

    private static void runImport(WeakReference<BaseFragment> fragmentRef, Uri uri, boolean merge) {
        if (merge) {
            runMergeImport(fragmentRef, uri);
            return;
        }

        AyuMessagesController.getInstance(UserConfig.selectedAccount).executeAsync(() -> {
            boolean res = false;
            File temp = copyUriToTemp(uri);
            if (temp != null) {
                try {
                    res = AyuData.replaceFromFile(temp);
                } catch (Exception e) {
                    AyuLog.e(e);
                } finally {
                    temp.delete();
                }
            }

            boolean finalRes = res;
            AndroidUtilities.runOnUIThread(() -> {
                if (finalRes) {
                    bulletinFactory(fragmentRef).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.ImportDataSuccess)).show();
                } else {
                    bulletinFactory(fragmentRef).createErrorBulletin(LocaleController.getString(R.string.ImportDataFailure)).show();
                }
            });
        }, "runImport");
    }

    private static void runMergeImport(WeakReference<BaseFragment> fragmentRef, Uri uri) {
        final AlertDialog[] progressDialog = new AlertDialog[1];
        final boolean[] finished = {false};
        final int[] lastProgress = {0};

        Runnable showProgressDialog = () -> {
            if (finished[0]) {
                return;
            }
            BaseFragment f = fragmentRef.get();
            Activity activity = f != null ? f.getParentActivity() : null;
            if (activity == null) {
                BaseFragment last = LaunchActivity.getSafeLastFragment();
                activity = last != null ? last.getParentActivity() : null;
            }
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }

            AlertDialog dialog = new AlertDialog(activity, AlertDialog.ALERT_TYPE_LOADING);
            progressDialog[0] = dialog;
            dialog.setMessage(LocaleController.getString(R.string.ImportMergeProgress));
            dialog.setCanCancel(false);
            dialog.setCanceledOnTouchOutside(false);
            dialog.setProgress(lastProgress[0]);
            dialog.show();
        };
        AndroidUtilities.runOnUIThread(showProgressDialog, 1500);

        AyuMessagesController.getInstance(UserConfig.selectedAccount).executeAsync(() -> {
            int imported = 0;
            boolean ok = false;
            File temp = copyUriToTemp(uri);
            if (temp != null) {
                try {
                    imported = AyuDatabaseMerger.merge(temp, (done, total) -> {
                        int progress = total == 0 ? 0 : (int) (done * 100L / total);
                        AndroidUtilities.runOnUIThread(() -> {
                            lastProgress[0] = progress;
                            if (progressDialog[0] != null) {
                                progressDialog[0].setProgress(progress);
                            }
                        });
                    });
                    ok = true;
                } catch (Exception e) {
                    AyuLog.e(e);
                } finally {
                    temp.delete();
                }
            }

            int finalImported = imported;
            boolean finalOk = ok;
            AndroidUtilities.runOnUIThread(() -> {
                finished[0] = true;
                AndroidUtilities.cancelRunOnUIThread(showProgressDialog);
                if (progressDialog[0] != null) {
                    try {
                        progressDialog[0].dismiss();
                    } catch (Exception e) {
                        AyuLog.e(e);
                    }
                }
                if (finalOk) {
                    bulletinFactory(fragmentRef).createSimpleBulletin(R.raw.info, LocaleController.formatString(R.string.ImportMergeSuccess, finalImported)).show();
                } else {
                    bulletinFactory(fragmentRef).createErrorBulletin(LocaleController.getString(R.string.ImportDataFailure)).show();
                }
            });
        }, "runMergeImport");
    }
}
