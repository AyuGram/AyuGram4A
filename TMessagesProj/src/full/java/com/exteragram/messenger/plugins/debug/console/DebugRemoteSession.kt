/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/
package com.exteragram.messenger.plugins.debug.console

import android.content.Context
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.widget.LinearLayout
import org.telegram.messenger.AccountInstance
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildConfig
import org.telegram.messenger.BuildVars
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.NotificationsController
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.CheckBoxCell
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.LayoutHelper
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object DebugRemoteSession : NotificationCenter.NotificationCenterDelegate {
    private const val DURATION_MS = 30 * 60 * 1000L
    private const val CLOCK_SKEW_MS = 10 * 60 * 1000L
    private const val MAX_TEXT = 3800
    private const val MAX_REJECTIONS = 5
    private val HOOK_ID = Regex("\"id\": \"(h\\d+)\"")
    private val SIGNATURE = Regex("^#(\\d{1,16}) ([0-9a-f]{32})$")

    private var account = -1
    private var botId = 0L
    private var trustOwn = false
    private var muted = false
    private var rejections = 0
    private val hooks = LinkedHashSet<String>()
    private val handled = LinkedHashSet<Int>()
    private val expire = Runnable { stop(true) }

    var until = 0L
        private set

    val isActive: Boolean
        get() = botId != 0L

    val savedBot: String
        get() = preferences().getString("bot", "").orEmpty()

    val savedTrustOwn: Boolean
        get() = preferences().getBoolean("trust_own", false)

    fun pairingKey(): String {
        return "${UserConfig.getInstance(UserConfig.selectedAccount).clientUserId}:${key().toHex()}"
    }

    fun untilText(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(until))

    fun showDialog(context: Context, result: (Boolean, String) -> Unit) {
        val layout = LinearLayout(context)
        layout.orientation = LinearLayout.VERTICAL
        val field = EditTextBoldCursor(context)
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
        field.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        field.hint = getString(R.string.DebugRemoteBotHint)
        field.setLineColors(
            Theme.getColor(Theme.key_windowBackgroundWhiteInputField),
            Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated),
            Theme.getColor(Theme.key_text_RedRegular),
        )
        field.setCursorColor(Theme.getColor(Theme.key_dialogTextBlack))
        field.setCursorSize(dp(20f))
        field.setCursorWidth(1.5f)
        field.setSingleLine(true)
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        field.setText(savedBot)
        layout.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 24f, 4f, 24f, 0f))
        var trusted = savedTrustOwn
        val trust = CheckBoxCell(context, 1, null)
        trust.background = Theme.getSelectorDrawable(false)
        trust.setMultiline(true)
        trust.setText(getString(R.string.DebugRemoteTrustOwn), "", trusted, false)
        trust.setOnClickListener {
            trusted = !trusted
            trust.setChecked(trusted, true)
        }
        layout.addView(trust, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8f, 8f, 8f, 0f))

        AlertDialog.Builder(context)
            .setTitle(getString(R.string.DebugRemoteStart))
            .setMessage(getString(R.string.DebugRemoteInfo))
            .setView(layout)
            .setPositiveButton(getString(R.string.Start)) { _, _ ->
                start(field.text?.toString().orEmpty(), trusted) { error ->
                    result(error != null, error ?: LocaleController.formatString(R.string.DebugRemoteOpened, untilText()))
                }
            }
            .setNegativeButton(getString(R.string.Cancel), null)
            .show()
    }

    fun start(username: String, trust: Boolean, done: (String?) -> Unit) {
        if (!BuildConfig.DEBUG_VERSION) {
            return
        }
        val name = username.trim().removePrefix("@")
        if (name.isEmpty()) {
            done(getString(R.string.DebugRemoteNoBot))
            return
        }
        val selected = UserConfig.selectedAccount
        MessagesController.getInstance(selected).userNameResolver.resolve(name) { id ->
            val user = id?.let { MessagesController.getInstance(selected).getUser(it) }
            if (user == null || !user.bot) {
                done(getString(R.string.DebugRemoteNoBot))
                return@resolve
            }
            stop(false)
            preferences().edit().putString("bot", name).putBoolean("trust_own", trust).apply()
            key()
            account = selected
            botId = user.id
            trustOwn = trust
            until = System.currentTimeMillis() + DURATION_MS
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.didReceiveNewMessages)
            AndroidUtilities.runOnUIThread(expire, DURATION_MS)
            muted = !MessagesController.getInstance(account).isDialogMuted(botId, 0)
            if (muted) {
                NotificationsController.getInstance(account).muteUntil(botId, 0, (DURATION_MS / 1000).toInt())
            }
            sendText(
                "Remote debug session is open until ${untilText()} · ${Build.MODEL} · " +
                    "AyuGram ${BuildVars.BUILD_VERSION_STRING} (${BuildVars.BUILD_VERSION})",
                0,
                null,
            )
            DebugConsoleController.onRemoteChanged()
            done(null)
        }
    }

    fun stop(notice: Boolean) {
        if (!isActive) {
            return
        }
        AndroidUtilities.cancelRunOnUIThread(expire)
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.didReceiveNewMessages)
        if (notice) {
            sendText("Remote debug session is closed", 0, null)
        }
        if (muted) {
            muted = false
            NotificationsController.getInstance(account).muteDialog(botId, 0, false)
        }
        botId = 0L
        until = 0L
        handled.clear()
        rejections = 0
        for (hook in hooks) {
            DebugConsole.run("unhook $hook") {}
        }
        hooks.clear()
        DebugConsoleController.onRemoteChanged()
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        if (id != NotificationCenter.didReceiveNewMessages || account != this.account || !isActive) {
            return
        }
        if (args[0] != botId || args.getOrNull(2) == true) {
            return
        }
        val messages = args[1] as? ArrayList<*> ?: return
        for (message in messages) {
            if (message is MessageObject) {
                handle(message)
            }
        }
    }

    private fun handle(message: MessageObject) {
        val owner = message.messageOwner ?: return
        if (owner.id <= 0 || message.isSending || owner.reply_to != null || !handled.add(owner.id)) {
            return
        }
        if (handled.size > 64) {
            handled.remove(handled.first())
        }
        if (!message.isOut && message.fromChatId != botId) {
            return
        }
        val text = owner.message?.trim().orEmpty()
        if (text.isEmpty()) {
            return
        }
        if (System.currentTimeMillis() > until) {
            stop(true)
            return
        }
        if (!message.isOut) {
            MessagesController.getInstance(account).markDialogAsRead(botId, owner.id, owner.id, owner.date, false, 0, 1, true, 0)
        }

        val lastLine = text.substringAfterLast('\n')
        val signature = SIGNATURE.matchEntire(lastLine)
        val command = if (signature != null) {
            val body = text.substring(0, text.length - lastLine.length).trim()
            val counter = signature.groupValues[1].toLong()
            val rejection = verify(body, counter, signature.groupValues[2])
            if (rejection != null) {
                reject(message, rejection)
                return
            }
            body
        } else if (message.isOut && trustOwn) {
            text
        } else {
            reject(message, "the command is not signed")
            return
        }
        if (command.isEmpty()) {
            return
        }

        val session = until
        val entry = DebugConsoleController.add(command, true)
        DebugConsole.run(command) { result ->
            DebugConsoleController.finish(entry, result)
            if (result.code == 0 && (command.startsWith("hook ") || command.startsWith("watch "))) {
                HOOK_ID.findAll(result.output).forEach { hooks.add(it.groupValues[1]) }
            }
            if (isActive && until == session) {
                reply(message, result)
            }
        }
    }

    private fun reject(message: MessageObject, reason: String) {
        if (message.isOut || rejections++ < MAX_REJECTIONS) {
            sendText("✗ rejected: $reason", 0, message)
        }
    }

    private fun verify(body: String, counter: Long, signature: String): String? {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key(), "HmacSHA256"))
        val expected = mac.doFinal("$counter\n$body".toByteArray(Charsets.UTF_8)).toHex().substring(0, 32)
        if (!MessageDigest.isEqual(expected.toByteArray(), signature.toByteArray())) {
            return "bad signature"
        }
        val now = System.currentTimeMillis()
        if (counter <= preferences().getLong("counter", 0L) || kotlin.math.abs(now - counter) > CLOCK_SKEW_MS) {
            return "the command is stale"
        }
        preferences().edit().putLong("counter", counter).apply()
        return null
    }

    private fun reply(message: MessageObject, result: DebugConsole.Result) {
        val header = if (result.code != 0) "✗ exit ${result.code}\n" else ""
        val footer = if (result.files.isNotEmpty()) "\n+${result.files.size} files" else ""
        val body = result.output.trimEnd().ifEmpty { "ok" }
        if (body.length <= MAX_TEXT) {
            sendText(header + body + footer, header.length, message, body.length)
        } else {
            try {
                val file = File(DebugConsole.directory(), "output-${message.id}.txt")
                file.writeText(body)
                sendFile(file.absolutePath, "text/plain", header + "output.txt" + footer, message)
            } catch (e: Throwable) {
                FileLog.e(e)
                sendText("✗ exit 1\nthe output could not be saved: ${e.message}", 0, message)
            }
        }
        for (path in result.files) {
            sendFile(path, "image/png", null, message)
        }
    }

    private fun sendText(text: String, codeStart: Int, replyTo: MessageObject?, codeLength: Int = 0) {
        val entities = ArrayList<TLRPC.MessageEntity>()
        if (codeLength > 0) {
            entities.add(TLRPC.TL_messageEntityPre().apply {
                offset = codeStart
                length = codeLength
                language = ""
            })
        }
        SendMessagesHelper.getInstance(account).sendMessage(
            SendMessagesHelper.SendMessageParams.of(text, botId, replyTo, null, null, false, entities, null, null, true, 0, 0, null, false)
        )
    }

    private fun sendFile(path: String, mime: String, caption: String?, replyTo: MessageObject) {
        SendMessagesHelper.prepareSendingDocument(
            AccountInstance.getInstance(account), path, path, null, caption, mime, botId,
            replyTo, null, null, null, null, true, 0, null, null, false,
        )
    }

    private fun key(): ByteArray {
        val stored = preferences().getString("key", null)
        if (stored != null && stored.length == 64) {
            return ByteArray(32) { stored.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        preferences().edit().putString("key", fresh.toHex()).apply()
        return fresh
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun preferences() = ApplicationLoader.applicationContext.getSharedPreferences("debug_remote", Context.MODE_PRIVATE)
}
