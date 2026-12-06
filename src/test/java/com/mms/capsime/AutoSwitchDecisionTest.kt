package com.mms.capsime

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoSwitchDecisionTest {
    @Test fun connectOnGboardEnables() =
        assertEquals(SwitchAction.ENABLE, decideSwitch(false, true, GBOARD, true))

    @Test fun connectOnCapsImeNothing() =
        assertEquals(SwitchAction.NONE, decideSwitch(false, true, CAPS_IME, true))

    @Test fun manualChoiceWhileConnectedNothing() =
        assertEquals(SwitchAction.NONE, decideSwitch(true, true, GBOARD, true))

    @Test fun disconnectOnCapsImeRestores() =
        assertEquals(SwitchAction.RESTORE, decideSwitch(true, false, CAPS_IME, true))

    @Test fun disconnectOnSamsungNothing() =
        assertEquals(SwitchAction.NONE, decideSwitch(true, false, SAMSUNG_KEYBOARD, true))

    @Test fun capsImeDisabledNothing() =
        assertEquals(SwitchAction.NONE, decideSwitch(false, true, GBOARD, false))

    @Test fun nothingConnectedNothing() =
        assertEquals(SwitchAction.NONE, decideSwitch(false, false, GBOARD, true))
}
