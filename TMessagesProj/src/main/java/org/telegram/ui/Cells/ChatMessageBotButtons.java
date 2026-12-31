package org.telegram.ui.Cells;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.StateSet;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.ViewConfiguration;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BotInlineKeyboard;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.utils.tlutils.TLKeyboardHelper;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.ui.ActionBar.ServiceType;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.LinkManager;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.Text;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.util.ArrayList;
import java.util.HashMap;

class ChatMessageBotButtons {

    private static final int COMPACT_KEYBOARD_BOTTOM = 4;

    private final ChatMessageCell cell;

    private Path path = new Path();
    private float[] radii = new float[8];
    HashMap<String, BotButton> buttonsByData = new HashMap<>();
    HashMap<String, BotButton> buttonsByPosition = new HashMap<>();
    String buttonsLayout;

    private Paint buttonPaint;

    ChatMessageBotButtons(ChatMessageCell cell) {
        this.cell = cell;
    }

    void layoutButtons(MessageObject messageObject, BotInlineKeyboard.Source inlineButtons, int separatorHeight, boolean drawAvatar, boolean groupedMedia) {
        int rows, separators;

        if (inlineButtons != null) {
            rows = inlineButtons.getRowsCount();
            separators = 0;
            for (int a = 0; a < rows; a++) {
                if (inlineButtons.hasSeparator(a)) {
                    separators++;
                }
            }
        } else {
            rows = 1;
            separators = 0;
        }
        cell.substractBackgroundHeight = cell.keyboardHeight = dp(44 + 4) * rows + dp(1) + separatorHeight * separators;
        if (cell.isCompactLayout()) {
            // Plain: no bubble edge closes the keyboard, so it keeps the air a text message leaves below itself
            cell.keyboardHeight += dp(COMPACT_KEYBOARD_BOTTOM);
            cell.substractBackgroundHeight = cell.keyboardHeight;
        }
        int botButtonsBackgroundWidth = cell.isWidePostsBackground() && !groupedMedia
                ? cell.getWidePostsBubbleWidth()
                : cell.backgroundWidth;
        int bubbleWidth;
        if (cell.mediaBackground) {
            bubbleWidth = botButtonsBackgroundWidth - dp(2) * 2;
        } else if (cell.drawPinnedBottom) {
            bubbleWidth = botButtonsBackgroundWidth - dp(3) - dp(6) - dp(2) * 2;
        } else {
            bubbleWidth = botButtonsBackgroundWidth - dp(3) - dp(8) - dp(2);
        }
        cell.widthForButtons = bubbleWidth;
        if (messageObject.wantedBotKeyboardWidth > cell.widthForButtons) {
            int maxButtonWidth = -dp(10 + (cell.isSideMenued ? ChatActivity.SIDE_MENU_WIDTH : drawAvatar ? 52 : 0));
            if (AndroidUtilities.isTablet()) {
                maxButtonWidth += AndroidUtilities.getMinTabletSide();
            } else {
                maxButtonWidth += Math.min(cell.getParentWidth(), AndroidUtilities.displaySize.y) - dp(5);
            }
            cell.widthForButtons = Math.max(bubbleWidth, Math.min(messageObject.wantedBotKeyboardWidth, maxButtonWidth));
        }
        if (cell.isCompactLayout()) {
            cell.widthForButtons = cell.mediaBackground ? cell.backgroundWidth - dp(8) : cell.getCompactContentWidth();
        }
        cell.widthForButtons = Math.max(1, cell.limitBotButtonsWidth(cell.widthForButtons));

        HashMap<String, BotButton> oldByData = new HashMap<>(buttonsByData);
        HashMap<String, BotButton> oldByPosition;
        if (messageObject.botButtonsLayout != null && buttonsLayout != null && buttonsLayout.equals(messageObject.botButtonsLayout.toString())) {
            oldByPosition = new HashMap<>(buttonsByPosition);
        } else {
            if (messageObject.botButtonsLayout != null) {
                buttonsLayout = messageObject.botButtonsLayout.toString();
            }
            oldByPosition = null;
        }
        buttonsByData.clear();
        if (inlineButtons != null) {
            int separatorsHeight = 0;
            for (int row = 0; row < rows; row++) {
                int buttonsCount = inlineButtons.getColumnsCount(row);
                if (buttonsCount == 0) {
                    continue;
                }
                float gap = dp(5);
                float buttonWidth = (cell.widthForButtons - gap * (buttonsCount - 1)) / buttonsCount;
                for (int column = 0; column < buttonsCount; column++) {
                    BotInlineKeyboard.Button inlineButton = inlineButtons.getButton(row, column);
                    BotButton botButton = new BotButton(cell::invalidateOutbounds);
                    botButton.buttonImpl = inlineButton;
                    if (inlineButton instanceof BotInlineKeyboard.ButtonBot) {
                        botButton.button = ((BotInlineKeyboard.ButtonBot) inlineButton).button;
                    } else if (inlineButton instanceof BotInlineKeyboard.ButtonCustom) {
                        botButton.buttonCustom = (BotInlineKeyboard.ButtonCustom) inlineButton;
                        if (cell.currentMessageObject != null && ChatObject.canManageMonoForum(cell.currentAccount, cell.currentMessageObject.getDialogId()) && !ChatObject.canUserDoChannelDirectAdminAction(cell.currentAccount, cell.currentMessageObject.getDialogId(), ChatObject.ACTION_POST) && (botButton.buttonCustom.id == BotInlineKeyboard.ButtonCustom.SUGGESTION_ACCEPT || botButton.buttonCustom.id == BotInlineKeyboard.ButtonCustom.SUGGESTION_EDIT)) {
                            botButton.isLocked = true;
                        }
                    }

                    final long emojiId = inlineButton.getIconEmoji();
                    final int iconRes = inlineButton.getIconRes();
                    if (emojiId != 0 || iconRes != 0) {
                        final ColorFilter tint = new PorterDuffColorFilter(cell.getThemedColor(Theme.key_chat_botButtonText), PorterDuff.Mode.SRC_IN);
                        if (emojiId != 0) {
                            botButton.animatedEmojiDrawable = new AnimatedEmojiDrawable(AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, cell.currentAccount, emojiId);
                            if (cell.isCellAttachedToWindow()) {
                                botButton.animatedEmojiDrawable.addView(cell.botButtonEmojiInvalidateHolder);
                            }
                            botButton.animatedEmojiDrawable.setColorFilter(tint);
                        } else {
                            botButton.iconDrawable = cell.getResources().getDrawable(iconRes);
                            botButton.iconDrawable.setColorFilter(tint);
                        }
                    }

                    String key = botButton.button != null ? Utilities.bytesToHex(botButton.button.getData()) : "";
                    String position = row + "_" + column;
                    BotButton oldButton;
                    if (oldByPosition != null) {
                        oldButton = oldByPosition.get(position);
                    } else {
                        oldButton = oldByData.get(key);
                    }
                    if (oldButton != null) {
                        botButton.progressAlpha = oldButton.progressAlpha;
                        botButton.angle = oldButton.angle;
                        botButton.lastUpdateTime = oldButton.lastUpdateTime;
                    } else {
                        botButton.lastUpdateTime = System.currentTimeMillis();
                    }
                    buttonsByData.put(key, botButton);
                    buttonsByPosition.put(position, botButton);
                    botButton.x = column * (buttonWidth + gap) / cell.widthForButtons;
                    botButton.y = row * dp(44 + 4) + dp(2.5f) + separatorsHeight;
                    botButton.width = column == buttonsCount - 1 ? 1f - botButton.x : buttonWidth / cell.widthForButtons;
                    botButton.height = dp(44);
                    if (column == 0) {
                        botButton.positionFlags |= MessageObject.POSITION_FLAG_LEFT;
                    }
                    if (column == buttonsCount - 1) {
                        botButton.positionFlags |= MessageObject.POSITION_FLAG_RIGHT;
                    }
                    if (row == 0) {
                        botButton.positionFlags |= MessageObject.POSITION_FLAG_TOP;
                    }
                    if (row == rows - 1) {
                        botButton.positionFlags |= MessageObject.POSITION_FLAG_BOTTOM;
                    }
                    CharSequence buttonText;
                    TextPaint buttonPaint = (TextPaint) cell.getThemedPaint(Theme.key_paint_chatBotButton);
                    if (TLKeyboardHelper.isType(botButton.button, TL_keyboard.TL_inlineButtonTypeBuy.class) && (MessageObject.getMedia(messageObject.messageOwner).flags & 4) != 0) {
                        buttonText = getString(R.string.PaymentReceipt);
                    } else {
                        buttonText = inlineButton.getText();
                    }

                    if (inlineButton instanceof BotInlineKeyboard.ButtonCustom) {
                        if (((BotInlineKeyboard.ButtonCustom) inlineButton).id == BotInlineKeyboard.ButtonCustom.OPEN_MESSAGE_THREAD) {
                            buttonText = new SpannableStringBuilder(buttonText).append(">");
                            final ColoredImageSpan span = new ColoredImageSpan(R.drawable.msg_inputarrow);
                            span.setScale(.8f, .8f);
                            span.setAlpha(0.6f);
                            ((SpannableStringBuilder) buttonText).setSpan(span, buttonText.length() - 1, buttonText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                    }

                    if (TLKeyboardHelper.isType(botButton.button, TL_keyboard.TL_inlineButtonTypeBuy.class) && MessageObject.getMedia(messageObject.messageOwner) instanceof TLRPC.TL_messageMediaInvoice) {
                        buttonText = StarsIntroActivity.replaceStars(buttonText);
                    }
                    if (TLKeyboardHelper.isType(botButton.button, TL_keyboard.TL_inlineButtonTypeCopy.class)) {
                        buttonText = new SpannableStringBuilder("c ").append(buttonText);
                        final ColoredImageSpan span = new ColoredImageSpan(R.drawable.menu_copy_s);
                        span.setScale(.9f, .9f);
                        ((SpannableStringBuilder) buttonText).setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    buttonText = Emoji.replaceEmoji(buttonText, buttonPaint.getFontMetricsInt(), false);
                    if (oldButton != null && oldButton.title != null && TextUtils.equals(oldButton.title.getText(), buttonText)) {
                        botButton.title = oldButton.title;
                    } else {
                        botButton.title = new Text(buttonText, buttonPaint);
                    }
                    cell.botButtons.add(botButton);
                    final TL_keyboard.TL_inlineButtonTypeUrl buttonTypeUrl = TLKeyboardHelper.getType(botButton.button, TL_keyboard.TL_inlineButtonTypeUrl.class);
                    if (messageObject.isFromUser() && buttonTypeUrl != null) {
                        try {
                            final Uri uri = Uri.parse(buttonTypeUrl.url);
                            final String host = uri.getHost().toLowerCase();
                            botButton.isInviteButton = (uri.getQueryParameter("startgroup") != null && (
                                    ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && ("t.me".equals(host) || "telegram.me".equals(host) || "telegram.dog".equals(host)) ||
                                            "tg".equals(uri.getScheme()) && (buttonTypeUrl.url.startsWith("tg:resolve") || buttonTypeUrl.url.startsWith("tg://resolve"))
                            ));
                        } catch (Exception ignore) {
                        }
                    }
                    if (buttonTypeUrl != null) {
                        botButton.isWebAppLink = LinkManager.isWebAppLink(buttonTypeUrl.url);
                    }
                }
                if (inlineButtons.hasSeparator(row)) {
                    BotButton botButton = new BotButton(cell::invalidateParentForce);
                    botButton.isSeparator = true;
                    botButton.y = row * dp(44 + 4) + dp(2.5f) + separatorsHeight + dp(44 + 5);
                    botButton.height = dp(2);
                    botButton.width = 1f;
                    cell.botButtons.add(botButton);

                    separatorsHeight += separatorHeight;
                }
            }
        }
    }

    static int getButtonsLeft(ChatMessageCell cell, int widthForButtons) {
        if (cell.currentMessageObject != null && cell.currentMessageObject.isOutOwner()) {
            return cell.getMeasuredWidth() - widthForButtons - getOutRightInset(cell);
        }
        if (cell.isCompactLayout()) {
            return cell.getCompactLeft();
        }
        return cell.backgroundDrawableLeft + dp(cell.mediaBackground || cell.drawPinnedBottom ? 2 : 8);
    }

    static int getOutRightInset(ChatMessageCell cell) {
        if (cell.mediaBackground) {
            return dp(9) + dp(2);
        }
        if (cell.drawPinnedBottom) {
            return dp(3) + dp(6) + dp(2);
        }
        return dp(3) + dp(8);
    }

    boolean checkMotionEvent(MotionEvent event) {
        if (cell.botButtons.isEmpty()) {
            return false;
        }

        int x = (int) cell.getEventX(event);
        int y = (int) cell.getEventY(event);

        boolean result = false;
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            final int widthForButtons = cell.getWidthForButtons();
            int addX = getButtonsLeft(cell, widthForButtons);
            for (int a = 0; a < cell.botButtons.size(); a++) {
                BotButton button = cell.botButtons.get(a);
                int y2 = button.y + cell.layoutHeight - dp(2);
                if (x >= button.x * widthForButtons + addX && x <= button.x * widthForButtons + addX + button.width * widthForButtons && y >= y2 && y <= y2 + button.height) {
                    cell.pressedBotButton = a;
                    cell.invalidateOutbounds();
                    result = true;
                    if (button.selectorDrawable == null) {
                        button.selectorDrawable = Theme.createRadSelectorDrawable(cell.getThemedColor(Theme.key_chat_serviceBackgroundSelector), 6, 6);
                        button.selectorDrawable.setCallback(cell);
                        button.selectorDrawable.setBounds((int) (button.x * widthForButtons) + addX, y2, (int) (button.x * widthForButtons) + addX + (int) (button.width * widthForButtons), y2 + button.height);
                    }
                    button.selectorDrawable.setHotspot(x, y);
                    button.selectorDrawable.setState(cell.pressedState);
                    button.setPressed(!button.isLocked);
                    final int longPressedBotButton = cell.pressedBotButton;
                    cell.postDelayed(() -> {
                        if (longPressedBotButton == cell.pressedBotButton) {
                            BotButton button2 = cell.botButtons.get(cell.pressedBotButton);
                            if (button2 != null) {
                                if (button2.selectorDrawable != null) {
                                    button2.selectorDrawable.setState(StateSet.NOTHING);
                                }
                                button2.setPressed(false);
                                if (!cell.currentMessageObject.scheduled) {
                                    if (button2.buttonCustom != null) {
                                        cell.cancelCheckLongPress();
                                        if (cell.delegate != null) {
                                            cell.delegate.didLongPressCustomBotButton(cell, button2.buttonCustom);
                                        }
                                    } else if (button2.button != null) {
                                        cell.cancelCheckLongPress();
                                        if (cell.delegate != null) {
                                            cell.delegate.didLongPressBotButton(cell, button2.button);
                                        }
                                    }
                                }
                            }
                            cell.pressedBotButton = -1;
                            cell.invalidateOutbounds();
                        }
                    }, ViewConfiguration.getLongPressTimeout() - 1);
                    break;
                }
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            if (cell.pressedBotButton != -1) {
                cell.playSoundEffect(SoundEffectConstants.CLICK);
                BotButton button = cell.botButtons.get(cell.pressedBotButton);
                if (button.selectorDrawable != null) {
                    button.selectorDrawable.setState(StateSet.NOTHING);
                }
                button.setPressed(false);
                if (cell.currentMessageObject.scheduled) {
                    try { Toast.makeText(cell.getContext(), getString(R.string.MessageScheduledBotAction), Toast.LENGTH_LONG).show(); } catch (Exception ignored) {}
                } else {
                    if (cell.delegate != null && !button.isLocked) {
                        if (button.buttonCustom != null) {
                            cell.delegate.didPressCustomBotButton(cell, button.buttonCustom);
                        } else if (button.button != null) {
                            cell.delegate.didPressBotButton(cell, button.button);
                        }
                    }
                }
                cell.pressedBotButton = -1;
                cell.invalidateOutbounds();
            }
        } else if (event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (cell.pressedBotButton != -1) {
                BotButton button = cell.botButtons.get(cell.pressedBotButton);
                if (button.selectorDrawable != null) {
                    button.selectorDrawable.setState(StateSet.NOTHING);
                }
                button.setPressed(false);
                cell.pressedBotButton = -1;
                cell.invalidateOutbounds();
            }
        }
        return result;
    }

    void drawButtons(Canvas canvas, ArrayList<BotButton> botButtons, int alpha) {
        final int widthForButtons = cell.getWidthForButtons();
        int addX = getButtonsLeft(cell, widthForButtons);

        if (cell.transitionParams.animateBackgroundBoundsInner) {
            addX += cell.transitionParams.deltaLeft;
        }

        float top = cell.layoutHeight - dp(2) + cell.transitionParams.deltaBottom;
        float height = 0;
        for (int a = 0; a < botButtons.size(); a++) {
            BotButton button = botButtons.get(a);
            int bottom = button.y + button.height;
            if (bottom > height) {
                height = bottom;
            }
        }
        cell.rect.set(0, top, cell.getMeasuredWidth(), top + height);
        if (alpha != 0xFF) {
            canvas.saveLayerAlpha(cell.rect, alpha, Canvas.ALL_SAVE_FLAG);
        } else {
            canvas.save();
        }

        boolean invalidate = false;
        for (int a = 0; a < botButtons.size(); a++) {
            BotButton button = botButtons.get(a);
            float y = button.y + cell.layoutHeight - dp(2) + cell.transitionParams.deltaBottom;
            float s = button.getPressScale();

            if (button.isSeparator) {
                final float x1 = button.x * widthForButtons + addX;
                final float x2 = (button.x + button.width) * widthForButtons + addX;
                final float totalWidth = x2 - x1;

                final int blockWidth = dp(3.66f);
                final int separatorsCount = Math.round((totalWidth - blockWidth) / dp(8.66f));
                final float partWidth = (totalWidth - blockWidth) / separatorsCount;

                cell.setServicePosition();
                final float br = dp(1);
                for (int n = 0; n < separatorsCount + 1; n++) {
                    cell.rect.set(x1 + partWidth * n, y, x1 + partWidth * n + blockWidth, y + button.height);
                    canvas.drawRoundRect(cell.rect, br, br, cell.getServicePaint(ServiceType.ACTION, 1f));
                }

                continue;
            }

            cell.rect.set(
                button.x * widthForButtons + addX,
                y,
                (button.x + button.width) * widthForButtons + addX,
                y + button.height
            );
            cell.setServicePosition();

            final TL_keyboard.TL_inlineButtonTypeUrl buttonTypeUrl = TLKeyboardHelper.getType(button.button, TL_keyboard.TL_inlineButtonTypeUrl.class);
            boolean drawProgress = cell.drawButtonProgress(button.button);
            if (button.buttonCustom != null && cell.currentMessageObject != null) {
                if (button.buttonCustom.id == BotInlineKeyboard.ButtonCustom.SUGGESTION_ACCEPT) {
                    drawProgress |= MessagesController.getInstance(cell.currentAccount).isSendingSuggestedMessageApproval(cell.currentMessageObject.getDialogId(), cell.currentMessageObject.getId(), true);
                } else if (button.buttonCustom.id == BotInlineKeyboard.ButtonCustom.SUGGESTION_DECLINE) {
                    drawProgress |= MessagesController.getInstance(cell.currentAccount).isSendingSuggestedMessageApproval(cell.currentMessageObject.getDialogId(), cell.currentMessageObject.getId(), false);
                }
            }

            if (button.draw(canvas, cell.rect, drawProgress, cell.hasInvoicePreview && cell.hasInvoicePrice, cell.isCompactLayout(), cell.resourcesProvider, cell.getServiceFill())) {
                invalidate = true;
            }
        }
        canvas.restore();

        if (invalidate) {
            cell.invalidateOutbounds();
        }
    }
}
