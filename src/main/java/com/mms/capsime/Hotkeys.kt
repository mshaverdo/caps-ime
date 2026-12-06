package com.mms.capsime

import android.view.KeyEvent

// Горячие клавиши переключения языка: модель бинда, автомат срабатывания, хранение, список конфликтов.
// Всё чистый Kotlin: константы KeyEvent компилятор подставляет сам, поэтому JVM-тесты не нуждаются в Android.

// Классы модификаторов (маска): левая и правая клавиши одного класса не различаются.
const val MOD_CTRL = 1
const val MOD_ALT = 2
const val MOD_SHIFT = 4
const val MOD_META = 8

private const val SCAN_CAPS_LOCK = 58

// Клавиша: известный код (scan = 0) или KEYCODE_UNKNOWN с scancode. Scancode 58 всегда Caps Lock:
// Dexnor шлёт его как KEYCODE_UNKNOWN.
data class Key(val code: Int, val scan: Int) {
    companion object {
        fun of(keyCode: Int, scanCode: Int): Key = when {
            keyCode == KeyEvent.KEYCODE_CAPS_LOCK || scanCode == SCAN_CAPS_LOCK -> Key(KeyEvent.KEYCODE_CAPS_LOCK, 0)
            keyCode == KeyEvent.KEYCODE_UNKNOWN -> Key(KeyEvent.KEYCODE_UNKNOWN, scanCode)
            else -> Key(keyCode, 0)
        }
    }
}

fun modClassOf(keyCode: Int): Int = when (keyCode) {
    KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> MOD_CTRL
    KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> MOD_ALT
    KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> MOD_SHIFT
    KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> MOD_META
    else -> 0
}

// Классы модификаторов из metaState; замки и Fn отбрасываются.
fun modsOf(metaState: Int): Int =
    (if (metaState and KeyEvent.META_CTRL_ON != 0) MOD_CTRL else 0) or
        (if (metaState and KeyEvent.META_ALT_ON != 0) MOD_ALT else 0) or
        (if (metaState and KeyEvent.META_SHIFT_ON != 0) MOD_SHIFT else 0) or
        (if (metaState and KeyEvent.META_META_ON != 0) MOD_META else 0)

enum class TriggerKind { KEY, MODIFIER, CHORD }

// KEY: клавиша + классы модификаторов. MODIFIER: одна клавиша-модификатор со стороной (code), mods = 0.
// CHORD: два и более класса, клавиши нет (code = 0, scan = 0).
data class Trigger(val kind: TriggerKind, val code: Int, val scan: Int, val mods: Int) {
    companion object {
        fun key(key: Key, mods: Int) = Trigger(TriggerKind.KEY, key.code, key.scan, mods)
        fun modifier(keyCode: Int) = Trigger(TriggerKind.MODIFIER, keyCode, 0, 0)
        fun chord(mods: Int) = Trigger(TriggerKind.CHORD, 0, 0, mods)
    }
}

enum class ActionType { NEXT, PREV, VARIANT }

data class BindAction(val type: ActionType, val variant: String? = null)

data class Bind(val trigger: Trigger, val action: BindAction)

val DEFAULT_BINDS = listOf(
    Bind(Trigger.key(Key(KeyEvent.KEYCODE_CAPS_LOCK, 0), 0), BindAction(ActionType.NEXT)),
)

// Хранение: бинд на строку, поля через ';': вид;код;scancode;маска;действие[;вариант].
fun encodeBinds(binds: List<Bind>): String = binds.joinToString("\n") { b ->
    val t = b.trigger
    listOfNotNull(t.kind.name, t.code, t.scan, t.mods, b.action.type.name, b.action.variant).joinToString(";")
}

private fun decodeBind(line: String): Bind? {
    val f = line.split(';')
    if (f.size < 5) return null
    val kind = TriggerKind.entries.firstOrNull { it.name == f[0] } ?: return null
    val type = ActionType.entries.firstOrNull { it.name == f[4] } ?: return null
    val code = f[1].toIntOrNull() ?: return null
    val scan = f[2].toIntOrNull() ?: return null
    val mods = f[3].toIntOrNull() ?: return null
    val variant = f.getOrNull(5)
    if (type == ActionType.VARIANT && variant.isNullOrEmpty()) return null
    return Bind(Trigger(kind, code, scan, mods), BindAction(type, if (type == ActionType.VARIANT) variant else null))
}

// null — ключа нет, действует бинд по умолчанию; пустая строка — биндов нет. Нераспознанные строки пропускаются.
// Один триггер у одного бинда: при повторе остаётся последний.
fun decodeBinds(stored: String?): List<Bind> {
    if (stored == null) return DEFAULT_BINDS
    return stored.lines().filter { it.isNotBlank() }.mapNotNull { decodeBind(it) }
        .asReversed().distinctBy { it.trigger }.asReversed()
}

// Сохранение занятой комбинации заменяет прежний бинд.
fun upsertBind(binds: List<Bind>, bind: Bind): List<Bind> = binds.filter { it.trigger != bind.trigger } + bind

fun findBind(binds: List<Bind>, trigger: Trigger): Bind? = binds.firstOrNull { it.trigger == trigger }

// Что делать с кандидатом: action == null — поглотить комбинацию, ничего не делая.
class Verdict(val action: BindAction?)

// Бинд кандидата. Shift+Caps Lock без своего бинда, пока Caps Lock занят биндом без модификаторов:
// настройка включена — пропустить (исходный замок делает система), выключена — поглотить без действия.
fun resolveTrigger(binds: List<Bind>, trigger: Trigger, shiftCapsOriginal: Boolean): Verdict? {
    findBind(binds, trigger)?.let { return Verdict(it.action) }
    val caps = Key(KeyEvent.KEYCODE_CAPS_LOCK, 0)
    if (trigger == Trigger.key(caps, MOD_SHIFT) && findBind(binds, Trigger.key(caps, 0)) != null) {
        return if (shiftCapsOriginal) null else Verdict(null)
    }
    return null
}

class KeyIn(val down: Boolean, val keyCode: Int, val scanCode: Int, val metaState: Int, val repeatCount: Int)

// consume — поглотить событие; candidate — сформированный триггер (для экрана записи); verdict — решение по нему.
class Step(val consume: Boolean, val candidate: Trigger?, val verdict: Verdict?)

private val PASS = Step(false, null, null)

// Автомат опознания триггера. Состояние: поглощённые клавиши и сессия удержания модификаторов.
class HotkeyMachine {
    private val absorbed = HashSet<Key>()
    private var session = false
    private var dirty = false // за сессию нажималась обычная клавиша
    private var fired = false // кандидат за сессию уже сформирован

    // Закрыть сессию удержания (onStartInput); поглощённые остаются: иначе отпускание уйдёт в приложение.
    fun resetSession() {
        session = false
        dirty = false
        fired = false
    }

    // Сбой: всё с нуля.
    fun reset() {
        resetSession()
        absorbed.clear()
    }

    fun feed(e: KeyIn, resolve: (Trigger) -> Verdict?): Step {
        val modClass = modClassOf(e.keyCode)
        if (modClass != 0) return if (e.down) modifierDown(e, modClass) else modifierUp(e, modClass, resolve)
        val key = Key.of(e.keyCode, e.scanCode)
        if (key.code == KeyEvent.KEYCODE_UNKNOWN && key.scan == 0) return PASS
        return if (e.down) keyDown(e, key, resolve) else keyUp(key)
    }

    private fun modifierDown(e: KeyIn, modClass: Int): Step {
        if (e.repeatCount > 0) return PASS
        // Кроме этого модификатора ничего не зажато — прежняя сессия устарела (потерянное отпускание).
        if (!session || modsOf(e.metaState) and modClass.inv() == 0) {
            session = true
            dirty = false
            fired = false
        }
        return PASS
    }

    private fun modifierUp(e: KeyIn, modClass: Int, resolve: (Trigger) -> Verdict?): Step {
        if (!session) return PASS
        val held = modsOf(e.metaState) or modClass
        val remaining = held and modClass.inv()
        var step = PASS
        if (!dirty && !fired) {
            val trigger = if (held == modClass) Trigger.modifier(e.keyCode) else Trigger.chord(held)
            fired = true
            step = Step(false, trigger, resolve(trigger))
        }
        if (remaining == 0) resetSession()
        return step
    }

    private fun keyDown(e: KeyIn, key: Key, resolve: (Trigger) -> Verdict?): Step {
        if (key in absorbed) {
            if (e.repeatCount > 0) return Step(true, null, null)
            absorbed.remove(key) // потерянное отпускание: это новое нажатие
        }
        if (e.repeatCount > 0) return PASS
        if (session) dirty = true
        val trigger = Trigger.key(key, modsOf(e.metaState))
        val verdict = resolve(trigger)
        if (verdict == null) return Step(false, trigger, null)
        absorbed.add(key)
        return Step(true, trigger, verdict)
    }

    private fun keyUp(key: Key): Step = if (absorbed.remove(key)) Step(true, null, null) else PASS
}

// Обёртка обработчика нажатия: исключение -> сброс автомата, предупреждение без кода клавиши, событие
// уходит приложению (false); обработка дольше SLOW_MS -> предупреждение с числом миллисекунд.
const val SLOW_MS = 5

fun guardedKey(
    handler: () -> Boolean,
    reset: () -> Unit,
    warn: (String, Throwable?) -> Unit,
    nowNanos: () -> Long = System::nanoTime,
): Boolean {
    val start = nowNanos()
    val result = try {
        handler()
    } catch (e: Exception) {
        runCatching(reset)
        warn("key handler failed", e)
        false
    }
    val ms = (nowNanos() - start) / 1_000_000
    if (ms > SLOW_MS) warn("slow key handling: $ms ms", null)
    return result
}

// Слова названий клавиш, зависящие от языка интерфейса: «Left %s», «Right %s», «Globe», «Key, scancode %d».
// По умолчанию английские; в приложении их берут из ресурсов (keyWords).
data class KeyWords(
    val left: String = "Left %s",
    val right: String = "Right %s",
    val globe: String = "Globe",
    val unknown: String = "Key, scancode %d",
)

// Названия клавиш из списка ТЗ; остальное — запасной путь (KeyEvent.keyCodeToString без префикса).
private val KEY_NAMES = mapOf(
    KeyEvent.KEYCODE_CAPS_LOCK to "Caps Lock",
    KeyEvent.KEYCODE_SCROLL_LOCK to "Scroll Lock",
    KeyEvent.KEYCODE_SPACE to "Space",
    KeyEvent.KEYCODE_TAB to "Tab",
    KeyEvent.KEYCODE_ENTER to "Enter",
    KeyEvent.KEYCODE_ESCAPE to "Escape",
    KeyEvent.KEYCODE_DEL to "Backspace",
)

// Клавиши-модификаторы с левой и правой стороной: (правая ли, название).
private val SIDED_NAMES = mapOf(
    KeyEvent.KEYCODE_ALT_LEFT to (false to "Alt"),
    KeyEvent.KEYCODE_ALT_RIGHT to (true to "Alt"),
    KeyEvent.KEYCODE_CTRL_LEFT to (false to "Ctrl"),
    KeyEvent.KEYCODE_CTRL_RIGHT to (true to "Ctrl"),
    KeyEvent.KEYCODE_SHIFT_LEFT to (false to "Shift"),
    KeyEvent.KEYCODE_SHIFT_RIGHT to (true to "Shift"),
    KeyEvent.KEYCODE_META_LEFT to (false to "Win"),
    KeyEvent.KEYCODE_META_RIGHT to (true to "Win"),
)

fun modsName(mods: Int): String = listOfNotNull(
    "Ctrl".takeIf { mods and MOD_CTRL != 0 },
    "Alt".takeIf { mods and MOD_ALT != 0 },
    "Shift".takeIf { mods and MOD_SHIFT != 0 },
    "Win".takeIf { mods and MOD_META != 0 },
).joinToString(" + ")

fun keyName(
    code: Int, scan: Int, fallback: (Int) -> String = { KeyEvent.keyCodeToString(it) }, words: KeyWords = KeyWords(),
): String = when {
    code == KeyEvent.KEYCODE_UNKNOWN -> words.unknown.format(scan)
    code == KeyEvent.KEYCODE_LANGUAGE_SWITCH -> words.globe
    code in SIDED_NAMES -> SIDED_NAMES.getValue(code).let { (right, n) -> (if (right) words.right else words.left).format(n) }
    else -> KEY_NAMES[code] ?: fallback(code).removePrefix("KEYCODE_")
}

fun triggerName(
    t: Trigger, fallback: (Int) -> String = { KeyEvent.keyCodeToString(it) }, words: KeyWords = KeyWords(),
): String = when (t.kind) {
    TriggerKind.CHORD -> modsName(t.mods)
    TriggerKind.MODIFIER -> keyName(t.code, 0, fallback, words)
    TriggerKind.KEY -> listOf(modsName(t.mods), keyName(t.code, t.scan, fallback, words)).filter { it.isNotEmpty() }.joinToString(" + ")
}

enum class Conflict { SYSTEM, CAPS_ORIGINAL, APP_CTRL_LETTER, BROWSER_TABS, SPACE_COMBO, ALT_LETTER, FUNCTION_KEY, TYPING }

private fun isLetter(code: Int) = code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z
private fun isDigit(code: Int) = code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9
private fun isFunction(code: Int) = code in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12

// Предупреждения для триггера (design.md, «Список конфликтов»). Аккорды и одиночные модификаторы
// не конфликтуют: они срабатывают только без других клавиш.
fun conflictsOf(t: Trigger, shiftCapsOriginal: Boolean): List<Conflict> {
    if (t.kind != TriggerKind.KEY) return emptyList()
    val c = t.code
    val m = t.mods
    return buildList {
        if (m and MOD_META != 0 || c == KeyEvent.KEYCODE_LANGUAGE_SWITCH || (m == MOD_ALT && c == KeyEvent.KEYCODE_TAB)) add(Conflict.SYSTEM)
        if (shiftCapsOriginal && c == KeyEvent.KEYCODE_CAPS_LOCK && m == MOD_SHIFT) add(Conflict.CAPS_ORIGINAL)
        if (isLetter(c) && (m == MOD_CTRL || m == MOD_CTRL or MOD_SHIFT)) add(Conflict.APP_CTRL_LETTER)
        if (m == MOD_CTRL && (c == KeyEvent.KEYCODE_TAB || c in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9)) add(Conflict.BROWSER_TABS)
        if ((m == MOD_CTRL || m == MOD_SHIFT) && c == KeyEvent.KEYCODE_SPACE) add(Conflict.SPACE_COMBO)
        if (m == MOD_ALT && isLetter(c)) add(Conflict.ALT_LETTER)
        if (isFunction(c)) add(Conflict.FUNCTION_KEY)
        if (m == 0 && (isLetter(c) || isDigit(c) || c in TYPING_KEYS)) add(Conflict.TYPING)
    }
}

private val TYPING_KEYS = setOf(
    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE,
)

// Флаг «открыт экран записи»: пока он поднят, CapsImeService пропускает все нажатия.
object RecorderState {
    @Volatile var active = false
}
