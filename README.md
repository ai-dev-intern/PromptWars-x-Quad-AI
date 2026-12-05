# SAFE Layer

**Detect. Protect. Connect. Prevent.**

SAFE Layer is a native Android fraud-prevention prototype for the PromptWars × Quad Bengaluru hackathon. It focuses on **The Approach**, when a caller is trying to build trust, apply pressure, or obtain information before the victim can verify the claim.

## Problem Statement & Solution Mapping

| Risk | SAFE Layer workflow |
| --- | --- |
| Unknown or spoofed incoming caller | Android call-screening role → local contacts and caller reputation → warning and independent verification |
| Digital arrest, bank or family impersonation | Authorized transcript or recording → explainable local signals and optional Gemini analysis → safety guidance |
| Pressure to share a code or move money | HELP NOW or manual code-safety event → optional guardian sharing → acknowledgment and follow-up |
| Suspicious link | Android share sheet or paste → local checks → optional Google Safe Browsing reputation |
| Fraud reporting | Editable draft → user review and evidence selection → official portal or 1930 → manual reference capture |

The distinguishing feature is the guardian handoff. An incident can move from the protected user's phone to a verified primary guardian, escalate to the verified secondary guardian if needed, and remain visible until the protected user confirms safety.

## Google Technologies Used

- **Gemini via the official `@google/genai` SDK**. The server streams a response from the configured audio-capable model, validates the assembled structured result, redacts text fields and returns a labeled analysis. Default model is `gemini-2.5-flash`. Text rules remain available offline.
- **Firebase Authentication, Cloud Firestore and Firebase Cloud Messaging**. Android uses the Firebase SDKs for email/password and incident listeners. The server uses Firebase Admin for token verification, privileged Firestore transactions and generic push notifications.
- **Google Safe Browsing**. The optional non-commercial reputation adapter checks user-shared links against known threats. It never opens the user-supplied URL.
- **Android Telecom, Jetpack Compose, Navigation, Room, DataStore and WorkManager**. Native screening, separated role screens, local encrypted incident records, installation identity and periodic evidence cleanup.
- **Google libphonenumber**. Normalizes caller numbers to E.164.

## System Architecture

```mermaid
flowchart LR
  Caller[Android Telecom] --> Shield[Call screening and local risk]
  Shield --> Room[(Encrypted Room records)]
  Evidence[Consented transcript or audio] --> App[SAFE Layer Android app]
  App --> Room
  App --> Auth[Firebase Authentication]
  App --> API[Node Express API]
  API --> AI[Google Gemini]
  API --> Reputation[IPQS and Safe Browsing]
  API --> Firestore[(Firestore incidents and deadlines)]
  Firestore --> Worker[Persistent backend worker]
  Worker --> Push[Firebase Cloud Messaging]
  Firestore --> Guardian[Authorized guardian inbox]
  Push --> Guardian
  Guardian --> API
  App --> Official[Manual I4C lookup and official reporting]
```

Android uses MVVM and local/cloud repositories. Only the backend creates cloud incidents, binds verified guardian relationships, and mutates acknowledgments or deadlines. Firestore reads are scoped by owner, current guardian verification and incident recipient.

## Live Demo & Test Credentials

[Download the Android demo APK](https://github.com/ai-dev-intern/PromptWars-x-Quad-AI/releases/download/v0.1.0-demo/SAFE-Layer-demo.apk) for Android 10 or later. The standalone APK opens in **Demonstration** mode. No login, API key, or internet is required. There are no public test passwords.

1. Tap **Shield → Digital arrest**. Optionally play the synthetic recording.
2. Tap **Decline simulated call**, then **Analyze**. Review the local risk score and detected signals.
3. Leave demo guardian sharing selected and tap **Save incident**.
4. Open **Circle → Open demo guardian view → Alerts**. The primary guardian can press **I Am Responding** before 30 seconds. For the escalation path, leave a separate incident unacknowledged for 30 seconds and switch the inbox to Secondary.
5. Open an incident, select **Suspected fraud**, and edit the report draft.
6. Switch back to the protected-user view. Open **Documents** and tap **I am safe / resolve**.
7. Try **HELP NOW** to create an immediate alert for both fictional guardians. Try the saved-contact, unknown caller, fake bank, family impersonation and synthetic link scenarios.

For a configured live rehearsal, create three controlled verified-email accounts, use fictional guardian documents and the trusted review CLI, link both guardians, then enable notifications. Use the synthetic recording and explicit Gemini consent to exercise the real model. Test credentials remain private.

## Local Setup

Requirements are JDK 17, Android SDK 36, Android build-tools 35.0.0, Node 22+, and an Android 10+ device or emulator.

```bash
npm ci
npm run lint
npm test
npm run build
npm start
```

Build a no-credential demo from the `android-app` directory.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat`. Android Studio can open `android-app` and run the debug variant. Set `ANDROID_HOME` or create the ignored `android-app/local.properties` with the SDK path. GitHub Actions runs the backend checks and publishes a debug APK artifact on successful Android builds.

### Configure live mode

1. Create a Firebase project, enable **Email/Password** authentication, create Firestore, and register Android package `com.safelayer`. Configure Auth email delivery and verification.
2. Deploy the checked-in Firestore rules and indexes with `firebase deploy --only firestore --project YOUR_PROJECT_ID`. Configure Firebase Admin Application Default Credentials on the server. For local development, set `GOOGLE_APPLICATION_CREDENTIALS` to a secured credential file outside the checkout. Never give that file to the Android app.
3. Copy `.env.example` to `.env`. Set `FIREBASE_PROJECT_ID` and any available provider keys, then run `npm run build` and `npm start`.
4. Before building the live APK, set `SAFE_BACKEND_URL`, `SAFE_FIREBASE_PROJECT_ID`, `SAFE_FIREBASE_APP_ID`, `SAFE_FIREBASE_PUBLIC_KEY`, and `SAFE_FIREBASE_SENDER_ID`. Firebase app ID, sender ID and Android client key are client configuration. Gemini, IPQS, and Safe Browsing secrets stay on the server. Live builds require HTTPS. The debug emulator may use `http://10.0.2.2:8080`.
5. In the guardian account, finish the assessment. A trusted operator separately reviews the synthetic age and education examples, then runs:

   ```bash
   node --env-file-if-exists=.env backend/scripts/review-guardian.mjs GUARDIAN_UID Verified --synthetic-proof-reviewed
   ```

   This records a synthetic review. The live prototype does not accept identity document uploads. Registration never grants verification.
6. Invite each registered guardian with their own verified email. Send the expiring one-time code over an established channel. Each guardian enters their own code. Check the inbox and FCM permissions on each device.

## Privacy and Limits

- Android controls the native incoming-call UI. SAFE Layer lets calls ring and uses supported notifications where available. Contacts permission is optional. Android and carriers determine which calls and network signals the app receives.
- Audio is imported with consent or supplied as a bundled synthetic sample. Ordinary cellular-call recording, background microphone capture and screen capture are outside this prototype. Audio sent to Gemini must already be cleared of credentials. Automated redaction handles common text patterns and may miss information.
- Local incident payloads use AES-GCM with Android Keystore and a seven-day retention window. Background deletion is best effort. Firebase holds minimum shared records and deadlines. Configure a cloud retention policy, account deletion and an operator procedure before handling real incidents or identity evidence.
- The demo uses a persisted local deadline. Live timers require a continuously running backend and working Firestore. Push acceptance means FCM accepted a message. A guardian acknowledgment is a separate action. FCM delivery and OEM notification behavior vary.
- Optional providers are disabled without credentials. Local indications, rated or carrier-verified numbers, and clean reputation responses do not establish the caller's intentions.
- Code-safety mode is manually activated and never reads or stores codes. I4C lookup and government submission are manual. SAFE Layer generates drafts and records only the official reference entered by the user.
- Telegram moderation, WhatsApp automation, offline Whisper transcription, institutional verification, automatic evidence sync and production delivery guarantees are future scope. The Android share sheet accepts text from WhatsApp and Telegram.

See [API and architecture notes](docs/architecture.md) and [Android verification checklist](docs/device-testing.md).

## Verification

The backend type check, ESLint and all 15 Vitest tests passed locally. The production dependency audit found zero vulnerabilities at the time of verification. All seven Android unit tests and debug APK assembly passed in [GitHub Actions](https://github.com/ai-dev-intern/PromptWars-x-Quad-AI/actions/runs/47499351925). Live provider and physical-device checks require the configuration described above.
