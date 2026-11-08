package com.mms.capsime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickScreenImeTest {
    private val self = CAPS_IME
    private val other = "com.example/.Ime"

    @Test fun rememberedInList() =
        assertEquals(other, pickScreenIme(other, listOf(self, GBOARD, SAMSUNG_KEYBOARD, other), self))

    @Test fun noRememberedFallsToGboard() =
        assertEquals(GBOARD, pickScreenIme(null, listOf(self, other, SAMSUNG_KEYBOARD, GBOARD), self))

    @Test fun rememberedMissingFallsToGboard() =
        assertEquals(GBOARD, pickScreenIme("gone/.X", listOf(other, GBOARD, self), self))

    @Test fun noGboardFallsToSamsung() =
        assertEquals(SAMSUNG_KEYBOARD, pickScreenIme(null, listOf(other, SAMSUNG_KEYBOARD, self), self))

    @Test fun nothingKnownTakesFirst() =
        assertEquals(other, pickScreenIme(null, listOf(self, other, "b/.B"), self))

    @Test fun selfExcludedEvenIfRemembered() =
        assertNull(pickScreenIme(self, listOf(self), self))

    @Test fun emptyIsNull() = assertNull(pickScreenIme(null, emptyList(), self))
}
