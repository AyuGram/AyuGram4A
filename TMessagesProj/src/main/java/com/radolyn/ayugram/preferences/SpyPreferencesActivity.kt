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

package com.radolyn.ayugram.preferences

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.StatFs
import android.provider.DocumentsContract
import android.text.Layout
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.exteragram.messenger.DividerStyle
import com.exteragram.messenger.dividerStyle
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.radolyn.ayugram.AyuInfra
import com.radolyn.ayugram.database.AyuData
import com.radolyn.ayugram.getSavePathFolder
import com.radolyn.ayugram.getSavePathJava
import com.radolyn.ayugram.preferences.utils.ClearBottomSheet
import com.radolyn.ayugram.preferences.utils.DatabaseImportExportBottomSheet
import com.radolyn.ayugram.saveDeletedMessages
import com.radolyn.ayugram.saveLocalOnline
import com.radolyn.ayugram.saveMedia
import com.radolyn.ayugram.saveMediaInPrivateChannels
import com.radolyn.ayugram.saveMediaInPrivateChats
import com.radolyn.ayugram.saveMediaInPrivateGroups
import com.radolyn.ayugram.saveMediaInPublicChannels
import com.radolyn.ayugram.saveMediaInPublicGroups
import com.radolyn.ayugram.saveMediaMaxCacheSize
import com.radolyn.ayugram.saveMediaOnCellularDataLimit
import com.radolyn.ayugram.saveMediaOnWiFiLimit
import com.radolyn.ayugram.saveMessagesHistory
import com.radolyn.ayugram.saveReadDate
import com.radolyn.ayugram.savePathValue
import com.radolyn.ayugram.sawSaveAttachmentsAlert
import com.radolyn.ayugram.ui.ActionsPopupWrapper
import com.radolyn.ayugram.ui.AyuMessageHistory
import com.radolyn.ayugram.utils.AyuLog
import com.radolyn.ayugram.utils.android.AndroidPickerUtils
import com.radolyn.ayugram.utils.android.StorageUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.SharedConfig
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuSubItem
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.HeaderCell
import org.telegram.ui.Cells.MaxFileSizeCell
import org.telegram.ui.Cells.TextCheckBoxCell
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Stories.recorder.HintView2
import java.util.ArrayList
import java.util.Locale
import com.radolyn.ayugram.preferences as ayuPreferences

class SpyPreferencesActivity : BasePreferencesActivity() {

    companion object {
        const val DIALOG_PICKER = 6969

        private const val MENU_VIEW_DELETED = 1
    }

    private var totalDeviceSize = -1L
    private var attachmentsSize = -1L

    private var initialAttachmentsMaxSize = 0

    private lateinit var attachmentsHint: HintView2
    private var viewDeletedItem: ActionBarMenuSubItem? = null

    private enum class ItemId {
        HEADER_ESSENTIALS,
        SAVE_DELETED,
        SAVE_HISTORY,
        SAVE_EXCLUSIONS,
        HEADER_READ,
        SAVE_READ_DATE,
        READ_DESC,
        HEADER_LOCAL_ONLINE,
        SAVE_LOCAL_ONLINE,
        LOCAL_ONLINE_DESC,
        HEADER_MEDIA,
        SAVE_MEDIA,
        SAVE_PATH,
        HEADER_MAXSIZE,
        MAXSIZE_SLIDE,
        MAXSIZE_DESC,
        EXPORT_DB,
        IMPORT_DB,
        CLEAR;

        val id: Int = ordinal + 1
    }

    override fun createView(context: Context): View {
        val contentView = super.createView(context)
        val frameLayout = contentView as FrameLayout

        attachmentsHint = HintView2(this.context, HintView2.DIRECTION_TOP)
            .setMultilineText(true)
            .setTextAlign(Layout.Alignment.ALIGN_NORMAL)
            .setDuration(-1)
            .setHideByTouch(true)
            .useScale(true)
            .setCloseButton(false)
            .setRounding(8f)
        attachmentsHint.setText(AndroidUtilities.replaceTags(getString(R.string.MessageSavingSaveMediaHintPopup)))
        attachmentsHint.setMaxWidthPx(HintView2.cutInFancyHalf(attachmentsHint.getText(), attachmentsHint.textPaint))
        frameLayout.addView(attachmentsHint, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 120f, Gravity.TOP or Gravity.FILL_HORIZONTAL, 16f, 0f, 0f, 0f))

        if (!sawSaveAttachmentsAlert) {
            listView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(view: View, i: Int, i1: Int, i2: Int, i3: Int, i4: Int, i5: Int, i6: Int, i7: Int) {
                    listView.removeOnLayoutChangeListener(this)

                    val checkCell = listView.findViewByItemId(ItemId.SAVE_MEDIA.id) as? TextCheckCell ?: return
                    checkCell.post {
                        val valueTextView = checkCell.valueTextView
                        val loc = IntArray(2)
                        valueTextView.getLocationInWindow(loc)
                        if (AndroidUtilities.isTablet()) {
                            val pv = parentLayout.view
                            loc[0] += (pv.x + pv.paddingLeft).toInt()
                            loc[1] -= (pv.y + pv.paddingTop).toInt()
                        }
                        attachmentsHint.translationY = (loc[1] + valueTextView.height - contentView.top).toFloat()
                        attachmentsHint.setJointPx(0f, valueTextView.width.toFloat() / 2 - valueTextView.paddingLeft)
                        attachmentsHint.show()
                    }
                }
            })
        }

        listView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (attachmentsHint.isShown) {
                    attachmentsHint.translationY = maxOf(0f, attachmentsHint.translationY - dy)
                    hideAttachmentHint()
                }
            }
        })

        val menuItem = actionBar.createMenu().addItem(0, R.drawable.ic_ab_other)
        menuItem.contentDescription = getString(R.string.AccDescrMoreOptions)
        viewDeletedItem = menuItem.addSubItem(MENU_VIEW_DELETED, R.drawable.msg_archive, getString(R.string.ViewDeletedMenuText)).apply {
            setItemHeight(ActionsPopupWrapper.SUBTITLE_ITEM_HEIGHT)
        }
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                when (id) {
                    -1 -> finishFragment()
                    MENU_VIEW_DELETED -> presentFragment(AyuMessageHistory())
                }
            }
        })

        calculateAttachmentsSize()
        return contentView
    }

    private fun updateDeletedCount() {
        val item = viewDeletedItem ?: return
        Utilities.globalQueue.postRunnable {
            val count = ayuMessagesController.getDeletedCountForAllDialogs(null, 0)
            AndroidUtilities.runOnUIThread {
                item.setSubtext(LocaleController.formatPluralString("messages", count))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateDeletedCount()
    }

    private fun calculateAttachmentsSize() {
        Utilities.globalQueue.postRunnable {
            val size = Utilities.getDirSize(getSavePathJava().absolutePath, 0, true)
            AndroidUtilities.runOnUIThread {
                attachmentsSize = size
                if (fragmentView != null) {
                    listView.adapter.update(true)
                }
            }
        }
    }

    private fun hideAttachmentHint() {
        if (::attachmentsHint.isInitialized && attachmentsHint.shown()) {
            attachmentsHint.hide()
            sawSaveAttachmentsAlert = true
        }
    }

    override fun onPause() {
        super.onPause()
        hideAttachmentHint()
    }

    override fun onFragmentCreate(): Boolean {
        initialAttachmentsMaxSize = saveMediaMaxCacheSize

        val storageDirs = AndroidUtilities.getRootDirs()
        var path = storageDirs[0]
        if (!TextUtils.isEmpty(SharedConfig.storageCacheDir)) {
            storageDirs.firstOrNull { it.absolutePath.startsWith(SharedConfig.storageCacheDir) }?.let { path = it }
        }
        try {
            val stat = StatFs(path.path)
            val blockSize = stat.blockSizeLong
            val blocksTotal = stat.blockCountLong
            totalDeviceSize = blocksTotal * blockSize
        } catch (e: Exception) {
            AyuLog.e(e)
        }
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        if (initialAttachmentsMaxSize != saveMediaMaxCacheSize) {
            ayuPreferences.edit().putInt("last_attachments_tidyup", 0).apply()
            AyuData.tidyUpAttachments()
        }

        super.onFragmentDestroy()
        hideAttachmentHint()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.SpyEssentialsHeader)))
        items.add(uCheck(ItemId.SAVE_DELETED, getString(R.string.SaveDeletedMessages), saveDeletedMessages, linkAlias = "saveDeletedMessages"))
        items.add(uCheck(ItemId.SAVE_HISTORY, getString(R.string.SaveMessagesHistory), saveMessagesHistory, linkAlias = "saveMessagesHistory"))
        val savingEnabled = saveDeletedMessages || saveMessagesHistory
        if (savingEnabled) {
            items.add(uButton(ItemId.SAVE_EXCLUSIONS, getString(R.string.SaveExclusions), R.drawable.msg_groups, linkAlias = "saveExclusions", accent = true))
        }
        items.add(UItem.asShadow())

        if (savingEnabled) {
            items.add(uCheck(ItemId.SAVE_MEDIA, getString(R.string.MessageSavingSaveMedia), saveMedia, getString(R.string.MessageSavingSaveMediaHint), linkAlias = "saveAttachments", multiline = false))
            items.add(UItem.asButton(ItemId.SAVE_PATH.id, getString(R.string.MessageSavingSavePath), getSavePathFolder()))
            items.add(UItem.asSlideView(ItemId.MAXSIZE_SLIDE.id, getMaxSizeOptionsLabels(), getInitialMaxSizeIndex()) { i ->
                saveMediaMaxCacheSize = getMaxSizeOptionsValues()[i]
                listView.adapter.update(true)
            }
                .setText(getString(R.string.AttachmentsFolderMaxSizeHeader))
                .setSearchable(this)
                .setLinkAlias("saveMediaMaxCacheSize", this))
            items.add(UItem.asShadow(getMaxSizeDescription()))
        }

        items.add(uCheck(ItemId.SAVE_READ_DATE, getString(R.string.SpySaveReadMarks), saveReadDate, linkAlias = "saveReadDate"))
        items.add(UItem.asShadow(getString(R.string.SpySaveReadMarksDescription)))

        items.add(uCheck(ItemId.SAVE_LOCAL_ONLINE, getString(R.string.SpySaveLocalOnline), saveLocalOnline, linkAlias = "saveLocalOnline"))
        items.add(UItem.asShadow(AndroidUtilities.replaceTags(getString(R.string.SpySaveLocalOnlineDescription))))

        items.add(uButton(ItemId.EXPORT_DB, getString(R.string.ExportDatabaseButton), R.drawable.msg_unarchive, linkAlias = "exportDatabase"))
        items.add(uButton(ItemId.IMPORT_DB, getString(R.string.ImportDatabaseButton), R.drawable.msg_archive, linkAlias = "importDatabase"))
        items.add(UItem.asShadow())
        items.add(uButton(ItemId.CLEAR, getString(R.string.Clear), R.drawable.msg_clear, linkAlias = "clearDatabase", red = true))
    }

    private fun getMaxSizeOptionsLabels(): Array<String> = getOptions().map(::getMaxSizeLabel).toTypedArray()

    private fun getMaxSizeLabel(size: Int): String = when (size) {
        Int.MAX_VALUE -> "∞"
        else -> "$size GB"
    }

    private fun getMaxSizeDescription(): String {
        val noLimit = saveMediaMaxCacheSize == Int.MAX_VALUE
        val policy = getString(if (noLimit) R.string.AttachmentsFolderNoLimitDescription else R.string.AttachmentsFolderMaxSizeDescription)
        if (attachmentsSize < 0) {
            return policy
        }
        val used = AndroidUtilities.formatFileSize(attachmentsSize)
        val usage = if (noLimit) {
            LocaleController.formatString(R.string.AttachmentsFolderUsageNoLimit, used)
        } else {
            LocaleController.formatString(R.string.AttachmentsFolderUsage, used, getMaxSizeLabel(saveMediaMaxCacheSize))
        }
        return "$usage $policy"
    }

    private fun getMaxSizeOptionsValues(): IntArray = getOptions().toIntArray()

    private fun getInitialMaxSizeIndex(): Int {
        val options = getOptions()
        val idx = options.indexOf(saveMediaMaxCacheSize)
        return if (idx < 0) options.size - 1 else idx
    }

    private fun getOptions(): ArrayList<Int> {
        val totalSizeInGb = (totalDeviceSize / 1024L / 1024L).toInt() / 1000.0f
        return arrayListOf(1, 2).apply {
            if (totalSizeInGb > 5) add(5)
            if (totalSizeInGb > 16) add(16)
            add(Int.MAX_VALUE)
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > ItemId.entries.size) return
        val clickedItem = ItemId.entries[item.id - 1]
        when (clickedItem) {
            ItemId.SAVE_DELETED -> toggleBooleanSettingAndRefresh(item) { saveDeletedMessages = it }
            ItemId.SAVE_HISTORY -> toggleBooleanSettingAndRefresh(item) { saveMessagesHistory = it }
            ItemId.SAVE_EXCLUSIONS -> presentFragment(SaveExclusionsPreferencesActivity())
            ItemId.SAVE_READ_DATE -> toggleBooleanSettingAndRefresh(item) { saveReadDate = it }
            ItemId.SAVE_LOCAL_ONLINE -> toggleBooleanSettingAndRefresh(item) { saveLocalOnline = it }
            ItemId.SAVE_MEDIA -> {
                val checkCell = view as TextCheckCell
                if (LocaleController.isRTL && x <= dp(76f) || !LocaleController.isRTL && x >= view.measuredWidth - dp(76f)) {
                    saveMedia = !saveMedia
                    checkCell.isChecked = saveMedia
                } else if (saveMedia) {
                    showMediaSavingBottomSheet()
                }
            }
            ItemId.SAVE_PATH -> {
                if (!StorageUtils.ensureHasPermissions(parentActivity)) return
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                i.addCategory(Intent.CATEGORY_DEFAULT)
                startActivityForResult(Intent.createChooser(i, "Choose directory"), DIALOG_PICKER)
            }
            ItemId.EXPORT_DB, ItemId.IMPORT_DB ->
                DatabaseImportExportBottomSheet(this, clickedItem == ItemId.EXPORT_DB).show()
            ItemId.CLEAR -> showClearDialog()
            else -> {}
        }
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (requestCode == DIALOG_PICKER && resultCode == Activity.RESULT_OK) {
            val path = try {
                val uri = data!!.data!!
                val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
                AndroidPickerUtils.getPath(parentActivity, docUri)
            } catch (e: Exception) {
                return
            } ?: return
            savePathValue = path
            AyuInfra.initializeAttachmentsFolder()
            calculateAttachmentsSize()
            listView.adapter.update(true)
        }
    }

    private fun showMediaSavingBottomSheet() {
        val activity = parentActivity ?: return
        hideAttachmentHint()
        val builder = BottomSheet.Builder(activity)
        builder.setApplyTopPadding(false)
        builder.setApplyBottomPadding(false)
        val linearLayout = LinearLayout(activity)
        linearLayout.orientation = LinearLayout.VERTICAL
        builder.setCustomView(linearLayout)

        val headerCell = HeaderCell(activity, Theme.key_dialogTextBlue2, 21, 15, false)
        headerCell.setText(getString(R.string.MessageSavingSaveMedia).uppercase(Locale.getDefault()))
        linearLayout.addView(headerCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))

        val checkBoxCells = Array(5) { a ->
            val checkBoxCell = TextCheckBoxCell(activity, true, false)
            when (a) {
                0 -> checkBoxCell.setTextAndCheck(getString(R.string.MessageSavingSaveMediaInPrivateChats), saveMediaInPrivateChats, true)
                1 -> checkBoxCell.setTextAndCheck(getString(R.string.MessageSavingSaveMediaInPublicChannels), saveMediaInPublicChannels, true)
                2 -> checkBoxCell.setTextAndCheck(getString(R.string.MessageSavingSaveMediaInPrivateChannels), saveMediaInPrivateChannels, true)
                3 -> checkBoxCell.setTextAndCheck(getString(R.string.MessageSavingSaveMediaInPublicGroups), saveMediaInPublicGroups, true)
                else -> checkBoxCell.setTextAndCheck(getString(R.string.MessageSavingSaveMediaInPrivateGroups), saveMediaInPrivateGroups, false)
            }
            checkBoxCell.setBackgroundDrawable(Theme.getSelectorDrawable(false))
            checkBoxCell.setOnClickListener { v ->
                if (v.isEnabled) checkBoxCell.isChecked = !checkBoxCell.isChecked
            }
            linearLayout.addView(checkBoxCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 50f))
            checkBoxCell
        }

        if (dividerStyle == DividerStyle.LINE) {
            val divider = View(activity)
            divider.setBackgroundColor(Theme.getColor(Theme.key_divider))
            linearLayout.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        }

        val limiterCells = Array(2) { a ->
            val limiterCell = MaxFileSizeCell(activity)
            if (a == 0) {
                limiterCell.setText(getString(R.string.MaximumMediaSizeCellular))
                limiterCell.setSize(saveMediaOnCellularDataLimit)
            } else {
                limiterCell.setText(getString(R.string.MaximumMediaSizeWiFi))
                limiterCell.setSize(saveMediaOnWiFiLimit)
            }
            linearLayout.addView(limiterCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 50f))
            limiterCell
        }

        val buttonsLayout = FrameLayout(activity)
        buttonsLayout.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        linearLayout.addView(buttonsLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52))

        var textView = TextView(activity)
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlue2))
        textView.gravity = Gravity.CENTER
        textView.typeface = AndroidUtilities.getTypeface("fonts/rmedium.ttf")
        textView.text = getString(R.string.Cancel).uppercase(Locale.getDefault())
        textView.setPadding(dp(10f), 0, dp(10f), 0)
        buttonsLayout.addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36, Gravity.TOP or Gravity.LEFT))
        textView.setOnClickListener { builder.dismissRunnable.run() }

        textView = TextView(activity)
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlue2))
        textView.gravity = Gravity.CENTER
        textView.typeface = AndroidUtilities.getTypeface("fonts/rmedium.ttf")
        textView.text = getString(R.string.Save).uppercase(Locale.getDefault())
        textView.setPadding(dp(10f), 0, dp(10f), 0)
        buttonsLayout.addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36, Gravity.TOP or Gravity.RIGHT))
        textView.setOnClickListener {
            saveMediaInPrivateChats = checkBoxCells[0].isChecked
            saveMediaInPublicChannels = checkBoxCells[1].isChecked
            saveMediaInPrivateChannels = checkBoxCells[2].isChecked
            saveMediaInPublicGroups = checkBoxCells[3].isChecked
            saveMediaInPrivateGroups = checkBoxCells[4].isChecked
            saveMediaOnCellularDataLimit = limiterCells[0].size
            saveMediaOnWiFiLimit = limiterCells[1].size
            builder.dismissRunnable.run()
        }
        showDialog(builder.create())
    }

    private fun showClearDialog() {
        ClearBottomSheet(this, maxOf(0L, attachmentsSize), ::calculateAttachmentsSize).show()
    }

    override fun getTitle(): String = getString(R.string.CategorySpy)
}
