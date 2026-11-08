package com.mms.capsime

import android.accessibilityservice.AccessibilityService
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

// Служба специальных возможностей нужна только ради softKeyboardController.switchToInputMethod:
// события экрана она не читает.
class SwitchService : AccessibilityService() {
    private var lastHasKeyboard: Boolean? = null

    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = sync()
        override fun onInputDeviceRemoved(deviceId: Int) = sync()
        override fun onInputDeviceChanged(deviceId: Int) = sync()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lastHasKeyboard = null
        getSystemService(InputManager::class.java).registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        sync()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(listener)
    }

    private fun sync() {
        if (Prefs.mode(this) != Mode.ACCESSIBILITY) return
        val has = KeyboardWatcher.hasPhysicalKeyboard(this)
        if (has == lastHasKeyboard) return
        lastHasKeyboard = has
        val current = Prefs.currentIme(this)
        if (has) {
            if (current != CAPS_IME) {
                Prefs.rememberCurrentScreenIme(this)
                switchTo(CAPS_IME)
            }
        } else if (current == CAPS_IME) {
            val enabled = getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.id }
            pickScreenIme(Prefs.rememberedScreenIme(this), enabled, CAPS_IME)?.let { switchTo(it) }
        }
    }

    private fun switchTo(id: String) {
        val ok = softKeyboardController.switchToInputMethod(id)
        Log.i("CapsIme", "switchToInputMethod($id) = $ok")
    }
}
