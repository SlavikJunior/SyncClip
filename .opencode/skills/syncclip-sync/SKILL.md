---
name: SyncClip Sync
description: Use when changing clipboard capture, LAN/WAN delivery, offline queue, deduplication, reconnect, or online/offline behavior in SyncClip. Covers eventId, mDNS/TCP, WebSocket, ACK, retry, and history limits.
metadata:
  version: "1.0.0"
---

# SyncClip Sync

One capture produces one `eventId`, shared by LAN and WAN. Deduplicate for 5 min in `ClipboardIncomingSink`; ignore your own `originDeviceId`; ACK only after apply.

## Capture
- Local copy wins if its timestamp is `> lastInjection + 500 ms`.
- Ignore a remote packet with the same `payloadHash` for 200 ms.
- Remote insert only if `> 500 ms` since the last local copy, autopaste is on, and Online; otherwise write history only.
- Max text: 512 KiB UTF-8.

## LAN
- mDNS `_syncclip._tcp.local.` with TXT `userId`/`deviceId` (ADR-003).
- TCP frame: 4-byte length + UTF-8 JSON.
- Parallel unicast; 300 ms budget for connect + ACK; fall back to server if no peer ACK.
- Offline stops the LAN server and announcement.

## WAN
- `/v1/sync?deviceId=<uuid>`; JWT in `Authorization`; ACK after apply.
- Server sends pending first frame up to 4 MiB, then queued packets.
- Offline queue: 30 packets/device, TTL 48 h, evict oldest by `seq`.
- Reconnect: `1s * 2^n`, cap 30 s; 5 failures -> `SUSPENDED` (still retries at 30 s).
- `SESSION_REVOKED` stops the transport.

## History and gate
- Defaults 10 entries / 7 days / 10 MiB; ranges 5–200 / 1 h–30 days / 1–100 MiB.
- Evict only unpinned on count/TTL; pinned still count toward bytes.
- Online/Offline and `pauseUntilMillis` gate all transports; the server queue grows offline.

## Verify
- `./gradlew :core:lan:jvmTest :feature:sync:impl:jvmTest` in `syncclip-client/`.
- LAN discovery: `SYNCCLIP_MDNS_TEST=1 ... *JmDns*`.
- E2E: `SYNCCLIP_E2E_URL=... *BackendRelayE2eTest*`.
