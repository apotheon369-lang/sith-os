# Hidden settings worth knowing

Read first: `adb shell settings get TABLE KEY`. Put back: the old value, or `settings delete TABLE KEY` for the default.

| Want | Command after `adb shell` | Default |
|---|---|---|
| Quicker animations | `for k in window_animation_scale transition_animation_scale animator_duration_scale; do settings put global $k 0.5; done` | 1 |
| Ad-blocking DNS | `settings put global private_dns_mode hostname; settings put global private_dns_specifier dns.adguard-dns.com` | `private_dns_mode opportunistic` |
| Stay awake while charging | `settings put global stay_on_while_plugged_in 7` | 0 |
| Longer until the screen sleeps | `settings put system screen_off_timeout 120000` (ms) | 30000 to 60000 |
| Show taps | `settings put system show_touches 1` | 0 |
| Smaller or larger everything | `wm density 420`; back with `wm density reset` | per phone |
| No limit on child processes | `settings put global settings_enable_monitor_phantom_procs false` | unset |
| Let an app work in the background | `dumpsys deviceidle whitelist +PACKAGE`; undo with `-PACKAGE` | off |
| Give an app a special power | `pm grant PACKAGE android.permission.WRITE_SECURE_SETTINGS`; undo with `pm revoke` | off |
| Check a permission switch | `appops get PACKAGE` | - |

Never set by script: anything with `lock`, `password`, `verifier`, `adb_wifi` on someone else's network, or `package_verifier_enable` (it looks for malware).

A wrong `wm size` or `wm density` can make the screen unusable: keep `adb shell wm size reset; adb shell wm density reset` ready in another tab **before** trying.

## Battery, step by step
1. `dumpsys batterystats --charged | grep -A25 'Estimated power'`: is it one app, the screen, or idle?
2. One app: update it, then App info > Battery > Restricted, then freeze it.
3. Idle drain: `dumpsys power | grep -A12 'Wake Locks'` with the screen off, and look for weak signal (it costs more than any app).
4. Measure again after a full charge. Change one thing a day, or the numbers mean nothing.
