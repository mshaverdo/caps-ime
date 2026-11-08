package com.mms.capsime

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView

// Экран приложения: выбор режима автопереключения и всё, что нужно для выбранного режима.
// Он же значок в лаунчере: без него Secure Folder не показывает приложение в «Добавить приложения».
class SettingsActivity : Activity() {
    private lateinit var modes: RadioGroup
    private lateinit var status: TextView
    private lateinit var action: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        modes = findViewById(R.id.modes)
        status = findViewById(R.id.status)
        action = findViewById(R.id.action)

        modes.check(radioFor(Prefs.mode(this)))
        modes.setOnCheckedChangeListener { _, id ->
            Prefs.setMode(this, modeFor(id))
            refresh()
        }
        findViewById<Button>(R.id.system_settings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        when (Prefs.mode(this)) {
            Mode.ACCESSIBILITY -> {
                val on = serviceEnabled()
                status.setText(if (on) R.string.status_service_on else R.string.status_service_off)
                action.visibility = if (on) View.GONE else View.VISIBLE
                action.setText(R.string.action_enable_service)
                action.setOnClickListener { showConsent() }
            }
            Mode.NOTIFY -> {
                val runtimeMissing = !granted(Manifest.permission.POST_NOTIFICATIONS) || !granted(Manifest.permission.BLUETOOTH_CONNECT)
                val missing = buildList {
                    if (!granted(Manifest.permission.POST_NOTIFICATIONS)) add(getString(R.string.permission_notifications))
                    if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) add(getString(R.string.permission_nearby))
                    if (!Settings.canDrawOverlays(this@SettingsActivity)) add(getString(R.string.permission_overlay))
                }
                status.text = if (missing.isEmpty()) getString(R.string.status_permissions_ok)
                else getString(R.string.status_missing, missing.joinToString(", "))
                action.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
                action.setText(R.string.action_grant)
                action.setOnClickListener {
                    // Обычные разрешения — системным диалогом; «Поверх других приложений» выдаётся только в настройках.
                    if (runtimeMissing) {
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.BLUETOOTH_CONNECT), 1)
                    } else {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    }
                }
            }
            Mode.OFF -> {
                status.setText(R.string.status_off)
                action.visibility = View.GONE
            }
        }
    }

    private fun showConsent() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_title)
            .setMessage(R.string.dialog_message)
            .setPositiveButton(R.string.dialog_go) { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun serviceEnabled(): Boolean {
        val me = ComponentName(this, SwitchService::class.java)
        val list = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun radioFor(mode: Mode) = when (mode) {
        Mode.ACCESSIBILITY -> R.id.mode_accessibility
        Mode.NOTIFY -> R.id.mode_notify
        Mode.OFF -> R.id.mode_off
    }

    private fun modeFor(id: Int) = when (id) {
        R.id.mode_accessibility -> Mode.ACCESSIBILITY
        R.id.mode_notify -> Mode.NOTIFY
        else -> Mode.OFF
    }
}
