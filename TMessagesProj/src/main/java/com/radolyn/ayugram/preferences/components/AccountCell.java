/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
package com.radolyn.ayugram.preferences.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

public class AccountCell extends FrameLayout {

    private final SimpleTextView textView;
    private final TextView infoTextView;
    private final BackupImageView imageView;
    private final AvatarDrawable avatarDrawable;
    private final Paint selectedAvatarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF selectedAvatarRect = new RectF();
    private boolean selected;

    public AccountCell(Context context) {
        super(context);

        avatarDrawable = new AvatarDrawable();
        avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_FILTER_GROUPS);
        avatarDrawable.setColor(0xFFFFB743, 0xFFF68E34);

        imageView = new BackupImageView(context);
        imageView.setRoundRadius(ExteraConfig.getAvatarCorners(36));
        imageView.setImageDrawable(avatarDrawable);
        addView(imageView, LayoutHelper.createFrame(36, 36, Gravity.LEFT | Gravity.TOP, 10, 10, 0, 0));

        textView = new SimpleTextView(context);
        textView.setTextSize(15);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setEllipsizeByGradient(true);
        textView.setMaxLines(1);
        textView.setGravity(Gravity.LEFT | Gravity.TOP);

        addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT | Gravity.TOP, 61, 10, 8, 0));
        textView.setTextColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem));

        infoTextView = new TextView(context);
        infoTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        infoTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        infoTextView.setLines(1);
        infoTextView.setMaxLines(1);
        infoTextView.setSingleLine(true);
        infoTextView.setMaxWidth(AndroidUtilities.dp(320));
        infoTextView.setGravity(Gravity.LEFT | Gravity.TOP);
        infoTextView.setEllipsize(TextUtils.TruncateAt.END);
        addView(infoTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 61, 27, 8, 0));

        selectedAvatarPaint.setStyle(Paint.Style.STROKE);
        selectedAvatarPaint.setStrokeWidth(AndroidUtilities.dp(1.67f));
        selectedAvatarPaint.setStrokeCap(Paint.Cap.ROUND);
        selectedAvatarPaint.setStrokeJoin(Paint.Join.ROUND);

        infoTextView.setText(LocaleController.getString(R.string.GhostModeGlobalSettingsDescription));
        textView.setText(LocaleController.getString(R.string.GhostModeGlobalSettings));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (infoTextView != null && getLayoutParams().width != LayoutHelper.WRAP_CONTENT) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(56), MeasureSpec.EXACTLY));
        } else {
            super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(56), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (infoTextView == null) {
            textView.setTextColor(Theme.getColor(Theme.key_chats_menuItemText));
        } else {
            infoTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        }
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
        float scale = selected ? 0.785f : 1.0f;
        imageView.setScaleX(scale);
        imageView.setScaleY(scale);
        invalidate();
    }

    public AvatarDrawable getAvatarDrawable() {
        return avatarDrawable;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (selected) {
            selectedAvatarPaint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
            float halfStroke = selectedAvatarPaint.getStrokeWidth() / 2f;
            selectedAvatarRect.set(
                    imageView.getLeft() + halfStroke,
                    imageView.getTop() + halfStroke,
                    imageView.getRight() - halfStroke,
                    imageView.getBottom() - halfStroke
            );
            float radius = ExteraConfig.getAvatarCorners(36);
            canvas.drawRoundRect(selectedAvatarRect, radius, radius, selectedAvatarPaint);
        }
    }
}
