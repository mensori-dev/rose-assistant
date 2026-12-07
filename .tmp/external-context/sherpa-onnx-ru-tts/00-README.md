# Russian offline TTS for sherpa-onnx (Kotlin/Android) — verified facts

fetched: 2026-12-07
sources: GitHub API (k2-fsa/sherpa-onnx releases + source), k2-fsa.github.io docs, HF API, snakers4/silero-models repo, Supertone/supertonic-3

## Bottom line

1. **Silero TTS cannot be loaded by sherpa-onnx.** No Silero entry in `OfflineTtsModelConfig`
   (only vits / matcha / kokoro / zipvoice / kitten / pocket / supertonic), and Silero ships
   **no official ONNX for TTS at all** (models.yml has only `.pt` / `.jit`).
2. **Best free Russian female voice that works natively in sherpa-onnx today: Supertonic 3 (`supertonic-3-ru`)** —
   31 languages incl. `ru`, 10 speakers, 24 kHz, int8 model 122.8 MB, license OpenRAIL.
3. **Piper ru_RU in `tts-models` = 4 voices**: `irina` (the only female), `dmitri`, `denis`, `ruslan` (male).
   Irina is the same voice the app already uses — nothing "livelier" among piper Russian voices.
4. **Breaking change**: sherpa-onnx **2.0.0 removed espeak-ng/piper-phonemize**. `--vits-data-dir` /
   `dataDir` is now **deprecated and ignored**. Piper models (incl. ru_RU-irina) need either a
   `lexicon.txt` (none exists for Russian) or external phonemization passed via
   `GenerationConfig.phonemeCodepoints`. See `03-piper-ru-and-2.0.0-breaking-change.md`.
5. Kokoro in sherpa-onnx releases has **no Russian**: `kokoro-multi-lang-v1_1` is documented as
   "Chinese + English, 103 speakers"; upstream `Kokoro-82M-v1.1-zh` card says "Languages: English, Chinese".

## Files in this folder

| file | content |
|---|---|
| `01-silero-tts-status.md` | why Silero is not usable, model URLs/sizes, license, speakers |
| `02-supertonic-3-ru.md` | recommended model: URL, files, sizes, sid map, samples, Kotlin code |
| `03-piper-ru-and-2.0.0-breaking-change.md` | piper ru assets, ONNX metadata, espeak removal, workarounds |
| `04-kotlin-api-offline-tts.md` | Kotlin API surface (Tts.kt), examples, asset manager notes |
| `05-other-russian-options.md` | MMS rus, Kokoro, non-sherpa options |

## Key URLs

- tts-models release (655 assets): https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models
- Supertonic 3 ru page + samples: https://k2-fsa.github.io/sherpa/onnx/tts/all/Russian/supertonic-3-ru.html
- VITS/piper model table: https://k2-fsa.github.io/sherpa/onnx/tts/pretrained_models/vits.html
- Kotlin API source: https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/kotlin-api/Tts.kt
