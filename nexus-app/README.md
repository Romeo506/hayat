# NEXUS AI — Android starter

A React + Vite mobile-first NEXUS workspace wrapped with Capacitor for Android.

## Build locally

```bash
cd nexus-app
npm install
npm run build
npx cap add android
npx cap sync android
cd android && ./gradlew assembleDebug
```

## GitHub Actions

Push to branch `nexus-v1` or run **NEXUS Android APK** manually. The workflow extracts ZIP archives found in the repository into `_imported_archives/`, builds this app, and uploads the debug APK as an Actions artifact.

## Security

Never commit API keys. The current settings screen stores a key in local browser storage for local prototyping only. This is not suitable for a public release; production requests should go through a server-side proxy with secrets stored in GitHub Actions / server environment secrets.

## Current scope

This is a functional UI foundation. AI provider calls, image generation, file parsing, voice and agent execution are not yet wired to a secure backend. The UI explicitly avoids pretending that those functions are live.
