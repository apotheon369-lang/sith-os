# Root: what it is, what it costs, what to do instead

## Do you need it?

| Wish | Without root | Root needed |
|---|---|---|
| Remove bloat, degoogle | Kylo, `pm uninstall --user 0` | To delete them from the system partition (gains nothing: that space can't be used) |
| Block ads everywhere | Private DNS (`dns.adguard-dns.com`), switch in Power | Editing the hosts file |
| Automation, taps | Accessibility (Sith Phantom), `adb shell input` | - |
| Faster animations | `settings put global *_animation_scale 0.5` | - |
| Dark icons, themes | Sith Forge | System-wide theming of other apps |
| Back up every app's data | Each app's own export | Yes |
| Change CPU speed or voltage | - | Yes |
| Change the boot logo, kernel, ROM | - | Unlocked bootloader |
| Hide that the phone is rooted from banks | Don't root | A losing race |
| Real Linux with Docker | A small computer or a server, over SSH | Some kernels only |

## Can this phone be rooted at all?
```bash
adb shell getprop ro.boot.flash.locked          # 1 locked, 0 unlocked
adb shell getprop ro.boot.verifiedbootstate     # green untouched, orange unlocked
adb shell getprop ro.product.model; adb shell getprop ro.build.version.security_patch
adb shell getprop sys.oem_unlock_allowed        # 1 when the switch exists and is on
```

| Maker | Usual situation |
|---|---|
| Google Pixel (not from some carriers) | Unlocks officially with `fastboot flashing unlock` |
| OnePlus, Nothing, Fairphone, Motorola (many) | Official, some need a code from the maker |
| Xiaomi | Official, with an account and a waiting time |
| Samsung outside the US | "OEM unlocking" in Developer options on many models; **trips Knox for good**: Samsung Pay, Secure Folder and Samsung Health data never come back. Newer One UI versions remove the option |
| Samsung sold in the US or Canada, most carrier phones | **Locked for good.** No switch, no safe way |

No OEM unlocking switch in Developer options: there is no root for this phone. Say so and stop. "One-click root" apps and paid unlocks for such phones are
malware or fraud far more often than not.

## If it can be unlocked and the owner still wants it
Explain these first and let them decide:
1. Unlocking **erases everything** on the phone. A tested backup comes first.
2. Banking, payment, work and some streaming apps may stop. Updates over the air usually stop.
3. The warranty may end. A wrong image can leave the phone unable to start.
4. Any app given root can read everything, messages and passwords included.

Then: use the maker's own unlocking page and the instructions on topjohnwu.github.io/Magisk for exactly this model and build number. It needs a computer with a cable.
It can't be done from Sith Linux on the same phone.

## Words people mix up
| Word | Is |
|---|---|
| Bootloader | The first program; decides whose system may start |
| Magisk, KernelSU, APatch | Programs that give root after unlocking |
| Recovery (TWRP) | A small system for repairs and flashing |
| ROM | A whole replacement Android, like LineageOS |
| Knox | Samsung's fuse: blown once, never repaired |
| proot, fakeroot | Pretending. What Sith Linux does |
| Revan | Sith OS's own server that lends the adb shell's powers to Kylo, Death Star and Linux. Not root |
| SELinux | The rules that still bind even root |
