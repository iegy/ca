package android.database

interface Cursor : java.io.Closeable {
    fun moveToFirst(): Boolean
    fun moveToNext(): Boolean
    fun getString(i: Int): String?
    fun getLong(i: Int): Long
    fun getColumnIndex(name: String): Int
}
