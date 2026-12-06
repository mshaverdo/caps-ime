package com.mms.capsime

import android.view.InputDevice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardFilterTest {
    private val keyboard = DeviceSnapshot(
        descriptor = "d", name = "Cover", isVirtual = false, isExternal = true,
        isAlphabetic = true, sources = InputDevice.SOURCE_KEYBOARD, isEnabled = true,
    )

    @Test fun externalAlphabeticIsKeyboard() = assertTrue(isKeyboard(keyboard))
    @Test fun withDpadKeysIsKeyboard() =
        assertTrue(isKeyboard(keyboard.copy(sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD)))
    @Test fun virtualIsNot() = assertFalse(isKeyboard(keyboard.copy(isVirtual = true)))
    @Test fun builtInIsNot() = assertFalse(isKeyboard(keyboard.copy(isExternal = false)))
    @Test fun nonAlphabeticIsNot() = assertFalse(isKeyboard(keyboard.copy(isAlphabetic = false)))
    @Test fun gamepadIsNot() =
        assertFalse(isKeyboard(keyboard.copy(sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_GAMEPAD)))
    @Test fun joystickIsNot() =
        assertFalse(isKeyboard(keyboard.copy(sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_JOYSTICK)))
    @Test fun disabledIsNot() = assertFalse(isKeyboard(keyboard.copy(isEnabled = false)))
}
