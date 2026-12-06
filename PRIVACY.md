# Privacy Policy for Caps IME

Caps IME (`com.mms.capsime`) is an Android input method for hardware keyboards, developed by Mikhail Shaverdo.

**Caps IME has no internet access and does not collect, transmit or share any data.** The app does not declare the `INTERNET` permission, contains no ads, no analytics and no tracking libraries. Everything described below stays on your device. Uninstalling the app deletes all of it.

## What the app processes on your device

- **Key presses from the hardware keyboard.** Caps IME handles them in memory to type text, switch the language with your hotkeys and translate shortcuts. It does not write them to storage or send them anywhere.
- **Clipboard.** The app reads the clipboard only when you press Alt+V (the "paste as typed text" shortcut), in memory, to type its content into the focused field.
- **Input devices.** The list of connected input devices (names and Android device identifiers) is read to tell hardware keyboards from other devices. For paired Bluetooth devices the app reads the device name and class to find keyboards; this needs the "Nearby devices" permission and is used only in the automatic-switching modes.
- **Apps where you type.** The package names of apps in whose fields Caps IME was used are remembered, so that you can pick an app when you create a shortcut rule.

## What the app stores on your device

The app's private settings hold: the automatic-switching mode; the name of your previous on-screen keyboard; the names and identifiers of keyboards the app has seen and the ones you selected; the languages and layouts set for each keyboard; your language-switch hotkeys; your shortcut rules; the package names of apps mentioned above; the setup wizard progress and other settings. Other apps cannot read these settings.

## Permissions

- **Accessibility service** (only in the mode "Auto-switch using accessibility"): changes your default keyboard when a keyboard you selected connects or disconnects. It does not read screen content and does not receive accessibility events. It is turned on only after you agree in the in-app disclosure and enable it in the system settings.
- **Notifications** (`POST_NOTIFICATIONS`): the "Keyboard connected" notification in the notification mode, and, if you granted it, a notice when the accessibility service could not switch. The app asks for this permission only in the notification mode.
- **Nearby devices** (`BLUETOOTH_CONNECT`): recognizing Bluetooth keyboards and listing paired keyboards, in both automatic-switching modes.
- **Display over other apps** (`SYSTEM_ALERT_WINDOW`), optional: opens the keyboard picker at once, without tapping the notification, in the notification mode.
- The app can see which input methods are installed (a `<queries>` entry for input methods) to switch back to your previous keyboard. It does not request the list of all installed apps.

You can refuse every permission and the service: typing and language switching still work.

## Sharing

The app shares nothing with the developer or third parties. The "Privacy policy" item opens this page in your browser; that is your browser's connection, not the app's.

## Children

The app does not knowingly process any personal data of anyone, including children.

## Changes

Changes to this policy are published in this file in the project repository.

## Contact

Open an issue in the project repository on GitHub.
