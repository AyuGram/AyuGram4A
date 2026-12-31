/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.debug;

import android.graphics.Bitmap;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.exteragram.messenger.debug.DebugFilesKt;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

public final class MessageExportDebugActivity extends UniversalFragment implements MessageExportRunner.Listener {

    private static final int ID_RUN = 1;
    private static final int ID_SHARE = 2;
    private static final int ID_BROKEN = 3;
    private static final int ID_GALLERY = 4;
    private static final int ID_GROUP = 100;

    private static final int MAX_ROUNDS = 10;
    private static final long UPDATE_MS = 250;

    private MessageExportRunner runner;
    private ArrayList<MessageExportRunner.Group> groups = new ArrayList<>();
    private int rounds = 1;
    private int done;
    private int total;
    private boolean finished;
    private long lastUpdate;

    public static void addEntry(BaseFragment fragment, FrameLayout container, View anchor) {
        final TextView button = new TextView(container.getContext());
        button.setText("Debug");
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        button.setTypeface(AndroidUtilities.bold());
        button.setGravity(Gravity.CENTER);
        button.setPadding(AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12), 0);
        button.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        button.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
        button.setOnClickListener(v -> fragment.presentFragment(new MessageExportDebugActivity()));
        container.addView(button, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 40, Gravity.TOP | Gravity.LEFT, 8, 0, 0, 0));
        anchor.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                button.setTranslationY(top + (bottom - top - AndroidUtilities.dp(40)) / 2f));
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        if (runner != null) {
            runner.stop();
        }
        MessageExportDebugData.restoreSelf(currentAccount);
    }

    @Override
    protected CharSequence getTitle() {
        return "Message export check";
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        boolean running = runner != null && runner.isRunning();
        items.add(UItem.asButton(ID_RUN, running ? "Stop" : "Run", running ? done + " of " + total : null));
        items.add(UItem.asIntSlideView(1, 1, rounds, MAX_ROUNDS, value -> value == 1 ? "1 round" : value + " rounds", value -> rounds = value));
        if (!running) {
            items.add(UItem.asButton(ID_GALLERY, "Save gallery"));
        }
        if (finished) {
            items.add(UItem.asButton(ID_SHARE, "Share report"));
            if (!runner.getBroken().isEmpty()) {
                items.add(UItem.asButton(ID_BROKEN, "Broken samples", Integer.toString(runner.getBroken().size())));
            }
        }
        items.add(UItem.asShadow(finished ? "Checked " + done + " cases, compared " + runner.getCompared() + " with the chat" : null));
        if (!finished) {
            return;
        }
        items.add(UItem.asHeader(groups.isEmpty() ? "No issues" : "Issues"));
        for (int i = 0; i < groups.size(); i++) {
            MessageExportRunner.Group group = groups.get(i);
            items.add(UItem.asButton(ID_GROUP + i, group.rule + " " + group.sample.content + " " + group.sample.place, group.count + " × " + MessageExportCheck.round(group.maxDp) + "dp"));
        }
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_RUN) {
            if (runner != null && runner.isRunning()) {
                runner.stop();
                return;
            }
            if (!createRunner()) {
                return;
            }
            finished = false;
            done = 0;
            groups.clear();
            runner.start(rounds);
            listView.adapter.update(true);
        } else if (item.id == ID_GALLERY) {
            if (createRunner()) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, "Saved " + runner.saveGallery() + " images").show();
            }
        } else if (item.id == ID_SHARE) {
            if (getParentActivity() != null && MessageExportRunner.getReportFile().exists()) {
                DebugFilesKt.shareDebugFile(getParentActivity(), MessageExportRunner.getReportFile(), "application/json", "Share message export report");
            }
        } else if (item.id == ID_BROKEN) {
            showDialog(new AlertDialog.Builder(getContext(), resourceProvider)
                    .setTitle("Broken samples")
                    .setMessage(TextUtils.join("\n\n", runner.getBroken()))
                    .setPositiveButton("OK", null)
                    .create());
        } else if (item.id >= ID_GROUP && item.id - ID_GROUP < groups.size()) {
            showGroup(groups.get(item.id - ID_GROUP));
        }
    }

    private boolean createRunner() {
        if (runner == null && getParentActivity() != null) {
            runner = new MessageExportRunner(getParentActivity(), currentAccount, contentView, this);
        }
        return runner != null;
    }

    private void showGroup(MessageExportRunner.Group group) {
        Bitmap bitmap = runner.render(group.sample);
        if (bitmap == null) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Nothing to show").show();
            return;
        }
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        ImageView image = new ImageView(getContext());
        image.setAdjustViewBounds(true);
        image.setImageBitmap(bitmap);
        layout.addView(image, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(getContext());
        scroll.addView(layout);
        showDialog(new AlertDialog.Builder(getContext(), resourceProvider)
                .setTitle(group.rule + ": " + group.detail)
                .setMessage(group.sample.toString())
                .setView(scroll)
                .setPositiveButton("OK", null)
                .create());
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (item.id >= ID_GROUP && item.id - ID_GROUP < groups.size() && AndroidUtilities.addToClipboard(groups.get(item.id - ID_GROUP).sample.toString())) {
            BulletinFactory.of(this).createCopyBulletin("Copied").show();
            return true;
        }
        return false;
    }

    @Override
    public void onProgress(int done, int total) {
        this.done = done;
        this.total = total;
        long now = System.currentTimeMillis();
        if (now - lastUpdate > UPDATE_MS && listView != null) {
            lastUpdate = now;
            listView.adapter.update(true);
        }
    }

    @Override
    public void onFinished() {
        finished = true;
        done = runner.getDone();
        groups = runner.getGroups();
        if (listView != null && !isFinished) {
            listView.adapter.update(true);
        }
    }
}
