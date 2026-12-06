package com.mms.capsime

import com.mms.capsime.WizardStep.CHECK
import com.mms.capsime.WizardStep.HOTKEYS
import com.mms.capsime.WizardStep.INPUT_METHOD
import com.mms.capsime.WizardStep.LAYOUTS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartStepTest {
    @Test fun doneButCapsDisabledOpensInputMethod() =
        assertEquals(INPUT_METHOD, startStep(capsEnabled = false, done = true, passed = setOf(LAYOUTS, HOTKEYS)))

    @Test fun doneAndCapsEnabledOpensSettings() =
        assertNull(startStep(capsEnabled = true, done = true, passed = setOf(LAYOUTS, HOTKEYS)))

    @Test fun firstRunOpensInputMethod() =
        assertEquals(INPUT_METHOD, startStep(capsEnabled = false, done = false, passed = emptySet()))

    @Test fun capsEnabledNothingPassedOpensLayouts() =
        assertEquals(LAYOUTS, startStep(capsEnabled = true, done = false, passed = emptySet()))

    @Test fun layoutsPassedOpensHotkeys() =
        assertEquals(HOTKEYS, startStep(capsEnabled = true, done = false, passed = setOf(LAYOUTS)))

    @Test fun hotkeysPassedAloneOpensLayouts() =
        assertEquals(LAYOUTS, startStep(capsEnabled = true, done = false, passed = setOf(HOTKEYS)))

    @Test fun bothPassedOpensCheck() =
        assertEquals(CHECK, startStep(capsEnabled = true, done = false, passed = setOf(LAYOUTS, HOTKEYS)))
}
