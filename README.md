# Power EQ — system-wide equalizer for Android

A free system-wide equalizer for Android (Kotlin + Jetpack Compose). It works with music players that announce their audio sessions, and has a global mode for the whole output. Every feature is unlocked; there is no premium tier.

## Install
Download `power-eq-<version>.apk` from the [latest release](https://github.com/nutthawutkongsopa/power-eq-android/releases/latest) and open it on the phone; allow installing from that app when Android asks. Needs Android 9 or newer. Updates install over the previous version, because releases are signed with the same key.

## Features
- **Graphic equalizer**: 5 / 10 / 12 / 15 / 16 / 24 / 31 / 32 bands, or custom bands (5–32, with your own first and last frequency), ±15 dB.
- **Parametric equalizer**: up to 64 bands. Each band has a type (Low/High Pass, Band Pass, Peaking, Low/High Shelf, APO Band Pass), frequency, gain, Q and channel (L+R / L / R). You can drag bands on the graph.
- **Envelope or Cascade** band overlap, set separately for graphic and parametric.
- **Tone**: Bass (up to +22.5 dB) and Treble (up to +15 dB) knobs, with adjustable frequency and Q. **Preamp**.
- **Volume tab**: balance, limiter (threshold and release), compressor (threshold, ratio, attack, release, knee, makeup gain).
- **Reverb**: 8 presets plus Size / Damp / Fade / Filter / Mix / Pre-Delay / Pre-Delay Mix.
- **Presets**: 16 built-in graphic and 8 parametric presets, user presets (save, rename, duplicate, delete, autosave), and filters (User / Built-in / AutoEq / Graphic / Parametric).
- **AutoEq**: import the AutoEq project zip, or single `ParametricEQ.txt` / `GraphicEQ.txt` files. Presets are suggested for the connected headphones. You can also export a preset as `ParametricEQ.txt`.
- **Per-device presets**: speaker, wired, USB, any Bluetooth, or a specific Bluetooth device. They switch automatically.
- **Frequency response graph** with a live spectrum visualizer.
- **Notification controls**, **Quick Settings tile**, **home-screen widget**.
- **Settings**: increased accuracy, block size, smooth gains near max volume, global mode, value labels (hidden / dB / %), theme and accent colour.

## Build
Requires the Android SDK (platform 36) and JDK 17.
```
./gradlew assembleDebug        # app: eq/build/outputs/apk/debug/eq-debug.apk
./gradlew assembleRelease      # eq/build/outputs/apk/release/eq-release.apk (signed with POWEREQ_* from ~/.gradle/gradle.properties, else the debug key)
./gradlew testDebugUnitTest    # DSP + import tests
```

## How it works
See [MECHANICS.md](MECHANICS.md) for the filter formulas, ranges and defaults, and where each value comes from.

## Desktop
A system-wide desktop version for Linux (PipeWire/PulseAudio) and Windows (VB-Cable) lives in [power-eq-desktop](https://github.com/nutthawutkongsopa/power-eq-desktop). It uses the same curve, band layout and processing formulas as this app.

## License
Apache License 2.0 — see [LICENSE](LICENSE). You may use, modify and redistribute it, including commercially, as long as you keep the [NOTICE](NOTICE) file (credit to the original Power EQ project) and the license, and mark the files you changed.
