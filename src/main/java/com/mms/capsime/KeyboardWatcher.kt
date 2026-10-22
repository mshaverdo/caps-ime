package com.mms.capsime

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice

// Bluetooth-клавиатура или обложка с клавиатурой подключилась — Caps IME, отключилась — Gboard.
// Нужны WRITE_SECURE_SETTINGS и BLUETOOTH_CONNECT, выданные через adb (см. README).
class KeyboardWatcher : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pogo = intent.action == POGO_KEYBOARD_CHANGED
        if (!pogo) {
            // Наушники, часы и прочее не трогаем — только Bluetooth-клавиатуры.
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            val cls = try { device?.bluetoothClass } catch (_: SecurityException) { null } ?: return
            if (cls.majorDeviceClass != BluetoothClass.Device.Major.PERIPHERAL || cls.deviceClass and KEYBOARD_BIT == 0) return
        }

        val pending = goAsync()
        // Устройство ввода появляется не сразу после ACL-соединения.
        // Событие обложки система шлёт, когда список устройств уже обновлён.
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                setIme(context, if (hasPhysicalKeyboard(context)) CAPS_IME else GBOARD)
            } finally {
                pending.finish()
            }
        }, if (pogo) 0L else DELAY_MS)
    }

    companion object {
        const val CAPS_IME = "com.mms.capsime/.CapsImeService"
        const val GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
        // Samsung шлёт его при присоединении и отсоединении Book Cover Keyboard (pogo-контакты).
        private const val POGO_KEYBOARD_CHANGED = "com.samsung.android.input.POGO_KEYBOARD_CHANGED"
        private const val DELAY_MS = 2000L
        private const val KEYBOARD_BIT = 0x40 // Peripheral: keyboard (0x0540, 0x05C0 — клавиатура с мышью)

        // Через настройку, а не switchInputMethod: на One UI 8 тот бросает «Unknown id» для Gboard.
        fun setIme(context: Context, ime: String) {
            try {
                Settings.Secure.putString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, ime)
            } catch (_: SecurityException) {
                // Разрешение не выдано — ничего не переключаем.
            }
        }

        fun hasPhysicalKeyboard(context: Context): Boolean {
            val im = context.getSystemService(InputManager::class.java)
            return im.inputDeviceIds.any { id ->
                val d = im.getInputDevice(id) ?: return@any false
                !d.isVirtual && d.isExternal && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            }
        }
    }
}
