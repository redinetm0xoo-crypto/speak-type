# Speak Type

Talk instead of type, in any Android app. A floating mic bubble appears when you're in a text box. Tap it and speak, and your words are cleaned up (no "um"s, proper punctuation, self-corrections applied) and typed in for you. It works like Wispr Flow, using your own free Groq API key.

Download the latest APK from **Releases** (right-hand side of this page).

## First-time setup on the phone
1. Install the APK (allow "Install unknown apps" for your browser or Files app when asked).
2. Open Speak Type → **Allow microphone**.
3. Get a free key at https://console.groq.com/keys, paste it in and tap **Save & test key**.
4. Tap **Turn on the bubble** → find Speak Type → turn it on.
   If it's greyed out ("Restricted setting"): App info → ⋮ → **Allow restricted settings**, then try again.
5. Open any app, tap a text box, and the amber bubble appears. Tap it to talk and tap again to stop, or hold it while you talk.

## How it works
- Recording: 16 kHz mono AAC, sent to `POST {api}/audio/transcriptions` (default Groq `whisper-large-v3-turbo`).
- Clean-up: `POST {api}/chat/completions` (default Groq `llama-3.3-70b-versatile`) with style Off / Clean / Formal / Casual.
- Insert: paste into the active box (or set its text). If both fail, the text is left on the clipboard.
- Settings, key and history stay on the phone. Audio goes only to the API you choose.

## Releasing a new version
1. Bump `appVersionCode` and `appVersionName` in `app/build.gradle`.
2. Add the new version at the top of `app/src/main/assets/version_history.txt`.
3. Commit to `main`. GitHub Actions builds the signed APK and publishes release `v<version>`.

The signing key lives only in the repo secrets and the owner's private copy. Never commit it.
