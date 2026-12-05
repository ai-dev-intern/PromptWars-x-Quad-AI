# Architecture and REST contract

## Data ownership

Firebase Authentication provides the account identity. A user creates their role-specific profile once, after verifying their email. The server generates 24-hour invitation credentials and stores only their SHA-256 digests. Replacement and revocation require a recent sign-in. The two slots must point to different verified guardians. Relationship removal deletes the guardian-side membership, immediately changing future Firestore access checks.

`users/{uid}/incidents/{id}` holds the restricted, redacted cloud incident. `guardianAlerts` holds per-recipient delivery metadata and `reviews` under the incident provides an append-only decision history. Most Firestore writes are confined to Admin transactions. Android uses an in-memory Firestore cache and Room for selected local records.

An open high-risk incident carries an absolute server deadline. A worker handling due incidents re-reads status and the secondary relationship in a transaction. Acknowledgment and resolution clear the deadline. The alert document uses a deterministic per-recipient key, and the worker claims it before sending a generic FCM data event. A crash after the claim can leave push status uncertain. The Firestore inbox is independently available once the alert transaction commits.

## REST API

Send JSON under `/api`. Protected routes require an `Authorization: Bearer <Firebase ID token>` header. Request limits are coarse and in-process. A shared gateway limiter and production monitoring are required when scaling instances.

| Method and path | Request |
| --- | --- |
| GET /health | Public capability status |
| POST /profile | Role, name, E.164 phone, ISO date of birth, consent, optional relationship and qualification |
| POST /guardians/invite | Email and `primary` or `secondary` slot |
| POST /guardians/accept | Code and boolean `accept` |
| POST /guardians/revoke | Slot |
| POST /guardians/assessment | Three safety choices |
| POST /calls/analyze | Call ID, optional transcript, cloud consent and optional base64 audio |
| POST /calls/verify | E.164 phone |
| POST /links/scan | HTTP(S) URL |
| POST /incidents/create | Stable incident ID, type, score, redacted summary, sharing consent |
| POST /emergency/activate | Same incident envelope, for HELP NOW or manual code safety |
| POST /incidents/:id/acknowledge | Incident owner UID |
| POST /incidents/:id/review | Owner UID and review decision |
| POST /incidents/:id/resolve | Owner UID |
| POST /devices/register | Device ID and FCM registration token |
| DELETE /devices/:id | Revoke push registration before signing out |

Incident lists and details are read through Firestore, with linkage rules. Draft creation, official reference capture and local evidence deletion run on the phone.

## Release and deployment

Download the successful Android CI artifact or build it locally. For a public release, run **Publish Android demo** from GitHub Actions with a successful SAFE Layer CI run ID and a versioned demo tag. The workflow verifies the APK signature and attaches the build and checksum to a GitHub prerelease. Treat it as a hackathon build intended for sideloading. A store release requires a separately managed signing key and Android publishing configuration.

Run the Node API on a host with an always-on process and a fixed HTTPS URL. A static host can serve project instructions but cannot run live escalation. Build the APK with the HTTPS URL and public Firebase configuration. Keep billing disabled unless the project owner separately authorizes it. Local Node and the on-device demo are supported when always-on hosting is unavailable.
