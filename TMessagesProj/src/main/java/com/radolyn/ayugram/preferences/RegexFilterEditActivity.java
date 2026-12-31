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

package com.radolyn.ayugram.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.radolyn.ayugram.controllers.AyuFilterCacheController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.RegexFilter;
import com.radolyn.ayugram.utils.AyuUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.OutlineTextContainerView;

import java.util.ArrayList;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class RegexFilterEditActivity extends BaseFragment {

    private final static int help_button = 1;
    private final static int done_button = 2;

    private final RegexFilter filter;
    private final Long dialogId;
    private final String initialText;
    private ChatActivity chatActivity;

    private EditTextBoldCursor editField;
    private OutlineTextContainerView editFieldContainer;
    private View doneButton;
    private TextView errorTextView;

    private CheckBoxCell enabledCell;
    private CheckBoxCell caseInsensitiveCell;
    private CheckBoxCell reversedCell;

    public RegexFilterEditActivity(Long dialogId) {
        this.filter = null;
        this.dialogId = dialogId;
        this.initialText = null;
    }

    public RegexFilterEditActivity(Long dialogId, String initial, ChatActivity chatActivity) {
        this.filter = null;
        this.dialogId = dialogId;
        this.initialText = initial;
        this.chatActivity = chatActivity;
    }

    public RegexFilterEditActivity(RegexFilter filter) {
        this.filter = filter;
        this.dialogId = filter.dialogId;
        this.initialText = null;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(filter == null ? R.string.RegexFiltersAdd : R.string.RegexFiltersEdit));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == help_button) {
                    // https://fajar.today/notes/regex101-urls-with-pre-filled-values/
                    // mi == MULTILINE | CASE_INSENSITIVE
                    var flags = "m";
                    if (caseInsensitiveCell.isChecked()) {
                        flags += "i";
                    }
                    var url = "https://regex101.com/?flags=" + flags + "&flavor=java";

                    AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
                    builder.setMessage(AyuUtils.htmlToString(LocaleController.getString(R.string.RegexFiltersAddDescription).replace("https://regex101.com/r/3XHb17", url)));
                    builder.setTitle(LocaleController.getString(R.string.RegexFilters));
                    builder.setPositiveButton(LocaleController.getString(R.string.RegexFiltersAddAction), (dialog, which) -> {
                        Browser.openUrl(getParentActivity(), url);
                    });
                    AlertDialog dialog = builder.create();
                    showDialog(dialog);
                } else if (id == done_button) {
                    var text = editField.getText().toString();

                    if (TextUtils.isEmpty(text)) {
                        BulletinFactory.of(RegexFilterEditActivity.this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.RegexFiltersAddError)).show();
                        return;
                    }

                    try {
                        Pattern.compile(text);
                    } catch (PatternSyntaxException e) {
                        var errorText = e.getMessage();
                        if (!TextUtils.isEmpty(errorText)) {
                            errorText = errorText.replace(text, "");
                        }

                        errorTextView.setText(AyuUtils.htmlToString("<b>" + errorText + "</b>"));
                        errorTextView.setVisibility(View.VISIBLE);
                        BulletinFactory.of(RegexFilterEditActivity.this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.RegexFiltersAddError)).show();
                        return;
                    }

                    RegexFilter newFilter;
                    if (filter == null) {
                        newFilter = new RegexFilter();
                        newFilter.text = text;
                        newFilter.enabled = enabledCell.isChecked();
                        newFilter.reversed = reversedCell.isChecked();
                        newFilter.caseInsensitive = caseInsensitiveCell.isChecked();
                        newFilter.dialogId = RegexFilterEditActivity.this.initialText == null ? RegexFilterEditActivity.this.dialogId : null;
                        AyuData.getRegexFilterDao().insert(newFilter);
                    } else {
                        newFilter = null;
                        filter.text = text;
                        filter.enabled = enabledCell.isChecked();
                        filter.reversed = reversedCell.isChecked();
                        filter.caseInsensitive = caseInsensitiveCell.isChecked();
                        AyuData.getRegexFilterDao().update(filter);
                    }

                    AyuFilterCacheController.rebuildCache();

                    if (RegexFilterEditActivity.this.initialText != null && newFilter != null) {
                        var dialogId = RegexFilterEditActivity.this.dialogId;
                        var activity = chatActivity;
                        try {
                            activity.clearSelectionMode();
                        } catch (Throwable e) {
                        }

                        AndroidUtilities.runOnUIThread(() -> {
                            BulletinFactory.of(activity).createSimpleBulletin(R.raw.info, AndroidUtilities.replaceTags(LocaleController.getString(R.string.RegexFilterBulletinText)), LocaleController.getString(R.string.RegexFilterBulletinAction), () -> {
                                newFilter.dialogId = dialogId;
                                AyuData.getRegexFilterDao().update(newFilter);
                                AyuFilterCacheController.rebuildCache();
                            }).show();
                        }, 300);
                    }

                    finishFragment();
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        View helpItem = menu.addItem(help_button, R.drawable.msg_help_14);
        helpItem.setContentDescription(LocaleController.getString(R.string.BotHelp));
        doneButton = menu.addItemWithWidth(done_button, R.drawable.ic_ab_done, AndroidUtilities.dp(56));
        doneButton.setContentDescription(LocaleController.getString(R.string.Done));

        fragmentView = new LinearLayout(context);
        fragmentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        LinearLayout linearLayout = (LinearLayout) fragmentView;
        linearLayout.setOrientation(LinearLayout.VERTICAL);
        fragmentView.setOnTouchListener((v, event) -> true);

        editFieldContainer = new OutlineTextContainerView(context);
        editFieldContainer.setText(LocaleController.getString(R.string.RegexFiltersPlaceholder));
        linearLayout.addView(editFieldContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 24, 24, 24, 0));

        editField = new EditTextBoldCursor(context);
        editField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        editField.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        editField.setBackground(null);
        editField.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        editField.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated));
        editField.setCursorWidth(1.5f);
        editField.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        editField.setOnFocusChangeListener((v, hasFocus) -> editFieldContainer.animateSelection(hasFocus ? 1 : 0));
        int padding = AndroidUtilities.dp(16);
        editField.setPadding(0, padding, 0, padding);
        editField.setCursorSize(AndroidUtilities.dp(20));
        editField.setMinHeight(AndroidUtilities.dp(36));
        editField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editFieldContainer.addView(editField, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 16, 0));
        editFieldContainer.attachEditText(editField);
        editField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                doneButton.setEnabled(!TextUtils.isEmpty(s));

                if (errorTextView != null && errorTextView.getVisibility() == View.VISIBLE) {
                    errorTextView.setText("");
                    errorTextView.setVisibility(View.GONE);
                }
            }
        });

        if (filter != null) {
            editField.setText(filter.text);
        } else if (!TextUtils.isEmpty(initialText)) {
            editField.setText(initialText);
        }
        if (editField.length() > 0) {
            editField.setSelection(editField.length());
        }

        errorTextView = new TextView(context);
        errorTextView.setFocusable(true);
        errorTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        errorTextView.setTextColor(Theme.getColor(Theme.key_text_RedRegular));
        errorTextView.setTypeface(AndroidUtilities.bold());
        errorTextView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        errorTextView.setText("");
        errorTextView.setVisibility(View.GONE);
        linearLayout.addView(errorTextView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT, 24, 8, 24, 0));

        int checkboxPaddingStart = AndroidUtilities.dp(LocaleController.isRTL ? 16 : 8);
        int checkboxPaddingEnd = AndroidUtilities.dp(LocaleController.isRTL ? 8 : 16);

        enabledCell = new CheckBoxCell(context, 1);
        enabledCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
        enabledCell.setText(LocaleController.getString(R.string.EnableExpression), "", filter == null || filter.enabled, true);
        enabledCell.setPadding(checkboxPaddingStart, 0, checkboxPaddingEnd, 0);
        enabledCell.setOnClickListener(v -> enabledCell.setChecked(!enabledCell.isChecked(), true));
        linearLayout.addView(enabledCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));

        caseInsensitiveCell = new CheckBoxCell(context, 1);
        caseInsensitiveCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
        caseInsensitiveCell.setText(LocaleController.getString(R.string.CaseInsensitiveExpression), "", filter == null || filter.caseInsensitive, true);
        caseInsensitiveCell.setPadding(checkboxPaddingStart, 0, checkboxPaddingEnd, 0);
        caseInsensitiveCell.setOnClickListener(v -> caseInsensitiveCell.setChecked(!caseInsensitiveCell.isChecked(), true));
        linearLayout.addView(caseInsensitiveCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        reversedCell = new CheckBoxCell(context, 1);
        reversedCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
        reversedCell.setText(LocaleController.getString(R.string.ReversedExpression), "", filter != null && filter.reversed, false);
        reversedCell.setPadding(checkboxPaddingStart, 0, checkboxPaddingEnd, 0);
        reversedCell.setOnClickListener(v -> reversedCell.setChecked(!reversedCell.isChecked(), true));
        linearLayout.addView(reversedCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        boolean animations = preferences.getBoolean("view_animations", true);
        if (!animations) {
            editField.requestFocus();
            AndroidUtilities.showKeyboard(editField);
        }
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        if (isOpen) {
            editField.requestFocus();
            AndroidUtilities.showKeyboard(editField);
        }
    }

    @Override
    public int getNavigationBarColor() {
        return getThemedColor(Theme.key_windowBackgroundWhite);
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> themeDescriptions = new ArrayList<>();

        themeDescriptions.add(new ThemeDescription(fragmentView, ThemeDescription.FLAG_BACKGROUND, null, null, null, null, Theme.key_windowBackgroundWhite));

        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_BACKGROUND, null, null, null, null, Theme.key_actionBarDefault));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_ITEMSCOLOR, null, null, null, null, Theme.key_actionBarDefaultIcon));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_TITLECOLOR, null, null, null, null, Theme.key_actionBarDefaultTitle));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_SELECTORCOLOR, null, null, null, null, Theme.key_actionBarDefaultSelector));

        themeDescriptions.add(new ThemeDescription(editField, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteBlackText));
        themeDescriptions.add(new ThemeDescription(editField, ThemeDescription.FLAG_HINTTEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteHintText));
        themeDescriptions.add(new ThemeDescription(editField, ThemeDescription.FLAG_BACKGROUNDFILTER, null, null, null, null, Theme.key_windowBackgroundWhiteInputField));
        themeDescriptions.add(new ThemeDescription(editField, ThemeDescription.FLAG_BACKGROUNDFILTER | ThemeDescription.FLAG_DRAWABLESELECTEDSTATE, null, null, null, null, Theme.key_windowBackgroundWhiteInputFieldActivated));

        return themeDescriptions;
    }
}
