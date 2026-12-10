# Changelog

## 1.0.0

- COTA diagnosis without root and verified root-only Unlock and Restore.
- Local original configuration backup with JSON import and export.
- Post-reboot verification, translated diagnostics and a light Material 3 interface.
- Debug APK, unsigned release build and mock-based tests.
- Main carrier badge and expanding properties panel adapted from MiCarrierCheck.
- Restored the original centered MiCarrierCheck layout and moved added OTA controls into a separate dialog.
- Restored upstream carrier logos and the carrier-seeded Material color scheme.
- The interface uses the upstream carrier-tinted light color scheme independently of Android system appearance.

- Removed the System Properties shadow and moved scrolling inside its expandable contents.
- Applied the carrier palette throughout the app, simplified About and linked the project issue tracker.
- Introduced the orange-and-white unlock icon and a plain startup background while carrier properties load.
- Read the carrier properties in one startup request and render the initial status when the snapshot is ready.
