package android.os

import java.io.File
import java.io.FileDescriptor
import java.io.RandomAccessFile

class ParcelFileDescriptor(file: File, mode: String) : java.io.Closeable {
    private val raf = RandomAccessFile(file, if (mode.contains('w')) "rw" else "r")
    val fileDescriptor: FileDescriptor get() = raf.fd
    val statSize: Long get() = raf.length()
    override fun close() = raf.close()
}

object Build {
    @JvmField val MANUFACTURER: String = "PC"
    @JvmField val MODEL: String = System.getProperty("os.name") ?: "Windows"
    @JvmField val SUPPORTED_ABIS: Array<String> = arrayOf(System.getProperty("os.arch") ?: "x64")
    object VERSION { @JvmField val SDK_INT = 35; @JvmField val RELEASE: String = System.getProperty("os.version") ?: "" }
    object VERSION_CODES { const val TIRAMISU = 33; const val S = 31; const val O = 26; const val Q = 29; const val R = 30 }
}
