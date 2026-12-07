# Supertonic 3 with Russian — recommended replacement for Piper Irina

fetched: 2026-12-07
sources:
- https://k2-fsa.github.io/sherpa/onnx/tts/all/Russian/supertonic-3-ru.html
- https://huggingface.co/Supertone/supertonic-3
- https://github.com/k2-fsa/sherpa-onnx/blob/master/kotlin-api-examples/test_supertonic_tts.kt
- https://github.com/k2-fsa/sherpa-onnx/pull/3605 (merged 2026-05-13, "Add support supertonic 3")
- https://github.com/k2-fsa/sherpa-onnx/blob/master/scripts/supertonic/generate_voices_bin.py

## Model facts

- 31 languages: en, ko, ja, ar, bg, cs, da, de, el, es, et, fi, fr, hi, hr, hu, id, it, lt, lv, nl, pl,
  pt, ro, **ru**, sk, sl, sv, tr, uk, vi
- 10 speakers (sid 0–9), sample rate 24 000 Hz
- license: **openrail** (card `license: openrail`), HF `Supertone/supertonic-3`
- upstream repo files: `onnx/{duration_predictor,text_encoder,vector_estimator,vocoder}.onnx`,
  `onnx/tts.json`, `onnx/unicode_indexer.json`, `voice_styles/{F1..F5,M1..M5}.json`

## Download (sherpa-onnx package, int8)

```
https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2
```

- archive size: **122.8 MB** (asset uploaded 2026-05-13, release tag `tts-models`)
- unpacked files (names used by sherpa-onnx, from official examples):

```
sherpa-onnx-supertonic-3-tts-int8-2026-05-11/
  duration_predictor.int8.onnx
  text_encoder.int8.onnx
  vector_estimator.int8.onnx
  vocoder.int8.onnx
  tts.json
  unicode_indexer.bin
  voice.bin
```

There is no tokens.txt / lexicon / espeak data — no G2P files needed.

## Listen before integrating

Per-speaker Russian samples (official docs, 10 sentences each):

```
https://k2-fsa.github.io/sherpa/onnx/tts/all/supertonic/v3/mp3/ru/sid-0-ru-0.mp3
...
https://k2-fsa.github.io/sherpa/onnx/tts/all/supertonic/v3/mp3/ru/sid-9-ru-9.mp3
```
(pattern `.../v3/mp3/ru/sid-{0..9}-ru-{0..9}.mp3`)

Ready-made Android TTS Engine APK with this model (sherpa-onnx v2.0.3), for auditioning:
`https://huggingface.co/csukuangfj2/sherpa-onnx-apk/resolve/main/tts-engine-new/2.0.3/sherpa-onnx-2.0.3-arm64-v8a-rus-tts-engine-sherpa-onnx-supertonic-3-tts-int8-2026-05-11.apk`

## sid → voice style

`generate_voices_bin.py` merges `sorted(glob("*.json"))` from `voice_styles/`.
Sorting `F1..F5, M1..M5` gives:
- **sid 0–4 = F1–F5 (female)**
- **sid 5–9 = M1–M5 (male)**

(This is derived from the packaging script, not stated verbatim in docs — confirm by ear on the mp3 samples.)

## Kotlin usage

```kotlin
import com.k2fsa.sherpa.onnx.*

val dir = File(filesDir, "sherpa-onnx-supertonic-3-tts-int8-2026-05-11").absolutePath

val config = OfflineTtsConfig(
    model = OfflineTtsModelConfig(
        supertonic = OfflineTtsSupertonicModelConfig(
            durationPredictor = "$dir/duration_predictor.int8.onnx",
            textEncoder       = "$dir/text_encoder.int8.onnx",
            vectorEstimator   = "$dir/vector_estimator.int8.onnx",
            vocoder           = "$dir/vocoder.int8.onnx",
            ttsJson           = "$dir/tts.json",
            unicodeIndexer    = "$dir/unicode_indexer.bin",
            voiceStyle        = "$dir/voice.bin",
        ),
        numThreads = 2,
        debug = false,
    ),
)

val tts = OfflineTts(config = config)      // or OfflineTts(assetManager = assets, config = config)

val gen = GenerationConfig(
    sid = 3,                                 // 0..4 female
    speed = 1.0f,
    numSteps = 8,                            // docs use 8
    extra = mapOf("lang" to "ru"),           // REQUIRED for Russian
)

val audio = tts.generateWithConfig("Привет! Это проверка русского синтеза.", gen)
audio.save("$filesDir/out.wav")             // 24 kHz mono float -> wav
tts.release()
```

Streaming-ish variant: `generateWithConfigAndCallback(text, gen, callback)` — callback returns 1 to
continue, 0 to stop.

## Notes / pitfalls

- `extra = mapOf("lang" to "ru")` is mandatory; without it the model runs its default language.
- 24 kHz output (vs 22.05 kHz for piper irina) — resample if the rest of the pipeline expects 22050.
- `numSteps` trades speed for quality (docs examples use 8; upstream default 5 per GenerationConfig).
- int8 only package exists for Supertonic 3 in `tts-models`; fp32 would be ~4x larger.
- Secret-free license (openrail), unlike Silero's CC BY-NC.
