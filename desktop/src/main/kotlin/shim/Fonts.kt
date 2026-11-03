@file:JvmName("DesktopFontRes")
package androidx.compose.ui.text.font

import net.iegy.cassette.R

fun Font(resId: Int, weight: FontWeight = FontWeight.Normal, style: FontStyle = FontStyle.Normal): Font =
    androidx.compose.ui.text.platform.Font("font/${R.fontName(resId)}.ttf", weight, style)
