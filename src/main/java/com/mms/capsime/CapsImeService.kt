package com.mms.capsime

import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

class CapsImeService : InputMethodService() {

    override fun onCreateInputView(): View? = null

    // Поле ввода просит экранную клавиатуру, а физической нет — уступаем ввод экранной клавиатуре.
    override fun onEvaluateInputViewShown(): Boolean {
        val mode = Prefs.mode(this)
        if ((mode == Mode.NOTIFY || mode == Mode.ACCESSIBILITY) && !KeyboardWatcher.hasPhysicalKeyboard(this)) {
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
        if (!isCapsLock(event)) return remapShortcut(event)
        toggleSubtype()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        return isCapsLock(event) || remapShortcut(event)
    }

    // Сочетания с Ctrl/Alt для emacs-биндингов в терминале.
    private fun remapShortcut(e: KeyEvent): Boolean {
        if (!e.isCtrlPressed && !e.isAltPressed || KeyEvent.isModifierKey(e.keyCode)) return false
        val ic = currentInputConnection ?: return false

        val terminal = currentInputEditorInfo?.packageName in TERMINALS

        // Alt+X/C/V — буфер обмена вместо M-x/M-c/M-v, тем же путём, что пункты контекстного меню.
        // В терминале только Alt+V: Termius команды меню от IME игнорирует, вставляем текст сами,
        // а M-x/M-c там нужнее.
        val clipAction = CLIPBOARD[e.keyCode]
        // IME живёт в основном профиле, поэтому в Secure Folder вставляется буфер основного профиля.
        val clipHere = !terminal || clipAction == android.R.id.paste
        if (clipAction != null && clipHere && e.isAltPressed && !e.isCtrlPressed && !e.isMetaPressed) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                if (terminal) pasteAsTyped(ic)
                else ic.performContextMenuAction(clipAction)
            }
            return true
        }

        // M-Backspace: Termius не шлёт ESC DEL сам, readline ждёт именно его.
        if (e.keyCode == KeyEvent.KEYCODE_DEL && e.isAltPressed && !e.isCtrlPressed && terminal) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                tap(ic, KeyEvent.KEYCODE_ESCAPE)
                tap(ic, KeyEvent.KEYCODE_DEL)
            }
            return true
        }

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
    private fun toggleSubtype() {
        val imm = getSystemService(InputMethodManager::class.java)
        val imi = imm.inputMethodList.firstOrNull { it.packageName == packageName } ?: return
        val current = imm.currentInputMethodSubtype
        val next = (0 until imi.subtypeCount).map { imi.getSubtypeAt(it) }.firstOrNull { it != current } ?: return
        // Если IME выключена в системе (например, после удаления копии из Secure Folder),
        // switchInputMethod бросает RuntimeException — не роняем из-за этого ввод.
        runCatching { switchInputMethod(imi.id, next) }
    }

    // Dexnor Keyboard отдаёт Caps Lock как KEYCODE_UNKNOWN со scancode 58.
    private fun isCapsLock(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.KEYCODE_CAPS_LOCK || e.scanCode == SCAN_CAPS_LOCK

    private companion object {
        const val SCAN_CAPS_LOCK = 58
        val CLIPBOARD = mapOf(
            KeyEvent.KEYCODE_X to android.R.id.cut,
            KeyEvent.KEYCODE_C to android.R.id.copy,
            KeyEvent.KEYCODE_V to android.R.id.paste,
        )
        val TERMINALS = setOf("com.server.auditor.ssh.client", "com.termux")
    }
}
