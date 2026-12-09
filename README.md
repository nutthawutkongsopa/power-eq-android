# Open EQ — system-wide equalizer for Android

A free system-wide equalizer for Android (Kotlin + Jetpack Compose). It works with music players that announce their audio sessions, and has a global mode for the whole output. Every feature is unlocked; there is no premium tier.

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
Requires the Android SDK (platform 35) and JDK 17.
```
./gradlew assembleDebug        # app: eq/build/outputs/apk/debug/eq-debug.apk
./gradlew testDebugUnitTest    # DSP + import tests
```

## How it works
See [MECHANICS.md](MECHANICS.md) for the filter formulas, ranges and defaults, and where each value comes from.

## Desktop preview
`desktop/` is a small desktop preview of the same equalizer: the same curves, presets and controls, with no audio processing. It is built into `build/libs/openeq-desktop.jar`:
```
./gradlew assemble
java -jar build/libs/openeq-desktop.jar                           # open the preview
java -jar build/libs/openeq-desktop.jar --screenshot shot.png     # save a picture and exit
```
