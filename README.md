# Train Speedometer

GPS-only speedometer for Android (Kotlin + Jetpack Compose).

- Speed from GNSS Doppler (`GPS_PROVIDER`, no Wi-Fi/cell mixing)
- Satellites used / in view, per constellation (GPS, NavIC, Galileo, BeiDou, GLONASS, QZSS)
- Full GNSS tracking requested (Android 12+), L5 signal count
- Analog gauge (0–200 km/h) and LCD-style digital display
- Distance, average speed, max speed, trip time
- Foreground service with live notification; screen stays on while open

## Build the APK

1. Install Android Studio (https://developer.android.com/studio).
2. Unzip this folder, then in Android Studio: **File → Open** → select `TrainSpeedometer`.
3. Wait for Gradle sync to finish (first time downloads Gradle + Android SDK 35).
   If it offers an "Android Gradle Plugin upgrade", you can accept or skip it.
4. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
5. APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Install on the phone

1. Send `app-debug.apk` to the phone (Drive, Telegram, USB cable…).
2. Tap it → allow **Install unknown apps** for the app you opened it from → **Install**.
3. Open **Train Speedometer** → **START** → allow **Precise** location and notifications.

OnePlus tip: Settings → Apps → Train Speedometer → Battery → **Unrestricted**,
so tracking is not killed when the screen turns off.

## Code map

| File | What it does |
|---|---|
| `SpeedService.kt` | Foreground service: GPS updates, satellite status, full tracking, notification |
| `TripRepository.kt` | Speed, distance (speed × time), max/avg, trip clock |
| `ui/Gauges.kt` | Analog gauge + digital display |
| `ui/SpeedometerScreen.kt` | Screen layout, stats, satellite panel, buttons, permissions |
