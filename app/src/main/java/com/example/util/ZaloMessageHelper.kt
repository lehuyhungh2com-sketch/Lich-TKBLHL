package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent

enum class ZaloSendOutcome {
    OPENED_ZALO,
    OPENED_SHARE_CHOOSER,
    FAILED
}

object ZaloMessageHelper {

    private const val ZALO_PACKAGE = "com.zing.zalo"

    fun sendTextToZaloOrShare(
        context: Context,
        message: String,
        chooserTitle: String = "Gửi tin nhắn đổi tiết"
    ): ZaloSendOutcome {
        val text = message.trim()
        if (text.isEmpty()) return ZaloSendOutcome.FAILED

        // Always place text on clipboard as backup in case user prefers pasting inside an open Zalo thread
        copyToClipboard(context, "Tin nhắn đổi tiết", text)

        val directZaloIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage(ZALO_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val canLaunchZaloDirect = runCatching {
            directZaloIntent.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)

        if (canLaunchZaloDirect) {
            val launched = runCatching {
                context.startActivity(directZaloIntent)
                true
            }.getOrDefault(false)
            if (launched) return ZaloSendOutcome.OPENED_ZALO
        }

        val genericIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(genericIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(chooser); true }.getOrDefault(false)) {
            ZaloSendOutcome.OPENED_SHARE_CHOOSER
        } else {
            ZaloSendOutcome.FAILED
        }
    }

    fun copyToClipboard(
        context: Context,
        label: String,
        text: String
    ): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        }.getOrDefault(false)
    }
}
