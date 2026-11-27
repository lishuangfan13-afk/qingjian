package app.qingjian.inputmethod.core

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import app.qingjian.inputmethod.core.frame.Frame
import app.qingjian.inputmethod.core.strip.StripImage
import java.io.File
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import org.json.JSONObject

/**
 * Rust Engine 的句柄。解随包数据和装配都慢（首次要解几十 MB），放后台线程；
 * 没装好之前 [ready] 为 false，壳把按键原样交给应用。
 */
class Engine(context: Context, private val onReady: () -> Unit) {
    private val app = context.applicationContext
    private var handle = 0L
    private var closed = false
    private val density = context.resources.displayMetrics.density


    /** 候选条的像素中转与位图，只增不减地复用：每次敲键都画一帧，不能每次新开几 MB。 */
    private var stripBuffer: ByteBuffer? = null
    private var stripBitmap: Bitmap? = null

    /** 候选条的主题与字号档；引擎（重新）装好时照这份交过去。 */
    private var appearance: Pair<String, Float>? = null

    val ready: Boolean get() = handle != 0L

    init {
        load()
    }

    private fun load() {
        val main = Handler(Looper.getMainLooper())
        thread(name = "qingjian-engine-load") {
            val dataDir = BundledData.ensure(app)
            val created = Native.create(dataDir.path, userDir(app).path)
            main.post {
                if (closed) {
                    Native.destroy(created)
                } else {
                    handle = created
                    appearance?.let { (theme, scale) -> if (ready) Native.setAppearance(handle, theme, scale) }
                    if (ready) onReady()
                }
            }
        }
    }

    fun push(codePoint: Int): Frame = Frame.parse(Native.push(handle, codePoint))

    fun backspace(repeat: Boolean): Frame = Frame.parse(Native.backspace(handle, repeat))

    /** 滑完一笔：解出的字母进组句，同一个个点出来。 */
    fun swipe(input: String): Frame = Frame.parse(Native.swipe(handle, input))

    fun decodeSwipe(input: String): String = if (ready) Native.decodeSwipe(handle, input).orEmpty() else ""

    fun select(index: Int): Frame = Frame.parse(Native.select(handle, index))

    fun toggleSingleChars(): Frame = Frame.parse(Native.toggleSingleChars(handle))

    fun moveCaret(index: Int): Frame = Frame.parse(Native.moveCaret(handle, index))

    fun selectTranslation(index: Int, sense: Int): Frame =
        Frame.parse(Native.selectTranslation(handle, index, sense))

    fun forget(index: Int): Frame = Frame.parse(Native.forget(handle, index))

    fun commitRaw(): Frame = Frame.parse(Native.commitRaw(handle))

    fun clear(): Frame = Frame.parse(Native.clear(handle))

    fun cleared(text: String): Frame = Frame.parse(Native.cleared(handle, text))

    fun hasOffer(): Boolean = ready && Native.hasOffer(handle)

    fun setNineKey(on: Boolean): Frame = Frame.parse(Native.setNineKey(handle, on))

    fun pin(alternative: String): Frame = Frame.parse(Native.pin(handle, alternative))

    fun setEnglishMode(on: Boolean): Frame = Frame.parse(Native.setEnglishMode(handle, on))

    fun setZhuyin(on: Boolean): Frame = Frame.parse(Native.setZhuyin(handle, on))

    fun setShuangpin(scheme: String, rawPreedit: Boolean): Frame = Frame.parse(Native.setShuangpin(handle, scheme, rawPreedit))

    fun setWubi(on: Boolean, mixed: Boolean): Frame = Frame.parse(Native.setWubi(handle, on, mixed))

    fun setOptions(options: InputOptions): Frame = Frame.parse(Native.setOptions(handle, options.toJson()))

    /** 中文标点键：Core 按设置转全角或原样；引擎没装好原样。 */
    fun punctuate(c: Char): String = (if (ready) Native.punctuate(handle, c) else null) ?: c.toString()

    /** 成对符号（#928）：见 [Native.pairPunctuation]；引擎没装好照常上屏。 */
    fun pairPunctuation(text: String, english: Boolean): String? =
        if (ready) Native.pairPunctuation(handle, text, english) else null

    /** 没在组句时的退格：刚补完一对时回这一对，见 [Native.pairBackspace]。 */
    fun pairBackspace(): String? = if (ready) Native.pairBackspace(handle) else null

    fun setPrivate(private: Boolean) {
        if (ready) Native.setPrivate(handle, private)
    }

    fun setJapanese(on: Boolean): Frame = Frame.parse(Native.setJapanese(handle, on))

    fun setTraditional(on: Boolean): Frame = Frame.parse(Native.setTraditional(handle, on))

    fun space(): Frame = Frame.parse(Native.space(handle))

    /** 光标前是「用户名@」时，帧的候选是常见邮箱域名，选中上屏剩下的那截；别的情况是空帧。 */
    fun complete(beforeCursor: String): Frame = Frame.parse(Native.complete(handle, beforeCursor))

    /** 算式里按了 [c]：要交给 [push] 的字符（× ÷ 换成 Core 认的 * /）；不是算式字符为 null。按 Core 的规则，不要句柄。 */
    fun expressionChar(c: Char): Char? = Native.expressionChar(c).takeIf { it != '\u0000' }

    /** 光标前最后一个字是 [c] 时可能是一道算式的结尾（数字、右括号、等号），才值得 [complete]。 */
    fun mayEndCalculation(c: Char): Boolean = Native.mayEndCalculation(c)

    /**
     * 画最新一帧的候选条。返回的位图下次调用时会被改写（复用），只在这一帧里用；没装好或画不出来为 null。
     */
    fun renderStrip(highlighted: Int, dark: Boolean, visibleWidth: Int): StripImage? {
        if (!ready) return null
        val meta = Native.renderStrip(handle, highlighted, density, dark, visibleWidth)?.let(::JSONObject) ?: return null
        val width = meta.getInt("width")
        val height = meta.getInt("height")
        if (width <= 0 || height <= 0) return null
        val bytes = width * height * 4
        val buffer = stripBuffer?.takeIf { it.capacity() >= bytes }
            ?: ByteBuffer.allocateDirect(bytes).also { stripBuffer = it }
        if (!Native.copyStrip(handle, buffer)) return null
        buffer.position(0).limit(bytes)
        val bitmap = stripBitmap?.takeIf { it.allocationByteCount >= bytes }
            ?.apply { if (this.width != width || this.height != height) reconfigure(width, height, Bitmap.Config.ARGB_8888) }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { stripBitmap = it }
        bitmap.copyPixelsFromBuffer(buffer)
        buffer.clear()
        return StripImage.parse(meta, bitmap)
    }

    /** 候选条换主题与字号档（[textScale] 是候选字与译文一起的倍数）；没装好时记着，装好再交。 */
    fun setAppearance(theme: String, textScale: Float) {
        appearance = theme to textScale
        if (ready) Native.setAppearance(handle, theme, textScale)
    }

    /** 识别出的一段文字上屏：Core 按设置转繁体。 */
    fun commitVoice(text: String): Frame = Frame.parse(Native.commitVoice(handle, text))

    fun reset() {
        if (ready) Native.reset(handle)
    }

    fun close() {
        closed = true
        if (ready) Native.destroy(handle)
        handle = 0
    }

    companion object {
        fun userDir(context: Context) = File(context.filesDir, "user").apply { mkdirs() }
    }
}
