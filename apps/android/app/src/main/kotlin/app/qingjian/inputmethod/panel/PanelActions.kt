package app.qingjian.inputmethod.panel

import app.qingjian.inputmethod.settings.Settings

/** 面板里能做的事，由输入法服务实现。 */
interface PanelActions {
    fun openPanel(kind: PanelKind)

    /** 回到键盘。 */
    fun closePanel()

    /** 面板里点了一个符号或表情：组句中先顶首选再上屏。 */
    fun commitText(text: String)

    fun deleteBackward()

    /** 候选展开里点了第 [index] 个候选。 */
    fun selectCandidate(index: Int)

    /** 候选展开里点了「全部 / 单字」。 */
    fun toggleSingleChars()

    /** 清空组句（候选展开里的「重输」）。 */
    fun clearComposition()

    /** 回到键盘并进入拖动调高度。 */
    fun startResize()

    fun openSettings()

    fun switchInputMethod()

    /** 选了拼音键盘：回到中文并换成这个布局。 */
    fun chooseLayout(layout: Settings.Layout)

    /** 选了英文 26 键：切到英文（全键盘），拼音布局不动，中英键切回来还是它。 */
    fun chooseEnglish()

    /** 选了日语罗马音（测试版：假名 + 小词表汉字）。 */
    fun chooseJapanese()

    /** 现在是不是英文，键盘选择里给它打勾。 */
    val english: Boolean

    val japanese: Boolean

    /** 就地改一个开关设置（[Settings] 里的键）。 */
    fun setToggle(key: String, on: Boolean)

    /** 就地改一个选项设置（[Settings] 里的键，值是选项的名字）。 */
    fun setChoice(key: String, value: String)

    fun toast(message: String)
}
