package com.mms.capsime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceRowsTest {
    private val cover = "desc-cover" to "Book Cover Keyboard"
    private val bt = "desc-bt" to "Dexnor"

    @Test fun connectedCoverUnchecked() {
        val rows = buildRows(listOf(cover), mapOf(cover), null, emptySet(), true)
        assertEquals(listOf(DeviceRow(cover.first, cover.second, RowState.CONNECTED, true, false)), rows)
    }

    @Test fun seenDisconnectedKeepsCheck() {
        val rows = buildRows(emptyList(), mapOf(bt), null, setOf(bt.first), true)
        assertEquals(listOf(DeviceRow(bt.first, bt.second, RowState.DISCONNECTED, true, true)), rows)
    }

    @Test fun pairedUnseenWithoutCheckbox() {
        val rows = buildRows(emptyList(), emptyMap(), listOf("Logi K380"), emptySet(), true)
        assertEquals(listOf(DeviceRow(null, "Logi K380", RowState.PAIRED, false, false)), rows)
    }

    @Test fun pairedWithSeenNameNotDuplicated() {
        val rows = buildRows(emptyList(), mapOf(bt), listOf("Dexnor"), emptySet(), true)
        assertEquals(1, rows.size)
    }

    @Test fun touchpadKeyboardIsOneRow() {
        val rows = buildRows(listOf(bt, bt.first to "Dexnor Touchpad"), mapOf(bt), null, emptySet(), true)
        assertEquals(1, rows.size)
    }

    @Test fun offModeNoCheckboxesNoPaired() {
        val rows = buildRows(listOf(cover), mapOf(cover, bt), listOf("Logi K380"), setOf(cover.first), false)
        assertEquals(2, rows.size)
        assertTrue(rows.none { it.checkable || it.checked })
        assertFalse(rows.any { it.state == RowState.PAIRED })
    }
}
