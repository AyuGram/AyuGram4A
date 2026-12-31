/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.chats;

import static org.telegram.messenger.LocaleController.getString;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DeleteOwnMessagesAlert {

    private static final int PAGE_SIZE = 100;
    private static final long CALENDAR_MIN_DATE = 1375315200000L;

    private DeleteOwnMessagesAlert() {
    }

    public static void show(BaseFragment fragment, TLGen_Chat chat, long topicId, int before) {
        if (fragment.getParentActivity() == null || chat == null) {
            return;
        }
        final Theme.ResourcesProvider resourcesProvider = fragment.getResourceProvider();
        final AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), resourcesProvider);
        builder.setTitle(getString(R.string.DeleteMyMessages));
        if (before > 0) {
            final String date = LocaleController.getInstance().getChatFullDate().format(before * 1000L);
            builder.setMessage(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.DeleteMyMessagesBeforeInfo, date)));
        } else {
            builder.setMessage(AndroidUtilities.replaceTags(getString(topicId != 0 ? R.string.DeleteMyMessagesTopicInfo : R.string.DeleteMyMessagesInfo)));
        }
        builder.setNeutralButton(getString(R.string.ChooseDate), (dialog, which) -> {
            final BottomSheet.Builder picker = AlertsCreator.createCalendarPickerDialog(fragment.getParentActivity(), CALENDAR_MIN_DATE, getString(R.string.Select), date -> show(fragment, chat, topicId, date), resourcesProvider);
            if (picker != null) {
                fragment.showDialog(picker.create());
            }
        });
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> collect(fragment, chat, topicId, before));
        builder.setNegativeButton(getString(R.string.Cancel), null);
        final AlertDialog dialog = builder.create();
        fragment.showDialog(dialog);
        dialog.redPositive();
    }

    private static void collect(BaseFragment fragment, TLGen_Chat chat, long topicId, int before) {
        final int account = fragment.getCurrentAccount();
        if (before == 0 && topicId == 0 && ChatObject.isChannel(chat) && ChatObject.canUserDoAdminAction(chat, ChatObject.ACTION_DELETE_MESSAGES)) {
            showUndo(fragment, getString(R.string.DeleteMyMessagesDone), () -> MessagesController.getInstance(account).deleteUserChannelHistory(chat, UserConfig.getInstance(account).getCurrentUser(), null, 0));
            return;
        }
        final long dialogId = -chat.id;
        final ArrayList<Integer> ids = new ArrayList<>();
        final AtomicBoolean cancelled = new AtomicBoolean();
        final AlertDialog progress = new AlertDialog(fragment.getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER, fragment.getResourceProvider());
        progress.setOnCancelListener(dialog -> cancelled.set(true));
        progress.showDelayed(300);
        loadPage(account, MessagesController.getInstance(account).getInputPeer(dialogId), (int) topicId, before, 0, ids, cancelled, error -> {
            progress.dismiss();
            if (cancelled.get() || fragment.isFinished || fragment.getParentActivity() == null) {
                return;
            }
            if (error != null) {
                BulletinFactory.of(fragment).createErrorBulletin(error.text != null ? error.text : getString(R.string.ErrorOccurred)).show();
            } else if (ids.isEmpty()) {
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, getString(R.string.DeleteMyMessagesEmpty)).show();
            } else {
                showUndo(fragment, LocaleController.formatPluralString("DeleteMyMessagesDeleted", ids.size()), () -> {
                    final MessagesController controller = MessagesController.getInstance(account);
                    for (int i = 0; i < ids.size(); i += PAGE_SIZE) {
                        controller.deleteMessages(new ArrayList<>(ids.subList(i, Math.min(ids.size(), i + PAGE_SIZE))), null, null, dialogId, (int) topicId, true, 0);
                    }
                });
            }
        });
    }

    private static void loadPage(int account, TLGen_InputPeer peer, int topicId, int before, int offsetId, ArrayList<Integer> ids, AtomicBoolean cancelled, Utilities.Callback<TLRPC.TL_error> done) {
        final TLMethod_messages_search req = new TLMethod_messages_search();
        req.peer = peer;
        req.q = "";
        req.from_id = new TLGen_InputPeer_inputPeerSelf();
        req.filter = new TLGen_MessagesFilter_inputMessagesFilterEmpty();
        req.max_date = before;
        req.offset_id = offsetId;
        req.limit = PAGE_SIZE;
        if (topicId != 0) {
            req.top_msg_id = topicId;
            req.flags |= 2;
        }
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            if (cancelled.get()) {
                return;
            }
            if (!(response instanceof TLGen_messages_Messages)) {
                final TLRPC.TL_error failure = error != null ? error : new TLRPC.TL_error();
                AndroidUtilities.runOnUIThread(() -> done.run(failure));
                return;
            }
            int nextOffsetId = Integer.MAX_VALUE;
            for (TLRPC.Message message : ((TLGen_messages_Messages) response).messages) {
                nextOffsetId = Math.min(nextOffsetId, message.id);
                if (message.out && !(message instanceof TLRPC.TL_messageService)) {
                    ids.add(message.id);
                }
            }
            if (nextOffsetId == Integer.MAX_VALUE || offsetId != 0 && nextOffsetId >= offsetId) {
                AndroidUtilities.runOnUIThread(() -> done.run(null));
            } else {
                loadPage(account, peer, topicId, before, nextOffsetId, ids, cancelled, done);
            }
        });
    }

    private static void showUndo(BaseFragment fragment, String text, Runnable delete) {
        final Bulletin.LottieLayout layout = new Bulletin.LottieLayout(fragment.getParentActivity(), fragment.getResourceProvider());
        layout.textView.setText(AndroidUtilities.replaceTags(text));
        layout.setTimer();
        layout.setButton(new Bulletin.UndoButton(fragment.getParentActivity(), true, fragment.getResourceProvider()).setDelayedAction(delete));
        Bulletin.make(fragment, layout, Bulletin.DURATION_PROLONG).show();
    }
}
