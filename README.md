# Namma BBMP Truck Tracker

**Namma BBMP Truck Tracker** is a 100% offline, on-device Android application built with Kotlin and Jetpack Compose that listens for approaching Bengaluru BBMP garbage collection trucks during a user-configured daily time window and alerts you before the vehicle passes your street.

No cloud services, no external API keys, and no audio ever leaves the device.

---

## Features

- **Real-Time On-Device Acoustic Radar**
  - Captures live 16 kHz mono PCM microphone audio inside an Android foreground service (`microphone` type) and renders a live 32-band FFT spectrum visualizer (`100 Hz – 4.8 kHz`), PA horn band energy (`300 – 3,400 Hz`), SNR above calibrated room noise, sustained lock progress, and proximity escalation (`Quiet Street` → `Distant` → `Approaching` → `At Your Gate`).
- **Dual Detection Modes**
  - **Spectral & Cadence PA Mode**: Recognizes horn-speaker jingles by analyzing PA-band spectral concentration (`300 – 3,400 Hz`), harmonic/melodic peakiness, and sustained vocal/melody cadence over a configurable lock window (`2 – 8 s`, default `3 s`) to filter out short single-tone car horns or transient noise.
  - **Custom Jingle Match Mode**: Records (`8 s` / `12 s`) or imports local audio clips (`.mp3`, `.wav`, `.m4a`, `.ogg`, etc.), extracts 13-dimensional MFCC acoustic fingerprints, and performs sliding-window cosine similarity matching against the live audio stream.
- **Built-in Jingle Previews & Truck Simulator**
  - Play synthesized previews of common Bengaluru BBMP jingles (*Banni Banni*, *Kasa Hasiye Erali*, *Bandevu Mani Bagilige*, *Gaadi Wala Aaya*, *BBMP Swachhata Announcements*) as well as your own saved custom recordings.
  - Run an offline approaching-truck acoustic simulation (with optional audible playback) to test thresholds, radar UI, and alert behavior at any time.
- **Scheduled Daily Listening Window & Wake Alarm**
  - Configure a custom daily **From – To** active window (with quick presets: `6:30 – 9:30 AM`, `9:00 – 11:30 AM`, or `All Day`) and explicit AM/PM selection.
  - Combines `AlarmManager` exact alarms with `WorkManager` fallback checks and `BOOT_COMPLETED` re-arming.
  - Handles Android 14+ (API 34+) background microphone foreground service restrictions cleanly: if the app is in the foreground when the window begins, listening starts automatically; if the app is in the background, a high-priority **"BBMP Morning Window Started"** alarm notification rings once per window with one-tap **Start Listening** and **Silence Alarm** controls (swiping or opening the notification stops both alarm audio and vibration immediately).
  - Optional **Wake / Alarm Mode** plays a looping alarm-stream alert and vibration pattern when a truck is detected.
- **Alternating Wet & Dry Waste Schedule & Local Pickup Log**
  - Tracks an alternating **Wet Waste (Green Bin)** / **Dry Waste (Blue Bin)** daily schedule with a one-tap **Swap** toggle to match your street's parity.
  - Logs truck detections and waste handovers locally in a Room database with one-tap **Mark Collected** actions from both the app and alert notifications.
- **Adaptive Material 3 UI**
  - Edge-to-edge Jetpack Compose UI with Material 3 theming, bundled `Outfit`, `Plus Jakarta Sans`, and `JetBrains Mono` typography, and adaptive navigation (`NavigationBar` on compact screens, `NavigationRail` on expanded screens).

---

## How Audio Detection Works

All signal processing is implemented in pure Kotlin in `audio/AudioDspEngine.kt` and `audio/BbmpJingleDetector.kt`:

1. **Framing & Windowing**: Live `AudioRecord` captures 16-bit mono PCM at `16,000 Hz` using `1,024`-sample frames (`64 ms`) with `50%` overlap (`512`-sample hop, ~31.25 frames/sec) and a Hann window.
2. **FFT & PA Horn Band Extraction**: An in-place Radix-2 Cooley-Tukey FFT computes magnitude spectra across `0 – 8 kHz`, extracting:
   - Total energy & PA loudspeaker band (`300 – 3,400 Hz`) energy in dBFS
   - SNR relative to the user's calibrated ambient room noise floor (`3 s` calibration tool)
   - PA band concentration ratio (loudspeaker horns strongly roll off sub-bass `< 250 Hz` and high frequencies `> 3.5 kHz`)
   - Spectral flatness / tonality and frame-to-frame spectral flux (rhythmic melody cadence vs. flat static noise or steady car horns)
3. **MFCC Fingerprinting (`Custom Jingle Mode`)**: A 26-band Mel filterbank + log energy + Type-II DCT produces 13-dimensional cepstral vectors per frame, normalized and compared against saved jingle templates via sliding-window cosine similarity.
4. **Sustained Duration Gate**: Confidence must remain above the user's sensitivity threshold (`40% – 90%`, default `62%`) continuously for the configured sustained duration (default `3 s`) before triggering an arrival alert, preventing false positives from brief traffic noise.

---

## Tech Stack

| Layer | Technologies |
|---|---|
| **Language** | Kotlin (`2.4.21`) |
| **UI** | Jetpack Compose (BOM `2024.09.00`), Material 3, Custom Canvas Radar, Edge-to-Edge |
| **Architecture** | MVVM + Unidirectional StateFlow (`ViewModel`, `AudioMonitorStateHub`, Repository) |
| **Local Storage** | Room (`2.7.0` with KSP) for pickup logs & jingle profiles; Jetpack DataStore Preferences (`1.1.7`) for settings |
| **Background & Scheduling** | `ForegroundService` (`foregroundServiceType="microphone"`), `AlarmManager`, `WorkManager` (`2.10.0`), `BroadcastReceiver` |
| **Audio & DSP** | Android `AudioRecord`, `AudioTrack`, `MediaExtractor` / `MediaCodec`, custom FFT & MFCC DSP engine |
| **Testing** | JUnit 4, Robolectric (`4.16.1`), Kotlin Coroutines Test |
| **Build** | Gradle Kotlin DSL, AGP `9.1.1`, `minSdk 24`, `targetSdk 36`, `compileSdk 36` |

---

## Project Structure

```text
app/src/main/java/com/example/
├── BbmpApplication.kt                  # App-level dependency graph, channels & schedule sync
├── MainActivity.kt                     # Edge-to-edge Compose host & lifecycle foreground bridge
├── audio/
│   ├── AudioDspEngine.kt               # 16 kHz Hann window, 1024-pt FFT, PA band metrics, 13-dim MFCC
│   ├── AudioFileImporter.kt            # Decodes imported audio clips via MediaExtractor/MediaCodec
│   ├── BbmpJingleDetector.kt           # Spectral PA + MFCC cosine matcher & sustained duration lock
│   ├── BbmpTruckSimulator.kt           # Approaching BBMP truck audio synthesizer for offline testing
│   ├── CustomJingleRecorder.kt         # Captures custom street jingle PCM & extracts MFCC templates
│   └── JingleAudioPlayer.kt            # Plays common synthesized jingles and saved custom .pcm clips
├── data/
│   ├── local/
│   │   ├── BbmpDatabase.kt             # Room database (v2)
│   │   ├── BbmpEntities.kt             # PickupEventEntity & JingleProfileEntity
│   │   └── BbmpDaos.kt                 # Reactive Flow DAOs for history & jingle profiles
│   ├── preferences/
│   │   └── SettingsRepository.kt       # DataStore preferences (window, DSP, alarm dedup, waste parity)
│   └── repository/
│       └── TruckTrackerRepository.kt   # Coordinates Room logs, handover state & MFCC serialization
├── domain/model/
│   ├── BengaluruWasteSchedule.kt       # Alternating Wet/Dry day logic, window countdown & time helpers
│   └── TrackerModels.kt                # DetectionMode, TruckProximity, TrackerSettings, UI snapshots
├── scheduler/
│   ├── WindowScheduler.kt              # Schedules AlarmManager exact boundaries & WorkManager fallback
│   ├── ScheduleAlarmReceiver.kt        # Handles window start/stop, boot & exact-alarm state broadcasts
│   └── WindowBoundaryWorker.kt         # Periodic & one-time WorkManager reliability guard
├── service/
│   ├── AudioMonitorStateHub.kt         # Atomic session-token state hub for live audio & radar state
│   ├── TruckListeningService.kt        # Microphone foreground service running live DSP loop
│   ├── NotificationHelper.kt           # Silent wake channel + managed Ringtone/Vibrator alarm controller
│   └── AlertActionReceiver.kt          # Handles Stop Listening, Dismiss, Silence & Mark Collected actions
└── ui/
    ├── NammaBbmpApp.kt                 # Root scaffold, adaptive navigation, permissions & dialog wiring
    ├── components/
    │   ├── AcousticRadarCard.kt        # Live 32-band spectrum & proximity radar visualization
    │   └── BbmpDialogs.kt              # Custom AM/PM time picker, jingle recorder, battery & rationale dialogs
    ├── screens/
    │   ├── RadarHomeScreen.kt          # Live radar dashboard, window countdown & today's waste card
    │   ├── ScheduleAndAlertsScreen.kt  # From–To schedule, presets, DSP tuning & readiness checks
    │   ├── JinglesScreen.kt            # Detection mode selector, custom jingles & common BBMP previews
    │   └── WasteLogScreen.kt           # Alternating Wet/Dry guide & local detection/handover log
    ├── theme/
    │   ├── Color.kt                    # Emerald, Marigold, Civic Blue & dark radar color tokens
    │   ├── Type.kt                     # Bundled Outfit, Plus Jakarta Sans & JetBrains Mono typography
    │   └── Theme.kt                    # Material 3 light & dark themes
    └── viewmodel/
        └── TruckTrackerViewModel.kt    # Coordinates flows, simulation, calibration, playback & actions
```

---

## Android Permissions

All permissions declared in `app/src/main/AndroidManifest.xml` follow least-privilege principles:

| Permission | Purpose |
|---|---|
| `RECORD_AUDIO` *(runtime)* | Live on-device microphone DSP analysis and custom jingle recording |
| `POST_NOTIFICATIONS` *(runtime, API 33+)* | Truck arrival alerts, morning window alarm notifications, and active listening indicator |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MICROPHONE` | Keeps live acoustic monitoring running reliably while the screen is locked |
| `SCHEDULE_EXACT_ALARM` | Fires daily listening window start/stop transitions on time |
| `RECEIVE_BOOT_COMPLETED` | Re-arms your scheduled listening window automatically after a phone reboot |
| `VIBRATE` & `WAKE_LOCK` | Tactile alert patterns and reliable alarm delivery during morning windows |

> **Note on Android 14+ (API 34+) Background Microphone Rules:** Android blocks apps from silently starting a `microphone` foreground service from a background broadcast. When your scheduled window starts while the app is closed or in the background, Namma BBMP Truck Tracker rings a high-priority **"BBMP Morning Window Started"** alarm notification so a single tap opens the app and immediately activates live listening.

---

## Building & Testing

### Prerequisites
- Android Studio (Ladybug or newer) or JDK 11+
- Android SDK with platform `36` installed

### Build Debug APK
```bash
./gradlew :app:assembleDebug
```

### Run Unit Tests
Run the DSP, MFCC matching, alternating waste schedule, and time-window countdown test suite:
```bash
./gradlew :app:testDebugUnitTest --tests "com.example.BbmpDspAndScheduleTest"
```

Run all local unit tests:
```bash
./gradlew :app:testDebugUnitTest
```

---

## Privacy

- **100% Offline**: No internet permission is required or used by the app.
- **No Raw Audio Upload**: Live microphone audio is processed in RAM and immediately discarded after each 64 ms FFT frame. Only user-initiated custom jingle samples are saved privately inside the app's local storage directory.
