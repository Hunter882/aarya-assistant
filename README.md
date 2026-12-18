# Aarya

Standalone, phone-wide Android personal AI assistant built for hands-free use on a Bluetooth **neckband**—designed around delivery riding and integrating seamlessly with **NepTune** ([justshivv/Opentune](https://github.com/justshivv/Opentune)) without forking it.

## 📥 Download

Grab the latest installable APK directly from **[GitHub Releases](https://github.com/Hunter882/aarya-assistant/releases/latest)**—no Actions tab or unzipping needed:

- **Latest Universal APK (`v0.1.0`):** [Aarya-v0.1.0-universal.apk](https://github.com/Hunter882/aarya-assistant/releases/download/v0.1.0/Aarya-v0.1.0-universal.apk)
  - Works on **any Android 9.0+ (API 28+) phone** with **4 GB+ RAM** across all CPU architectures (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
  - Tap the `.apk` on your phone to install (allow *Install unknown apps* if prompted).

> **Why one Universal APK right now?** `v0.1.0` is pure Kotlin + Jetpack Compose with no native C++ binaries, so a single universal APK is already compact and works on every device. Per-architecture builds (`arm64-v8a`, `armeabi-v7a`) will be added once native `llama.cpp` / wake-word models land.

## Target Specs
- **Minimum Android:** Android 9.0 Pie (`minSdk 28`, `targetSdk 35`)
- **Minimum RAM:** **4 GB RAM** (tested on **6 GB RAM** devices)
- **Language & UI:** Kotlin 2.0 + Jetpack Compose (Material 3)

## Key Design Decisions
- **A2DP-safe neckband audio:** Phone-mic wake word and neckband button trigger modes avoid forcing continuous low-quality Bluetooth SCO call audio.
- **Zero-LLM fast path first:** Offline Hinglish/English command routing handles routine actions (*play/pause/next, open NepTune, volume, torch, repeat notification, battery/time*) in <50 ms with ~30–50 MB RAM footprint.
- **RAM-aware brain tiers:** Lazy-loaded `0.5B–1B` quantized local LLM (`llama.cpp`) on demand or optional Gemini cloud mode on 4 GB devices—never pinned alongside maps and delivery apps.
- **3-tier safety gate:** Tier 0 executes automatically, Tier 1 requires voice confirmation (calls, inline replies), and Tier 2 blocks banking/UPI/deletions. `AaryaAccessibilityService` pauses automatically inside blocked finance apps.
- **Privacy filter:** OTP, PIN, CVV, and banking alert bodies are hidden during soft TTS readouts by default.

## Project Structure
```text
app/src/main/java/com/aarya/assistant/
├── AaryaApp.kt                        # Shared lightweight singletons
├── audio/
│   ├── AudioDuckController.kt         # AudioFocus ducking (AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
│   └── TtsSpeaker.kt                  # Soft en-IN / hi-IN TTS readout + timeout safety
├── brain/
│   ├── ToolModels.kt                  # RiskTier, AaryaCommand, CommandResult
│   ├── RiskTierGate.kt                # Tier 0 / 1 / 2 action confirmation gate
│   └── FastCommandRouter.kt           # Offline Hinglish/English command matcher
├── data/
│   └── SettingsStore.kt               # DataStore preferences, allowlist, finance blocklist
├── service/
│   ├── AaryaAssistantService.kt       # Foreground assistant shell (API 28–35 compatible)
│   ├── AaryaNotificationListener.kt   # Soft readouts, dedup, OTP filter, RemoteInput replies
│   └── AaryaAccessibilityService.kt   # Cross-app screen agent (finance-app guarded)
├── skills/
│   ├── MediaSkill.kt                  # NepTune & MediaSession playback control
│   └── SystemSkill.kt                 # Volume, flashlight, Google Maps nav, battery/time
├── ui/
│   └── MainActivity.kt                # Compose setup dashboard & permissions checklist
└── util/
    └── DeviceRamInfo.kt               # Runtime RAM detection & brain tier hint
```

## Build & Install

### Option 1: Direct Download (Recommended)
Open the **[Releases page](https://github.com/Hunter882/aarya-assistant/releases/latest)** and tap `Aarya-v0.1.0-universal.apk` to download and install directly on your phone.

### Option 2: GitHub Actions (Development Builds)
Every push to `main` builds `app-debug.apk` automatically via `.github/workflows/android-build.yml`, and pushing a `v*` tag (for example `v0.2.0`) automatically publishes a new **GitHub Release** with a universal APK.

### Option 2: Android Studio
1. Open this folder in Android Studio.
2. Sync Gradle (JDK 17, Android SDK 35).
3. Run on any Android 9.0+ device (`minSdk 28`).

## Required Permissions (Configured via In-App Checklist)
- **Microphone / Bluetooth / Notifications** — Voice commands & neckband routing (API-gated cleanly for Android 9–15).
- **Notification Access** (`NotificationListenerService`) — Soft alert readouts, inline replies, and `MediaSessionManager` playback control.
- **Accessibility Service** *(optional)* — Cross-app UI actions & searching specific tracks inside NepTune without forking it.
- **Battery Optimization Exemption** — Prevents OEM task killers from stopping background readouts mid-shift.
