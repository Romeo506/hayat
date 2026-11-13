# NEXUS AI — Private Local Mode

## Non-negotiable privacy promise
Private companion conversations must not be sent to Groq, Gemini, OpenAI, OpenRouter, analytics, advertising, or any remote chat service. The app must not claim that this is implemented until network and storage tests verify it.

## Current prototype warning
The existing `src/ai.js` sends prompts directly to external provider endpoints. `src/App.jsx` stores chat history and provider credentials in browser `localStorage` without encryption. This is not compatible with the required private-local mode and must not be presented as private.

## Target architecture
1. Run inference on the Android device using a locally installed/downloaded quantized model. No remote inference fallback.
2. Keep chat history, character profiles, and per-character memories in an encrypted local database.
3. Generate and protect encryption keys with Android Keystore through a native Capacitor plugin. Never store raw keys in JavaScript storage.
4. Do not sync chats to cloud, analytics, crash reports, or advertising services.
5. Make model download an explicit user action. Model downloads may contact the selected model host, but conversation text must never be included in those requests.
6. Keep network access disabled for chat inference. A test must verify that sending a message causes no outbound request.
7. Provide local deletion for messages, conversations, character memories, and all app data.
8. Use Android app lock/biometric unlock as an optional additional protection, not as a substitute for encryption.

## Implementation gates
- [ ] Remove all Groq, Gemini, OpenAI, and OpenRouter chat calls and provider-key UI from Private Local Mode.
- [ ] Integrate an on-device inference runtime compatible with Capacitor/Android and a small quantized model.
- [ ] Implement Android Keystore-backed encryption and encrypted local persistence.
- [ ] Ensure Android backup does not copy unencrypted chat data or encryption secrets.
- [ ] Add a visible offline/private indicator and a clear explanation of model download traffic.
- [ ] Add automated tests for account separation (if accounts are later added), local encryption, deletion, and zero network traffic during inference.
- [ ] Inspect app permissions and remove unnecessary network/data collection SDKs.
- [ ] Build and install a debug APK, then verify the privacy tests on a real Android device.

## Important limitations
- A local model's quality, speed, and supported context length depend on the phone's RAM, CPU, and storage.
- If the user chooses a cloud AI provider in a future separate mode, the app must clearly warn that message content leaves the phone. Private Local Mode must never silently switch to cloud inference.
- Do not claim end-to-end encryption, zero collection, or absolute privacy until the complete implementation and tests support those claims.
