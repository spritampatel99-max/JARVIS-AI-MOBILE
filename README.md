# J.A.R.V.I.S. — AI Personal Assistant for Android

An intelligent personal assistant designed to make everyday smartphone tasks easier through AI, voice commands, and automation.

J.A.R.V.I.S. is being developed as a standalone Android application, with a focus on privacy, flexibility, and user control.

**Status:** Early Development — Not Ready for Release

| JARVIS build | Platform | Stack | Pick this one for |
|---|---|---|---|
| [keshav-AI](https://github.com/spritampatel99-max/keshav-AI) | Windows desktop | Python · SQLite · HUD | Wake-word/clap activation, offline Wikipedia, Iron-Man HUD |
| [jarvis-ai](https://github.com/spritampatel99-max/jarvis-ai) | Windows desktop | Python · Ollama + cloud fallback | Planner/executor agents, desktop automation |
| **JARVIS-AI-MOBILE (this repo)** | Android 11+ | Kotlin · Jetpack Compose | On-phone assistant, routines, screen tools |

## ✨ Features

- **AI Assistant:** Interact with AI and execute supported tasks.
    
- **Voice Control:** Use voice commands and optional wake-word detection.
    
- **Smart Automation:** Create routines, reminders, and scheduled actions.
    
- **Phone Control:** Access supported device functions and app interactions.
    
- **Multiple AI Providers:** OpenCode is the default; also connect Gemini, OpenAI, Claude, Groq, OpenRouter, Mistral or your own endpoint. Each provider card has a Sign in button that opens the provider's official key page.
    
- **Local AI Support:** On-device model integration is under development.
    
- **Personal Memory:** Save and manage information within the app.
    
- **Offline Tools:** Access supported utilities and an optional offline knowledge library.
    
- **Modern Interface:** A dark interface with an animated assistant orb.
    

## 📱 Requirements

- Android 11 or newer
    
- Internet connection for cloud AI features
    
- API key for your selected AI provider
    

## 🛠️ Built With

- Kotlin
    
- Jetpack Compose
    
- Android SDK
    
- Gradle
    

## Build & Run (Setup)

### Option A â€” GitHub Actions (no Android Studio needed)

1. Push to a branch whose name starts with `ci/` (for example `ci/android-build`), or on GitHub open **Actions â†’ Android build â†’ Run workflow**.
2. Wait for the run to pass â€” it executes `:core:test`, builds `:app:assembleDebug` and runs Android lint.
3. Open the finished run â†’ **Artifacts** â†’ download `jarvis-3-debug-apk`, unzip it and install `app-debug.apk` on your phone (allow "install unknown apps" for your file manager/browser).

This produces a **debug** APK (signed with Android's public debug key) for your own device â€” it is not a Play Store release build. Full details: [`android/docs/BUILD_ON_GITHUB.md`](android/docs/BUILD_ON_GITHUB.md).

### Option B â€” Android Studio (local build)

1. Install [Android Studio](https://developer.android.com/studio) with the Android SDK.
2. Open the **`android`** folder in this repo and let Gradle sync.
3. **Build â†’ Build APK(s)**, or press **Run** with a device/emulator connected (Android 11+).
4. Core module tests: from the `android/` directory run `./gradlew :core:test`.

After installing, add your AI provider's API key in the app's settings â€” keys are stored encrypted via Android Keystore and are never committed to this repository.
## 🚧 Development Status

J.A.R.V.I.S. is an active development project.

The core module's automated tests pass (1,170+), and the Android app builds in CI. The December 2026 build was smoke-tested on a physical Android 11 device (install, setup wizard, main screens, Cloud AI) after `minSdk` was lowered to 30 with SDK-guarded fallbacks; full feature-by-feature device testing is still in progress.

Some features are incomplete, experimental, or dependent on Android permissions and external services.

## 📖 Documentation

Detailed technical information, setup instructions, testing reports, and the development roadmap are available in the [`android/docs/`](android/docs/) directory.

Start with:

- [Project Status](android/STATUS.md)
    
- [Development Roadmap](android/docs/ROADMAP.md)
    
- [Build Instructions](android/docs/BUILD_ON_GITHUB.md)
    

## 🔐 Privacy & Security

- API keys are stored using Android Keystore encryption.
    
- Sensitive actions use confirmation controls.
    
- Phone access features require user-granted permissions.
    
- Cloud AI requests are sent to the provider you configure.
    

Never share API keys or commit credentials to this repository.

## 📌 Project Goals

The long-term vision is to build a capable Android AI assistant that combines voice interaction, intelligent automation, device control, and personal productivity in one application.

## 📄 License

Released under the [MIT License](LICENSE).

---

**J.A.R.V.I.S. — Your phone, your assistant, your control.**