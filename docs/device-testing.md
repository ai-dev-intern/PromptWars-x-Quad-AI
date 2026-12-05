# Android device verification

Run automated backend and Android unit tests before the device walkthrough. Use fictional values and a device/account you control.

| Check | Expected behavior |
| --- | --- |
| Demo installation, offline | Opens User dashboard. Call, link, HELP NOW and both role views work without credentials. |
| Digital arrest recording | Plays the synthetic WAV. Offline analysis is labeled local. A consented configured account can invoke Gemini. |
| Unknown and saved callers | Labels differ. The known caller label remains informational. |
| Role and permissions denied | Manual checks remain available. System call screening stays disabled without its role. |
| Live call screening | The native dialer rings promptly. Log the response duration with an Android 10+ physical device. Test known, unknown and withheld caller ID. |
| Guardian registration | Underage guardian and incomplete assessment fail. Only the external trusted review can grant verification. |
| Invite and revoke | Reject an expired, replaced, wrong-email or duplicate guardian invitation. Revocation removes access on the guardian's account. |
| Escalation and restart | Confirm primary sharing, secondary after the deadline, and no secondary alert after primary acknowledgment. Restart the app and then restart the backend during separate live incidents. |
| Unauthorized account | Attempt to view or acknowledge a foreign incident. Firestore rules and backend checks deny access. |
| HELP NOW | Cancel once without creating an alert, then confirm with consent and see both recipient alerts. Check behavior without connectivity. |
| Provider failure | Disable provider keys, exceed quota or simulate timeout. Check labeled local fallback and I4C access. |
| Reports and safety | Edit and copy a draft, resolve the incident as owner and confirm it stops escalation. Use real portal only for legitimate reports. |
| Link scan and manual code safety | Use fictional share text and ensure the app never opens it or asks for a verification code. |
| Evidence deletion | Delete a selected local record and test seven-day expiry with a synthetic expired fixture. |
| Accessibility | Check TalkBack, large font, gesture navigation, landscape and minimum-width screen on both roles. |

Record the Android version, device model, provider configuration and observed timings with each result. Carrier-provided verification and push delivery require a live device to validate.
