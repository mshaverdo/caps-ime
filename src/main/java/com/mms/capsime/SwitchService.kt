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
    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = sync()
        override fun onInputDeviceRemoved(deviceId: Int) = sync()
        override fun onInputDeviceChanged(deviceId: Int) = sync()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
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
        when (Devices.evaluate(this).action) {
            SwitchAction.ENABLE -> {
                Prefs.rememberCurrentScreenIme(this)
                // Отказ системы заменяем уведомлением режима уведомления.
                if (!switchTo(CAPS_IME)) KeyboardWatcher.showNotification(this)
            }
            SwitchAction.RESTORE -> {
                val enabled = getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.id }
                pickScreenIme(Prefs.rememberedScreenIme(this), enabled, CAPS_IME)?.let { switchTo(it) }
            }
            SwitchAction.NONE -> {}
        }
    }

    private fun switchTo(id: String): Boolean {
        val ok = softKeyboardController.switchToInputMethod(id)
        Log.i("CapsIme", "switchToInputMethod($id) = $ok")
        return ok
    }
}
