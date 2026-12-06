package com.mms.capsime

import android.content.Context
import android.view.inputmethod.InputMethodManager

// Вариант раскладки: идентификатор, язык, subtypeId из method.xml (система хранит его как хэш сабтайпа),
// название «язык (вариант)» для системных списков и название варианта внутри языка для экрана языков.
data class Variant(val id: String, val lang: String, val subtypeId: Int, val label: Int, val variantName: Int)

object Catalog {
    // Идентификаторы и subtypeId не меняются между версиями: их хранят настройки и система.
    val variants = listOf(
        Variant("en_us", "en", 1802354150, R.string.subtype_en_us, R.string.variant_en_us),
        Variant("en_us_intl", "en", 1002, R.string.subtype_en_us_intl, R.string.variant_en_us_intl),
        Variant("en_gb", "en", 1003, R.string.subtype_en_gb, R.string.variant_en_gb),
        Variant("en_us_dvorak", "en", 1004, R.string.subtype_en_us_dvorak, R.string.variant_en_us_dvorak),
        Variant("en_us_colemak", "en", 1005, R.string.subtype_en_us_colemak, R.string.variant_en_us_colemak),
        Variant("ru", "ru", -988987343, R.string.subtype_ru, R.string.variant_ru),
        Variant("ru_typewriter", "ru", 1102, R.string.subtype_ru_typewriter, R.string.variant_ru_typewriter),
        Variant("ru_phonetic", "ru", 1103, R.string.subtype_ru_phonetic, R.string.variant_ru_phonetic),
        Variant("es_es", "es", 1201, R.string.subtype_es_es, R.string.variant_es_es),
        Variant("es_419", "es", 1202, R.string.subtype_es_419, R.string.variant_es_419),
        Variant("de", "de", 1301, R.string.subtype_de, R.string.variant_de),
        Variant("fr", "fr", 1401, R.string.subtype_fr, R.string.variant_fr),
    )

    val languages = listOf("en", "ru", "es", "de", "fr")

    fun byId(id: String): Variant? = variants.firstOrNull { it.id == id }

    fun bySubtypeHash(hash: Int): Variant? = variants.firstOrNull { it.subtypeId == hash }

    fun ofLanguage(lang: String): List<Variant> = variants.filter { it.lang == lang }

    fun languageName(lang: String): Int = when (lang) {
        "en" -> R.string.lang_en
        "ru" -> R.string.lang_ru
        "es" -> R.string.lang_es
        "de" -> R.string.lang_de
        else -> R.string.lang_fr
    }

    fun languageIcon(lang: String): Int = when (lang) {
        "en" -> R.drawable.ic_lang_en
        "ru" -> R.drawable.ic_lang_ru
        "es" -> R.drawable.ic_lang_es
        "de" -> R.drawable.ic_lang_de
        else -> R.drawable.ic_lang_fr
    }
}

// Включённые у системы варианты Caps IME = объединение всех наборов и набора по умолчанию.
// Если Caps IME выключена в системе, вызов бросает исключение: синхронизация повторится при следующем старте.
fun syncEnabledSubtypes(context: Context) {
    runCatching {
        val hashes = Prefs.unionVariantIds(context).mapNotNull { Catalog.byId(it)?.subtypeId }.toIntArray()
        context.getSystemService(InputMethodManager::class.java).setExplicitlyEnabledInputMethodSubtypes(CAPS_IME, hashes)
    }
}
