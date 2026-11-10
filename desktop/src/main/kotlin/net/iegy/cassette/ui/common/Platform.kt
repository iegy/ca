package net.iegy.cassette.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.sun.jna.Native
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import net.iegy.cassette.R
import androidx.compose.ui.res.stringResource

object Platform {
    const val desktop = true

    private interface Kernel32Pkg : StdCallLibrary {
        fun GetCurrentPackageFullName(length: IntByReference, name: CharArray?): Int
    }

    /** True when running as the Microsoft Store (MSIX) package: the Store updates it, not Cassette. */
    val store: Boolean by lazy {
        System.getProperty("os.name").orEmpty().startsWith("Windows") && runCatching {
            val k = Native.load("kernel32", Kernel32Pkg::class.java)
            // APPMODEL_ERROR_NO_PACKAGE (15700) when not packaged; ERROR_INSUFFICIENT_BUFFER (122) when packaged
            k.GetCurrentPackageFullName(IntByReference(0), null) == 122
        }.getOrDefault(false)
    }
}

const val ANDROID_PAGE = "https://iegy.net/mp/"

/** «Cassette on your phone»: a QR code for the Android version and a link to its page. */
@Composable
fun OtherPlatformCard() {
    val matrix = remember {
        runCatching { QRCodeWriter().encode(ANDROID_PAGE, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)) }.getOrNull()
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).background(P.surface, RoundedCornerShape(16.dp)).border(1.dp, P.line, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (matrix != null) {
            Box(Modifier.size(128.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val n = matrix.width; val c = size.width / n
                    for (y in 0 until n) for (x in 0 until n) if (matrix.get(x, y))
                        drawRect(Color.Black, Offset(x * c, y * c), Size(c + 0.5f, c + 0.5f))
                }
            }
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(stringResource(R.string.android_title), color = P.text, fontFamily = RetroFonts.ui, fontSize = 17.sp)
            Text(stringResource(R.string.android_body), color = P.muted, fontFamily = RetroFonts.ui, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.android_open), color = P.accent, fontFamily = RetroFonts.ui, fontSize = 15.sp,
                modifier = Modifier.clickable { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(ANDROID_PAGE)) } }.padding(vertical = 4.dp))
        }
    }
}

