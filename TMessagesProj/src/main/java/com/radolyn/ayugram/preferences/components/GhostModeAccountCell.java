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

package com.radolyn.ayugram.preferences.components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserConfig;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

public class GhostModeAccountCell extends FrameLayout {

    private static final int AVATAR_SIZE_DP = 36;
    private static final float SELECTED_AVATAR_SCALE = 0.785f;
    private static final float SELECTED_STROKE_WIDTH_DP = 1.67f;

    private final SimpleTextView textView;
    private final BackupImageView imageView;
    private final AvatarDrawable avatarDrawable;
    private final Paint selectedAvatarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF selectedAvatarRect = new RectF();

    private boolean selected;

    public GhostModeAccountCell(Context context) {
        super(context);

        avatarDrawable = new AvatarDrawable();
        avatarDrawable.setTextSize(dp(12));

        imageView = new BackupImageView(context);
        imageView.setRoundRadius(ExteraConfig.getAvatarCorners(AVATAR_SIZE_DP));
        addView(imageView, LayoutHelper.createFrame(
                AVATAR_SIZE_DP,
                AVATAR_SIZE_DP,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP,
                LocaleController.isRTL ? 0 : 10,
                10,
                LocaleController.isRTL ? 10 : 0,
                0
        ));

        textView = new SimpleTextView(context);
        textView.setTextSize(15);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setEllipsizeByGradient(true);
        textView.setMaxLines(1);
        textView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        textView.setTextColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem));
        addView(textView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP,
                LocaleController.isRTL ? 8 : 61,
                0,
                LocaleController.isRTL ? 61 : 8,
                0
        ));

        selectedAvatarPaint.setStyle(Paint.Style.STROKE);
        selectedAvatarPaint.setStrokeWidth(dp(SELECTED_STROKE_WIDTH_DP));
        selectedAvatarPaint.setStrokeCap(Paint.Cap.ROUND);
        selectedAvatarPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(56), MeasureSpec.EXACTLY)
        );
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        textView.setTextColor(Theme.getColor(Theme.key_chats_menuItemText));
    }

    public void setAccount(int account) {
        TLGen_User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null) {
            return;
        }
        avatarDrawable.setInfo(account, user);
        textView.setText(ContactsController.formatName(user.first_name, user.last_name));
        imageView.getImageReceiver().setCurrentAccount(account);
        imageView.setForUserOrChat(user, avatarDrawable);
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
        float scale = selected ? SELECTED_AVATAR_SCALE : 1.0f;
        imageView.setScaleX(scale);
        imageView.setScaleY(scale);
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!selected) {
            return;
        }

        selectedAvatarPaint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        float halfStroke = selectedAvatarPaint.getStrokeWidth() / 2f;
        selectedAvatarRect.set(
                imageView.getLeft() + halfStroke,
                imageView.getTop() + halfStroke,
                imageView.getRight() - halfStroke,
                imageView.getBottom() - halfStroke
        );
        float radius = ExteraConfig.getAvatarCorners(AVATAR_SIZE_DP);
        canvas.drawRoundRect(selectedAvatarRect, radius, radius, selectedAvatarPaint);
    }
}
