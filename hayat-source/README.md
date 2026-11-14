# HAYAT - source project (v3.4)

Android assistant (Kotlin + Jetpack Compose). Private personal build.

## Commands (Roman Urdu / English / basic Urdu script)
- Local: `<name> ko call karo`, `whatsapp <name> <message>`, `open <app>` / `<app> kholo`, `youtube <query>`, `torch on/off`, `time`, `emergency` / `madad karo` (SMS + Maps location to your emergency number)
- Online: `hadith <query>` (Sunnah API), `price AAPL` (Marketstack), `research <topic>` (Gemini + live Google Search), `image <prompt>` (free, saved to gallery), camera button (Gemini vision)
- Anything else: AI router Groq -> Gemini -> OpenRouter
- Friend mode: if the app is open and idle for 5 minutes, HAYAT checks in on you

## Keys
`hayat-source/keys.properties` (PRIVATE repo only) or GitHub secrets, or in-app gear icon.
AI features need at least one of GROQ_KEY / GEMINI_KEY / OPENROUTER_KEY. `research` and camera need GEMINI_KEY.
If you ever copy this project to a public repo: delete keys.properties first.

## Build
Actions tab -> "Build HAYAT source APK" -> Run workflow -> download artifact.

## Not included yet
Wake word, floating bubble, screen-control agent (Accessibility), animated character avatar, Pashto.
