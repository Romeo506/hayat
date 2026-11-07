# NEXUS AI — Android workspace

React + Vite + Capacitor Android app.

## Implemented modules
- Multi-provider AI chat: Groq, Gemini, OpenAI and OpenRouter-compatible chat APIs.
- Local conversation history, new chat and chat deletion.
- Voice dictation where Android browser Web Speech Recognition is available; text-to-speech playback.
- File text extraction for PDF, DOCX, TXT, Markdown, CSV, JSON, HTML, XML and LOG.
- Document Q&A by including extracted text in the AI prompt (up to 45,000 characters).
- Work Agent prompt workflow for plans, checklists and draft messages.
- Image generation through the OpenAI Images API (requires a separately enabled/billable API key).
- Light/dark theme and responsive mobile layout.

## Build Android
```bash
npm install
npm run build
npx cap add android
npx cap sync android
cd android && ./gradlew assembleDebug --no-daemon
```

## Provider setup
Open Settings in the app, choose a provider, paste its API key and save. Groq may offer a free tier subject to its current limits. Google Gemini, OpenAI and OpenRouter have their own account, model and usage restrictions. NEXUS does not include API credits.

## Security — important
This prototype stores the provider key in browser localStorage on the device. It is not encrypted and can be exposed to anyone with access to the app's web runtime/device. Never commit keys to GitHub or share screenshots containing them. A production/public app should use a trusted backend proxy with secrets stored server-side. Direct client-side API calls are a prototype compromise, not production-grade secret protection.

## GitHub Actions
Push to `nexus-v1` or manually run **NEXUS Android APK**. ZIP archives committed to the repository are automatically extracted into `_imported_archives/`. The workflow uploads the debug APK as an Actions artifact.

## Platform limitations
Voice recognition depends on Android browser/WebView support and may require internet. PDF extraction reads embedded text; scanned image-only PDFs need OCR, which is not included. The Work Agent creates plans and drafts; it does not autonomously sign into websites, send emails, submit job applications or spend money. Image generation may incur provider charges.
