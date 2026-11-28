package app.qingjian.inputmethod.core

/** Rust 侧（apps/android/core）的 JNI 入口。句柄只在主线程用。 */
internal object Native {
    init {
        System.loadLibrary("qingjian_android")
    }

    /** 失败返回 0。 */
    external fun create(dataDir: String, userDir: String): Long

    external fun destroy(handle: Long)

    external fun push(handle: Long, codePoint: Int): String?

    external fun backspace(handle: Long, repeat: Boolean): String?

    /** 滑完一笔（`{points, keys}` 的 JSON，像素）：解出的字母进组句，回一帧。 */
    external fun swipe(handle: Long, input: String): String?

    /** 只解码不进组句，回字母串（解不出是空串）。 */
    external fun decodeSwipe(handle: Long, input: String): String?

    external fun select(handle: Long, index: Int): String?

    /** 展开面板的「全部 / 单字」：切换这段组句的单字模式。 */
    external fun toggleSingleChars(handle: Long): String?

    /** 点了拼音行第 [index] 个字之后：拼音里的光标挪过去。 */
    external fun moveCaret(handle: Long, index: Int): String?

    external fun selectTranslation(handle: Long, index: Int, sense: Int): String?

    external fun forget(handle: Long, index: Int): String?

    external fun commitRaw(handle: Long): String?

    external fun clear(handle: Long): String?

    /** 删除键上划清掉了光标前的 [text]（壳已经删了）：帧里放一个「撤销」，选它原样放回。 */
    external fun cleared(handle: Long, text: String): String?

    /** 候选条上放着清空后的「撤销」：删除键、重输键先收起它。 */
    external fun hasOffer(handle: Long): Boolean

    external fun setNineKey(handle: Long, on: Boolean): String?

    external fun pin(handle: Long, alternative: String): String?

    external fun setEnglishMode(handle: Long, on: Boolean): String?

    external fun setZhuyin(handle: Long, on: Boolean): String?

    /** 双拼方案（空串为全拼）与 preedit 是否显示敲的键。 */
    external fun setShuangpin(handle: Long, scheme: String, rawPreedit: Boolean): String?

    /** 五笔开关；[mixed] 时拼音也开着（混输）。 */
    external fun setWubi(handle: Long, on: Boolean, mixed: Boolean): String?

    external fun setOptions(handle: Long, options: String): String?

    external fun punctuate(handle: Long, c: Char): String?

    /** 成对符号：符号要上屏前问一次；回 `insert:<退几格>:<文本>`、`skip:<右半边>`，照常上屏回 null。 */
    external fun pairPunctuation(handle: Long, text: String, english: Boolean): String?

    /** 没在组句时的退格：刚补完一对时回这一对（两个字），否则 null。 */
    external fun pairBackspace(handle: Long): String?

    /** 日语罗马音模式开关：开着时敲键、选词走 Core 的罗马音缓冲区。 */
    external fun setJapanese(handle: Long, on: Boolean): String?

    /** 繁体输出开关；字形按键盘选项里的。 */
    external fun setTraditional(handle: Long, on: Boolean): String?

    /** 组句中按空格：注音缺声调时是一声，否则上屏第一个候选。 */
    external fun space(handle: Long): String?

    /** 不在组句时按光标前的文字给补全（邮箱后缀），放在帧的候选里。 */
    external fun complete(handle: Long, beforeCursor: String): String?

    external fun reset(handle: Long)

    /** 画最新一帧的候选条，返回尺寸与可点区域的 JSON；[highlighted] 为负不高亮，[visibleWidth] 以内的候选记成看到过（生词本次数）。画不出来返回 null。 */
    external fun renderStrip(handle: Long, highlighted: Int, scale: Float, dark: Boolean, visibleWidth: Int): String?

    /** 候选条换主题（内置主题 id）与字号档（[textScale] 是候选字与译文一起的倍数）。 */
    external fun setAppearance(handle: Long, theme: String, textScale: Float)

    /** 内置主题列表的 JSON（`[{id, name}]`），按 PC 设置程序的顺序。 */
    external fun themes(): String?

    /** 主题在深 / 浅色下的键盘配色（JSON，颜色是 ARGB）；没有这个主题时给缺省主题的。 */
    external fun keyboardPalette(theme: String, dark: Boolean): String?

    /** 主题预览：前 8 字节是宽、高（大端），后面是预乘 RGBA；画不出为 null。渲染器不能跨线程，固定在一条线程上调。 */
    external fun themePreview(theme: String, dark: Boolean, scale: Float, textScale: Float): ByteArray?

    /** 把上次 [renderStrip] 的像素（预乘 RGBA）拷进直接缓冲区；缓冲区不够大返回 false。 */
    external fun copyStrip(handle: Long, buffer: java.nio.ByteBuffer): Boolean

    /** 符号 / 表情面板目录的 JSON（[{group, name, items}]），不要句柄；出错返回 null。 */
    external fun panelCatalog(): String?

    /** 私密输入：应用声明为私密的输入框。 */
    external fun setPrivate(handle: Long, private: Boolean)

    /** 键盘设置页的选项清单与缺省值（{fuzzy, learning_languages, traditional_variants, …}），不要句柄。 */
    external fun settingChoices(): String?

    /** 算式里按了 [c]：回要交给 [push] 的字符（× ÷ 换成 * /），不是算式字符回 0。 */
    external fun expressionChar(c: Char): Char

    /** 光标前最后一个字是 [c] 时可能是一道算式的结尾，才去问补全。 */
    external fun mayEndCalculation(c: Char): Boolean

    /** 双拼方案列表的 JSON（[{key, label}]），不要句柄。 */
    external fun shuangpinChoices(): String?

    /** 一个双拼方案每个键的声韵母（[{key, initial, finals}]），不要句柄。 */
    external fun shuangpinKeycaps(scheme: String): String?

    /** 一个 emoji 的五档肤色（JSON 数组）；不能接肤色是空数组，出错返回 null。 */
    external fun skinTones(text: String): String?

    /** 词库页：按 [request]（`{import}` 或 `{remove}` 的 JSON，都不带只列）先导入或删除再列，回领域词库、导入的词库与一句结果；出错返回 null。 */
    external fun dictionaries(dataDir: String, userDir: String, request: String): String?

    /** 识别出的一段文字上屏（Core 按设置转繁体），回一帧。 */
    external fun commitVoice(handle: Long, text: String): String?

    /** 语音模型的独立句柄，只在识别线程创建、使用和销毁。 */
    external fun createVoiceCorrector(dataDir: String): Long
    external fun correctVoice(handle: Long, text: String): String?
    external fun destroyVoiceCorrector(handle: Long)

}
