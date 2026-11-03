package net.iegy.cassette.cast

import java.io.BufferedInputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Small HTTP server with Range support so a TV can stream a file from this PC. Unguessable links, LAN only. */
object LocalServer {
    private var server: ServerSocket? = null
    private val files = ConcurrentHashMap<String, Pair<File, String>>()
    private val pool = Executors.newFixedThreadPool(6) { r -> Thread(r, "cast-http").apply { isDaemon = true } }
    private val rnd = SecureRandom()

    fun lanIp(): InetAddress? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
    }.getOrNull()

    @Synchronized
    fun publish(f: File, mime: String): String? {
        val ip = lanIp() ?: return null
        val s = server ?: ServerSocket(0, 16, ip).also { server = it; Thread({ loop(it) }, "cast-accept").apply { isDaemon = true }.start() }
        val token = ByteArray(16).also(rnd::nextBytes).joinToString("") { "%02x".format(it) }
        files.clear() // only the current item is reachable
        files[token] = f to mime
        return "http://${ip.hostAddress}:${s.localPort}/$token"
    }

    private fun loop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val sock = runCatching { ss.accept() }.getOrNull() ?: break
            pool.execute { runCatching { sock.soTimeout = 15000; handle(sock) }; runCatching { sock.close() } }
        }
    }

    private fun handle(sock: Socket) {
        val input = BufferedInputStream(sock.getInputStream())
        fun line(): String? {
            val sb = StringBuilder()
            while (sb.length < 4096) {
                val c = input.read(); if (c < 0) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) return sb.toString().trimEnd('\r'); sb.append(c.toChar())
            }
            return null
        }
        val request = line() ?: return
        var range: String? = null
        repeat(64) { val l = line() ?: return@repeat; if (l.isEmpty()) return@repeat; if (l.lowercase().startsWith("range:")) range = l.substringAfter(':').trim() }
        val parts = request.split(' ')
        val method = parts.getOrNull(0) ?: "GET"
        val token = parts.getOrNull(1)?.trim('/')?.substringBefore('?') ?: ""
        val out = sock.getOutputStream()
        val (f, mime) = files[token] ?: run { write(out, "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n"); return }
        RandomAccessFile(f, "r").use { raf ->
            val total = raf.length()
            var start = 0L; var end = total - 1
            val partial = range?.startsWith("bytes=") == true
            if (partial) {
                val r = range!!.removePrefix("bytes=").substringBefore(',').split('-')
                val a = r[0].trim().toLongOrNull(); val b = r.getOrNull(1)?.trim()?.toLongOrNull()
                if (a == null && b != null) { start = (total - b).coerceAtLeast(0) } else { start = a ?: 0; end = b ?: (total - 1) }
                end = end.coerceAtMost(total - 1)
            }
            if (start > end || start >= total) { write(out, "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\n\r\n"); return }
            val len = end - start + 1
            val head = StringBuilder(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                .append("Content-Type: ").append(mime.filter { it.isLetterOrDigit() || it in "/+.-" }).append("\r\n")
                .append("Accept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nContent-Length: $len\r\n")
            if (partial) head.append("Content-Range: bytes $start-$end/$total\r\n")
            head.append("Connection: close\r\n\r\n")
            write(out, head.toString())
            if (method == "HEAD") return
            raf.seek(start)
            val buf = ByteArray(64 * 1024); var left = len
            while (left > 0) {
                val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n <= 0) break
                out.write(buf, 0, n); left -= n
            }
            out.flush()
        }
    }

    private fun write(o: OutputStream, s: String) { o.write(s.toByteArray()); o.flush() }
}
