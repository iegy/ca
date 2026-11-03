package net.iegy.cassette.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import net.iegy.cassette.video.Picture
import net.iegy.cassette.video.VideoPlayerActivity
import net.iegy.cassette.video.VideoQueue

/** Right-click menu on the video, VLC / MPC style. Sub-lists open in place (◂ goes back). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun VideoContextMenu(v: VideoPlayerActivity, content: @Composable BoxScope.() -> Unit) {
    var at by remember { mutableStateOf<Offset?>(null) }
    var page by remember { mutableStateOf("main") }
    val lang by Strings.lang.collectAsState()
    fun t(ar: String, en: String) = if (lang == "ar") ar else en
    Box(Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e ->
        if (e.buttons.isSecondaryPressed) { at = e.changes.first().position; page = "main"; e.changes.forEach { it.consume() } }
    }) {
        content()
        val pos = at
        if (pos != null) {
            val dens = LocalDensity.current
            Box(Modifier.offset { IntOffset(pos.x.toInt(), pos.y.toInt()) }.size(1.dp)) {
                DropdownMenu(true, { at = null }) {
                    fun item(label: String, close: Boolean = true, action: () -> Unit) =
                        @Composable {
                            val parts = label.split('\t')
                            DropdownMenuItem(
                                text = { Text(parts[0]) },
                                trailingIcon = parts.getOrNull(1)?.let { k -> { Text(k, color = androidx.compose.ui.graphics.Color.Gray) } },
                                onClick = { action(); if (close) at = null },
                                modifier = Modifier.height(34.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                            )
                        }
                    val e = v.engine
                    when (page) {
                        "audio" -> {
                            item("◂ " + t("رجوع", "Back"), false) { page = "main" }()
                            e?.audioTracks().orEmpty().forEach { tr -> item((if (tr.selected) "✓  " else "     ") + tr.label) { e?.selectAudio(tr.id) }() }
                            item("＋ " + t("مسار صوت من ملف…", "Audio track from file…")) { v.requestSheet = 1 }()
                        }
                        "subs" -> {
                            item("◂ " + t("رجوع", "Back"), false) { page = "main" }()
                            e?.subtitleTracks().orEmpty().forEach { tr -> item((if (tr.selected) "✓  " else "     ") + tr.label) { e?.selectSubtitle(tr.id) }() }
                            item("＋ " + t("ملف ترجمة / أونلاين…", "Subtitle file / online…")) { v.requestSheet = 2 }()
                        }
                        "speed" -> {
                            item("◂ " + t("رجوع", "Back"), false) { page = "main" }()
                            listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f).forEach { s -> item((if (s == v.speed) "✓  " else "     ") + "×$s") { v.setSpeedValue(s) }() }
                        }
                        "scale" -> {
                            item("◂ " + t("رجوع", "Back"), false) { page = "main" }()
                            (e?.scaleModes() ?: emptyList()).forEach { m -> item((if (m == v.scale) "✓  " else "     ") + m.label) { v.setScaleMode(m) }() }
                        }
                        else -> {
                            item(if (v.isPlaying) "❚❚  " + t("إيقاف مؤقت", "Pause") + "\tSpace" else "▶  " + t("تشغيل", "Play") + "\tSpace") { v.togglePlay() }()
                            item("⛶  " + t(if (v.fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة", if (v.fullscreen) "Exit full screen" else "Full screen") + "\tF") { v.toggleFullscreen() }()
                            item("▣  " + t(if (v.inPip) "حجم عادي" else "ميني بلاير فوق الشاشات", if (v.inPip) "Normal size" else "Mini player on top")) { v.enterPip() }()
                            HorizontalDivider()
                            item("♫  " + t("مسارات الصوت", "Audio tracks") + "  ▸", false) { page = "audio" }()
                            item("CC  " + t("الترجمة", "Subtitles") + "  ▸", false) { page = "subs" }()
                            item("×  " + t("السرعة", "Speed") + " (×${v.speed})  ▸", false) { page = "speed" }()
                            item("▭  " + t("العرض", "Aspect") + " (${v.scale.label})  ▸", false) { page = "scale" }()
                            item("⟲  A-B" + "\tL") { v.abRepeat() }()
                            item("★  " + t("علامة هنا", "Bookmark here") + "\tB") { v.addBookmark() }()
                            item("📷  " + t("لقطة شاشة", "Screenshot") + "\tCtrl+S") { v.screenshot() }()
                            item("⟳  " + t("تدوير", "Rotate") + "\tR") { v.rotate() }()
                            if (!Picture.isDefault) item("↺  " + t("ألوان الصورة الأصلية", "Reset picture colours")) { Picture.brightness = 0f; Picture.contrast = 0f; Picture.saturation = 0f; v.applyPicture() }()
                            HorizontalDivider()
                            item("⚙  " + t("المحرك", "Engine") + ": " + net.iegy.cassette.core.engineLabel(e?.name) + " → " + (if (e?.name == "VLC") "Mo1" else "Mo2") + "\tE") { v.switchEngine() }()
                            if (VideoQueue.items.size > 1) {
                                item("⏮  " + t("السابق", "Previous") + "\tP") { v.previous() }()
                                item("⏭  " + t("التالي", "Next") + "\tN") { v.next() }()
                                item("☰  " + t("الحلقات", "Episodes")) { v.requestSheet = 4 }()
                            }
                            item("ⓘ  " + t("معلومات الملف", "File info")) { v.requestSheet = 5 }()
                            item("⋯  " + t("كل الإعدادات", "All settings")) { v.requestSheet = 3 }()
                            v.current?.path?.let { p -> item("📂  " + t("افتح مكان الملف", "Show in folder")) { runCatching { ProcessBuilder("explorer.exe", "/select,", p).start() } }() }
                            item("✕  " + t("إغلاق", "Close") + "\tEsc") { v.finish() }()
                        }
                    }
                    dens.density
                }
            }
        }
    }
}
