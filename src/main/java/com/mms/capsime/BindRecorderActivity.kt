package com.mms.capsime

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

fun keyWords(context: Context) = KeyWords(
    context.getString(R.string.key_left), context.getString(R.string.key_right),
    context.getString(R.string.key_globe), context.getString(R.string.key_unknown),
)

fun actionLabel(context: Context, a: BindAction): String = when (a.type) {
    ActionType.NEXT -> context.getString(R.string.action_next)
    ActionType.PREV -> context.getString(R.string.action_prev)
    ActionType.VARIANT -> context.getString(
        R.string.action_variant, a.variant?.let { Catalog.byId(it) }?.let { context.getString(it.label) } ?: a.variant.orEmpty(),
    )
}

// Экран записи бинда: ловит комбинацию тем же автоматом, что и службе, показывает её и предупреждения.
// Пока он открыт, CapsImeService пропускает все нажатия (RecorderState), а сам экран поглощает все клавиши.
class BindRecorderActivity : Activity() {
    private val machine = HotkeyMachine()
    private var candidate: Trigger? = null
    private var action = BindAction(ActionType.NEXT)

    private lateinit var name: TextView
    private lateinit var warnings: TextView
    private lateinit var actionButton: Button
    private lateinit var save: Button
    private lateinit var retry: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.recorder_title)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        col.addView(TextView(this).apply { setText(R.string.recorder_prompt); textSize = 20f })
        name = TextView(this).apply { textSize = 28f; setPadding(0, 32, 0, 16) }
        col.addView(name)
        warnings = TextView(this)
        col.addView(warnings)
        actionButton = Button(this).apply { setOnClickListener { chooseAction() } }
        col.addView(actionButton)
        save = Button(this).apply { setText(R.string.recorder_save); setOnClickListener { saveBind() } }
        retry = Button(this).apply { setText(R.string.recorder_retry); setOnClickListener { reset() } }
        col.addView(save)
        col.addView(retry)
        col.addView(Button(this).apply { setText(R.string.recorder_cancel); setOnClickListener { finish() } })
        col.addView(TextView(this).apply { setText(R.string.recorder_hint); setPadding(0, 32, 0, 0) })
        setContentView(ScrollView(this).apply { addView(col); fitsSystemWindows = true })
        reset()
    }

    override fun onResume() {
        super.onResume()
        RecorderState.active = true
    }

    override fun onPause() {
        RecorderState.active = false
        super.onPause()
    }

    // Все клавиши поглощаются: иначе Escape закрыл бы экран, Tab двигал бы фокус.
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val step = machine.feed(KeyIn(e.action == KeyEvent.ACTION_DOWN, e.keyCode, e.scanCode, e.metaState, e.repeatCount)) { null }
        step.candidate?.let { candidate = it; render() }
        return true
    }

    private fun reset() {
        machine.reset()
        candidate = null
        render()
    }

    private fun render() {
        val t = candidate
        actionButton.text = getString(R.string.recorder_action, actionLabel(this, action))
        save.isEnabled = t != null
        retry.isEnabled = t != null
        if (t == null) {
            name.text = "…"
            warnings.text = ""
            return
        }
        name.text = triggerName(t, words = keyWords(this))
        val lines = conflictsOf(t, Prefs.shiftCapsOriginal(this)).map { getString(conflictText(it)) }.toMutableList()
        findBind(Prefs.binds(this), t)?.let { lines += getString(R.string.recorder_occupied, actionLabel(this, it.action)) }
        warnings.text = lines.joinToString("\n")
    }

    private fun conflictText(c: Conflict) = when (c) {
        Conflict.SYSTEM -> R.string.conflict_system
        Conflict.CAPS_ORIGINAL -> R.string.conflict_caps_original
        Conflict.APP_CTRL_LETTER -> R.string.conflict_app_ctrl_letter
        Conflict.BROWSER_TABS -> R.string.conflict_browser_tabs
        Conflict.SPACE_COMBO -> R.string.conflict_space_combo
        Conflict.ALT_LETTER -> R.string.conflict_alt_letter
        Conflict.FUNCTION_KEY -> R.string.conflict_function_key
        Conflict.TYPING -> R.string.conflict_typing
    }

    // Следующий, предыдущий или любой вариант каталога.
    private fun chooseAction() {
        val options = listOf(BindAction(ActionType.NEXT), BindAction(ActionType.PREV)) +
            Catalog.variants.map { BindAction(ActionType.VARIANT, it.id) }
        AlertDialog.Builder(this)
            .setItems(options.map { actionLabel(this, it) }.toTypedArray()) { _, i -> action = options[i]; render() }
            .show()
    }

    private fun saveBind() {
        val t = candidate ?: return
        Prefs.setBinds(this, upsertBind(Prefs.binds(this), Bind(t, action)))
        finish()
    }
}
