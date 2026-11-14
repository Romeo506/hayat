# HAYAT - source project (v3.2)

Android assistant (Kotlin + Jetpack Compose).

## Features
- Chat UI + mic (speech to text) + spoken replies (TextToSpeech); replies are selectable/copyable
- Offline commands (Roman Urdu, English, and basic Urdu script):
  `<name> ko call karo`, `whatsapp <name> <message>`, `open <app>` / `<app> kholo`, `youtube <query>`, `torch on/off`, `time`
- Phonetic contact/app matching (e.g. Ibrahim ~ Abraham)
- Emergency: say `emergency` / `madad karo` -> SMS with Google Maps location to your emergency number (set in Settings)
- AI router: Groq -> Gemini -> OpenRouter (first working one answers)

## API keys (never in source)
1. In the app: gear icon -> paste keys (stored on the phone only), or
2. At build time: add GitHub repo secrets `GROQ_KEY`, `GEMINI_KEY`, `OPENROUTER_KEY`. The workflow injects them into the APK.
   Note: a key inside a distributed APK can be extracted. For public downloads, let each user enter their own key.

## Build
GitHub Actions: Actions tab -> "Build HAYAT source APK" -> Run workflow -> download the artifact.
Local: JDK 17, Gradle 8.7+, `gradle assembleDebug` inside `hayat-source/`.

## Not included yet
Wake word, floating bubble, screen-control agent, camera/vision, character avatar, deep research, image creator, Pashto.
