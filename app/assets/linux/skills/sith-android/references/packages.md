# Packages: keep, careful, free to go

Names differ by maker. Look one up before acting: `adb shell dumpsys package NAME | sed -n 1,30p`, and Kylo shows advice for over 5,000.

## Never remove or freeze
| Package | Why |
|---|---|
| `com.android.systemui` | Status bar, lock screen: black screen without it |
| `com.android.settings` | No way to repair anything |
| `com.android.phone`, `com.android.server.telecom` | Calls, emergency calls, SIM |
| `com.android.providers.*` | Contacts, messages, settings, downloads, media databases |
| `com.google.android.permissioncontroller`, `com.android.permissioncontroller` | Permissions; apps stop opening |
| `com.google.android.packageinstaller` | Installing and removing apps |
| `com.google.android.webview`, `com.android.webview` | Web pages inside apps; mass crashes |
| `com.android.shell` | adb itself |
| `com.google.android.networkstack`, `…tethering` | Wi-Fi and mobile data |
| The keyboard, home screen, dialer and messages app **in use** | Switch to another first |
| `com.sec.imsservice` (Samsung) | Calls over 4G and 5G |

## Degoogling, in safe steps
Stop at the step where the phone still does what the owner needs. Use it for a day between steps.

| Step | Remove | What is lost | Replacement |
|---|---|---|---|
| 1 | Google TV, Meet, One, News, Podcasts, YouTube Music, Digital Wellbeing | Nothing else | - |
| 2 | Assistant and Google app (`com.google.android.googlequicksearchbox`) | "Hey Google", Lens, some widgets | Sith OS search, Voice |
| 3 | Gmail, Calendar, Photos, Drive, Maps, Chrome | Those apps; other apps opening Maps inside need step 5's parts | K-9 or Thunderbird, Etar, Ente or Immich, Organic Maps, Firefox |
| 4 | Gboard, Messages | RCS chats move to plain SMS. **Set another keyboard and messages app first** | HeliBoard, Fossify Messages |
| 5 | Play Store (`com.android.vending`) | App updates, paid apps | F-Droid, Obtainium, Aurora Store. Install them **before** |
| 6 | Play services (`com.google.android.gms`) | Notifications in many apps, sign in with Google, location help, Find My Device, some banking | microG only works on some custom systems |

Before step 5: sign out nowhere, but write down which paid apps and 2-step codes live in Google apps. Moving an authenticator comes first of all.

## Take several back at once
```bash
adb shell pm list packages -u | sort > /tmp/all; adb shell pm list packages | sort > /tmp/now; comm -23 /tmp/all /tmp/now      # what is removed
for p in NAME1 NAME2; do adb shell cmd package install-existing "$p"; done
```
A factory reset brings everything back, and deletes everything of the owner's.
