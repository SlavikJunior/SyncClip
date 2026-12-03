---
name: SyncClip E2EE
description: Use when touching SyncClip encryption, master password, canary, key storage, encrypted WebSocket payloads, or iOS Share Extension crypto. Covers PBKDF2, AES-256-GCM wire format, lockout, storage, and cross-language test vectors.
metadata:
  version: "1.0.0"
---

# SyncClip E2EE

The server must never see the master password, the derived key, or plaintext. Only ciphertext and routing metadata leave the client.

## Key and payload
- `key = PBKDF2(masterPassword, salt=userId, iterations=100000, keyLen=32)`.
- AES-256-GCM; fresh 96-bit IV per packet; 16-byte tag.
- Wire: `base64(IV ‖ ciphertext ‖ tag)`; `payloadHash = SHA-256(plaintext)`.
- Crypto lives in `:shared:crypto`; `expect/actual` only for CSPRNG.
- Do not add a crypto dependency or change the format without client/server/Swift coordination.

## Canary and lockout
- Canary plaintext: `"syncclip-canary-" + UUID`; store encrypted via `POST /v1/auth/canary`.
- Validate with `GET /v1/auth/canary`; failure is `POST /v1/auth/canary/attempt`.
- Lockout: 3 attempts -> 5 min, 3 -> 5 min, 3 -> 2 h.
- Client keeps `remainingAttempts`/`lockedUntil` in `E2eeLockoutStore`; do not send while locked.

## Key storage
- Android: Keystore envelope (`AndroidKeystoreE2eeKeyStorage`).
- iOS: Keychain `AfterFirstUnlockThisDeviceOnly`.
- Desktop: `~/.syncclip/e2ee.key`, mode `rw-------` (known debt).
- Call `E2eeKeyStore.hydrate()` at startup before unlock.

## iOS Share Extension
- CryptoKit + `URLSessionWebSocketTask`; shared Keychain access group.
- Session mirror is in App Group `UserDefaults`; no refresh token in the extension.
- Kotlin and Swift duplicate the format; change both and keep `AesGcmShareVectorTest` green.

## Verify
- `./gradlew :shared:crypto:jvmTest :feature:sync:impl:jvmTest` from `syncclip-client/`.
- Add a vector for any wire-format change; never log keys, passwords, or plaintext.
