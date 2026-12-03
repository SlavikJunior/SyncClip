---
name: SyncClip Firebase
description: Use when changing SyncClip sign-in, session tokens, Firebase Auth, FCM push, or the desktop password fallback. Covers the mobile Firebase flow, desktop fallback, AUTH_PROVIDER modes, FCM registration, and secrets.
metadata:
  version: "1.0.0"
---

# SyncClip Firebase

Firebase project `syncclip-app`; package/bundle `io.github.slavikjunior.syncclip`. Client configs are public and committed; the FCM service account is not.

## Sign-in
- Mobile: Firebase email/password or Google -> ID token -> `POST /v1/auth/firebase` `{idToken, deviceId, deviceName, osType}` -> server JWT.
- Save the JWT in `SessionStore`, then call `POST /v1/fcm/register`.
- Desktop: `:core:firebase` returns `NOT_SUPPORTED`; fall back to `POST /v1/auth/login|register` with `PasswordAuthRequestDto`. No Google sign-in.
- Fall back only on `NOT_SUPPORTED`; do not mask other Firebase errors.
- Password minimum 8; account password is not the E2EE master password.

## Provider modes
- `AUTH_PROVIDER=both` is required for Desktop + mobile in one account.
- Firebase login binds to an existing account by verified email.
- `firebase` disables password routes (404); `password` disables Firebase.

## FCM
- Android `SyncClipMessagingService`; iOS Swift `FirebaseBridge`; Desktop has no push.
- Server `PUSH_PROVIDER=fcm`, credentials at `syncclip-backend/secrets/fcm.json`.
- Never commit or log the service account; absent key -> push disabled, server starts.

## Config and verify
- Android: `syncclip-client/app/androidApp/google-services.json`; iOS: `syncclip-client/app/iosApp/iosApp/GoogleService-Info.plist`.
- `./gradlew :feature:auth:impl:jvmTest :core:firebase:jvmTest`; Android `:app:androidApp:assembleDebug`.
- iOS: `xcodegen generate` + xcodebuild (`ARCHS=arm64`, no iosX64).
- E2E: `SYNCCLIP_E2E_URL=... *DesktopPasswordAuthE2eTest*`.
