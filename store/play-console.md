# Play Console answers — Power EQ (`com.powereq.app`)

Facts behind the answers: no `INTERNET` permission, no third-party SDKs (only AndroidX/Compose), no accounts, no ads.
`RECORD_AUDIO` = `Visualizer` spectrum only; `BLUETOOTH_CONNECT` = connected device name/address for per-device presets, kept on device.

## App content (Policy → App content)

| Section | Answer |
|---|---|
| Privacy policy | `https://nutthawutkongsopa.github.io/power-eq-android/privacy.html` (source: `docs/privacy.html`) |
| Ads | No, my app does not contain ads |
| App access | All functionality is available without special access |
| Content rating | Questionnaire, category **Utility, Productivity, Communication or other** → No to every question (no violence, sexual content, language, controlled substances, gambling; no user interaction/sharing; no location sharing; no digital purchases) → expected rating Everyone / 3+ |
| Target audience | 18 and over (avoids the Families policy; the app is not aimed at children) — or 13+ if preferred; do NOT pick under-13 |
| News app | No |
| Health apps | My app does not have any health features |
| Financial features | My app doesn't provide any financial features |
| Government app | No |
| Data safety | see below |
| Foreground service permissions | see below |

## Data safety

1. **Does your app collect or share any of the required user data types?** → **No**
   (Play counts data as "collected" only when it is sent off the device; Power EQ has no network access.)
2. Then the form skips to the summary → Save → it shows "No data collected / No data shared".

## Foreground service: `FOREGROUND_SERVICE_MEDIA_PLAYBACK`

- **Task type**: Media playback (`mediaPlayback`)
- **Description** (paste):
  > Power EQ is a system-wide equalizer. Its foreground service keeps the audio effects (equalizer, bass/treble, limiter, compressor, reverb) attached to the music the user is playing in other apps, or to the global output mix. If the service is stopped, the audio effects are released and the sound changes back mid-playback. The service shows a persistent notification with On/Off, Next preset and Stop actions; Stop ends the service and releases the effects.
- **User impact if deferred/interrupted**: the user hears the equalization disappear during playback.
- **Video**: screen recording (≤ 30 s) showing: open Power EQ → equalizer on → play music in a player → change a preset (sound changes) → pull down the notification (Power EQ controls) → switch the app to the background, music keeps its EQ. Upload to YouTube (unlisted) or Drive and paste the link.

## Store settings (Grow → Store presence → Store settings)

| Field | Answer |
|---|---|
| App category | Music & Audio |
| Tags | Equalizer, Audio, Music player (choose from Play's list) |
| Contact email | required — the developer account's email |
| Website | `https://github.com/nutthawutkongsopa/power-eq-android` |
