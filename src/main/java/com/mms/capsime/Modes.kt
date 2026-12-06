package com.mms.capsime

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.provider.Settings
import android.view.InputDevice
import android.view.inputmethod.InputMethodManager
import org.json.JSONObject

enum class Mode { ACCESSIBILITY, NOTIFY, OFF }

const val CAPS_IME = "com.mms.capsime/.CapsImeService"
const val GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
const val SAMSUNG_KEYBOARD = "com.samsung.android.honeyboard/.service.HoneyBoardService"

// Экранная клавиатура, на которую уступаем ввод: запомненная, затем Gboard, Samsung, первая из списка.
fun pickScreenIme(remembered: String?, enabled: List<String>, self: String): String? {
    val candidates = enabled.filter { it != self }
    return when {
        remembered != null && remembered in candidates -> remembered
        GBOARD in candidates -> GBOARD
        SAMSUNG_KEYBOARD in candidates -> SAMSUNG_KEYBOARD
        else -> candidates.firstOrNull()
    }
}

enum class WizardStep { INPUT_METHOD, LAYOUTS, HOTKEYS, CHECK }

// Шаг мастера при запуске; null — открыть экран настроек. Caps IME выключена — всегда «Способ ввода»;
// иначе завершённый мастер не открывается, а незавершённый продолжается с первого непройденного шага.
fun startStep(capsEnabled: Boolean, done: Boolean, passed: Set<WizardStep>): WizardStep? = when {
    !capsEnabled -> WizardStep.INPUT_METHOD
    done -> null
    WizardStep.LAYOUTS !in passed -> WizardStep.LAYOUTS
    WizardStep.HOTKEYS !in passed -> WizardStep.HOTKEYS
    else -> WizardStep.CHECK
}

// Набор языков клавиатуры по умолчанию: его получает клавиатура без своего набора.
val DEFAULT_LAYOUT_SET = listOf("en_us", "ru")

// variants — идентификаторы вариантов в порядке перебора, default — один из них.
data class LayoutSet(val variants: List<String>, val default: String)

// Сохранённое -> рабочий набор: неизвестные идентификаторы и повторы выбрасываются, пустой набор заменяется
// набором по умолчанию, язык по умолчанию вне набора заменяется первым элементом.
fun resolveLayoutSet(stored: List<String>?, storedDefault: String?): LayoutSet {
    val variants = stored.orEmpty().filter { Catalog.byId(it) != null }.distinct().ifEmpty { DEFAULT_LAYOUT_SET }
    return LayoutSet(variants, storedDefault?.takeIf { it in variants } ?: variants.first())
}

// Следующий вариант набора по кругу; текущий вне набора — первый вариант набора.
fun nextVariant(set: List<String>, current: String?): String {
    val i = set.indexOf(current)
    return if (i < 0) set.first() else set[(i + 1) % set.size]
}

// Предыдущий вариант набора по кругу; текущий вне набора — первый вариант набора.
fun prevVariant(set: List<String>, current: String?): String {
    val i = set.indexOf(current)
    return if (i < 0) set.first() else set[(i - 1 + set.size) % set.size]
}

// Цель действия бинда над набором; null — вариант X вне набора, ничего не менять.
fun targetVariant(action: BindAction, set: List<String>, current: String?): String? = when (action.type) {
    ActionType.NEXT -> nextVariant(set, current)
    ActionType.PREV -> prevVariant(set, current)
    ActionType.VARIANT -> action.variant?.takeIf { it in set }
}

// Варианты, которые должны быть включены у системы: все наборы и набор по умолчанию, в порядке каталога.
fun unionVariants(sets: Collection<List<String>>): List<String> {
    val all = sets.flatten().toSet() + DEFAULT_LAYOUT_SET
    return Catalog.variants.map { it.id }.filter { it in all }
}

// Снимок свойств устройства ввода: фильтр ниже не зависит от Android.
data class DeviceSnapshot(
    val descriptor: String,
    val name: String,
    val isVirtual: Boolean,
    val isExternal: Boolean,
    val isAlphabetic: Boolean,
    val sources: Int,
    val isEnabled: Boolean,
)

// Клавиатура для списка, автопереключения и уступки ввода. SOURCE_DPAD не отсекаем: его объявляет обложка.
// Источники сравниваем с маской целиком: SOURCE_GAMEPAD содержит бит класса BUTTON, общий с клавиатурой.
fun isKeyboard(d: DeviceSnapshot): Boolean =
    !d.isVirtual && d.isExternal && d.isAlphabetic && d.isEnabled &&
        d.sources and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD &&
        d.sources and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK

enum class SwitchAction { ENABLE, RESTORE, NONE }

// Переключаем только на переходе «было/стало подключено выбранное устройство».
fun decideSwitch(was: Boolean, now: Boolean, current: String?, capsEnabled: Boolean): SwitchAction = when {
    !was && now && current != CAPS_IME && capsEnabled -> SwitchAction.ENABLE
    was && !now && current == CAPS_IME -> SwitchAction.RESTORE
    else -> SwitchAction.NONE
}

enum class RowState { CONNECTED, DISCONNECTED, PAIRED }

// key == null — спаренная клавиатура без дескриптора: отметить нечем.
data class DeviceRow(val key: String?, val name: String, val state: RowState, val checkable: Boolean, val checked: Boolean)

// connected: (дескриптор, имя) подключённых; одно устройство может прийти несколькими записями.
// bonded: имена спаренных Bluetooth-клавиатур, null — нет разрешения.
fun buildRows(
    connected: List<Pair<String, String>>,
    registry: Map<String, String>,
    bonded: List<String>?,
    selected: Set<String>,
    autoMode: Boolean,
): List<DeviceRow> {
    val live = connected.distinctBy { it.first }
    val liveKeys = live.map { it.first }.toSet()
    val rows = live.map { (d, n) -> DeviceRow(d, n, RowState.CONNECTED, autoMode, autoMode && d in selected) } +
        registry.filterKeys { it !in liveKeys }
            .map { (d, n) -> DeviceRow(d, n, RowState.DISCONNECTED, autoMode, autoMode && d in selected) }
    if (!autoMode || bonded == null) return rows
    val known = rows.map { it.name }.toSet()
    return rows + bonded.filter { it !in known }.distinct().map { DeviceRow(null, it, RowState.PAIRED, false, false) }
}

object Devices {
    const val KEYBOARD_BIT = 0x40 // Peripheral: keyboard (0x0540, 0x05C0 — клавиатура с мышью)

    fun snapshot(d: InputDevice) = DeviceSnapshot(
        d.descriptor, d.name, d.isVirtual, d.isExternal,
        d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC, d.sources, d.isEnabled,
    )

    fun keyboards(context: Context): List<DeviceSnapshot> {
        val im = context.getSystemService(InputManager::class.java)
        return im.inputDeviceIds.toList().mapNotNull { id ->
            im.getInputDevice(id)?.let { snapshot(it) }?.takeIf { isKeyboard(it) }
        }
    }

    fun hasKeyboard(context: Context): Boolean = keyboards(context).isNotEmpty()

    // Пополняет реестр виденных клавиатур подключёнными сейчас.
    fun register(context: Context) = Prefs.addSeen(context, keyboards(context).map { it.descriptor to it.name })

    fun selectedConnected(context: Context): Boolean {
        val selected = Prefs.selected(context)
        return keyboards(context).any { it.descriptor in selected }
    }

    fun capsEnabled(context: Context): Boolean =
        context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.id == CAPS_IME }

    // Имена спаренных Bluetooth-клавиатур; null — нет разрешения.
    fun bondedKeyboardNames(context: Context): List<String>? {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().filter {
                val c = it.bluetoothClass
                c != null && c.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL && c.deviceClass and KEYBOARD_BIT != 0
            }.mapNotNull { it.name }
        } catch (_: SecurityException) {
            null
        }
    }

    class Evaluation(val was: Boolean, val now: Boolean, val action: SwitchAction)

    // Пополняет реестр, сравнивает «было/стало», сохраняет новое состояние. Вызывать на каждое событие устройств.
    fun evaluate(context: Context): Evaluation {
        register(context)
        val was = Prefs.wasConnected(context)
        val now = selectedConnected(context)
        Prefs.setWasConnected(context, now)
        return Evaluation(was, now, decideSwitch(was, now, Prefs.currentIme(context), capsEnabled(context)))
    }

    // Фиксирует текущее состояние без переключения: смена режима и галочек.
    fun resync(context: Context) = Prefs.setWasConnected(context, selectedConnected(context))
}

object Prefs {
    private const val FILE = "caps_ime"
    private const val KEY_MODE = "mode"
    private const val KEY_SCREEN_IME = "screen_ime"
    private const val KEY_SEEN = "seen_keyboards"
    private const val KEY_SELECTED = "selected_keyboards"
    private const val KEY_WAS_CONNECTED = "was_connected"
    private const val KEY_LAYOUTS = "layouts:"
    private const val KEY_DEFAULT = "default:"
    private const val KEY_INDICATOR = "indicator"
    private const val KEY_BINDS = "binds"
    private const val KEY_SHIFT_CAPS = "shift_caps_original"
    private const val KEY_RULES = "shortcut_rules"
    private const val KEY_PACKAGES = "seen_packages"
    private const val KEY_WIZARD_DONE = "wizard_done"
    private const val KEY_WIZARD_PASSED = "wizard_passed"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mode(context: Context): Mode =
        prefs(context).getString(KEY_MODE, null)?.let { s -> Mode.entries.firstOrNull { it.name == s } } ?: Mode.OFF

    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit().putString(KEY_MODE, mode.name).apply()
    }

    fun rememberedScreenIme(context: Context): String? = prefs(context).getString(KEY_SCREEN_IME, null)

    fun currentIme(context: Context): String? =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)

    // Запоминаем текущую клавиатуру, если это не Caps IME; вызывать до перехода на Caps IME.
    fun rememberCurrentScreenIme(context: Context) {
        val cur = currentIme(context)
        if (cur != null && cur != CAPS_IME) prefs(context).edit().putString(KEY_SCREEN_IME, cur).apply()
    }

    // Реестр виденных клавиатур: дескриптор -> последнее имя.
    fun seen(context: Context): Map<String, String> {
        val o = try { JSONObject(prefs(context).getString(KEY_SEEN, "{}")!!) } catch (_: Exception) { JSONObject() }
        return o.keys().asSequence().associateWith { o.getString(it) }
    }

    fun addSeen(context: Context, devices: List<Pair<String, String>>) {
        val cur = seen(context)
        val next = cur + devices
        if (next == cur) return
        prefs(context).edit().putString(KEY_SEEN, JSONObject(next).toString()).apply()
    }

    fun selected(context: Context): Set<String> = prefs(context).getStringSet(KEY_SELECTED, emptySet()) ?: emptySet()

    fun setSelected(context: Context, descriptor: String, on: Boolean) {
        val next = if (on) selected(context) + descriptor else selected(context) - descriptor
        prefs(context).edit().putStringSet(KEY_SELECTED, next).apply()
    }

    // Наборы языков по клавиатурам: layouts:<дескриптор> — идентификаторы через запятую, default:<дескриптор>.
    // key == null — устройство неизвестно, у него набор по умолчанию.
    fun layoutSet(context: Context, key: String?): LayoutSet {
        if (key == null) return resolveLayoutSet(null, null)
        val p = prefs(context)
        return resolveLayoutSet(p.getString("$KEY_LAYOUTS$key", null)?.split(','), p.getString("$KEY_DEFAULT$key", null))
    }

    fun setLayoutSet(context: Context, key: String, set: LayoutSet) {
        prefs(context).edit()
            .putString("$KEY_LAYOUTS$key", set.variants.joinToString(","))
            .putString("$KEY_DEFAULT$key", set.default)
            .apply()
    }

    fun unionVariantIds(context: Context): List<String> {
        val p = prefs(context)
        val sets = p.all.keys.filter { it.startsWith(KEY_LAYOUTS) }.map { layoutSet(context, it.removePrefix(KEY_LAYOUTS)).variants }
        return unionVariants(sets)
    }

    fun indicator(context: Context): Boolean = prefs(context).getBoolean(KEY_INDICATOR, true)

    fun setIndicator(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_INDICATOR, on).apply()
    }

    fun binds(context: Context): List<Bind> = decodeBinds(prefs(context).getString(KEY_BINDS, null))

    fun setBinds(context: Context, binds: List<Bind>) {
        prefs(context).edit().putString(KEY_BINDS, encodeBinds(binds)).apply()
    }

    fun rules(context: Context): List<Rule> = decodeRules(prefs(context).getString(KEY_RULES, null))

    fun setRules(context: Context, rules: List<Rule>) {
        prefs(context).edit().putString(KEY_RULES, encodeRules(rules)).apply()
    }

    // Пакеты полей ввода, в которых Caps IME работала: выбор приложения на экране правил.
    fun seenPackages(context: Context): Set<String> = prefs(context).getStringSet(KEY_PACKAGES, emptySet()) ?: emptySet()

    fun addSeenPackage(context: Context, pkg: String) {
        if (pkg in seenPackages(context)) return
        prefs(context).edit().putStringSet(KEY_PACKAGES, seenPackages(context) + pkg).apply()
    }

    fun shiftCapsOriginal(context: Context): Boolean =prefs(context).getBoolean(KEY_SHIFT_CAPS, true)

    fun setShiftCapsOriginal(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHIFT_CAPS, on).apply()
    }

    fun wizardDone(context: Context): Boolean = prefs(context).getBoolean(KEY_WIZARD_DONE, false)

    fun setWizardDone(context: Context, done: Boolean) {
        prefs(context).edit().putBoolean(KEY_WIZARD_DONE, done).apply()
    }

    // Пройденные шаги «Языки и раскладки» и «Переключение языка».
    fun wizardPassed(context: Context): Set<WizardStep> =
        (prefs(context).getStringSet(KEY_WIZARD_PASSED, emptySet()) ?: emptySet())
            .mapNotNull { n -> WizardStep.entries.firstOrNull { it.name == n } }.toSet()

    fun addWizardPassed(context: Context, step: WizardStep) {
        prefs(context).edit().putStringSet(KEY_WIZARD_PASSED, (wizardPassed(context) + step).map { it.name }.toSet()).apply()
    }

    // SharedPreferences держит слушателя слабой ссылкой: вызывающий хранит его в поле.
    fun listen(context: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).registerOnSharedPreferenceChangeListener(l)

    fun unlisten(context: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).unregisterOnSharedPreferenceChangeListener(l)

    fun wasConnected(context: Context): Boolean = prefs(context).getBoolean(KEY_WAS_CONNECTED, false)

    fun setWasConnected(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_WAS_CONNECTED, value).apply()
    }
}
