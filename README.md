# SonyOTA Unlocker 1.0.0

**ROOT ACCESS IS REQUIRED FOR UNLOCKING.**  
No rootless unlocking methods are supported.  
Carrier detection and diagnostic features are available without root.

[Deutsch](README.de.md) · [Русский](README.ru.md)

SonyOTA Unlocker by [SonyDev](https://sonydev.de) is a free, open-source Android utility for diagnosing carrier-specific Xiaomi, Redmi and POCO OTA configuration. Carrier OTA Lock controls the update channel. SIM Lock controls which SIMs the phone accepts. Bootloader Lock controls boot image authorization.

## Use

1. Open the app and read the channel, compatibility and property values.
2. On a locked device, use **Check root access** and grant access in the existing root manager.
3. Review the confirmation and tap **Confirm**. The app saves the original values and verifies both writes before reporting success.
4. Use **Reboot & Verify** to check persistence, or open **Check for updates**. On builds that restrict direct launches, tap the HyperOS version on the About phone screen.
5. Export the backup JSON somewhere you control. To restore, use **Restore Original Configuration** and confirm the root action. Import accepts the matching model, codename and firmware, and preserves an existing original backup.

Root is needed to change protected properties and to restore them. It can be removed separately after a verified change. Future OTA eligibility is determined by Xiaomi. Factory reset, re-provisioning and later updates can change the configuration. Channel detection works offline.

## Compatibility

| Configuration | Evidence |
| --- | --- |
| Xiaomi 14 Global, houji, Telefónica Germany, TF / TF-262, HyperOS OS3.0.305.0.WNCMIXM → OS4.0.2.0.XNCMIXM, KernelSU | Prior hardware experiment with shell commands. Developer observed a successful HyperOS 4 OTA after changing the channel. |
| Same model on OS4.0.2.0.XNCMIXM, permanent setprop without resetprop | Prior hardware experiment. Both properties persisted after reboot and after restoring stock init_boot. The same full OTA ZIP reached the install-confirmation dialog. |
| Other Xiaomi, Redmi and POCO models or carrier/build combinations | Experimental. |
| KernelSU, KernelSU Next, ReSukiSU, Magisk and APatch | Designed for standard su. Prior hardware command test used KernelSU. APK manager interoperability remains unverified. |
| Android 12–17 | minSdk 31, targetSdk 37. See release verification for actual runtime coverage. |

## Build and verification

Follow [BUILD.md](BUILD.md) and see [VERIFICATION.md](VERIFICATION.md). Unit tests use in-memory properties and command results. The earlier hardware experiments used shell commands directly and are independent of APK testing.

[Report an issue](https://github.com/SonyDew/SonyOTA-Unlocker/issues/new) · [Source credits](CREDITS.md) · [Privacy](PRIVACY.md) · [Security](SECURITY.md) · [Changes](CHANGELOG.md)

[Optional Monobank support](https://send.monobank.ua/jar/9mmVEQzmpL). SonyOTA Unlocker is independent of Xiaomi and mobile operators.

