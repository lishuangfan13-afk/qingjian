package app.qingjian.inputmethod.panel

/**
 * 盖住候选条与键盘的几种面板：logo 进功能面板，键盘图标进键盘选择，「符」进分类符号，笑脸进表情，
 * 候选条右端的 ⌄ 进候选展开。
 * 功能面板里点「定制工具栏」进 [TOOLBAR]；说话时盖上 [VOICE]（[VoicePanel]，由语音输入开关，不经 [PanelActions.openPanel]）。
 */
enum class PanelKind { FUNCTIONS, TOOLBAR, KEYBOARDS, SYMBOLS, EMOJI, CANDIDATES, VOICE }
