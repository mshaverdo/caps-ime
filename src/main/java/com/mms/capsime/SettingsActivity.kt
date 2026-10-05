package com.mms.capsime

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings

// Ярлык в лаунчере: без него Secure Folder не показывает приложение в «Добавить приложения».
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        finish()
    }
}
