package androidx.core.os

class LocaleListCompat private constructor(private val tags: String) {
    fun toLanguageTags() = tags
    fun isEmpty() = tags.isEmpty()
    companion object {
        @JvmStatic fun getEmptyLocaleList() = LocaleListCompat("")
        @JvmStatic fun forLanguageTags(t: String) = LocaleListCompat(t)
    }
}
