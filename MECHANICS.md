# Mechanics sheet

Source program: `Poweramp-Equalizer-build-1035-bundle-play.xapk` (package `com.maxmpz.equalizer`, build 1035009).
The first file given (`poweramp-equalizer.apk`) turned out to be the Aptoide store installer (package `cm.aptoide.pt`) and has no equalizer code.

How it was read:
- Native sound core `lib/arm64-v8a/libpeqcore.so`: decompiled with Ghidra 12.1.4 headless. Addresses are Ghidra addresses (image base 0x100000), so file offset = address − 0x100000.
- Java/Kotlin layer `classes.dex`: Dalvik bytecode listing (`dexdump -d`). The code is obfuscated, so methods are named as `class.method:signature` exactly as they appear.
- Resources and settings screens: `aapt2 dump resources` / `aapt2 dump xmltree`.

This app's own code was written from the rules below. No decompiled code was copied.

## Band model — `com.maxmpz.dsp.data.Band`
| Rule | Value | Source |
|---|---|---|
| Band types | 0 Low Pass, 1 High Pass, 2 Band Pass, 3 Peaking, 4 Low Shelf, 5 High Shelf, 6 Band Pass (APO) | `Band.<init>(IIFLjava/lang/String;ZZII)V` (rejects type < 0 or > 6); names and order from resource `array/eq_param_type_modes` |
| Channels | 0 = L+R, 1 = L, 2 = R | `Band.Х(I)Z` clamps 0..2; `array/eq_param_lr_modes` |
| Frequency range | 1 .. 24000 Hz | `Band.y(I)Z` |
| Q range | 0.1 .. 12.0 | `Band.H(F)Z` |
| Stored gain | normalised = gainDb / 15, clamped to [min, 1]; min = −1 for EQ bands, 0 for tone bands | `Band.у(F)V` (divides by 15.0), `Band.<init>` sets min −1 when isEqu |
| Gain read back | normalised × 15 dB; for a non-EQ band of type 0 (bass tone) × 22.5 dB | `Band.А()F` |
| Default parametric Q | 0.707107 | `hb.e0` (APO text parser) |
| Max parametric bands per preset | 64 | `hb.e0` stops at 64 |

## Coefficient formulas — native `equ5_calc_coefs_w_gain` @ 0x002591b8
w0 = 2π·f/rate (f limited below rate/2), α = sin(w0)/(2Q), cookbook biquads normalised by a0:
- type 0 LP: b = ((1−cos)/2, 1−cos, (1−cos)/2), a = (1+α, −2cos, 1−α). **Gain is not in the coefficients.**
- type 1 HP: b = ((1+cos)/2, −(1+cos), (1+cos)/2). **Gain is not in the coefficients.**
- type 2 BP: b = (α, 0, −α). **Gain is not in the coefficients.**
- type 6 BP (APO): same as type 2, with b scaled by 10^(gain·0.05) (constant 0.05 @ 0x00114c18). Gain is included.
- type 3 Peaking: A = 10^(gain·0.025) (constant 0.025 @ 0x00114e08), b = (1+αA, −2cos, 1−αA), a = (1+α/A, −2cos, 1−α/A).
- types 4/5 Low/High shelf: cookbook shelves with 2·√A·α.
- 2π constant @ 0x00114e20.
- JNI wrappers: `native_calc_bands_coefs` @ 0x0025884c, `native_modify_coefs_for_gain` @ 0x00259014 (both need rate > 8000).

## Response evaluation — native `native_filter_evaluate_freqs` @ 0x00258bac
- Points are log-spaced between fMin and fMax.
- If the gain is in the coefficients: dB = 20·log10(max(|H|, 1e-6)) (floor constant @ 0x00114c40).
- Otherwise (LP/HP/BP): dB = |H| × gainDb. This is why the tone knobs (a low-pass "bass" band and a high-pass "treble" band) act as boosts.
- Caller `FrequencyResponseScroller.Р(nq, Band)`: rate 48000, range 20 .. 24000 Hz, graph height covers ±15 dB.

## Tone (Bass / Treble)
| Value | Number | Source |
|---|---|---|
| Bass band | type 0 (low pass), named "bass" | `hf.<init>(III)V` |
| Treble band | type 1 (high pass), named "treble" | `hf.<init>(III)V` |
| Bass default freq / Q | 90 Hz / 0.8 | `hf.X()I`, `hf.x()F` |
| Treble default freq / Q | 10000 Hz / 0.6 | `hf.y()I`, `hf.у()F` |
| Bass freq knob | 20 .. 250 Hz, default 90 | tone settings screen code near `"_bassFreq"` (`tf.<init>(IDDDII)V`) |
| Treble freq knob | 5000 .. 15000 Hz, default 10000 | near `"_trebleFreq"` |
| Tone Q knob | 0.1 .. 2.0 | near `"_bassQ"` / `"_trebleQ"` |
| Bass max gain | 22.5 dB | `Band.А()F` |
| Treble max gain | 15 dB | `Band.А()F` |

## Graphic equalizer layout — `res/xml/peq_equ_bands.xml`, `array/pref_peq_equ_bands`
- Band counts: 5, 10 (ISO), 12, 15 (ISO), 16, 24, 31 (ISO), 32. Default 10.
- Custom bands: count 5..32 (default 10), first frequency 5..200 Hz (default 20), last frequency 14..20 kHz in 500 Hz steps (default 16 kHz).
- Band layout formula (`hf.А(IIIZ)[Band`): n = clamp(count, 5, 32). First/last frequency by count: n < 10 → 60 / 14000 Hz; n < 12 → 31 / 16000; n < 15 → 29.5 / 16000; n < 24 → 25 / 16000; n < 31 → 25 / 20000; otherwise 15.874 / 20000. Custom bands clamp first to 5..400 Hz and last to 10..24 kHz. Centre i = round(10^(log10 first + (log10 last − log10 first)·i/(n−1))).
- Graphic bands are **Band Pass** (type 2) filters, so each band adds gain × |H(f)|. Q = 1.0841 + (3.33 − 1.0841)·(n − 5)/27 (from `Utils.H` (normalise) and `Utils.p` → `qz0.A` (lerp)).
- The 10-band centres 31, 62, 125 … 16K are also the keys of the built-in preset strings; they are interpolated onto whatever layout is active.
- Overlap modes `array/pref_eq_overlap_entries`: Envelope, Cascade. Cascade sums the bands. Envelope avoids spikes. AutoEq parametric presets always use Cascade (string `pref_autoeq_cascade_hint`). **Estimated:** the exact Envelope formula (here: summed dB divided by the summed overlap of the band shapes when that sum is above 1).

## Built-in presets — `kk0.s(Context, SQLiteDatabase, Z)V`
Graphic presets are strings of normalised gains (× 15 dB), `bass=` (× 22.5 dB), `treble=` (× 15 dB) and a linear `preamp`. All 16 graphic presets were copied value for value: Bass, Bass Extreme, Bass & Treble, Treble, Flat, Classical, Dance, Rock, Techno, Phone Speaker, Live, Middle, Pop, Soft, Soft Bass, Soft Treble.
Parametric built-ins from the same method:
- Bass & Treble: LP 100 Hz +10.5 dB Q 1.03 and HP 8000 Hz +6.2 dB Q 0.83
- Punchy Bass: LP 142 Hz +10.5 dB Q 1.99
- Soft Bass: Low Shelf 131 Hz +6.3 dB Q 0.97
- Clarity: HP 3350 Hz +6.0 dB Q 1.25
- Tone Lows / Tone Highs / Tone Lows & Highs: bass knob 8/15 (12 dB) and/or treble knob 6 dB
- Middle (parametric), from `hm0.invoke` case 0: Band Pass 1500 Hz +9 dB Q 0.72; Low Shelf 200 Hz −3.8 dB Q 1.01; High Shelf 12000 Hz −5.4 dB Q 0.6
- Voice, from `hm0.invoke` case 1: Band Pass 505 Hz +3 dB Q 1.32; Band Pass 1450 Hz +6 dB Q 1.022; Low Pass 56 Hz −12.9 dB Q 1.05; High Pass 8500 Hz −5.9 dB Q 0.83

## AutoEq / EqualizerAPO import — `hb.e0`, `hb.S(String,II)I`
- `Preamp:` line, then `Filter n: ON <code> Fc <Hz> Gain <dB> Q <q>`.
- Codes: PK/PEQ/Modal → 3, LS/LSC → 4, HS/HSC → 5, LP/LPQ → 0, HP/HPQ → 1, BP → band pass.
- Zip import of the whole AutoEq project (`import_presets_from_zip_autoeq`). Imported presets replace AutoEq presets that have the same name.
- The original bundles `assets/auto_eq.db` (17,703 presets). **Not copied**: this app imports the AutoEq zip or text files instead.

## Audio pipeline — `pd0.р(ILjava/lang/String;)V` ("PeqPipelineImpl")
- Android `DynamicsProcessing`, variant 0, 2 channels, pre-EQ + MBC + limiter, per-channel input gain, preferred frame duration = block size.
- Priority 1337 (`tc0` created with 1337).
- EQ stage band count, `qd0.<init>()V`: default pipeline mode = 300 bands, or 450 with increased accuracy; AIDL mode 1 = 256/381; AIDL mode 2 = 64. Pipeline probe 300 (`n80.B(Context)V`).
- Frame duration (`qd0.К`): block size in samples (`peq_blocksize`, default 4096; `peq_blocksize_hires` 8192 above 48 kHz) × 1000 / rate. This app's Block Size "Auto" = 4096 samples. FFT size = next power of two of rate × frame (8 .. 16384, `h7.B(IF)I`).
- Band edges (`qd0.B(I[F)V`, `qd0.В(IDD)I`): with bin = rate / FFT size, the first k+1 edges are (i + 0.1) × bin (one FFT bin per band), the rest log-spaced from k × bin up to min(20000, rate/2 − bin), the last edge rate/2. k is the largest count for which the log part still fits the band budget. Each band's gain is the curve averaged over the bins it holds.
- AIDL effect engines (Android 14+) cap a stage at 128 bands. This app then splits the curve over pre-EQ (low half) and post-EQ (high half), 254 bands in total; the stage cap is probed once on a throwaway session, as the original's `DetectPipelineNewModel` does.
- Measured on a vivo V2511 (Android 16, AIDL) with a stepped-sine meter on the output mix: 10-band graphic bands (31 Hz .. 4 kHz, +6 dB each) and Bass / Treble (Bass 60 Hz Q 0.8, Treble 10 kHz Q 0.6) match the original within ±0.25 dB. The original also lowers the whole output by 6 dB; this app doesn't (yet).
- Some engines run the MBC stage even when it's disabled, so an "off" compressor is sent as neutral bands (ratio 1, no gate, 0 dB gains).
- Limiter (`qd0.<init>()V`): attack 1e-6 ms, release 75 ms, ratio 768 (default pipeline; 50 in AIDL modes), threshold 0 dB, post gain 0. A second profile uses release 175 ms and threshold −3.5 dB.
- EQ band gains within ±0.005 dB are sent as 0 (`qd0.о(D,EqBand,EqBand,FFF)V`).
- Compressor = 2-band MBC (`qd0.P()V`): band 0 ends at the compressor Frequency, band 1 covers the rest, and both get the same parameters when the compressor is on.
- Compressor parameter table (`qc0.<clinit>`, min / max / default): Attack 1 / 120 / 2.5 ms; Release 1 / 500 / 17 ms; Knee 0 / 20 / 4 dB; Ratio 1 / 10 / 8.7; Expand Ratio 1 / 10 / 1; Threshold −90 / 0 / −50 dB; Noise Gate −90 / 0 / −90 dB; Pre-gain 0 / 45 / 0 dB; Gain 0 / 45 / 35 dB; Frequency up to 20000 Hz (default 20000).
- Visualizer capture size 1024 (`pd0.р`).
- Sample-rate sanity range 44100..384000 (`pd0.р`).

## Reverb — `array/reverb_preset_labels`, strings `reverb_*`
- Presets: Auditorium, Great Hall, Small Room, Echo, Light Reverb, Scene, Stadium, Studio.
- Controls: Size, Damp, Fade, Filter, Mix, Pre-Delay, Pre-Delay Mix.
- **Estimated:** all preset values, and the mapping onto Android's EnvironmentalReverb (the original runs its own reverb plugin).

## Other options taken from the settings screens
Labels (Hidden / dB / %), DVC (not possible without system access — left out), Smooth Equalizer/Tone Gains, Increased Accuracy, Block Size, per-output presets (speaker / wired / USB / Bluetooth per device), AutoEq suggestions per device, buttons row (on/off, eq, tone, limit, compressor, global, vis), Quick Settings tile, notification controls, widget.
