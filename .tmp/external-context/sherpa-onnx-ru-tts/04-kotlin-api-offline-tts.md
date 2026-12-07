# sherpa-onnx Kotlin API for OfflineTts (as of master, 2026-12-07)

source: https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/kotlin-api/Tts.kt
related: https://k2-fsa.github.io/sherpa/onnx/kotlin-api/index.html

## Config classes

```kotlin
data class OfflineTtsVitsModelConfig(
    var model: String = "",
    var lexicon: String = "",
    var tokens: String = "",
    var dataDir: String = "",   // deprecated, ignored; use lexicon or phonemeCodepoints
    var dictDir: String = "",   // unused
    var noiseScale: Float = 0.667f,
    var noiseScaleW: Float = 0.8f,
    var lengthScale: Float = 1.0f,
)

data class OfflineTtsKokoroModelConfig(model, voices, tokens, dataDir, lexicon, lang, dictDir, lengthScale)
data class OfflineTtsMatchaModelConfig(acousticModel, vocoder, lexicon, tokens, dataDir, dictDir, noiseScale, lengthScale)
data class OfflineTtsSupertonicModelConfig(
    durationPredictor, textEncoder, vectorEstimator, vocoder,
    ttsJson, unicodeIndexer, voiceStyle,
)
data class OfflineTtsModelConfig(
    vits, matcha, kokoro, zipvoice, kitten, pocket, supertonic,
    numThreads = 1, debug = false, provider = "cpu",
)
data class OfflineTtsConfig(
    model: OfflineTtsModelConfig,
    ruleFsts: String = "", ruleFars: String = "",
    maxNumSentences: Int = 1, silenceScale: Float = 0.2f,
)
```

## Generation

```kotlin
data class GenerationConfig(
    var silenceScale: Float = 0.2f,
    var speed: Float = 1.0f,
    var sid: Int = 0,
    var referenceAudio: FloatArray? = null,
    var referenceSampleRate: Int = 0,
    var referenceText: String? = null,
    var numSteps: Int = 5,
    var extra: Map<String, String>? = null,
    var phonemeCodepoints: Array<IntArray>? = null,  // pre-phonemized, replaces `text`
    var tokens: Array<Array<String>>? = null,        // pre-tokenized (e.g. pinyin)
)
```

`OfflineTts` methods:

```kotlin
OfflineTts(assetManager: AssetManager? = null, config: OfflineTtsConfig)
fun sampleRate(): Int
fun numSpeakers(): Int
fun lang(): String                 // e.g. "ru" from model metadata
fun generate(text: String, sid: Int = 0, speed: Float = 1.0f): GeneratedAudio
fun generateWithCallback(text, sid, speed, callback: (FloatArray) -> Int): GeneratedAudio
fun generateWithConfig(text: String, config: GenerationConfig): GeneratedAudio
fun generateWithConfigAndCallback(text, config, callback): GeneratedAudio
fun allocate(assetManager: AssetManager? = null)
fun release() / free()
class GeneratedAudio(val samples: FloatArray, val sampleRate: Int) { fun save(filename: String) }
```

Voice selection = `sid` (or `speech_rate` via `speed`). `numSpeakers()` = number of sids.

## Helper provided in Tts.kt

`fun getOfflineTtsConfig(modelDir, modelName, ..., lexicon, dataDir, dictDir, ruleFsts, ruleFars, numThreads, ...)`
resolves `lexicon` entries: a bare filename is looked up inside `modelDir`, a name with `/` is used as-is
(relative to assets root); comma-separated list = several lexicons.

## Android notes

- Either pass real filesystem paths (`File(...).absolutePath`) or use
  `OfflineTts(assetManager = assets, config = ...)` with paths relative to the assets root.
  Paths inside an `.aar`/assets are not real files — the asset-manager constructor is required.
- Piper ru on 1.x: `OfflineTtsVitsModelConfig(model=..., tokens=..., dataDir=".../espeak-ng-data")`.
- Piper on 2.x: leave `dataDir`/`lexicon` empty and pass `GenerationConfig.phonemeCodepoints`
  produced by an external phonemizer (see `03-...md`).
- Supertonic: fill `supertonic = OfflineTtsSupertonicModelConfig(...)` and set `extra["lang"]="ru"`.
- `GeneratedAudio.save()` writes a WAV; sample rate comes from the model (22050 piper / 24000 supertonic).
