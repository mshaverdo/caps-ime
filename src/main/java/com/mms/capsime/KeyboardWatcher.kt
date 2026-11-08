package com.mms.capsime

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice

// Режим «Уведомление»: Bluetooth-клавиатура или обложка с клавиатурой подключилась —
// показываем уведомление с выбором Caps IME, отключилась — убираем его.
class KeyboardWatcher : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // В режиме «Специальные возможности» работает служба, в «Выкл» ничего не делаем.
        if (Prefs.mode(context) != Mode.NOTIFY) return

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
                if (hasPhysicalKeyboard(context) && Prefs.currentIme(context) != CAPS_IME) {
                    Prefs.rememberCurrentScreenIme(context)
                    // Уведомление — запасной путь: если One UI не даст открыть окно из фона, останется оно.
                    // Открывшийся выбор клавиатуры уведомление снимает.
                    showNotification(context)
                    // С правом «Поверх других приложений» Android разрешает открыть окно из фона.
                    if (Settings.canDrawOverlays(context)) {
                        context.startActivity(Intent(context, PickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                } else {
                    context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
                }
            } finally {
                pending.finish()
            }
        }, if (pogo) 0L else DELAY_MS)
    }

    private fun showNotification(context: Context) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, PickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = android.app.Notification.Builder(context, CHANNEL_ID)
            // Адаптивная иконка маленькой иконкой уведомления не годится — берём её передний план.
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notification_title))
            .setContentText(context.getString(R.string.notification_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID, n)
    }

    companion object {
        // Samsung шлёт его при присоединении и отсоединении Book Cover Keyboard (pogo-контакты).
        private const val POGO_KEYBOARD_CHANGED = "com.samsung.android.input.POGO_KEYBOARD_CHANGED"
        private const val DELAY_MS = 2000L
        private const val KEYBOARD_BIT = 0x40 // Peripheral: keyboard (0x0540, 0x05C0 — клавиатура с мышью)
        private const val CHANNEL_ID = "keyboard_connected"
        const val NOTIFICATION_ID = 1

        fun hasPhysicalKeyboard(context: Context): Boolean {
            val im = context.getSystemService(InputManager::class.java)
            return im.inputDeviceIds.any { id ->
                val d = im.getInputDevice(id) ?: return@any false
                !d.isVirtual && d.isExternal && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            }
        }
    }
}
