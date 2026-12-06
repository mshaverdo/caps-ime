package com.mms.capsime

import android.content.ClipboardManager
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.hardware.input.InputManager
import android.util.Log
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype

class CapsImeService : InputMethodService() {

    // Первый onStartInput после создания службы: до него switchInputMethod система игнорирует.
    private var startedOnce = false

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            val d = InputDevice.getDevice(deviceId) ?: return
            if (isKeyboard(Devices.snapshot(d)) && Prefs.currentIme(this@CapsImeService) == CAPS_IME) {
                switchToVariant(Prefs.layoutSet(this@CapsImeService, d.descriptor).default)
            }
        }

        override fun onInputDeviceRemoved(deviceId: Int) {}
        override fun onInputDeviceChanged(deviceId: Int) {}
    }

    private val machine = HotkeyMachine()

    // Копия биндов в памяти: путь нажатия не читает диск. Обновляется по изменению настроек.
    @Volatile private var binds: List<Bind> = DEFAULT_BINDS
    @Volatile private var shiftCapsOriginal = true
    @Volatile private var rules: RuleTable = buildTable(DEFAULT_RULES)
    // Клавиши, нажатие которых сработало правилом: их отпускание поглощается независимо от модификаторов.
    private val ruleKeys = HashSet<Int>()
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> loadBinds() }

    private fun loadBinds() {
        binds = Prefs.binds(this)
        shiftCapsOriginal = Prefs.shiftCapsOriginal(this)
    }

    override fun onCreate() {
        super.onCreate()
        loadBinds()
        Prefs.listen(this, prefsListener)
        syncEnabledSubtypes(this)
        getSystemService(InputManager::class.java).registerInputDeviceListener(deviceListener, null)
    }

    override fun onDestroy() {
        Prefs.unlisten(this, prefsListener)
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(deviceListener)
        super.onDestroy()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        machine.resetSession()
        // Правки правил действуют со следующего входа в поле ввода (design.md, решение 10).
        rules = buildTable(Prefs.rules(this))
        attribute?.packageName?.takeIf { it != packageName }?.let { Prefs.addSeenPackage(this, it) }
        if (!startedOnce) {
            startedOnce = true
            val keyboards = Devices.keyboards(this)
            if (keyboards.size == 1) switchToVariant(Prefs.layoutSet(this, keyboards[0].descriptor).default)
        }
        updateIndicator(getSystemService(InputMethodManager::class.java).currentInputMethodSubtype)
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        updateIndicator(newSubtype)
    }

    // Значок кода языка в строке состояния; язык берётся из каталога по хэшу сабтайпа.
    private fun updateIndicator(subtype: InputMethodSubtype?) {
        val lang = subtype?.let { Catalog.bySubtypeHash(it.hashCode()) }?.lang
        runCatching {
            if (lang == null || !Prefs.indicator(this)) hideStatusIcon() else showStatusIcon(Catalog.languageIcon(lang))
        }
    }

    override fun onCreateInputView(): View? = null

    // Поле ввода просит экранную клавиатуру, а физической нет — уступаем ввод экранной клавиатуре.
    override fun onEvaluateInputViewShown(): Boolean {
        Devices.register(this)
        val mode = Prefs.mode(this)
        if ((mode == Mode.NOTIFY || mode == Mode.ACCESSIBILITY) && !Devices.hasKeyboard(this)) {
            val imm = getSystemService(InputMethodManager::class.java)
            val id = pickScreenIme(Prefs.rememberedScreenIme(this), imm.enabledInputMethodList.map { it.id }, CAPS_IME)
            if (id == null) {
                imm.showInputMethodPicker()
            } else {
                runCatching { switchInputMethod(id) }.onFailure {
                    Log.w("CapsIme", "switchInputMethod($id) failed", it)
                    imm.showInputMethodPicker()
                }
            }
        }
        return false
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // ВРЕМЕННО (tasks.md 1.1): убрать в 1.7 после проверок владельца.
        Log.d("CapsImeKeys", "down key=$keyCode scan=${event.scanCode} meta=${Integer.toHexString(event.metaState)} rep=${event.repeatCount} dev=${event.deviceId}")
        return handleKey(event, true)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        // ВРЕМЕННО (tasks.md 1.1): убрать в 1.7 после проверок владельца.
        Log.d("CapsImeKeys", "up key=$keyCode scan=${event.scanCode} meta=${Integer.toHexString(event.metaState)} rep=${event.repeatCount} dev=${event.deviceId}")
        return handleKey(event, false)
    }

    // Защита и замер обёрнуты вокруг всего: автомат биндов, затем remapShortcut для непоглощённого.
    private fun handleKey(event: KeyEvent, down: Boolean): Boolean = guardedKey(
        handler = {
            if (RecorderState.active) {
                false
            } else {
                val step = machine.feed(KeyIn(down, event.keyCode, event.scanCode, event.metaState, event.repeatCount)) {
                    resolveTrigger(binds, it, shiftCapsOriginal)
                }
                step.verdict?.action?.let { perform(it, event.deviceId) }
                step.consume || remapShortcut(event)
            }
        },
        reset = { machine.reset() },
        warn = { msg, t -> Log.w("CapsIme", msg, t) },
    )

    // Правила сочетаний (Alt+X/C/V, Alt+Backspace и пользовательские), затем Ctrl/Alt в RU латиницей.
    private fun remapShortcut(e: KeyEvent): Boolean {
        if (KeyEvent.isModifierKey(e.keyCode)) return false
        val ic = currentInputConnection ?: return false

        // Отпускание клавиши, нажатие которой сработало правилом, поглощается независимо от модификаторов.
        if (e.action == KeyEvent.ACTION_UP && ruleKeys.remove(e.keyCode)) return true

        // В полях самого Caps IME и в поле пароля правил нет.
        val info = currentInputEditorInfo
        val skipRules = info == null || info.packageName == packageName || isPasswordInput(info.inputType)
        val rule = if (skipRules || e.action != KeyEvent.ACTION_DOWN) null
        else pickRule(rules, info?.packageName, Combo(modsOf(e.metaState), e.keyCode))
        if (rule != null) {
            ruleKeys.add(e.keyCode)
            runRule(ic, rule, e.repeatCount)
            return true
        }

        if (!e.isCtrlPressed && !e.isAltPressed) return false

        // В RU символ клавиши кириллический, и C-ф вместо C-a терминал не понимает.
        // Пересылаем событие от виртуальной клавиатуры: её раскладка латинская.
        val ru = getSystemService(InputMethodManager::class.java)
            .currentInputMethodSubtype?.languageTag?.startsWith("ru") == true
        if (!ru) return false
        ic.sendKeyEvent(
            KeyEvent(
                e.downTime, e.eventTime, e.action, e.keyCode, e.repeatCount, e.metaState,
                KeyCharacterMap.VIRTUAL_KEYBOARD, e.scanCode, e.flags, e.source
            )
        )
        return true
    }

    // «Отправить нажатия» — на каждое нажатие с автоповтором, остальное — на первое.
    private fun runRule(ic: InputConnection, rule: Rule, repeat: Int) {
        if (rule.action == ShortcutAction.SEND_KEYS) {
            for (t in rule.targets) sendCombo(ic, t)
            return
        }
        if (repeat > 0) return
        when (rule.action) {
            // IME живёт в основном профиле, поэтому в Secure Folder вставляется буфер основного профиля.
            ShortcutAction.CUT -> ic.performContextMenuAction(android.R.id.cut)
            ShortcutAction.COPY -> ic.performContextMenuAction(android.R.id.copy)
            ShortcutAction.PASTE -> ic.performContextMenuAction(android.R.id.paste)
            ShortcutAction.PASTE_TYPED -> pasteAsTyped(ic)
            else -> {}
        }
    }

    // Событие от виртуальной клавиатуры (латинская раскладка), модификаторы — в metaState.
    private fun sendCombo(ic: InputConnection, c: Combo) {
        val now = SystemClock.uptimeMillis()
        val meta = metaOf(c.mods)
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            ic.sendKeyEvent(KeyEvent(now, now, action, c.keyCode, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0))
        }
    }

    private fun pasteAsTyped(ic: InputConnection) {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)
        if (text.isNullOrEmpty()) return
        if ('\n' !in text) {
            ic.commitText(text, 1)
            return
        }
        // Многострочный текст — bracketed paste, иначе shell выполнит его построчно.
        // ESC из commitText Termius выбрасывает, поэтому шлём его нажатием клавиши.
        ic.beginBatchEdit()
        tap(ic, KeyEvent.KEYCODE_ESCAPE)
        ic.commitText("[200~$text", 1)
        tap(ic, KeyEvent.KEYCODE_ESCAPE)
        ic.commitText("[201~", 1)
        ic.endBatchEdit()
    }

    private fun tap(ic: InputConnection, keyCode: Int) {
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    // switchToNextInputMethod на One UI 8 возвращает false, поэтому переключаем сабтайп сами.
    // Действует на набор клавиатуры, с которой пришло нажатие; неизвестное устройство — набор по умолчанию.
    private fun perform(action: BindAction, deviceId: Int) {
        val imm = getSystemService(InputMethodManager::class.java)
        val set = Prefs.layoutSet(this, InputDevice.getDevice(deviceId)?.descriptor).variants
        val current = imm.currentInputMethodSubtype?.let { Catalog.bySubtypeHash(it.hashCode()) }?.id
        targetVariant(action, set, current)?.let { switchToVariant(it) }
    }

    private fun switchToVariant(id: String) {
        val variant = Catalog.byId(id) ?: return
        val imm = getSystemService(InputMethodManager::class.java)
        if (imm.currentInputMethodSubtype?.hashCode() == variant.subtypeId) return
        val imi = imm.inputMethodList.firstOrNull { it.packageName == packageName } ?: return
        val subtype = (0 until imi.subtypeCount).map { imi.getSubtypeAt(it) }.firstOrNull { it.hashCode() == variant.subtypeId } ?: return
        // Если IME выключена в системе (например, после удаления копии из Secure Folder),
        // switchInputMethod бросает RuntimeException — не роняем из-за этого ввод.
        runCatching { switchInputMethod(imi.id, subtype) }
    }

}
