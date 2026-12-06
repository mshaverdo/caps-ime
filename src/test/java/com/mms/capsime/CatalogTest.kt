package com.mms.capsime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    // Замороженная таблица: идентификатор варианта -> язык и subtypeId. Менять нельзя, только дописывать.
    private val frozen = mapOf(
        "en_us" to ("en" to 1802354150),
        "en_us_intl" to ("en" to 1002),
        "en_gb" to ("en" to 1003),
        "en_us_dvorak" to ("en" to 1004),
        "en_us_colemak" to ("en" to 1005),
        "ru" to ("ru" to -988987343),
        "ru_typewriter" to ("ru" to 1102),
        "ru_phonetic" to ("ru" to 1103),
        "es_es" to ("es" to 1201),
        "es_419" to ("es" to 1202),
        "de" to ("de" to 1301),
        "fr" to ("fr" to 1401),
    )

    private val res = File("src/main/res")

    private fun attrs(text: String, tag: String): List<Map<String, String>> =
        Regex("<$tag\\b(.*?)/>", RegexOption.DOT_MATCHES_ALL).findAll(text).map { m ->
            Regex("android:(\\w+)=\"([^\"]*)\"").findAll(m.groupValues[1]).associate { it.groupValues[1] to it.groupValues[2] }
        }.toList()

    @Test fun catalogEqualsFrozenTable() =
        assertEquals(frozen, Catalog.variants.associate { it.id to (it.lang to it.subtypeId) })

    @Test fun methodXmlDeclaresExactlyTheCatalogSubtypes() {
        val subtypes = attrs(File(res, "xml/method.xml").readText(), "subtype")
        val ids = subtypes.map { it.getValue("subtypeId").toInt() }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(frozen.values.map { it.second }.toSet(), ids.toSet())
        val hints = subtypes.map { it["physicalKeyboardHintLanguageTag"] to it["physicalKeyboardHintLayoutType"] }
        assertEquals(hints.size, hints.toSet().size)
    }

    @Test fun everyKeyboardLayoutHasKcmFile() {
        val layouts = attrs(File(res, "xml/keyboard_layouts.xml").readText(), "keyboard-layout")
        assertEquals(frozen.size, layouts.size)
        assertEquals(layouts.size, layouts.map { it.getValue("name") }.toSet().size)
        for (l in layouts) {
            val file = File(res, "raw/" + l.getValue("keyboardLayout").removePrefix("@raw/") + ".kcm")
            assertTrue("нет файла $file", file.isFile)
        }
    }

    @Test fun lookupBySubtypeHash() {
        assertEquals("ru_typewriter", Catalog.bySubtypeHash(1102)?.id)
        assertEquals(null, Catalog.bySubtypeHash(7))
    }
}
