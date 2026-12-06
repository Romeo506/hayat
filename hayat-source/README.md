# HAYAT (source)

Personal Android assistant (Kotlin, Jetpack Compose). Built by GitHub Actions; the debug APK is in the
`HAYAT-debug-apk` artifact of the "Build HAYAT source APK" workflow.

## What actually works (implemented)

- Chat, voice input (Android speech recognition), voice output (ElevenLabs male/female voice, phone TTS fallback)
- Local phone commands: call (asks to confirm), WhatsApp message draft, torch, open apps, YouTube search, time, emergency SMS with location
- Online AI router: Groq, then Gemini, then OpenRouter; hadith search, stock price, deep research, image creation, camera vision
- Two modes, always visible: **Online AI** and **Private Local** (nothing is sent to any cloud service)
- Memory: `yaad rakho`, `yaadein`, `bhool jao`, `yaad badlo` (SQLite, refuses passwords/keys)
- Earnings tracker: `kamai add`, `baqaya`, `kamai list`, `kamai total`, `kamai paid`, `kamai delete`
- Reminders with notifications: `reminder 10 minute chai`, `reminders`, `reminder cancel`
- App lock with fingerprint or phone PIN (Settings)
- API keys: Android Keystore encrypted storage; built-in keys come from GitHub Actions secrets

## Not implemented yet

Agent engine, owner face/voice recognition, realistic avatars, notification reading, file workspace.

## Build

Secrets used by the workflow: `GROQ_KEY`, `GEMINI_KEY`, `OPENROUTER_KEY`, `MARKETSTACK_KEY`, `ELEVENLABS_KEY`, `SUNNAH_KEY`.
Keys built into the APK can be extracted from it: keep this APK on your own phone.
The workflow also publishes a short build summary to the `ci-logs` branch (`last-build.txt`).
