package com.mms.capsime

import android.text.InputType
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutsTest {
    private val table = buildTable(DEFAULT_RULES)
    private val chrome = "com.android.chrome"
    private val alt = Combo(MOD_ALT, KeyEvent.KEYCODE_V)

    // Поведение remapShortcut до изменения (c26a2ee) для сочетаний без Meta: что делает нажатие.
    private fun oldBehavior(pkg: String, mods: Int, key: Int): String? {
        val terminal = pkg == PKG_TERMIUS || pkg == PKG_TERMUX
        val altOn = mods and MOD_ALT != 0
        val ctrlOn = mods and MOD_CTRL != 0
        val clip = mapOf(KeyEvent.KEYCODE_X to "cut", KeyEvent.KEYCODE_C to "copy", KeyEvent.KEYCODE_V to "paste")[key]
        if (clip != null && (!terminal || clip == "paste") && altOn && !ctrlOn) return if (terminal) "typed" else clip
        if (key == KeyEvent.KEYCODE_DEL && altOn && !ctrlOn && terminal) return "esc-bs"
        return null
    }

    private fun newBehavior(pkg: String, mods: Int, key: Int): String? =
        when (pickRule(table, pkg, Combo(mods, key))?.action) {
            ShortcutAction.CUT -> "cut"
            ShortcutAction.COPY -> "copy"
            ShortcutAction.PASTE -> "paste"
            ShortcutAction.PASTE_TYPED -> "typed"
            ShortcutAction.SEND_KEYS -> "esc-bs"
            else -> null
        }

    // (а) правила по умолчанию против нынешнего поведения: все пакеты, все сочетания без Meta
    @Test fun defaultsMatchPreviousBehavior() {
        val keys = listOf(KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_A)
        for (pkg in listOf(PKG_TERMIUS, PKG_TERMUX, chrome)) {
            for (mods in 0..7) { // Ctrl, Alt, Shift во всех сочетаниях
                for (key in keys) {
                    assertEquals("$pkg mods=$mods key=$key", oldBehavior(pkg, mods, key), newBehavior(pkg, mods, key))
                }
            }
        }
    }

    @Test fun defaultsHaveTwentyTwoRules() {
        assertEquals(22, DEFAULT_RULES.size)
        assertEquals(6, DEFAULT_RULES.count { it.app == ANY_APP })
        assertEquals(8, DEFAULT_RULES.count { it.app == PKG_TERMIUS })
        assertEquals(8, DEFAULT_RULES.count { it.app == PKG_TERMUX })
    }

    @Test fun terminalAltBackspaceSendsEscThenBackspace() {
        val r = pickRule(table, PKG_TERMUX, Combo(MOD_ALT, KeyEvent.KEYCODE_DEL))!!
        assertEquals(listOf(Combo(0, KeyEvent.KEYCODE_ESCAPE), Combo(0, KeyEvent.KEYCODE_DEL)), r.targets)
    }

    @Test fun ctrlAltVHasNoRule() = assertNull(pickRule(table, chrome, Combo(MOD_CTRL or MOD_ALT, KeyEvent.KEYCODE_V)))

    // (б) правило пакета перекрывает общее
    @Test fun packageRuleBeatsGeneral() {
        val t = buildTable(
            listOf(Rule(ANY_APP, alt, ShortcutAction.PASTE), Rule(PKG_TERMIUS, alt, ShortcutAction.PASTE_TYPED)),
        )
        assertEquals(ShortcutAction.PASTE_TYPED, pickRule(t, PKG_TERMIUS, alt)?.action)
        assertEquals(ShortcutAction.PASTE, pickRule(t, chrome, alt)?.action)
        assertEquals(ShortcutAction.PASTE, pickRule(t, null, alt)?.action)
    }

    // (в) «не применять общее правило» — правила нет
    @Test fun skipGeneralGivesNoRule() {
        val x = Combo(MOD_ALT, KeyEvent.KEYCODE_X)
        assertNull(pickRule(table, PKG_TERMIUS, x))
        assertEquals(ShortcutAction.CUT, pickRule(table, chrome, x)?.action)
    }

    // (г) лишний модификатор — другое сочетание
    @Test fun extraModifierDoesNotMatch() {
        val ctrlV = Combo(MOD_CTRL, KeyEvent.KEYCODE_V)
        val t = buildTable(
            listOf(Rule(PKG_TERMIUS, ctrlV, ShortcutAction.SEND_KEYS, listOf(Combo(MOD_CTRL or MOD_SHIFT, KeyEvent.KEYCODE_V)))),
        )
        assertEquals(ShortcutAction.SEND_KEYS, pickRule(t, PKG_TERMIUS, ctrlV)?.action)
        assertNull(pickRule(t, PKG_TERMIUS, Combo(MOD_CTRL or MOD_SHIFT, KeyEvent.KEYCODE_V)))
    }

    @Test fun repeatedPairReplacesRule() {
        val a = Rule(PKG_TERMIUS, alt, ShortcutAction.PASTE_TYPED)
        val b = Rule(PKG_TERMIUS, alt, ShortcutAction.SEND_KEYS, listOf(Combo(MOD_CTRL or MOD_SHIFT, KeyEvent.KEYCODE_V)))
        assertEquals(listOf(b), upsertRule(listOf(a), b))
    }

    // (д) поле пароля
    @Test fun passwordVariations() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(isPasswordInput(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(isPasswordInput(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(isPasswordInput(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertTrue(isPasswordInput(text or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
    }

    @Test fun visiblePasswordAndOthersAreNotPassword() {
        val text = InputType.TYPE_CLASS_TEXT
        assertFalse(isPasswordInput(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertFalse(isPasswordInput(text))
        assertFalse(isPasswordInput(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(isPasswordInput(InputType.TYPE_CLASS_NUMBER))
        assertFalse(isPasswordInput(InputType.TYPE_NULL))
    }

    // (е) хранение
    @Test fun encodeDecodeRoundTripKeepsDefaults() = assertEquals(DEFAULT_RULES, decodeRules(encodeRules(DEFAULT_RULES)))

    @Test fun noStoredKeyMeansDefaults() = assertEquals(DEFAULT_RULES, decodeRules(null))

    @Test fun emptyStoredMeansNoRules() = assertEquals(emptyList<Rule>(), decodeRules(""))

    @Test fun unreadableLinesAreSkipped() {
        val good = Rule(chrome, alt, ShortcutAction.COPY)
        val stored = listOf("garbage", "a\tx\t1\tCOPY", encodeRules(listOf(good)), "p\t2\t50\tSEND_KEYS\t", "p\t2\t50\tNOPE").joinToString("\n")
        assertEquals(listOf(good), decodeRules(stored))
    }

    @Test fun hotkeyShadowsRuleSource() {
        val binds = listOf(Bind(Trigger.key(Key(KeyEvent.KEYCODE_SPACE, 0), MOD_CTRL), BindAction(ActionType.NEXT)))
        assertTrue(shadowedByHotkey(binds, Combo(MOD_CTRL, KeyEvent.KEYCODE_SPACE)))
        assertFalse(shadowedByHotkey(binds, Combo(MOD_CTRL or MOD_SHIFT, KeyEvent.KEYCODE_SPACE)))
        assertFalse(shadowedByHotkey(binds, Combo(MOD_CTRL, KeyEvent.KEYCODE_V)))
    }

    @Test fun metaStateOfMods() {
        assertEquals(0, metaOf(0))
        assertEquals(KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON, metaOf(MOD_CTRL or MOD_SHIFT))
    }
}
