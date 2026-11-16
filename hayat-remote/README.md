# HAYAT REMOTE

Two Android apps that talk over your local Wi-Fi:

- **controller**: runs on the phone (Moto G Play 2024).
- **receiver**: runs on the TV box (X96Q H313).
- **core**: shared protocol, crypto, secure storage, theme, and the unit tests.

Status: **Phase 1** (skeleton, secure QR + PIN pairing, encrypted transport, CI). Remote
buttons (D-pad, volume, media, touchpad, keyboard) are Phase 2 and later. Until then every
command except PING and CAPS is answered `UNSUPPORTED`; nothing pretends to work.

## Project layout

```
hayat-remote/
  settings.gradle.kts  build.gradle.kts  gradle.properties
  core/        protocol, Crypto, Handshake, PairingWindow/Payload, SecureStore, theme, tests
  controller/  Compose UI, RemoteClient, mDNS discovery, QR scanner
  receiver/    Compose UI + QR, foreground service, RemoteServer, mDNS advertiser
  docs/        CAPABILITY_MATRIX.md, TESTING.md
.github/
  workflows/hayat-remote.yml        build workflow
  scripts/locate_hayat_remote.py    safe ZIP extractor / project locator
```

## Security model (Phase 1)

- Pairing: the TV shows a QR code (address + random 128-bit token) and a separate 6-digit
  PIN. The phone needs both. The PIN is not in the QR code.
- Handshake: ephemeral ECDH (P-256) on both sides, keys derived with HKDF-SHA256 from the
  ECDH secret plus the token/PIN (or the stored pair key on later connections). Both sides
  prove the derived key with an HMAC over the full transcript. No proof, no session.
- Transport: AES-256-GCM, separate key per direction, counter nonces (replay, reorder and
  tamper all fail).
- Pairing window: 5 minutes, single use, locked after 5 wrong attempts.
- Receiver accepts only site-local, link-local or loopback peers. Nothing is exposed to the
  internet; do not port-forward the receiver port.
- Keys and paired devices are stored encrypted with an Android Keystore key. No cloud, no
  accounts, no analytics. `allowBackup` is off.
- Revoke: the receiver's "Revoke" button deletes the key and drops live sessions. The
  controller's "Forget" removes it on the phone.

## Build (no computer needed)

1. Merge branch `hayat-remote-phase1` into `main` (GitHub app: Pull requests > Merge).
2. Actions tab > **Build HAYAT REMOTE** > Run workflow. (It also runs on every push that
   touches `hayat-remote/`.)
3. When it is green, open the run > Artifacts: `HAYAT-REMOTE-apks` and `HAYAT-REMOTE-build-logs`.

To build from a ZIP instead, upload `hayat-remote-<anything>.zip` to the repo root (or pass
its path in the `project_zip` input). The workflow extracts it safely (no absolute paths,
`..`, symlinks or oversized archives) and strips extra nesting. The existing
`HAYAT-project.zip` belongs to another project and is ignored.

## Install

Phone: download `HAYAT-REMOTE-controller-debug.apk`, open it, allow "install unknown apps"
for your browser/file manager.

TV box: copy `HAYAT-REMOTE-receiver-debug.apk` to the box (USB stick or a file-manager app
with the phone's share), install it, open **HAYAT Receiver**. It starts a foreground service
and shows a QR code and PIN.

Pairing: both devices on the same Wi-Fi > open the controller > Scan QR code > type the PIN.
If scanning is not possible use "Pair manually" with the IP, port, pairing code and PIN
shown on the TV.

## Known limits

See `docs/CAPABILITY_MATRIX.md`. In short: no Android API lets an ordinary app inject D-pad
keys or control HDMI-CEC; Phase 2 uses the Accessibility Service plus documented fallbacks,
and the Samsung LCD needs an IR blaster.
