@file:JvmName("DesktopGraphicsShim")
package androidx.compose.ui.graphics

/** On Windows previews and art are already ImageBitmaps. */
fun ImageBitmap.asImageBitmap(): ImageBitmap = this
