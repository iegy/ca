package androidx.activity.result.contract

import android.net.Uri
import net.iegy.cassette.desktop.FilePick

/** Desktop contracts open the Windows file dialogs. */
abstract class ActivityResultContract<I, O> {
    abstract fun launchDesktop(input: I, done: (O) -> Unit)
}

object ActivityResultContracts {
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() {
        override fun launchDesktop(input: Array<String>, done: (Uri?) -> Unit) = FilePick.open(input.toList(), false) { done(it.firstOrNull()) }
    }
    class OpenMultipleDocuments : ActivityResultContract<Array<String>, List<Uri>>() {
        override fun launchDesktop(input: Array<String>, done: (List<Uri>) -> Unit) = FilePick.open(input.toList(), true, done)
    }
    class GetContent : ActivityResultContract<String, Uri?>() {
        override fun launchDesktop(input: String, done: (Uri?) -> Unit) = FilePick.open(listOf(input), false) { done(it.firstOrNull()) }
    }
    class CreateDocument(private val mime: String = "*/*") : ActivityResultContract<String, Uri?>() {
        override fun launchDesktop(input: String, done: (Uri?) -> Unit) = FilePick.save(input, done)
    }
    class OpenDocumentTree : ActivityResultContract<Uri?, Uri?>() {
        override fun launchDesktop(input: Uri?, done: (Uri?) -> Unit) = FilePick.folder(done)
    }
}
