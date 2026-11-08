package com.mms.capsime

import android.app.Activity
import android.app.NotificationManager
import android.os.Bundle
import android.view.inputmethod.InputMethodManager

// Прозрачная активити: показывает системный выбор клавиатуры и закрывается, когда выбор закрыт.
class PickerActivity : Activity() {
    private var shown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSystemService(NotificationManager::class.java).cancel(KeyboardWatcher.NOTIFICATION_ID)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (shown) {
            finish()
            return
        }
        shown = true
        // ponytail: задержка 300 мс — система регистрирует окно как текущее чуть позже onWindowFocusChanged
        // и до этого отклоняет показ выбора («Ignoring showInputMethodPickerFromClient»).
        window.decorView.postDelayed({
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            // Выбор не показался — окно так и осталось в фокусе; прозрачный экран не держим.
            window.decorView.postDelayed({ if (hasWindowFocus()) finish() }, 1000)
        }, 300)
    }
}
