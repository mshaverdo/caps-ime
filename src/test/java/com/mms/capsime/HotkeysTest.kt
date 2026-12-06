package com.mms.capsime

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotkeysTest {
    private val caps = Key(KeyEvent.KEYCODE_CAPS_LOCK, 0)
    private val space = Key(KeyEvent.KEYCODE_SPACE, 0)
    private val next = BindAction(ActionType.NEXT)

    // Прогон событий через автомат: ведёт metaState сам, как система, и копит сработавшие действия.
    private class Rig(val binds: List<Bind>, val shiftCaps: Boolean = true) {
        val m = HotkeyMachine()
        var meta = 0
        val fired = mutableListOf<BindAction>()

        private fun feed(down: Boolean, code: Int, scan: Int, meta: Int, repeat: Int): Boolean {
            val s = m.feed(KeyIn(down, code, scan, meta, repeat)) { resolveTrigger(binds, it, shiftCaps) }
            s.verdict?.action?.let { fired += it }
            return s.consume
        }

        fun modDown(code: Int): Boolean {
            meta = meta or metaBits(code)
            return feed(true, code, 0, meta, 0)
        }

        // Отпускание модификатора: система уже сняла его биты.
        fun modUp(code: Int): Boolean {
            meta = meta and metaBits(code).inv()
            return feed(false, code, 0, meta, 0)
        }

        fun down(code: Int, scan: Int = 0, repeat: Int = 0) = feed(true, code, scan, meta, repeat)
        fun up(code: Int, scan: Int = 0) = feed(false, code, scan, meta, 0)

        // Как у системы: бит класса плюс бит стороны.
        private fun metaBits(code: Int) = when (code) {
            KeyEvent.KEYCODE_CTRL_LEFT -> KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
            KeyEvent.KEYCODE_CTRL_RIGHT -> KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_RIGHT_ON
            KeyEvent.KEYCODE_ALT_LEFT -> KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
            KeyEvent.KEYCODE_ALT_RIGHT -> KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON
            KeyEvent.KEYCODE_SHIFT_LEFT -> KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
            KeyEvent.KEYCODE_SHIFT_RIGHT -> KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_RIGHT_ON
            else -> KeyEvent.META_META_ON
        }
    }

    private fun bind(t: Trigger, a: BindAction = next) = Bind(t, a)
    private val capsBind = bind(Trigger.key(caps, 0))
    private val ctrlSpace = bind(Trigger.key(space, MOD_CTRL))
    private val ctrlShift = bind(Trigger.chord(MOD_CTRL or MOD_SHIFT))
    private val rightAlt = bind(Trigger.modifier(KeyEvent.KEYCODE_ALT_RIGHT))

    // --- Триггеры и клавиши ---

    @Test fun dexnorCapsLockEqualsCapsLock() {
        assertEquals(caps, Key.of(KeyEvent.KEYCODE_UNKNOWN, 58))
        assertEquals(caps, Key.of(KeyEvent.KEYCODE_CAPS_LOCK, 58))
    }

    @Test fun unknownKeyIsIdentifiedByScancode() {
        val r = Rig(listOf(bind(Trigger.key(Key(KeyEvent.KEYCODE_UNKNOWN, 191), 0))))
        assertTrue(r.down(KeyEvent.KEYCODE_UNKNOWN, 191))
        assertEquals(1, r.fired.size)
        assertFalse(r.down(KeyEvent.KEYCODE_UNKNOWN, 192))
        assertEquals(1, r.fired.size)
    }

    @Test fun dexnorCapsFiresCapsBind() {
        val r = Rig(listOf(capsBind))
        assertTrue(r.down(KeyEvent.KEYCODE_UNKNOWN, 58))
        assertEquals(1, r.fired.size)
    }

    // --- Клавиша с бинда ---

    @Test fun holdingCapsLockFiresOnceAndAbsorbsEverything() {
        val r = Rig(listOf(capsBind))
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK, repeat = 1))
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK, repeat = 2))
        assertTrue(r.up(KeyEvent.KEYCODE_CAPS_LOCK))
        assertEquals(1, r.fired.size)
        // следующее нажатие снова срабатывает
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
        assertEquals(2, r.fired.size)
    }

    @Test fun unassignedKeyPassesThrough() {
        val r = Rig(listOf(capsBind))
        assertFalse(r.down(KeyEvent.KEYCODE_SCROLL_LOCK))
        assertFalse(r.up(KeyEvent.KEYCODE_SCROLL_LOCK))
        assertTrue(r.fired.isEmpty())
    }

    @Test fun capsLockWithoutBindPassesThrough() {
        val r = Rig(emptyList())
        assertFalse(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
        assertFalse(r.up(KeyEvent.KEYCODE_CAPS_LOCK))
        assertTrue(r.fired.isEmpty())
    }

    @Test fun extraModifierDoesNotFireKeyBind() {
        val r = Rig(listOf(bind(Trigger.key(Key(KeyEvent.KEYCODE_1, 0), MOD_CTRL))))
        r.modDown(KeyEvent.KEYCODE_CTRL_LEFT)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertFalse(r.down(KeyEvent.KEYCODE_1))
        assertTrue(r.fired.isEmpty())
    }

    @Test fun modifierOnPlainKeyBindDoesNotFire() {
        val scroll = bind(Trigger.key(Key(KeyEvent.KEYCODE_SCROLL_LOCK, 0), 0))
        val r = Rig(listOf(scroll))
        r.modDown(KeyEvent.KEYCODE_CTRL_LEFT)
        assertFalse(r.down(KeyEvent.KEYCODE_SCROLL_LOCK))
        assertTrue(r.fired.isEmpty())
    }

    @Test fun rightCtrlSpaceFiresCtrlSpace() {
        val r = Rig(listOf(ctrlSpace))
        assertFalse(r.modDown(KeyEvent.KEYCODE_CTRL_RIGHT))
        assertTrue(r.down(KeyEvent.KEYCODE_SPACE))
        assertEquals(1, r.fired.size)
    }

    @Test fun modifierReleasedBeforeKeyStillAbsorbsKeyUp() {
        val r = Rig(listOf(ctrlSpace))
        assertFalse(r.modDown(KeyEvent.KEYCODE_CTRL_LEFT))
        assertTrue(r.down(KeyEvent.KEYCODE_SPACE))
        assertFalse(r.modUp(KeyEvent.KEYCODE_CTRL_LEFT)) // модификатор доходит до приложения
        assertTrue(r.up(KeyEvent.KEYCODE_SPACE)) // отпускание Space поглощено, хоть Ctrl уже отпущен
        assertEquals(1, r.fired.size)
    }

    @Test fun lostReleaseIsHealedByNextPress() {
        val r = Rig(listOf(capsBind))
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK)) // отпускание потеряно
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK)) // новое нажатие, repeat 0
        assertEquals(2, r.fired.size)
    }

    @Test fun startInputKeepsAbsorbedKeys() {
        val r = Rig(listOf(capsBind))
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
        r.m.resetSession() // onStartInput
        assertTrue(r.up(KeyEvent.KEYCODE_CAPS_LOCK))
        assertEquals(1, r.fired.size)
    }

    @Test fun failureResetClearsAbsorbed() {
        val r = Rig(listOf(capsBind))
        r.down(KeyEvent.KEYCODE_CAPS_LOCK)
        r.m.reset()
        assertFalse(r.up(KeyEvent.KEYCODE_CAPS_LOCK))
    }

    // --- Модификаторы ---

    @Test fun ctrlShiftFiresOnFirstReleaseOnce() {
        val r = Rig(listOf(ctrlShift))
        assertFalse(r.modDown(KeyEvent.KEYCODE_CTRL_LEFT))
        assertFalse(r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT))
        assertTrue(r.fired.isEmpty())
        assertFalse(r.modUp(KeyEvent.KEYCODE_SHIFT_LEFT)) // модификаторы всегда доходят
        assertEquals(1, r.fired.size)
        assertFalse(r.modUp(KeyEvent.KEYCODE_CTRL_LEFT))
        assertEquals(1, r.fired.size)
    }

    @Test fun ctrlShiftWorksFromEitherSide() {
        val r = Rig(listOf(ctrlShift))
        r.modDown(KeyEvent.KEYCODE_CTRL_RIGHT)
        r.modDown(KeyEvent.KEYCODE_SHIFT_RIGHT)
        r.modUp(KeyEvent.KEYCODE_CTRL_RIGHT)
        assertEquals(1, r.fired.size)
    }

    @Test fun ctrlShiftTDoesNotFire() {
        val r = Rig(listOf(ctrlShift))
        r.modDown(KeyEvent.KEYCODE_CTRL_LEFT)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertFalse(r.down(KeyEvent.KEYCODE_T)) // доходит до приложения
        assertFalse(r.up(KeyEvent.KEYCODE_T))
        r.modUp(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.modUp(KeyEvent.KEYCODE_CTRL_LEFT)
        assertTrue(r.fired.isEmpty())
    }

    @Test fun nextCtrlShiftAfterCtrlShiftTFires() {
        val r = Rig(listOf(ctrlShift))
        r.modDown(KeyEvent.KEYCODE_CTRL_LEFT)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.down(KeyEvent.KEYCODE_T)
        r.up(KeyEvent.KEYCODE_T)
        r.modUp(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.modUp(KeyEvent.KEYCODE_CTRL_LEFT)
        r.modDown(KeyEvent.KEYCODE_CTRL_LEFT)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.modUp(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.modUp(KeyEvent.KEYCODE_CTRL_LEFT)
        assertEquals(1, r.fired.size)
    }

    @Test fun rightAltAloneFires() {
        val r = Rig(listOf(rightAlt))
        assertFalse(r.modDown(KeyEvent.KEYCODE_ALT_RIGHT))
        assertFalse(r.modUp(KeyEvent.KEYCODE_ALT_RIGHT))
        assertEquals(1, r.fired.size)
    }

    @Test fun leftAltDoesNotFireRightAltBind() {
        val r = Rig(listOf(rightAlt))
        r.modDown(KeyEvent.KEYCODE_ALT_LEFT)
        r.modUp(KeyEvent.KEYCODE_ALT_LEFT)
        assertTrue(r.fired.isEmpty())
    }

    @Test fun altGrQDoesNotFireRightAlt() {
        val r = Rig(listOf(rightAlt))
        r.modDown(KeyEvent.KEYCODE_ALT_RIGHT)
        assertFalse(r.down(KeyEvent.KEYCODE_Q))
        r.up(KeyEvent.KEYCODE_Q)
        r.modUp(KeyEvent.KEYCODE_ALT_RIGHT)
        assertTrue(r.fired.isEmpty())
    }

    @Test fun chordWithoutBindDoesNotLeakSingleModifier() {
        // Ctrl+Shift без бинда, бинд только на левый Ctrl: отпускание Ctrl после аккорда не срабатывает.
        val r = Rig(listOf(bind(Trigger.modifier(KeyEvent.KEYCODE_CTRL_LEFT))))
        r.modDown(KeyEvent.KEYCODE_CTRL_LEFT)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.modUp(KeyEvent.KEYCODE_SHIFT_LEFT)
        r.modUp(KeyEvent.KEYCODE_CTRL_LEFT)
        assertTrue(r.fired.isEmpty())
    }

    // --- Shift+Caps Lock ---

    @Test fun shiftCapsPassesWhenSettingOn() {
        val r = Rig(listOf(capsBind), shiftCaps = true)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertFalse(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
        assertFalse(r.up(KeyEvent.KEYCODE_CAPS_LOCK))
        assertTrue(r.fired.isEmpty())
    }

    @Test fun shiftCapsIsSwallowedWhenSettingOff() {
        val r = Rig(listOf(capsBind), shiftCaps = false)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
        assertTrue(r.down(KeyEvent.KEYCODE_CAPS_LOCK, repeat = 1))
        assertTrue(r.up(KeyEvent.KEYCODE_CAPS_LOCK))
        assertTrue(r.fired.isEmpty())
    }

    @Test fun shiftCapsWithoutCapsBindPasses() {
        val r = Rig(emptyList(), shiftCaps = false)
        r.modDown(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertFalse(r.down(KeyEvent.KEYCODE_CAPS_LOCK))
    }

    // --- Модель и хранение ---

    @Test fun missingKeyMeansDefaultBind() = assertEquals(DEFAULT_BINDS, decodeBinds(null))

    @Test fun emptyStringMeansNoBinds() = assertTrue(decodeBinds("").isEmpty())

    @Test fun roundTripEveryKind() {
        val all = listOf(
            capsBind, ctrlSpace, ctrlShift, rightAlt,
            bind(Trigger.key(Key(KeyEvent.KEYCODE_UNKNOWN, 191), 0), BindAction(ActionType.PREV)),
            bind(Trigger.key(Key(KeyEvent.KEYCODE_2, 0), MOD_CTRL), BindAction(ActionType.VARIANT, "ru")),
        )
        assertEquals(all, decodeBinds(encodeBinds(all)))
    }

    @Test fun garbageLinesAreSkipped() {
        val s = encodeBinds(listOf(capsBind)) + "\nмусор\nKEY;x;0;0;NEXT\nKEY;1;0;0;VARIANT"
        assertEquals(listOf(capsBind), decodeBinds(s))
    }

    @Test fun duplicateTriggerKeepsLast() {
        val b2 = bind(capsBind.trigger, BindAction(ActionType.PREV))
        assertEquals(listOf(b2), decodeBinds(encodeBinds(listOf(capsBind, b2))))
    }

    @Test fun upsertReplacesOccupiedTrigger() {
        val b2 = bind(ctrlShift.trigger, BindAction(ActionType.VARIANT, "ru"))
        assertEquals(listOf(capsBind, b2), upsertBind(listOf(ctrlShift, capsBind), b2))
    }

    // --- Названия ---

    @Test fun triggerNames() {
        val fb = { c: Int -> "KEYCODE_FALLBACK$c" }
        assertEquals("Caps Lock", triggerName(capsBind.trigger, fb))
        assertEquals("Ctrl + Shift", triggerName(ctrlShift.trigger, fb))
        assertEquals("Right Alt", triggerName(rightAlt.trigger, fb))
        assertEquals("Ctrl + Space", triggerName(ctrlSpace.trigger, fb))
        assertEquals("Globe",triggerName(Trigger.key(Key(KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0), 0), fb))
        assertEquals("Key, scancode 191", triggerName(Trigger.key(Key(KeyEvent.KEYCODE_UNKNOWN, 191), 0), fb))
        assertEquals("Shift + FALLBACK${KeyEvent.KEYCODE_F5}", triggerName(Trigger.key(Key(KeyEvent.KEYCODE_F5, 0), MOD_SHIFT), fb))
    }

    // --- Конфликты ---

    private fun conflicts(code: Int, mods: Int, shiftCaps: Boolean = true) =
        conflictsOf(Trigger.key(Key(code, 0), mods), shiftCaps)

    @Test fun ctrlCConflictsWithApps() = assertTrue(Conflict.APP_CTRL_LETTER in conflicts(KeyEvent.KEYCODE_C, MOD_CTRL))

    @Test fun ctrlShiftTConflictsWithApps() =
        assertTrue(Conflict.APP_CTRL_LETTER in conflicts(KeyEvent.KEYCODE_T, MOD_CTRL or MOD_SHIFT))

    @Test fun ctrlDigitConflictsWithTabs() = assertTrue(Conflict.BROWSER_TABS in conflicts(KeyEvent.KEYCODE_2, MOD_CTRL))

    @Test fun winSpaceIsSystem() = assertEquals(listOf(Conflict.SYSTEM), conflicts(KeyEvent.KEYCODE_SPACE, MOD_META))

    @Test fun shiftCapsConflictFollowsSetting() {
        assertEquals(listOf(Conflict.CAPS_ORIGINAL), conflicts(KeyEvent.KEYCODE_CAPS_LOCK, MOD_SHIFT, true))
        assertTrue(conflicts(KeyEvent.KEYCODE_CAPS_LOCK, MOD_SHIFT, false).isEmpty())
    }

    @Test fun chordAndModifierHaveNoConflicts() {
        assertTrue(conflictsOf(ctrlShift.trigger, true).isEmpty())
        assertTrue(conflictsOf(rightAlt.trigger, true).isEmpty())
    }

    @Test fun capsLockAloneHasNoConflicts() = assertTrue(conflicts(KeyEvent.KEYCODE_CAPS_LOCK, 0).isEmpty())

    // --- Защита и замер ---

    @Test fun exceptionYieldsFalseResetAndCleanLog() {
        var resets = 0
        val logs = mutableListOf<String>()
        val r = guardedKey({ throw IllegalStateException("boom") }, { resets++ }, { m, _ -> logs += m })
        assertFalse(r)
        assertEquals(1, resets)
        assertEquals(1, logs.size)
        assertTrue(logs.none { Regex("\\d").containsMatchIn(it) })
    }

    @Test fun normalHandlerResultIsReturned() {
        assertTrue(guardedKey({ true }, {}, { _, _ -> }))
        assertFalse(guardedKey({ false }, {}, { _, _ -> }))
    }

    @Test fun slowHandlerWarns() {
        val logs = mutableListOf<String>()
        var t = 0L
        val clock = { t.also { t += 6_000_000 } } // каждый вызов часов +6 мс
        guardedKey({ true }, {}, { m, _ -> logs += m }, clock)
        assertEquals(1, logs.size)
        assertTrue(logs[0].contains("6 ms"))
    }

    @Test fun fastHandlerDoesNotWarn() {
        val logs = mutableListOf<String>()
        var t = 0L
        val clock = { t.also { t += 5_000_000 } }
        guardedKey({ true }, {}, { m, _ -> logs += m }, clock)
        assertTrue(logs.isEmpty())
    }

    @Test fun resolveFindsExactBindOnly() {
        assertNotNull(resolveTrigger(listOf(capsBind), capsBind.trigger, true))
        assertNull(resolveTrigger(listOf(capsBind), Trigger.key(space, 0), true))
    }
}
