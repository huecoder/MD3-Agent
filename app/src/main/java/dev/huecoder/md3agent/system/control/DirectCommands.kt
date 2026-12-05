package dev.huecoder.md3agent.system.control

import android.content.Context
import dev.huecoder.md3agent.R

/** Runs an explicit "open this" request without involving the model. */
class DirectCommands(private val context: Context, private val phone: PhoneControl) {
    /** The user-facing reply, or null when no app or URL matches so the assistant can help. */
    fun run(target: String): String? {
        val report = phone.openAppDirect(target) ?: return null
        return if (report.failed) {
            context.getString(R.string.direct_open_failed, target)
        } else {
            context.getString(R.string.direct_opened, target)
        }
    }
}
