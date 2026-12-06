package com.mms.capsime

import android.text.InputType
import android.view.KeyEvent

// Правила сочетаний по приложениям: модель, правила по умолчанию, выбор правила, хранение.
// Чистый Kotlin: константы KeyEvent и InputType компилятор подставляет сам, JVM-тесты не нуждаются в Android.
// Маски модификаторов — MOD_* из Hotkeys.kt.

const val ANY_APP = "*"

const val PKG_TERMIUS = "com.server.auditor.ssh.client"
const val PKG_TERMUX = "com.termux"

enum class ShortcutAction { SEND_KEYS, CUT, COPY, PASTE, PASTE_TYPED, SKIP_GENERAL }

// Сочетание: маска модификаторов (MOD_*) и клавиша.
data class Combo(val mods: Int, val keyCode: Int)

// targets используется только у SEND_KEYS.
data class Rule(val app: String, val source: Combo, val action: ShortcutAction, val targets: List<Combo> = emptyList())

typealias RuleTable = Map<Pair<String, Combo>, Rule>

// На пару «приложение, источник» одно правило: при повторе остаётся последнее.
fun buildTable(rules: List<Rule>): RuleTable = rules.associateBy { it.app to it.source }

// Правило пакета, затем правило «все приложения»; «не применять общее правило» (и такое же у «все») — правила нет.
fun pickRule(table: RuleTable, pkg: String?, combo: Combo): Rule? {
    val own = if (pkg != null) table[pkg to combo] else null
    if (own != null) return own.takeIf { it.action != ShortcutAction.SKIP_GENERAL }
    return table[ANY_APP to combo]?.takeIf { it.action != ShortcutAction.SKIP_GENERAL }
}

private val DEFAULT_KEYS = listOf(
    KeyEvent.KEYCODE_X to ShortcutAction.CUT,
    KeyEvent.KEYCODE_C to ShortcutAction.COPY,
    KeyEvent.KEYCODE_V to ShortcutAction.PASTE,
)

// Таблица решения 1 design.md: Alt и Alt+Shift, то есть нынешнее зашитое поведение.
val DEFAULT_RULES: List<Rule> = buildList {
    for (mods in listOf(MOD_ALT, MOD_ALT or MOD_SHIFT)) {
        for ((key, action) in DEFAULT_KEYS) add(Rule(ANY_APP, Combo(mods, key), action))
        for (app in listOf(PKG_TERMIUS, PKG_TERMUX)) {
            add(Rule(app, Combo(mods, KeyEvent.KEYCODE_X), ShortcutAction.SKIP_GENERAL))
            add(Rule(app, Combo(mods, KeyEvent.KEYCODE_C), ShortcutAction.SKIP_GENERAL))
            add(Rule(app, Combo(mods, KeyEvent.KEYCODE_V), ShortcutAction.PASTE_TYPED))
            add(
                Rule(
                    app, Combo(mods, KeyEvent.KEYCODE_DEL), ShortcutAction.SEND_KEYS,
                    listOf(Combo(0, KeyEvent.KEYCODE_ESCAPE), Combo(0, KeyEvent.KEYCODE_DEL)),
                ),
            )
        }
    }
}

// Поле пароля: текстовый, веб- и цифровой пароль. Видимый пароль паролем не считается (решение 7 design.md).
fun isPasswordInput(inputType: Int): Boolean {
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT ->
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}

// metaState для отправляемого нажатия: общий флаг класса и левый флаг.
fun metaOf(mods: Int): Int =
    (if (mods and MOD_CTRL != 0) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or
        (if (mods and MOD_ALT != 0) KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON else 0) or
        (if (mods and MOD_SHIFT != 0) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0) or
        (if (mods and MOD_META != 0) KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON else 0)

// Хранение (решение 10): правило на строку, поля через табуляцию: пакет (* — все), маска, keyCode,
// действие, цели «маска:keyCode» через запятую.
fun encodeRules(rules: List<Rule>): String = rules.joinToString("\n") { r ->
    listOf(
        r.app, r.source.mods, r.source.keyCode, r.action.name,
        r.targets.joinToString(",") { "${it.mods}:${it.keyCode}" },
    ).joinToString("\t")
}

private fun decodeRule(line: String): Rule? {
    val f = line.split('\t')
    if (f.size < 4 || f[0].isEmpty()) return null
    val mods = f[1].toIntOrNull() ?: return null
    val key = f[2].toIntOrNull() ?: return null
    val action = ShortcutAction.entries.firstOrNull { it.name == f[3] } ?: return null
    val targets = f.getOrElse(4) { "" }.split(',').filter { it.isNotEmpty() }.map { t ->
        val p = t.split(':')
        Combo(p.getOrNull(0)?.toIntOrNull() ?: return null, p.getOrNull(1)?.toIntOrNull() ?: return null)
    }
    if (action == ShortcutAction.SEND_KEYS && targets.isEmpty()) return null
    return Rule(f[0], Combo(mods, key), action, if (action == ShortcutAction.SEND_KEYS) targets else emptyList())
}

// null — ключа нет, действуют правила по умолчанию; пустая строка — правил нет. Нечитаемые строки пропускаются.
fun decodeRules(stored: String?): List<Rule> {
    if (stored == null) return DEFAULT_RULES
    return stored.lines().filter { it.isNotBlank() }.mapNotNull { decodeRule(it) }
        .asReversed().distinctBy { it.app to it.source }.asReversed()
}

// Источник совпадает с горячей клавишей языка: правило не сработает, горячая клавиша важнее.
fun shadowedByHotkey(binds: List<Bind>, source: Combo): Boolean = binds.any {
    it.trigger.kind == TriggerKind.KEY && it.trigger.scan == 0 && it.trigger.code == source.keyCode && it.trigger.mods == source.mods
}

// Сохранение правила заменяет прежнее с той же парой «приложение, источник».
fun upsertRule(rules: List<Rule>, rule: Rule): List<Rule> = rules.filter { it.app != rule.app || it.source != rule.source } + rule
