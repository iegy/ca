package net.iegy.cassette.cast

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Tiny HTTP server with Range support so a Chromecast can stream local files from the phone. */
object LocalServer {
    private var server: ServerSocket? = null
    private val files = ConcurrentHashMap<String, Pair<Uri, String>>()
    private val pool = Executors.newCachedThreadPool()
    private lateinit var appCtx: Context

    fun publish(ctx: Context, uri: Uri, mime: String): String? {
        appCtx = ctx.applicationContext
        val ip = wifiIp() ?: return null
        val s = server ?: ServerSocket(0).also { server = it; pool.execute { loop(it) } }
        val token = UUID.randomUUID().toString().replace("-", "")
        files[token] = uri to mime
        return "http://$ip:${s.localPort}/$token"
    }

    fun wifiIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun loop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val sock = runCatching { ss.accept() }.getOrNull() ?: break
            pool.execute { runCatching { handle(sock) }; runCatching { sock.close() } }
        }
    }

    private fun handle(sock: Socket) {
        val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
        val request = reader.readLine() ?: return
        var range: String? = null
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.lowercase().startsWith("range:")) range = line.substringAfter(':').trim()
        }
        val parts = request.split(' ')
        val method = parts.getOrNull(0) ?: "GET"
        val token = parts.getOrNull(1)?.trim('/')?.substringBefore('?') ?: ""
        val out = sock.getOutputStream()
        val entry = files[token]
        if (entry == null) { write(out, "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n"); return }
        val (uri, mime) = entry
        val afd = appCtx.contentResolver.openAssetFileDescriptor(uri, "r") ?: return
        afd.use { fd ->
            val total = fd.length.takeIf { it > 0 } ?: fd.parcelFileDescriptor.statSize
            var start = 0L
            var end = total - 1
            val partial = range?.startsWith("bytes=") == true
            if (partial) {
                val r = range!!.removePrefix("bytes=").split('-')
                start = r[0].toLongOrNull() ?: 0
                end = r.getOrNull(1)?.toLongOrNull() ?: (total - 1)
            }
            val len = (end - start + 1).coerceAtLeast(0)
            val head = StringBuilder()
                .append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                .append("Content-Type: $mime\r\n")
                .append("Accept-Ranges: bytes\r\n")
                .append("Access-Control-Allow-Origin: *\r\n")
                .append("Content-Length: $len\r\n")
            if (partial) head.append("Content-Range: bytes $start-$end/$total\r\n")
            head.append("Connection: close\r\n\r\n")
            write(out, head.toString())
            if (method == "HEAD") return
            fd.createInputStream().use { input ->
                var skip = start
                while (skip > 0) { val s = input.skip(skip); if (s <= 0) break; skip -= s }
                val buf = ByteArray(64 * 1024)
                var left = len
                while (left > 0) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    left -= n
                }
                out.flush()
            }
        }
    }

    private fun write(o: OutputStream, s: String) { o.write(s.toByteArray()); o.flush() }
}
