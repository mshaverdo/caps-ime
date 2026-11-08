package com.mms.capsime

import android.content.Context
import android.provider.Settings

enum class Mode { ACCESSIBILITY, NOTIFY, OFF }

const val CAPS_IME = "com.mms.capsime/.CapsImeService"
const val GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
const val SAMSUNG_KEYBOARD = "com.samsung.android.honeyboard/.service.HoneyBoardService"

// Экранная клавиатура, на которую уступаем ввод: запомненная, затем Gboard, Samsung, первая из списка.
fun pickScreenIme(remembered: String?, enabled: List<String>, self: String): String? {
    val candidates = enabled.filter { it != self }
    return when {
        remembered != null && remembered in candidates -> remembered
        GBOARD in candidates -> GBOARD
        SAMSUNG_KEYBOARD in candidates -> SAMSUNG_KEYBOARD
        else -> candidates.firstOrNull()
    }
}

object Prefs {
    private const val FILE = "caps_ime"
    private const val KEY_MODE = "mode"
    private const val KEY_SCREEN_IME = "screen_ime"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mode(context: Context): Mode =
        prefs(context).getString(KEY_MODE, null)?.let { s -> Mode.entries.firstOrNull { it.name == s } } ?: Mode.OFF

    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit().putString(KEY_MODE, mode.name).apply()
    }

    fun rememberedScreenIme(context: Context): String? = prefs(context).getString(KEY_SCREEN_IME, null)

    fun currentIme(context: Context): String? =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)

    // Запоминаем текущую клавиатуру, если это не Caps IME; вызывать до перехода на Caps IME.
    fun rememberCurrentScreenIme(context: Context) {
        val cur = currentIme(context)
        if (cur != null && cur != CAPS_IME) prefs(context).edit().putString(KEY_SCREEN_IME, cur).apply()
    }
}
