package dev.huecoder.md3agent.feature.main

import android.content.Intent
import android.net.Uri
import android.os.Build
import dev.huecoder.md3agent.ui.text.QuoteMarks

data class IncomingShare(val text: String, val files: List<Uri>) {
    companion object {
        fun from(intent: Intent?): IncomingShare? {
            intent ?: return null
            val share = when (intent.action) {
                Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { IncomingShare(quoted(it), emptyList()) }
                Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> IncomingShare(sharedText(intent), streams(intent))
                else -> null
            }
            return share?.takeIf { it.text.isNotBlank() || it.files.isNotEmpty() }
        }

        fun merged(draft: String, incoming: String): String = when {
            draft.isBlank() -> incoming
            incoming.isBlank() -> draft
            else -> draft.trimEnd() + PARAGRAPH + incoming
        }

        private fun sharedText(intent: Intent): String {
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
            val body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            return listOf(subject, body).filter { it.isNotEmpty() }.distinct().joinToString(PARAGRAPH)
        }

        private fun quoted(text: String): String = QuoteMarks.appended("", text)

        private fun streams(intent: Intent): List<Uri> {
            val extras = if (intent.action == Intent.ACTION_SEND_MULTIPLE) streamList(intent) else listOfNotNull(singleStream(intent))
            val clip = intent.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }.orEmpty()
            return (extras + clip).distinct()
        }

        private fun singleStream(intent: Intent): Uri? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }

        private fun streamList(intent: Intent): List<Uri> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }

        private const val PARAGRAPH = "\n\n"
    }
}
