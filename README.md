# Caps IME

IME без экранной клавиатуры для Galaxy Tab S9+ с Bluetooth-клавиатурой.

- Caps Lock переключает язык EN ↔ RU. Символы берутся из раскладок физической
  клавиатуры (`src/main/res/raw/*.kcm`, из AOSP), система выбирает их по языку IME,
  поэтому это работает и в терминалах, которые читают сырые нажатия.
- В RU сочетания с Ctrl/Alt уходят с латинскими буквами: emacs-биндинги (`C-a`, `M-b`, …)
  работают в любой раскладке.
- Alt+X/C/V — вырезать/копировать/вставить. В Termius и Termux только Alt+V (вставка
  текстом, многострочная — bracketed paste); Alt+X/C там остаются `M-x`/`M-c`.
- Alt+Backspace в Termius и Termux шлёт `ESC DEL` (`M-Backspace` у readline).
- Клавиатура подключилась — включается Caps IME, отключилась — Gboard. Работает для
  Bluetooth-клавиатур и обложки Book Cover Keyboard на pogo-контактах.

## Сборка

```sh
./gradlew assembleDebug   # build/outputs/apk/debug/caps-ime-debug.apk
```

Подпись — `keystore/caps.keystore` (пароль `android`), в git не хранится. Создать свой:

```sh
mkdir -p keystore && keytool -genkeypair -keystore keystore/caps.keystore -storepass android \
    -keypass android -alias caps -keyalg RSA -keysize 2048 -validity 10000 -dname CN=caps
```

Храните копию ключа: без него обновление не установится, только удалить и поставить заново.

## Установка

Перед установкой выключить Auto Blocker (Настройки → Безопасность и конфиденциальность →
Автоблокировка), после — включить обратно.

```sh
adb install -r --user 0 build/outputs/apk/debug/caps-ime-debug.apk
adb shell ime enable com.mms.capsime/.CapsImeService
adb shell ime set com.mms.capsime/.CapsImeService
# автопереключение клавиатур
adb shell pm grant com.mms.capsime android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.mms.capsime android.permission.BLUETOOTH_CONNECT
```

Разрешения переживают обновление и перезагрузку.

После обновления, если фокус был в приложении Secure Folder, система не переподключает IME:
выйти в лаунчер и вернуться (или `adb shell ime set …` и сменить фокус).

## Secure Folder

Ставить приложение в Secure Folder не нужно: Android обслуживает приложения Secure Folder
клавиатурой основного профиля, и раскладки тоже берутся оттуда.

Следствие для буфера обмена: IME видит только буфер основного профиля. Alt+V в Termius
вставляет то, что скопировано в основном профиле. Скопированное внутри Secure Folder при
выключенном общем буфере вставляется только меню Termius (оно вставляет построчно).

## Особенности клавиатуры Dexnor

Caps Lock приходит как `KEYCODE_UNKNOWN` со scancode 58, IME распознаёт оба варианта.

## tools/osc52

`pbpaste | tools/osc52` — отправить текст в буфер устройства, где открыт терминал (OSC 52).
Внутри tmux идёт через `tmux load-buffer -w` (нужен `set-clipboard on` или `external`).
Поддержка OSC 52 в Termius на Android не подтверждена.
