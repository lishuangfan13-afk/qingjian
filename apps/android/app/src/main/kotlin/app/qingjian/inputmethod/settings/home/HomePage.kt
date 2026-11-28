package app.qingjian.inputmethod.settings.home

import android.app.Activity
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import app.qingjian.inputmethod.R
import app.qingjian.inputmethod.panel.base.PanelIcons.Icon
import app.qingjian.inputmethod.settings.widget.SettingsWidgets

/** 首页：两步启用引导与只供当次使用的试打框。 */
class HomePage(
    private val activity: Activity,
    private val ui: SettingsWidgets,
) : AppPage {
    private val colors get() = ui.colors

    /** 页面上画着的状态；变了才重建，否则试打框的焦点会被冲掉。 */
    private var shown: ImeState? = null

    private fun state() = ImeState.of(activity)

    override fun stale() = state() != shown

    override fun header(): View = ui.pageTitle(R.string.app_name)

    override fun build(): View {
        val state = state().also { shown = it }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(spaced(welcome()))
            if (!state.ready) addView(setupSteps(state))
            addView(ui.group(activity.getString(R.string.section_try), listOf(tryOutField())))
        }
    }

    private fun spaced(view: View) = view.apply {
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ui.dp(20) }
    }

    /** 还没用上青简时的头图：图标、标语、一句介绍。 */
    private fun welcome() = ui.card(
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(20), ui.dp(28), ui.dp(20), ui.dp(24))
            addView(ImageView(activity).apply { setImageResource(R.drawable.ic_brand) }, LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)))
            addView(ui.text(activity.getString(R.string.tagline), 19f, colors.text, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(16), 0, ui.dp(8))
            })
            addView(ui.text(activity.getString(R.string.welcome_note), 14f, colors.secondary).apply {
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.3f)
            })
            addView(ui.text(activity.getString(R.string.project_credit), 13f, colors.secondary).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(12), 0, 0)
            })
        },
    )

    /** 两步：在系统里启用、切换成青简；做完的打勾，没做的给按钮。 */
    private fun setupSteps(state: ImeState) = ui.group(
        activity.getString(R.string.section_setup),
        listOf(
            step(1, R.string.setup_enable, null, done = state.enabled, button = R.string.setup_go) { ImeState.openSystemSettings(activity) },
            step(2, R.string.setup_pick_step, R.string.setup_pick_note, done = state.current, button = R.string.setup_switch, enabled = state.enabled) {
                ImeState.showPicker(activity)
            },
        ),
    )

    private fun step(number: Int, title: Int, note: Int?, done: Boolean, button: Int, enabled: Boolean = true, onClick: () -> Unit) =
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ui.dp(64)
            setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10))
            addView(
                if (done) {
                    ui.icon(Icon.CHECK, colors.onBrand, 16f).apply { background = ui.rounded(colors.brand, 14f) }
                } else {
                    ui.text(number.toString(), 14f, colors.brand, bold = true).apply {
                        gravity = Gravity.CENTER
                        background = ui.rounded(colors.brandSoft, 14f)
                    }
                },
                LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)),
            )
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ui.dp(12), 0, ui.dp(8), 0)
                addView(ui.text(activity.getString(title), 16f, if (done) colors.secondary else colors.text))
                if (!done) note?.let { addView(ui.text(activity.getString(it), 13f, colors.secondary).apply { setPadding(0, ui.dp(3), 0, 0) }) }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (done) {
                addView(ui.text(activity.getString(R.string.setup_done), 14f, colors.secondary))
            } else if (enabled) {
                addView(ui.text(activity.getString(button), 14f, colors.onBrand, bold = true).apply {
                    background = ui.rounded(colors.brand, 17f)
                    setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8))
                    setOnClickListener { onClick() }
                })
            }
        }

    private fun tryOutField() = EditText(activity).apply {
        isSaveEnabled = false
        isSaveFromParentEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        setHint(R.string.try_hint)
        setHintTextColor(colors.faint)
        setTextColor(colors.text)
        textSize = 16f
        background = null
        minLines = 2
        gravity = Gravity.TOP
        setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
    }

}
