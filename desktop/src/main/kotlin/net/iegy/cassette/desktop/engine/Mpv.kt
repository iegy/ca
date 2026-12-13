package net.iegy.cassette.desktop.engine

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.PointerByReference

/** Minimal libmpv binding (client API + software render API). Strings are UTF-8. */
@Suppress("FunctionName")
interface MpvLib : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(h: Pointer): Int
    fun mpv_set_option_string(h: Pointer, name: String, value: String): Int
    fun mpv_set_property_string(h: Pointer, name: String, value: String): Int
    fun mpv_get_property_string(h: Pointer, name: String): Pointer?
    fun mpv_command(h: Pointer, args: Array<String?>): Int
    fun mpv_command_async(h: Pointer, userdata: Long, args: Array<String?>): Int
    fun mpv_wait_event(h: Pointer, timeout: Double): Pointer
    fun mpv_wakeup(h: Pointer)
    fun mpv_terminate_destroy(h: Pointer)
    fun mpv_free(p: Pointer)
    fun mpv_error_string(code: Int): String

    fun mpv_render_context_create(res: PointerByReference, h: Pointer, params: RenderParam): Int
    fun mpv_render_context_set_update_callback(ctx: Pointer, cb: UpdateCb?, data: Pointer?)
    fun mpv_render_context_update(ctx: Pointer): Long
    fun mpv_render_context_render(ctx: Pointer, params: RenderParam): Int
    fun mpv_render_context_free(ctx: Pointer)

    fun interface UpdateCb : Callback { fun invoke(data: Pointer?) }

    @Structure.FieldOrder("type", "data")
    open class RenderParam : Structure() {
        @JvmField var type: Int = 0
        @JvmField var data: Pointer? = null
    }

    companion object {
        const val EVENT_SHUTDOWN = 1
        const val EVENT_START_FILE = 6
        const val EVENT_END_FILE = 7
        const val EVENT_FILE_LOADED = 8
        const val EVENT_VIDEO_RECONFIG = 17
        const val EVENT_PLAYBACK_RESTART = 21
        const val PARAM_API_TYPE = 1
        const val PARAM_SW_SIZE = 17
        const val PARAM_SW_FORMAT = 18
        const val PARAM_SW_STRIDE = 19
        const val PARAM_SW_POINTER = 20

        @Volatile var loadError: String? = null
        val lib: MpvLib? by lazy {
            runCatching {
                // No Vulkan driver on this PC: use the loader shipped next to libmpv.
                val sys = System.getenv("SystemRoot")?.let { java.io.File(it, "System32/vulkan-1.dll") }
                val own = Natives.mpvDir?.let { java.io.File(it, "vulkan-1.dll") }
                if (own != null && own.exists() && sys != null && !sys.exists()) runCatching { com.sun.jna.NativeLibrary.getInstance(own.absolutePath) }
                    .onFailure { System.err.println("vulkan loader: $it") }
                Native.load(Natives.mpvLibName(), MpvLib::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
            }.onFailure { System.err.println("libmpv not available: $it"); loadError = it.message }.getOrNull()
        }
    }
}

/** One mpv instance. Thin, synchronous helpers around the client API. */
class Mpv(options: Map<String, String> = emptyMap()) {
    private val lib = MpvLib.lib ?: error("Mo1 could not load: " + (MpvLib.loadError ?: "libmpv missing"))
    val h: Pointer = lib.mpv_create() ?: error("mpv_create failed")
    @Volatile var alive = true; private set

    init {
        val base = linkedMapOf(
            "terminal" to "no", "msg-level" to "all=no", "idle" to "yes", "keep-open" to "yes",
            "input-default-bindings" to "no", "input-vo-keyboard" to "no", "osc" to "no",
            "hwdec" to "auto-copy", "sub-auto" to "no", "audio-fallback-to-null" to "yes", "audio-file-auto" to "no", "ytdl" to "no",
            "screenshot-directory" to System.getProperty("java.io.tmpdir"),
        )
        base.putAll(options)
        base.forEach { (k, v) -> lib.mpv_set_option_string(h, k, v) }
        check(lib.mpv_initialize(h) >= 0) { "mpv_initialize failed" }
    }

    fun command(vararg args: String): Int = if (!alive) -1 else lib.mpv_command(h, arrayOf(*args, null))
    fun commandAsync(vararg args: String) { if (alive) lib.mpv_command_async(h, 0, arrayOf(*args, null)) }
    fun set(name: String, value: String) { if (alive) lib.mpv_set_property_string(h, name, value) }
    fun get(name: String): String? {
        if (!alive) return null
        val p = lib.mpv_get_property_string(h, name) ?: return null
        return try { p.getString(0, "UTF-8") } finally { lib.mpv_free(p) }
    }
    fun double(name: String): Double? = get(name)?.toDoubleOrNull()
    fun flag(name: String): Boolean = get(name) == "yes"

    /** Returns the event id (0 = none within the timeout). */
    fun waitEvent(timeout: Double): Int = waitEventFull(timeout).first

    /** Event id plus, for END_FILE, (reason, error code). Reason 4 = the file failed to play. */
    fun waitEventFull(timeout: Double): Triple<Int, Int, Int> {
        if (!alive) return Triple(MpvLib.EVENT_SHUTDOWN, 0, 0)
        val e = lib.mpv_wait_event(h, timeout)
        val id = e.getInt(0)
        if (id == MpvLib.EVENT_END_FILE) {
            val d = e.getPointer(16) ?: return Triple(id, 0, 0)
            return Triple(id, d.getInt(0), d.getInt(4))
        }
        return Triple(id, 0, 0)
    }

    fun errorText(code: Int): String = runCatching { lib.mpv_error_string(code) }.getOrDefault("error $code")

    fun wakeup() { if (alive) lib.mpv_wakeup(h) }

    fun destroy() {
        if (!alive) return
        alive = false
        runCatching { lib.mpv_terminate_destroy(h) }
    }

    /** Software render context: mpv scales, converts and draws subtitles into our buffer. */
    inner class SwRender {
        private val ctx: Pointer
        private val apiType = Memory(3).apply { setString(0, "sw", "US-ASCII") }
        @Volatile var onUpdate: (() -> Unit)? = null
        private val cb = MpvLib.UpdateCb { onUpdate?.invoke() }

        init {
            val params = MpvLib.RenderParam().toArray(2) as Array<MpvLib.RenderParam>
            params[0].type = MpvLib.PARAM_API_TYPE; params[0].data = apiType
            params[1].type = 0; params[1].data = null
            params.forEach { it.write() }
            val ref = PointerByReference()
            check(lib.mpv_render_context_create(ref, h, params[0]) >= 0) { "mpv software renderer unavailable" }
            ctx = ref.value
            lib.mpv_render_context_set_update_callback(ctx, cb, null)
        }

        /** True when a new frame should be drawn. */
        fun needsFrame(): Boolean = (lib.mpv_render_context_update(ctx) and 1L) != 0L

        private val size = Memory(8); private val fmt = Memory(5).apply { setString(0, "bgr0", "US-ASCII") }
        private val stride = Memory(Native.SIZE_T_SIZE.toLong())

        fun render(w: Int, h: Int, buf: Pointer) {
            size.setInt(0, w); size.setInt(4, h)
            if (Native.SIZE_T_SIZE == 8) stride.setLong(0, w * 4L) else stride.setInt(0, w * 4)
            val params = MpvLib.RenderParam().toArray(5) as Array<MpvLib.RenderParam>
            params[0].type = MpvLib.PARAM_SW_SIZE; params[0].data = size
            params[1].type = MpvLib.PARAM_SW_FORMAT; params[1].data = fmt
            params[2].type = MpvLib.PARAM_SW_STRIDE; params[2].data = stride
            params[3].type = MpvLib.PARAM_SW_POINTER; params[3].data = buf
            params[4].type = 0; params[4].data = null
            params.forEach { it.write() }
            lib.mpv_render_context_render(ctx, params[0])
        }

        fun free() {
            onUpdate = null
            runCatching { lib.mpv_render_context_set_update_callback(ctx, null, null) }
            runCatching { lib.mpv_render_context_free(ctx) }
        }
    }
}
