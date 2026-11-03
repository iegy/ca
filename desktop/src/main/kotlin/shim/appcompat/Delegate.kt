package androidx.appcompat.app

import androidx.core.os.LocaleListCompat
import net.iegy.cassette.desktop.Strings

/** Language switch: Arabic / English / follow Windows. */
object AppCompatDelegate {
    @JvmStatic fun getApplicationLocales(): LocaleListCompat =
        LocaleListCompat.forLanguageTags(Strings.choice().let { if (it == "system") "" else it })
    @JvmStatic fun setApplicationLocales(l: LocaleListCompat) = Strings.choose(l.toLanguageTags().ifEmpty { "system" })
}
