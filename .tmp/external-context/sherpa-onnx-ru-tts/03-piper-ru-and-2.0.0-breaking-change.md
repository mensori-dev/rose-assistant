# Piper ru_RU models + sherpa-onnx 2.0.0 breaking change

fetched: 2026-12-07
sources:
- https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models (GitHub API, 655 assets)
- https://github.com/k2-fsa/sherpa-onnx/pull/4055 ("Remove espeak-ng and piper-phonemize"), merged 2026-10-20
- https://github.com/k2-fsa/sherpa-onnx/issues/3731 (breaking change announcement)
- https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-tts-vits-model-config.h
- https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-tts-vits-impl.h
- https://github.com/k2-fsa/sherpa-onnx/blob/master/.github/scripts/test-offline-tts.sh
- ONNX metadata read via HTTP Range from HF files (2026-12-07)

## Russian piper assets in `tts-models`

| asset | size | uploaded |
|---|---|---|
| vits-piper-ru_RU-irina-medium.tar.bz2 | 64.0 MB | 2025-12-02 |
| vits-piper-ru_RU-irina-medium-int8.tar.bz2 | 20.2 MB | 2025-12-02 |
| vits-piper-ru_RU-irina-medium-fp16.tar.bz2 | 34.2 MB | 2025-12-02 |
| vits-piper-ru_RU-dmitri-medium[.tar.bz2 / -int8 / -fp16] | 64.1 / 20.2 / 34.2 MB | 2025-12-02 |
| vits-piper-ru_RU-denis-medium[...] | 64.1 / 20.1 / 34.2 MB | 2025-12-02 |
| vits-piper-ru_RU-ruslan-medium[...] | 64.1 / 20.1 / 34.3 MB | 2025-12-02 |

Download pattern:
```
https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ru_RU-irina-medium-int8.tar.bz2
```
`irina` is the only female; the other three are male. Upstream `rhasspy/piper-voices` has exactly
`ru/ru_RU/{denis,dmitri,irina,ruslan}` — no other Russian piper voices.

Package contents (`csukuangfj/vits-piper-ru_RU-irina-medium` on HF):
```
ru_RU-irina-medium.onnx
ru_RU-irina-medium.onnx.json
tokens.txt
espeak-ng-data/...        (full espeak data tree, ~7 MB compressed)
MODEL_CARD, README.md
```
ONNX metadata (read from the file): `model_type=vits, comment=piper, language=Russian, voice=ru,
has_espeak, n_speakers=1, sample_rate=22050`.

## What 2.0.0 changed (critical)

- PR #4055: "espeak-ng and piper-phonemize are no longer built into sherpa-onnx.
  Text frontends are now: **lexicon** (built in) or **phonemize outside** and pass the result in."
- `data_dir` in the VITS config is now: *"Deprecated. Ignored since v2.0.0: espeak-ng is no longer used.
  Use lexicon for text input, or GenerationConfig.phoneme_codepoints / tokens with an external phonemizer."*
- CI comment in `.github/scripts/test-offline-tts.sh`: "espeak-ng support was removed in v2.0.0,
  so --matcha-data-dir is now ignored".
- Runtime error if neither is provided (`offline-tts-vits-impl.h`):
  `"phoneme_codepoints is empty, no lexicon, and no frontend available. Please provide
   phoneme_codepoints via GenerationConfig or a lexicon via --vits-lexicon."`

**Consequence:** `vits-piper-ru_RU-*` on sherpa-onnx >= 2.0.0 will not synthesize text out of the box.
There is **no Russian lexicon** in the release: only `lexicon-zh-g2pw.txt`, `lexicon-en-us.txt`,
`lexicon-vi.txt`.

## Three ways to keep Irina working

### A. Stay on sherpa-onnx 1.13.x (simplest)
`dataDir = ".../espeak-ng-data"` still works there; nothing else changes.

### B. Phonemize outside, pass codepoints (official Android demo does this)
Dependency used by `android/SherpaOnnxTts`:
```gradle
implementation 'com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1'
```
```kotlin
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText

piperPhonemizeInitialize(applicationContext)

val voice = tts.lang().ifEmpty { "ru" }        // irina metadata voice = "ru"
val res = piperPhonemizeText(text, voice) ?: error("phonemize failed")
val codepoints: Array<IntArray> = Array(res.numSentences) { i -> res.getPhonemes(i) }
res.close()

val gen = GenerationConfig(sid = 0, speed = 1.0f, phonemeCodepoints = codepoints)
val audio = tts.generateWithConfig(text = "", config = gen)   // text already phonemized
```
Note: this brings espeak/piper-phonemize (GPL) back into *your* APK — that is exactly what
sherpa-onnx removed for license reasons. `espeak-ng-data/` from the model package is unused by
sherpa-onnx and can be deleted from assets (demo comment says so).

### C. Ship your own `lexicon.txt`
Format `word || p1 p2 p3 ...` (or `word1 word2 || ...`) — sherpa-onnx's new-format lexicon.
No ready-made Russian lexicon is published by k2-fsa; you would need to generate it
(e.g. from a Russian pronouncing dictionary) and cover OOV words.

## MMS Russian is NOT affected

`vits-mms-rus.tar.bz2` (102.8 MB, 2023-12-14) has ONNX metadata `frontend=characters`,
so it uses the built-in character frontend and keeps working on 2.0.x without a lexicon.
See `05-other-russian-options.md`.
