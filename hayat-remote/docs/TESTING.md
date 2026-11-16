# Testing checklist (Phase 1)

## Automated (run by GitHub Actions, `:core:testDebugUnitTest`)
- [x] written: pairing with correct PIN succeeds, both sides derive the same pair key, encrypted echo works
- [x] written: wrong PIN rejected and counted
- [x] written: refused when the pairing window is closed
- [x] written: session with stored key works; wrong key fails
- [x] written: QR payload round trip and garbage rejection
- [x] written: pairing window expiry and lock after failures
- [x] written: command/ack JSON round trip

"written" means the test exists. It counts as passing only when the Actions run is green.

## Manual, on the real devices
1. [ ] Install both APKs. Receiver opens and shows status "Listening", a QR code and a PIN.
2. [ ] Controller scans the QR, PIN accepted, status "Connected".
3. [ ] Wrong PIN is rejected; after 5 wrong PINs the receiver shows no active code.
4. [ ] Ping returns EXECUTED pong. Capabilities returns JSON with the box's SDK and model.
5. [ ] Turn Wi-Fi off/on on the phone, tap Connect again: reconnects without re-pairing.
6. [ ] Reboot the box, open the receiver, Connect from the phone: no re-pairing needed.
7. [ ] Revoke the phone on the receiver: the phone's next command fails, Connect is refused.
8. [ ] mDNS: the phone lists the receiver under "seen on this network".
9. [ ] Record every result, including failures, in `CAPABILITY_MATRIX.md`.
