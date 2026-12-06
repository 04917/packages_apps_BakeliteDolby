# BakeliteDolby (Dolby Atmos)

AOSP privileged system app (`BakeliteDolby`, launcher & Settings label **Dolby Atmos**) built with Jetpack Compose and Material 3 Expressive for controlling the Dolby DAP (`AudioEffect` UUID `9d4921da-8225-4f29-aefa-39537a04bcaa`) engine.

## Features
- **Master Dolby Atmos Control**: Live waveform hero toggle, active audio output indicator (Speaker, Headphones, Bluetooth, USB), Quick Settings tile, Settings → Sound summary provider, and boot persistence (`DolbyEffectService`).
- **7 Sound Profiles**: Dynamic, Movie, Music, Game, Voice, Casual, and Mood with per-profile state.
- **Interactive Graphic Equalizer**: 10-band, 15-band, and 20-band modes (±15.0 dB), draggable cubic-spline frequency curve, accessible individual band sliders with tap-to-reset, 19 built-in presets, and custom user presets with undoable deletion.
- **Intelligent Equalizer & Spatial Processing**: IEQ (`Off`, `Detailed`, `Balanced`, `Warm`), Volume Leveler, Dialogue Enhancer (`1–12`), Headphone & Speaker Virtualizers, and Stereo Widening (`4–64`).
- **Tone Shaping & Device Memory**: Bass Enhancer (`0–100%` with Balanced / Sub Boost / Punch curves), Midrange Presence, Treble Clarity, optional per-output-device state memory, and profile reset controls.

## Integration
Add the repository to your manifest (e.g. `packages/apps/BakeliteDolby`) and include the package in your device makefile:

```makefile
PRODUCT_PACKAGES += \
    BakeliteDolby
```
