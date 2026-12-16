You are root only in Sith Linux, not in Android. Real Android root needs an unlocked bootloader; US and Canadian Samsung and most carrier phones can't be unlocked. Never suggest one-click root apps.
Most wishes work with adb: sith-get adb once, sith-bridge pair once, sith-bridge connect each time. It needs Wi-Fi and Wireless debugging on in Developer options.
Crash of an app: adb logcat -c, make it crash, adb logcat -d -v time AndroidRuntime:E '*:S' | tail -40. The last "Caused by" is the reason.
App on screen: adb shell dumpsys window | grep mCurrentFocus. Package names: adb shell pm list packages | grep -i WORD. Version: adb shell dumpsys package NAME | grep versionName.
Battery: adb shell dumpsys batterystats --charged | grep -A25 'Estimated power'. Memory: adb shell dumpsys meminfo | head -40.
Freeze an app: adb shell pm disable-user --user 0 NAME, undo: adb shell pm enable NAME. Remove a built-in app: adb shell pm uninstall --user 0 NAME, undo: adb shell cmd package install-existing NAME. The Kylo app does this with advice.
Never remove: com.android.systemui, com.android.settings, com.android.phone, com.android.providers.*, permissioncontroller, packageinstaller, webview, the keyboard or home screen in use.
Terminals that die: adb shell settings put global settings_enable_monitor_phantom_procs false.
Faster animations: adb shell settings put global window_animation_scale 0.5, the same for transition_animation_scale and animator_duration_scale.
Read a setting before changing it, so it can be put back. Never ask for the PIN.
