package com.mms.capsime

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

// Мастер настройки: четыре шага от включения способа ввода до проверки набора. Не просит разрешений и службу —
// режим автопереключения выбирается на экране настроек. Экраны языков и записи бинда открываются отдельными активити.
class OnboardingActivity : Activity() {
    private var step = WizardStep.INPUT_METHOD
    private var openedSettings = false
    private lateinit var progress: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var content: LinearLayout
    private lateinit var back: Button
    private lateinit var skip: Button
    private lateinit var next: Button
    private val testField by lazy { EditText(this).apply { setHint(R.string.wizard_check_hint) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        progress = findViewById(R.id.progress)
        title = findViewById(R.id.title)
        body = findViewById(R.id.body)
        content = findViewById(R.id.content)
        back = findViewById(R.id.back)
        skip = findViewById(R.id.skip)
        next = findViewById(R.id.next)
        step = savedInstanceState?.getInt(STATE_STEP)?.let { WizardStep.entries[it] }
            ?: intent.getStringExtra(EXTRA_STEP)?.let { n -> WizardStep.entries.firstOrNull { it.name == n } }
            ?: WizardStep.INPUT_METHOD
        back.setOnClickListener { go(WizardStep.entries[step.ordinal - 1]) }
        skip.setOnClickListener { advance() }
        next.setOnClickListener { advance() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_STEP, step.ordinal)
    }

    override fun onResume() {
        super.onResume()
        // Вернулись из системных настроек с включённой Caps IME — идём дальше сами.
        if (step == WizardStep.INPUT_METHOD && openedSettings && Devices.capsEnabled(this)) {
            openedSettings = false
            step = WizardStep.LAYOUTS
        }
        render()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Системное окно выбора клавиатуры закрылось: текущая клавиатура могла измениться.
        if (hasFocus && step == WizardStep.CHECK) render()
    }

    private fun go(to: WizardStep) {
        step = to
        render()
    }

    private fun advance() {
        when (step) {
            WizardStep.CHECK -> {
                Prefs.setWizardDone(this, true)
                finish()
                return
            }
            WizardStep.LAYOUTS, WizardStep.HOTKEYS -> Prefs.addWizardPassed(this, step)
            WizardStep.INPUT_METHOD -> {}
        }
        go(WizardStep.entries[step.ordinal + 1])
    }

    private fun render() {
        progress.text = getString(R.string.wizard_progress, step.ordinal + 1, WizardStep.entries.size)
        content.removeAllViews()
        when (step) {
            WizardStep.INPUT_METHOD -> renderInputMethod()
            WizardStep.LAYOUTS -> renderLayouts()
            WizardStep.HOTKEYS -> renderHotkeys()
            WizardStep.CHECK -> renderCheck()
        }
        back.visibility = if (step == WizardStep.INPUT_METHOD) View.GONE else View.VISIBLE
        skip.visibility = if (step == WizardStep.LAYOUTS || step == WizardStep.HOTKEYS) View.VISIBLE else View.GONE
        next.setText(if (step == WizardStep.CHECK) R.string.wizard_finish else R.string.wizard_next)
        next.isEnabled = step != WizardStep.INPUT_METHOD || Devices.capsEnabled(this)
    }

    private fun renderInputMethod() {
        title.setText(R.string.wizard_input_title)
        body.setText(R.string.wizard_input_body)
        content.addView(TextView(this).apply { setText(R.string.wizard_no_internet) })
        content.addView(Button(this).apply {
            setText(R.string.wizard_open_ime_settings)
            setOnClickListener {
                openedSettings = true
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        })
        content.addView(TextView(this).apply {
            setText(if (Devices.capsEnabled(context)) R.string.wizard_caps_on else R.string.wizard_caps_off)
        })
    }

    private fun renderLayouts() {
        title.setText(R.string.wizard_layouts_title)
        body.setText(R.string.wizard_layouts_body)
        val keyboards = Devices.keyboards(this).distinctBy { it.descriptor }
        if (keyboards.isEmpty()) {
            content.addView(TextView(this).apply { setText(R.string.wizard_connect_keyboard) })
        }
        for (k in keyboards) {
            content.addView(Button(this).apply {
                text = getString(R.string.wizard_pick_languages, k.name)
                setOnClickListener {
                    startActivity(
                        Intent(this@OnboardingActivity, LanguagesActivity::class.java)
                            .putExtra(LanguagesActivity.EXTRA_KEY, k.descriptor)
                            .putExtra(LanguagesActivity.EXTRA_NAME, k.name)
                    )
                }
            })
        }
    }

    private fun renderHotkeys() {
        title.setText(R.string.wizard_hotkeys_title)
        body.setText(R.string.wizard_hotkeys_body)
        val binds = Prefs.binds(this)
        content.addView(TextView(this).apply {
            text = if (binds.isEmpty()) getString(R.string.hotkeys_none)
            else binds.joinToString("\n") { getString(R.string.bind_row, triggerName(it.trigger, words = keyWords(context)), actionLabel(context, it.action)) }
        })
        content.addView(Button(this).apply {
            setText(R.string.wizard_add_hotkey)
            setOnClickListener { startActivity(Intent(this@OnboardingActivity, BindRecorderActivity::class.java)) }
        })
    }

    private fun renderCheck() {
        title.setText(R.string.wizard_check_title)
        body.setText(R.string.wizard_check_body)
        content.addView(testField)
        val capsCurrent = Prefs.currentIme(this) == CAPS_IME
        content.addView(TextView(this).apply {
            setText(if (capsCurrent) R.string.wizard_caps_current else R.string.wizard_caps_not_current)
        })
        if (!capsCurrent) {
            content.addView(Button(this).apply {
                setText(R.string.wizard_choose_keyboard)
                setOnClickListener { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
            })
        }
        if (!Devices.hasKeyboard(this)) {
            content.addView(TextView(this).apply { setText(R.string.wizard_check_need_keyboard) })
        }
    }

    companion object {
        const val EXTRA_STEP = "step"
        private const val STATE_STEP = "step"
    }
}
