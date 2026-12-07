# Other Russian options for sherpa-onnx / Android

fetched: 2026-12-07
sources: GitHub tts-models release API, k2-fsa docs, HF API, snakers4/silero-models

## 1. MMS Russian — `vits-mms-rus` (the only other Russian model in `tts-models`)

```
https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-mms-rus.tar.bz2
```
- size 102.8 MB, uploaded 2023-12-14
- from `facebook/mms-tts` (VITS, 1 speaker); files: `model.onnx`, `tokens.txt`, `config.json`
- ONNX metadata (read from file): `model_type=vits, frontend=characters, language=rus`, no espeak
  → **works on sherpa-onnx 2.0.x without a lexicon**
- gender of the single speaker is not documented by Meta or by k2-fsa — verify by ear
- quality: 2022-era VITS, generally flatter than modern models; treat as fallback, not an upgrade

Docs: https://k2-fsa.github.io/sherpa/onnx/tts/mms.html

## 2. Kokoro — no Russian

- `kokoro-multi-lang-v1_1.tar.bz2` 348.0 MB / `-int8` 140.2 MB — docs: "Chinese + English, 103 speakers"
- `kokoro-multi-lang-v1_0.tar.bz2` 333.7 MB / int8 126.2 MB — "Chinese + English, 53 speakers"
- `kokoro-en-v0_19.tar.bz2` 304.8 MB / int8 98.5 MB — English
- upstream card `hexgrad/Kokoro-82M-v1.1-zh`: "Languages: English, Chinese"
→ no Russian voice exists here; not an option.

## 3. Other Russian model families present in the release

Full asset scan (655 files, regex `ru` and `russian`) returned only:
`vits-piper-ru_RU-{irina,dmitri,denis,ruslan}-medium{,-int8,-fp16}` and `vits-mms-rus`.
No Silero, no Russian Kokoro, no Vosk-TTS, no ru coqui, no ru matcha.

## 4. Outside sherpa-onnx (if you accept another runtime)

- **Silero v4/v5 ru** — `.pt` only, CC BY-NC → needs own ONNX export + own text frontend.
- **RHVoice** — standalone Android TTS engine with Russian female voices, GPL; separate engine,
  not embeddable through `OfflineTts` (would replace sherpa-onnx TTS, not extend it).
- **Piper voices from the wider community** (fine-tunes on HF) — still espeak-phoneme models, so on
  sherpa-onnx 2.x they need the same external phonemization/lexicon treatment as `irina`.

## 5. Practical ranking for "free, offline, Russian, female, livelier than Irina"

1. **Supertonic 3 (`supertonic-3-ru`)** — native `OfflineTts`, ru supported, 10 voices (5 female),
   24 kHz, 122.8 MB int8, OpenRAIL. Only downside vs Irina: bigger APK and it needs
   `extra["lang"]="ru"` (and sherpa-onnx new enough to have Supertonic support, added 2026-05-13).
2. **Piper irina** — keep as is on sherpa-onnx 1.13.x (22 kHz, 20 MB int8, needs espeak data on 1.x).
3. **MMS rus** — works everywhere, one speaker, no gender guarantee, dated quality.
