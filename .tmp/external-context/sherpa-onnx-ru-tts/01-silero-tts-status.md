# Silero TTS v3/v4/v5 — status for Android + sherpa-onnx

fetched: 2026-12-07
sources:
- https://github.com/snakers4/silero-models/blob/master/models.yml
- https://github.com/snakers4/silero-models/blob/master/README.md
- https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-tts-model-config.h
- https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/kotlin-api/Tts.kt

## 1. No official ONNX for TTS

`models.yml` lists TTS models **only** as TorchScript packages (`.pt`) or `.jit`.
Checked entries for `v4_ru`, `v3_1_ru`, `ru_v3`, `v5_ru` … `v5_6_ru`, `v5_cis_base*`:

```yaml
v4_ru:
  latest:
    example: 'В н+едрах т+ундры ...'
    package: 'https://models.silero.ai/models/tts/ru/v4_ru.pt'
    sample_rate: [8000, 24000, 48000]
```

There is **no `onnx:` key** for any TTS model in models.yml (ONNX exists only for STT and VAD).

Verified sizes (HTTP HEAD, 2026-12-07):

| URL | size |
|---|---|
| https://models.silero.ai/models/tts/ru/v4_ru.pt | 38.2 MB |
| https://models.silero.ai/models/tts/ru/v5_6_ru.pt | 140.8 MB |
| https://models.silero.ai/models/tts/ru/v5_cis_base_nostress.jit | 87.4 MB |

GitHub releases of snakers4/silero-models contain only Windows installers
(`SileroTTS_Ru_Setup_1.0.2.exe`, 185.3 MB in release `v5.6`), no model binaries.

## 2. sherpa-onnx has no Silero loader

`OfflineTtsModelConfig` (master, 2026-12) contains exactly:

```cpp
OfflineTtsVitsModelConfig vits;
OfflineTtsMatchaModelConfig matcha;
OfflineTtsKokoroModelConfig kokoro;
OfflineTtsZipvoiceModelConfig zipvoice;
OfflineTtsKittenModelConfig kitten;
OfflineTtsPocketModelConfig pocket;
OfflineTtsSupertonicModelConfig supertonic;
```

Kotlin mirror (`OfflineTtsModelConfig` data class) is identical: vits, matcha, kokoro, zipvoice,
kitten, pocket, supertonic. **There is no `silero` config and no pass-through "generic onnx" config**,
so `OfflineTts` cannot open a Silero graph. `OfflineTtsVitsModelConfig` expects VITS I/O
(`input`, `input_lengths`, `scales`, `sid`) plus a text frontend (lexicon / characters / phoneme codepoints);
Silero TorchScript models have their own (text/speaker/sample-rate) interface.

No open/closed issue in k2-fsa/sherpa-onnx asks for Silero **TTS** support (searched
`repo:k2-fsa/sherpa-onnx silero tts` → only Silero VAD/unrelated hits).

## 3. Speaker IDs (for reference if you ever export it yourself)

README table, `v4_ru`: speakers `aidar`, `baya`, `kseniya`, `xenia`, `eugene`, `random`; auto-stress: yes;
SR 8000/24000/48000.
README table, `v5_6_ru`: `aidar`, `baya`, `kseniya`, `xenia`, `eugene`; auto-stress + homographs +
questions + emphasis/exclamations: yes.

Female-sounding voices among these are `baya`, `kseniya`, `xenia` (per docs naming; the repo does not
label gender explicitly).

## 4. License — blocker for a store app

README (line 420): "All of the models are published under the main repo license (i.e. CC-NC-BY)
except for the `base` cis-tts models, which are under MIT."
Repo badge: `License: CC BY-NC 4.0`.

- `v4_ru`, `v5_*_ru`, `v3_1_ru` → **CC BY-NC 4.0, non-commercial**.
- `v5_cis_base`, `v5_cis_base_nostress` (incl. `ru_` prefixed speakers) → **MIT**, but
  "assume that proper stress should be added for each word" (no automatic stress for Russian).

## 5. If you still want Silero on Android

Options, all outside sherpa-onnx:
- export the `.pt` to ONNX yourself and run `onnxruntime-android` with your own text frontend
  (Silero needs its own tokenizer + stress handling) — no sherpa-onnx involvement;
- run TorchScript via ExecuTorch/PyTorch Mobile (deprecated upstream) — heavier APK.

Neither is a drop-in for `OfflineTts`, and the CC BY-NC license still applies to v3/v4/v5_ru.
