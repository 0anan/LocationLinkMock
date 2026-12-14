# LocationLinkMock compatibility build for OPPO F5 Youth / ColorOS 3.2

This source variant lowers `minSdk` from 26 to 25 (Android 7.1/API 25) and guards notification-channel creation so it is only called on Android 8.0/API 26 and newer.

## Build
1. Open this project in Android Studio.
2. Use a JDK supported by the project's Android Gradle Plugin (JDK 17 for AGP 8.5.2).
3. Sync Gradle, then choose Build > Build APK(s).
4. The debug APK is usually generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Important
- This is a source-code compatibility change, not a compiled or tested APK.
- Lowering `minSdk` does not bypass Android's mock-location authorization. On a non-rooted phone, you may still need to select this app in Developer Options > Select mock location app.
- Do not install an APK from an untrusted source. Back up important data before testing.
