# Verification

- Automated JVM tests exercise carrier detection, root grants and denials, write verification, error recovery, sensitive input validation and backup compatibility with mocks.
- The earlier manual Xiaomi 14 hardware experiment exercised direct shell commands on KernelSU. It demonstrated that permanent setprop without resetprop can survive reboot on the tested build and that the same ZIP reached confirmation after root removal.
- A generic Android emulator can validate launch, screens and unsupported-device diagnosis. It cannot establish Xiaomi root-manager or carrier compatibility.
- The final debug APK was installed on the Xiaomi 14 Global. UI verification did not execute Unlock or Restore. Those root operations still require a separate hardware verification session.


## Release checks

- Debug and unsigned release assembled successfully with Gradle 9.4.1 and AGP 9.2.1. AGP emits a compatibility advisory for compile SDK 37.2. Runtime target remains API 37.
- JVM tests: 26 passed, zero failures, zero errors, zero skipped.
- Release lint: no issues.
- Android 15 emulator: locally test-signed release installed and launched. Verified unsupported device status, German locale selection and persistence, the adapted system-properties panel and About. The upstream MIT notice is bundled in the APK. The distributed release remained unsigned.
- Release APK SHA-256 matched after rerunning the R8 and APK packaging tasks in the same environment. Cross-machine byte-for-byte equivalence was not tested.
- The merged release manifest has no INTERNET permission. The only uses-permission is the library-generated, app-specific dynamic receiver permission.
- Exact APK artifact digests appear in dist/SHA256SUMS.txt.


- Xiaomi 14 Global: verified the upstream Xiaomi logo, all four raw properties, the 56 dp collapsed panel and the warm Unlocked background while Android used a dark appearance.


