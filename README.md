# Aarya

Standalone, phone-wide Android personal AI assistant built for hands-free use on a Bluetooth **neckband**—designed around delivery riding and integrating seamlessly with **NepTune** ([justshivv/Opentune](https://github.com/justshivv/Opentune)) without forking it.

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

### Option 1: GitHub Actions (No Local Android Studio Required)
Every push to `main` builds `app-debug.apk` automatically via `.github/workflows/android-build.yml` and uploads it as the **`aarya-debug-apk`** workflow artifact.

### Option 2: Android Studio
1. Open this folder in Android Studio.
2. Sync Gradle (JDK 17, Android SDK 35).
3. Run on any Android 9.0+ device (`minSdk 28`).

## Required Permissions (Configured via In-App Checklist)
- **Microphone / Bluetooth / Notifications** — Voice commands & neckband routing (API-gated cleanly for Android 9–15).
- **Notification Access** (`NotificationListenerService`) — Soft alert readouts, inline replies, and `MediaSessionManager` playback control.
- **Accessibility Service** *(optional)* — Cross-app UI actions & searching specific tracks inside NepTune without forking it.
- **Battery Optimization Exemption** — Prevents OEM task killers from stopping background readouts mid-shift.
