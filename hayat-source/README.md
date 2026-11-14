# HAYAT - source project (v3.1 MVP)

Android assistant (Kotlin + Jetpack Compose).

## Features
- Chat UI + mic (speech to text) + spoken replies (TextToSpeech)
- Offline commands: `call <name/number>`, `whatsapp <name> <message>`, `open <app>`, `youtube <query>`, `time`
- AI replies through Groq (free key). The key is entered once inside the app (gear icon) and stored only on the phone.

## Build
Open `hayat-source/` as a Gradle project (Android Studio) or build with GitHub Actions using `gradle assembleDebug` (JDK 17, Gradle 8.7+).

## Security
Never commit API keys. This project contains none.
