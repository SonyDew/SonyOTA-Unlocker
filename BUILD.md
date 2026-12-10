# Build and sign

Use Android Studio with Android 17 SDK support or JDK 21, Android SDK Platform 37.2 and the Android SDK Build Tools selected by AGP. Configure the SDK in Android Studio or set ANDROID_HOME.

Run on Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
```

On Linux and macOS use `sh ./gradlew` with the same tasks. The Gradle Wrapper pins the distribution and SHA-256. Build plugins, dependency locks and fixed dependency versions are tracked in the project. Release keeps code and resource shrinking enabled and disables R8 optimization and obfuscation for repeatable output. Build release on a clean checkout with the same SDK, JDK and Gradle versions. Compare the unsigned APK checksums when verifying build parity. A debug APK includes a machine-local debug signing certificate.

APK outputs normally appear under `app/build/outputs/apk`. Release APKs are unsigned by default. To sign locally with Android SDK Build Tools on PATH:

```powershell
keytool -genkeypair -v -keystore sonyota-release.jks -alias sonyota -keyalg RSA -keysize 3072 -validity 10000
zipalign -P 16 -f 4 app-release-unsigned.apk app-release-aligned.apk
apksigner sign --ks sonyota-release.jks --ks-key-alias sonyota --out app-release.apk app-release-aligned.apk
apksigner verify --verbose --print-certs app-release.apk
Get-FileHash -Algorithm SHA256 app-release.apk
```

Keep the keystore and passwords private and back them up securely. Sign future releases with the same certificate. A debug installation may need to be removed before installing a release signed with a different certificate. Export its backup first.



