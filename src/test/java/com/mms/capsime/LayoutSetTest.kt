package com.mms.capsime

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutSetTest {
    @Test fun unknownIdDroppedOrderKept() =
        assertEquals(listOf("de", "ru"), resolveLayoutSet(listOf("de", "klingon", "ru"), "de").variants)

    @Test fun duplicateDropped() =
        assertEquals(listOf("ru", "de"), resolveLayoutSet(listOf("ru", "de", "ru"), "ru").variants)

    @Test fun emptyIsDefaultSet() {
        assertEquals(DEFAULT_LAYOUT_SET, resolveLayoutSet(emptyList(), null).variants)
        assertEquals(DEFAULT_LAYOUT_SET, resolveLayoutSet(null, null).variants)
    }

    @Test fun onlyUnknownIsDefaultSet() =
        assertEquals(DEFAULT_LAYOUT_SET, resolveLayoutSet(listOf("klingon"), "klingon").variants)

    @Test fun defaultOutsideSetIsFirst() =
        assertEquals("fr", resolveLayoutSet(listOf("fr", "de"), "ru").default)

    @Test fun missingDefaultIsFirst() = assertEquals("de", resolveLayoutSet(listOf("de", "fr"), null).default)

    @Test fun defaultInsideSetKept() = assertEquals("de", resolveLayoutSet(listOf("fr", "de"), "de").default)

    @Test fun nextGoesAroundTheCircle() {
        val set = listOf("de", "en_us", "ru")
        assertEquals("en_us", nextVariant(set, "de"))
        assertEquals("ru", nextVariant(set, "en_us"))
        assertEquals("de", nextVariant(set, "ru"))
    }

    @Test fun nextFromOutsideIsFirst() = assertEquals("de", nextVariant(listOf("de", "en_us"), "fr"))

    @Test fun nextFromUnknownIsFirst() = assertEquals("de", nextVariant(listOf("de", "en_us"), null))

    @Test fun nextInSingleSetStays() = assertEquals("de", nextVariant(listOf("de"), "de"))

    @Test fun prevGoesAroundTheCircle() {
        val set = listOf("en_us", "ru", "es_es")
        assertEquals("es_es", prevVariant(set, "en_us"))
        assertEquals("en_us", prevVariant(set, "ru"))
        assertEquals("ru", prevVariant(set, "es_es"))
    }

    @Test fun prevFromOutsideIsFirst() = assertEquals("de", prevVariant(listOf("de", "en_us"), "fr"))

    @Test fun targetByAction() {
        val set = listOf("en_us", "ru", "es_es")
        assertEquals("es_es", targetVariant(BindAction(ActionType.NEXT), set, "ru"))
        assertEquals("en_us", targetVariant(BindAction(ActionType.PREV), set, "ru"))
        assertEquals("es_es", targetVariant(BindAction(ActionType.VARIANT, "es_es"), set, "en_us"))
        assertEquals(null, targetVariant(BindAction(ActionType.VARIANT, "ru_typewriter"), set, "en_us"))
    }

    @Test fun unionAlwaysHasDefaultSet() {
        assertEquals(listOf("en_us", "ru"), unionVariants(emptyList()))
        assertEquals(listOf("en_us", "ru", "de"), unionVariants(listOf(listOf("de"))))
    }

    @Test fun unionMergesSetsInCatalogOrder() =
        assertEquals(listOf("en_us", "ru", "es_es", "fr"), unionVariants(listOf(listOf("fr", "ru"), listOf("es_es"))))
}
