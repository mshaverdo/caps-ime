package com.mms.capsime

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.os.Bundle
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView

// Набор языков одной клавиатуры: порядок перебора Caps Lock, язык по умолчанию, добавление и удаление.
// Каждая правка сохраняется сразу и синхронизирует включённые у системы варианты.
class LanguagesActivity : Activity() {
    private lateinit var key: String
    private lateinit var rows: LinearLayout
    private lateinit var set: LayoutSet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        key = intent.getStringExtra(EXTRA_KEY) ?: return finish()
        title = getString(R.string.languages_title, intent.getStringExtra(EXTRA_NAME) ?: key)
        setContentView(R.layout.activity_languages)
        rows = findViewById(R.id.rows)
        rows.setOnDragListener { _, e -> onDrag(e) }
        findViewById<Button>(R.id.add).setOnClickListener { chooseLanguage() }
        set = Prefs.layoutSet(this, key)
        render()
    }

    private fun save(next: LayoutSet) {
        set = next
        Prefs.setLayoutSet(this, key, next)
        syncEnabledSubtypes(this)
        render()
    }

    private fun render() {
        rows.removeAllViews()
        for (id in set.variants) {
            val variant = Catalog.byId(id) ?: continue
            rows.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 8, 0, 8)
                addView(RadioButton(context).apply {
                    isChecked = id == set.default
                    contentDescription = getString(R.string.languages_default)
                    setOnClickListener { save(LayoutSet(set.variants, id)) }
                })
                addView(TextView(context).apply { text = getString(variant.label) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Button(context).apply {
                    setText(R.string.languages_remove)
                    isEnabled = set.variants.size > 1
                    setOnClickListener { save(resolveLayoutSet(set.variants - id, set.default)) }
                })
                setOnLongClickListener { v ->
                    v.startDragAndDrop(ClipData.newPlainText("variant", id), View.DragShadowBuilder(v), id, 0)
                }
            })
        }
    }

    // Строка встаёт перед первой строкой, чей центр ниже точки отпускания.
    private fun onDrag(e: DragEvent): Boolean {
        if (e.action != DragEvent.ACTION_DROP) return true
        val id = e.localState as? String ?: return false
        var to = 0
        for (i in 0 until rows.childCount) {
            val row = rows.getChildAt(i)
            if (e.y > row.top + row.height / 2f) to = i + 1
        }
        val list = set.variants.toMutableList()
        val from = list.indexOf(id)
        if (from < 0) return false
        list.removeAt(from)
        list.add(if (to > from) to - 1 else to, id)
        save(LayoutSet(list, set.default))
        return true
    }

    // Язык, затем вариант внутри него; языки без невыбранных вариантов не предлагаются.
    private fun chooseLanguage() {
        val langs = Catalog.languages.filter { lang -> Catalog.ofLanguage(lang).any { it.id !in set.variants } }
        if (langs.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.languages_pick_language)
            .setItems(langs.map { getString(Catalog.languageName(it)) }.toTypedArray()) { _, i -> chooseVariant(langs[i]) }
            .show()
    }

    private fun chooseVariant(lang: String) {
        val free = Catalog.ofLanguage(lang).filter { it.id !in set.variants }
        AlertDialog.Builder(this)
            .setTitle(R.string.languages_pick_variant)
            .setItems(free.map { getString(it.variantName) }.toTypedArray()) { _, i ->
                save(LayoutSet(set.variants + free[i].id, set.default))
            }
            .show()
    }

    companion object {
        const val EXTRA_KEY = "key"
        const val EXTRA_NAME = "name"
    }
}
