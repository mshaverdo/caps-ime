package com.mms.capsime

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

fun comboName(context: Context, c: Combo): String = triggerName(Trigger.key(Key(c.keyCode, 0), c.mods), words = keyWords(context))

fun shortcutActionLabel(context: Context, a: ShortcutAction): String = context.getString(
    when (a) {
        ShortcutAction.SEND_KEYS -> R.string.sc_action_send
        ShortcutAction.CUT -> R.string.sc_action_cut
        ShortcutAction.COPY -> R.string.sc_action_copy
        ShortcutAction.PASTE -> R.string.sc_action_paste
        ShortcutAction.PASTE_TYPED -> R.string.sc_action_paste_typed
        ShortcutAction.SKIP_GENERAL -> R.string.sc_action_skip
    },
)

// Подпись приложения: название, если PackageManager отдаёт его без разрешений, иначе имя пакета.
fun appLabel(context: Context, app: String): String {
    if (app == ANY_APP) return context.getString(R.string.sc_all_apps)
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationInfo(app, 0).loadLabel(pm).toString()
    }.getOrDefault(app)
}

// Запись нажатием: диалог поглощает все клавиши и кормит собственный HotkeyMachine.
// Принимается только сочетание с обычной клавишей (кандидат TriggerKind.KEY).
private class CaptureDialog(
    context: Context,
    private val titleRes: Int,
    private val multi: Boolean,
    private val onDone: (List<Combo>) -> Unit,
) : Dialog(context) {
    private val machine = HotkeyMachine()
    private val combos = ArrayList<Combo>()
    private lateinit var text: TextView
    private lateinit var done: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(titleRes)
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 32) }
        col.addView(TextView(context).apply { setText(R.string.recorder_prompt) })
        text = TextView(context).apply { textSize = 24f; setPadding(0, 24, 0, 24) }
        col.addView(text)
        done = Button(context).apply {
            setText(R.string.sc_done)
            setOnClickListener { onDone(combos.toList()); dismiss() }
        }
        col.addView(done)
        col.addView(Button(context).apply { setText(R.string.recorder_retry); setOnClickListener { combos.clear(); render() } })
        col.addView(Button(context).apply { setText(R.string.recorder_cancel); setOnClickListener { dismiss() } })
        setContentView(col)
        render()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val step = machine.feed(KeyIn(e.action == KeyEvent.ACTION_DOWN, e.keyCode, e.scanCode, e.metaState, e.repeatCount)) { null }
        val t = step.candidate
        if (t != null && t.kind == TriggerKind.KEY && t.code != KeyEvent.KEYCODE_UNKNOWN) {
            if (!multi) combos.clear()
            combos.add(Combo(t.mods, t.code))
            render()
        }
        return true
    }

    private fun render() {
        text.text = if (combos.isEmpty()) "…" else combos.joinToString(", ") { comboName(context, it) }
        done.isEnabled = combos.isNotEmpty()
    }
}

// Экран правил сочетаний: список по приложениям, добавление, правка, удаление.
// Пока он открыт, CapsImeService пропускает все нажатия (RecorderState), чтобы записалось именно нажатое.
class ShortcutsActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.sc_title)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        col.addView(Button(this).apply { setText(R.string.sc_add); setOnClickListener { edit(null) } })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list)
        setContentView(ScrollView(this).apply { addView(col); fitsSystemWindows = true })
    }

    override fun onResume() {
        super.onResume()
        RecorderState.active = true
        refresh()
    }

    override fun onPause() {
        RecorderState.active = false
        super.onPause()
    }

    private fun refresh() {
        list.removeAllViews()
        val rules = Prefs.rules(this)
        val groups = rules.groupBy { it.app }.entries.sortedWith(compareBy({ it.key != ANY_APP }, { appLabel(this, it.key) }))
        if (groups.isEmpty()) list.addView(TextView(this).apply { setText(R.string.sc_none) })
        for ((app, appRules) in groups) {
            list.addView(TextView(this).apply {
                text = appLabel(this@ShortcutsActivity, app)
                textSize = 18f
                setPadding(0, 32, 0, 8)
            })
            for (r in appRules) list.addView(row(r))
        }
    }

    private fun describe(r: Rule): String {
        val label = shortcutActionLabel(this, r.action)
        val tail = if (r.action == ShortcutAction.SEND_KEYS) "$label: " + r.targets.joinToString(", ") { comboName(this, it) } else label
        return getString(R.string.bind_row, comboName(this, r.source), tail)
    }

    private fun row(r: Rule) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(TextView(context).apply { text = describe(r); setOnClickListener { edit(r) } },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(Button(context).apply {
            setText(R.string.hotkeys_remove)
            setOnClickListener { Prefs.setRules(this@ShortcutsActivity, Prefs.rules(this@ShortcutsActivity) - r); refresh() }
        })
    }

    // Редактор правила: приложение, источник, действие, цели. original — правило, которое заменяется.
    private fun edit(original: Rule?) {
        var app = original?.app ?: ANY_APP
        var source = original?.source
        var action = original?.action ?: ShortcutAction.SEND_KEYS
        var targets = original?.targets ?: emptyList()

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 32) }
        val appBtn = Button(this)
        val srcBtn = Button(this)
        val actBtn = Button(this)
        val tgtBtn = Button(this)
        val save = Button(this).apply { setText(R.string.recorder_save) }
        val cancel = Button(this).apply { setText(R.string.recorder_cancel) }
        listOf(appBtn, srcBtn, actBtn, tgtBtn, save, cancel).forEach { col.addView(it) }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.sc_edit_title).setView(col).create()

        fun render() {
            appBtn.text = getString(R.string.sc_app, appLabel(this, app))
            srcBtn.text = getString(R.string.sc_source, source?.let { comboName(this, it) } ?: "…")
            actBtn.text = getString(R.string.recorder_action, shortcutActionLabel(this, action))
            tgtBtn.text = getString(R.string.sc_target, targets.joinToString(", ") { comboName(this, it) }.ifEmpty { "…" })
            tgtBtn.visibility = if (action == ShortcutAction.SEND_KEYS) android.view.View.VISIBLE else android.view.View.GONE
            save.isEnabled = source != null && (action != ShortcutAction.SEND_KEYS || targets.isNotEmpty())
        }

        appBtn.setOnClickListener {
            val apps = (listOf(ANY_APP) + (Prefs.seenPackages(this) + Prefs.rules(this).map { it.app }).filter { it != ANY_APP }.sorted()).distinct()
            AlertDialog.Builder(this)
                .setItems(apps.map { appLabel(this, it) }.toTypedArray()) { _, i -> app = apps[i]; render() }
                .show()
        }
        srcBtn.setOnClickListener {
            CaptureDialog(this, R.string.sc_source_title, false) { source = it.firstOrNull(); render() }.show()
        }
        actBtn.setOnClickListener {
            val all = ShortcutAction.entries.toList()
            AlertDialog.Builder(this)
                .setItems(all.map { shortcutActionLabel(this, it) }.toTypedArray()) { _, i -> action = all[i]; render() }
                .show()
        }
        tgtBtn.setOnClickListener {
            CaptureDialog(this, R.string.sc_target_title, true) { targets = it; render() }.show()
        }
        cancel.setOnClickListener { dialog.dismiss() }
        save.setOnClickListener {
            val s = source ?: return@setOnClickListener
            val rule = Rule(app, s, action, if (action == ShortcutAction.SEND_KEYS) targets else emptyList())
            val commit = {
                val rest = Prefs.rules(this).filter { it != original }
                Prefs.setRules(this, upsertRule(rest, rule))
                dialog.dismiss()
                refresh()
            }
            if (shadowedByHotkey(Prefs.binds(this), s)) {
                AlertDialog.Builder(this)
                    .setMessage(R.string.sc_shadowed)
                    .setPositiveButton(R.string.sc_save_anyway) { _, _ -> commit() }
                    .setNegativeButton(R.string.recorder_cancel, null)
                    .show()
            } else {
                commit()
            }
        }
        render()
        dialog.show()
    }
}
