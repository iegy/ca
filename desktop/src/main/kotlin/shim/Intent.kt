package android.content

import android.net.Uri

/** Only what the shared UI uses to open links and mail. */
class Intent(val action: String? = null, val data: Uri? = null) {
    private val extras = HashMap<String, Any?>()
    fun addFlags(f: Int) = this
    fun putExtra(k: String, v: Any?) = apply { extras[k] = v }
    fun getStringExtra(k: String) = extras[k] as? String
    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_SENDTO = "android.intent.action.SENDTO"
        const val ACTION_SEND = "android.intent.action.SEND"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
        const val EXTRA_EMAIL = "android.intent.extra.EMAIL"
    }
}
