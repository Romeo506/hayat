# Capability matrix: X96Q H313 (Android 9, SDK 28) + Samsung LCD

Rule: "Works" is written here only after it was run on the real X96Q and you reported it.
Everything below is IMPLEMENTED but NOT YET TESTED on the box unless stated. The one thing
confirmed on your hardware so far: pairing, connecting and the CAPS command (your screenshot).

| Capability | Mechanism in the app | Needs | Status |
|---|---|---|---|
| Pairing (QR/manual + PIN), reconnect, encrypted link | ECDH + HMAC + AES-GCM | same Wi-Fi | CONFIRMED on device |
| Capabilities readout | CAPS | none | CONFIRMED on device |
| Several TV boxes | list of paired receivers, switch with Connect | none | Implemented, untested |
| Volume up/down/mute | AudioManager on the box | none | Implemented, untested |
| Play/pause/stop/next/prev/rewind/forward | media key dispatch to the active player | a player that handles media keys | Implemented, untested |
| TV apps list + launch | PackageManager on the box | none | Implemented, untested |
| Back / Home / Recents | Accessibility global actions | Accessibility service ON | Implemented, untested |
| D-pad / OK | Accessibility focus navigation (or `su` key events if the box is rooted) | Accessibility ON; works only in screens with focus navigation | Implemented, untested. Falls back to a clear error; use Touchpad there |
| Touchpad / mouse cursor, click, long press, scroll | Overlay cursor + gesture dispatch | Accessibility ON | Implemented, untested |
| Phone keyboard to TV | ACTION_SET_TEXT on the focused text field | Accessibility ON and a focused text field | Implemented, untested |
| Enter and Menu keys | Only via `su` (rooted box) | root | Reported UNSUPPORTED unless rooted |
| Voice commands | Phone speech recognizer, parsed locally (unit-tested) | Google speech service on the phone; English works best | Implemented, parser unit-tested |
| HDMI-CEC (TV power, volume, input) | No public Android API for apps | n/a | Not available |
| Samsung LCD power/volume/input | Needs IR; phone has none, TV has no network control | external Wi-Fi IR blaster | Not available without extra hardware |

Update this table from the on-device run of `TESTING.md`.
