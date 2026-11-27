# CardPulse — Native Android SMS Credit Tracker

## Building the Installable APK
1. Open this folder in **Android Studio Ladybug (2024.2+)** and click **Build > Build Bundle(s) / APK(s) > Build APK(s)**, OR
2. Run Gradle from the project root:
   ```bash
   gradle testDebugUnitTest assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`
3. Or push this folder to a GitHub repository — the included `.github/workflows/build-apk.yml` workflow will automatically run `SmsTransactionEngineTest` and build `CardPulse-debug-apk`.

## Android Permissions
- `RECEIVE_SMS`: Real-time background interception via `SmsBroadcastReceiver`.
- `READ_SMS`: On-demand inbox scanning for recent HBL charge alerts.
- `POST_NOTIFICATIONS`: Local alerts when a purchase is logged.
