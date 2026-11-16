# Capability matrix: X96Q H313 (firmware X96Q-20260127-H10090) + Samsung LCD

Rule: a row is "Works" only after it was run on the real hardware and recorded below.
Nothing here has been run on the real X96Q yet, so nothing is marked Works.

| Capability | Mechanism | Expected | Status on your hardware |
|---|---|---|---|
| Phone finds box (mDNS) | NsdManager | Likely | NOT TESTED |
| QR + PIN pairing | App-layer ECDH + HMAC | Yes | Unit-tested on JVM loopback only; NOT TESTED on device |
| Authenticated reconnect | Stored pair key | Yes | Unit-tested on JVM loopback only; NOT TESTED on device |
| Encrypted transport | AES-256-GCM | Yes | Unit-tested on JVM loopback only |
| Volume / mute | AudioManager in receiver | Likely (Phase 2) | NOT IMPLEMENTED |
| Play/pause/next/prev | MediaSession key dispatch | Partly, app-dependent (Phase 2) | NOT IMPLEMENTED |
| Back / Home / Recents | Accessibility global actions (user enables once) | Likely (Phase 2) | NOT IMPLEMENTED |
| Touchpad swipes / taps | Accessibility gesture dispatch | Likely (Phase 2) | NOT IMPLEMENTED |
| D-pad / OK / Menu keys | No public API for normal apps. Options: Accessibility focus navigation (partial), or local ADB if the box's adbd listens on TCP | Uncertain | NOT IMPLEMENTED; wireless debugging is missing on this firmware, TCP adbd must be tested, never assumed |
| Text input | Accessibility ACTION_SET_TEXT on focused field | Partly | NOT IMPLEMENTED |
| App launcher / installed apps | PackageManager launch intents | Likely | NOT IMPLEMENTED |
| HDMI-CEC (TV power, volume, input) | No public Android API on non-TV builds | Very unlikely from an app | NOT TESTED; will be reported as unsupported if no path exists |
| Samsung LCD power/volume/input | Needs IR. Phone has no IR blaster; non-smart TV has no network control | No, without hardware | Needs an external Wi-Fi IR blaster (adapter interface planned) |

Update this table from the on-device run of `TESTING.md`.
