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
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView

// Экран приложения: выбор режима автопереключения и всё, что нужно для выбранного режима.
// Он же значок в лаунчере: без него Secure Folder не показывает приложение в «Добавить приложения».
class SettingsActivity : Activity() {
    private lateinit var modes: RadioGroup
    private lateinit var status: TextView
    private lateinit var action: Button
    private lateinit var devices: LinearLayout
    private lateinit var capsDisabled: TextView
    private lateinit var bindList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        modes = findViewById(R.id.modes)
        status = findViewById(R.id.status)
        action = findViewById(R.id.action)
        devices = findViewById(R.id.devices)
        capsDisabled = findViewById(R.id.caps_disabled)

        modes.check(radioFor(Prefs.mode(this)))
        modes.setOnCheckedChangeListener { _, id ->
            Prefs.setMode(this, modeFor(id))
            Devices.resync(this)
            refresh()
        }
        findViewById<Switch>(R.id.indicator).apply {
            isChecked = Prefs.indicator(this@SettingsActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setIndicator(this@SettingsActivity, on) }
        }
        bindList = findViewById(R.id.binds)
        findViewById<Button>(R.id.bind_add).setOnClickListener {
            startActivity(Intent(this, BindRecorderActivity::class.java))
        }
        findViewById<Switch>(R.id.shift_caps).apply {
            isChecked = Prefs.shiftCapsOriginal(this@SettingsActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setShiftCapsOriginal(this@SettingsActivity, on) }
        }
        findViewById<Button>(R.id.shortcuts_open).setOnClickListener {
            startActivity(Intent(this, ShortcutsActivity::class.java))
        }
        findViewById<Button>(R.id.system_settings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.wizard_open).setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java).putExtra(OnboardingActivity.EXTRA_STEP, WizardStep.INPUT_METHOD.name))
        }
        findViewById<Button>(R.id.privacy_policy).apply {
            // Адрес политики появляется после её публикации (tasks.md 7.3, 7.4); до этого пункт скрыт.
            visibility = if (PRIVACY_URL.isEmpty()) View.GONE else View.VISIBLE
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
        }
        if (savedInstanceState == null) {
            startStep(Devices.capsEnabled(this), Prefs.wizardDone(this), Prefs.wizardPassed(this))?.let {
                startActivity(Intent(this, OnboardingActivity::class.java).putExtra(OnboardingActivity.EXTRA_STEP, it.name))
            }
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
        Devices.register(this)
        refreshStatus()
        refreshDevices()
        refreshBinds()
    }

    private fun refreshBinds() {
        bindList.removeAllViews()
        val binds = Prefs.binds(this)
        if (binds.isEmpty()) bindList.addView(TextView(this).apply { setText(R.string.hotkeys_none) })
        for (b in binds) {
            bindList.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = getString(R.string.bind_row, triggerName(b.trigger, words = keyWords(context)), actionLabel(context, b.action))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Button(context).apply {
                    setText(R.string.hotkeys_remove)
                    setOnClickListener {
                        Prefs.setBinds(this@SettingsActivity, Prefs.binds(this@SettingsActivity) - b)
                        refreshBinds()
                    }
                })
            })
        }
    }

    private fun refreshStatus() {
        val auto = Prefs.mode(this) != Mode.OFF
        capsDisabled.visibility = if (auto && !Devices.capsEnabled(this)) View.VISIBLE else View.GONE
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

    private fun refreshDevices() {
        devices.removeAllViews()
        val auto = Prefs.mode(this) != Mode.OFF
        val bonded = if (auto) Devices.bondedKeyboardNames(this) else null
        val rows = buildRows(
            Devices.keyboards(this).map { it.descriptor to it.name }, Prefs.seen(this), bonded, Prefs.selected(this), auto,
        )
        for (row in rows) {
            val state = getString(
                when (row.state) {
                    RowState.CONNECTED -> R.string.device_connected
                    RowState.DISCONNECTED -> R.string.device_disconnected
                    RowState.PAIRED -> R.string.device_paired
                }
            )
            val label = "${row.name} — $state"
            if (row.checkable && row.key != null) {
                devices.addView(CheckBox(this).apply {
                    text = getString(R.string.devices_auto) + ": " + label
                    isChecked = row.checked
                    setOnCheckedChangeListener { _, on ->
                        Prefs.setSelected(this@SettingsActivity, row.key, on)
                        Devices.resync(this@SettingsActivity)
                    }
                })
            } else {
                devices.addView(TextView(this).apply {
                    text = if (row.state == RowState.PAIRED) label + "\n" + getString(R.string.device_paired_hint) else label
                    setPadding(0, 16, 0, 16)
                })
            }
            // Набор языков есть только у клавиатур с дескриптором.
            if (row.key != null) {
                devices.addView(Button(this).apply {
                    setText(R.string.action_languages)
                    setOnClickListener {
                        startActivity(
                            Intent(this@SettingsActivity, LanguagesActivity::class.java)
                                .putExtra(LanguagesActivity.EXTRA_KEY, row.key)
                                .putExtra(LanguagesActivity.EXTRA_NAME, row.name)
                        )
                    }
                })
            }
        }
        if (auto && bonded == null) {
            devices.addView(TextView(this).apply { setText(R.string.devices_need_nearby) })
            devices.addView(Button(this).apply {
                setText(R.string.devices_grant_nearby)
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 2) }
            })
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

    companion object {
        const val PRIVACY_URL = ""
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
