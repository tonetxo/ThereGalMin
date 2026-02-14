#include <android/log.h>
#include <atomic>
#include <cmath>
#include <jni.h>
#include <memory>
#include <oboe/Oboe.h>

#define LOG_TAG "ThereminAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Waveform types matching Kotlin enum
enum class WaveformType { SINE = 0, SQUARE = 1, SAWTOOTH = 2, TRIANGLE = 3 };

/**
 * ThereminAudioEngine - Motor de audio de baixa latencia para o theremin.
 *
 * Usa Oboe/AAudio para conseguir latencia mínima (~10ms).
 * O oscilador xera formas de onda en tempo real baseándose
 * na frecuencia e volume controlados polos xestos.
 */
class ThereminAudioEngine : public oboe::AudioStreamCallback {
public:
  ThereminAudioEngine() = default;
  ~ThereminAudioEngine() { stop(); }

  bool start() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Mono)
        ->setSampleRate(44100)
        ->setCallback(this);

    oboe::Result result = builder.openStream(mStream);
    if (result != oboe::Result::OK) {
      LOGE("Failed to open stream: %s", oboe::convertToText(result));
      return false;
    }

    mSampleRate = mStream->getSampleRate();
    mPhaseIncrement = 0.0;
    mPhase = 0.0;
    mLFOPhase = 0.0;
    // LFO a 6Hz: (2 * PI * 6) / SampleRate
    mLFOPhaseIncrement = (2.0 * M_PI * 6.0) / static_cast<double>(mSampleRate);

    result = mStream->requestStart();
    if (result != oboe::Result::OK) {
      LOGE("Failed to start stream: %s", oboe::convertToText(result));
      return false;
    }

    LOGI("Audio stream started at %d Hz", mSampleRate);
    mIsRunning = true;
    return true;
  }

  void stop() {
    if (mStream) {
      mStream->requestStop();
      mStream->close();
      mStream.reset();
    }
    mIsRunning = false;
  }

  // Frecuencia: 0.0 (C3) a 1.0 (C3 + Rango)
  void setPitch(float normalized) {
    // Mapeamento exponencial para precisión musical
    const float minFreq = 130.81f; // C3
    float range = mOctaveRange.load(std::memory_order_relaxed);

    // Frecuencia = Base * 2^(normalized * range)
    float freq = minFreq * std::pow(2.0f, normalized * range);
    mTargetFrequency.store(freq, std::memory_order_relaxed);
  }

  // Volume: 0.0 (silencio) a 1.0 (máximo)
  void setVolume(float normalized) {
    // Curva exponencial para control de volume máis natural
    float vol = normalized * normalized;
    mTargetVolume.store(vol, std::memory_order_relaxed);
  }

  // Vibrato: 0.0 (nada) a 1.0 (máximo)
  void setVibrato(float normalized) {
    mTargetVibratoDepth.store(normalized, std::memory_order_relaxed);
  }

  // Rango de octavas: 2.0 a 4.0
  void setOctaveRange(float octaves) {
    mOctaveRange.store(octaves, std::memory_order_relaxed);
  }

  void setWaveform(int type) {
    mWaveformType.store(static_cast<WaveformType>(type),
                        std::memory_order_relaxed);
  }

  bool isRunning() const { return mIsRunning.load(std::memory_order_relaxed); }

private:
  // Callback de audio - chamado polo sistema a cada buffer
  oboe::DataCallbackResult onAudioReady(oboe::AudioStream *stream,
                                        void *audioData,
                                        int32_t numFrames) override {

    auto *output = static_cast<float *>(audioData);

    // Suavizado independente da taxa de mostraxe
    // Suavizado independente da taxa de mostraxe
    // Fórmula: coeff = 1 - exp(-2π · cutoffHz / sampleRate)
    const float sr = static_cast<float>(mSampleRate);

    // Frecuencia: 8.0f para glissando suave (permite vibrato a 6Hz)
    const float freqSmoothing =
        1.0f - std::exp(-2.0f * static_cast<float>(M_PI) * 8.0f / sr);

    const float volSmoothing =
        1.0f - std::exp(-2.0f * static_cast<float>(M_PI) * 8.0f / sr);

    // Vibrato: Suavizado rápido (30Hz) para cambios naturais
    const float vibSmoothing =
        1.0f - std::exp(-2.0f * static_cast<float>(M_PI) * 30.0f / sr);

    float targetFreq = mTargetFrequency.load(std::memory_order_relaxed);
    float targetVol = mTargetVolume.load(std::memory_order_relaxed);
    float targetVib = mTargetVibratoDepth.load(std::memory_order_relaxed);
    WaveformType waveform = mWaveformType.load(std::memory_order_relaxed);

    for (int i = 0; i < numFrames; i++) {
      // Suavizado exponencial por mostra
      mCurrentFrequency += (targetFreq - mCurrentFrequency) * freqSmoothing;
      mCurrentVolume += (targetVol - mCurrentVolume) * volSmoothing;
      mCurrentVibratoDepth += (targetVib - mCurrentVibratoDepth) * vibSmoothing;

      // Calcular LFO (Seno para vibrato)
      float lfo = std::sin(mLFOPhase);

      // Aplicar vibrato á frecuencia base
      // Max depth: +/- 0.3 semitonos -> factor ~0.017
      float vibratoFactor = 1.0f + (lfo * 0.017f * mCurrentVibratoDepth);
      float modulatedFreq = mCurrentFrequency * vibratoFactor;

      // Calcular incremento de fase con frecuencia modulada
      mPhaseIncrement = modulatedFreq / static_cast<float>(mSampleRate);

      // Xerar mostra segundo tipo de onda
      float sample = generateSample(waveform);

      // Compensación equal-loudness (Fletcher-Munson simplificado)
      // O oído humano percibe os graves como máis silenciosos
      // Boost: +30% en C3 (130Hz), 0% en ~1kHz+
      float freqRatio = (mCurrentFrequency - 130.0f) / 900.0f; // 130→1030Hz
      freqRatio = std::max(0.0f, std::min(1.0f, freqRatio));
      float loudnessBoost = 1.0f + 0.3f * (1.0f - freqRatio);

      // Aplicar volume con compensación
      output[i] = sample * mCurrentVolume * loudnessBoost * 0.5f;

      // Avanzar fase (Audio)
      mPhase += mPhaseIncrement;
      if (mPhase >= 1.0)
        mPhase -= 1.0;

      // Avanzar fase (LFO)
      mLFOPhase += mLFOPhaseIncrement;
      if (mLFOPhase >= 2.0 * M_PI) {
        mLFOPhase -= 2.0 * M_PI;
      }
    }

    return oboe::DataCallbackResult::Continue;
  }

  // Xera unha mostra segundo o tipo de onda
  float generateSample(WaveformType type) {
    switch (type) {
    case WaveformType::SINE:
      return std::sin(mPhase * 2.0 * M_PI);

    case WaveformType::SQUARE:
      return mPhase < 0.5 ? 1.0f : -1.0f;

    case WaveformType::SAWTOOTH:
      return 2.0f * static_cast<float>(mPhase) - 1.0f;

    case WaveformType::TRIANGLE:
      if (mPhase < 0.25)
        return 4.0f * static_cast<float>(mPhase);
      if (mPhase < 0.75)
        return 2.0f - 4.0f * static_cast<float>(mPhase);
      return 4.0f * static_cast<float>(mPhase) - 4.0f;

    default:
      return 0.0f;
    }
  }

  std::shared_ptr<oboe::AudioStream> mStream;
  int32_t mSampleRate = 44100;
  std::atomic<bool> mIsRunning{false};

  double mPhase = 0.0;
  double mPhaseIncrement = 0.0;

  double mLFOPhase = 0.0;
  double mLFOPhaseIncrement = 0.0;

  std::atomic<float> mTargetFrequency{220.0f};
  std::atomic<float> mTargetVolume{0.0f};
  std::atomic<float> mTargetVibratoDepth{0.0f};
  std::atomic<float> mOctaveRange{3.0f};
  std::atomic<WaveformType> mWaveformType{WaveformType::SINE};

  float mCurrentFrequency = 220.0f;
  float mCurrentVolume = 0.0f;
  float mCurrentVibratoDepth = 0.0f;
};

// Instancia global do motor (unique_ptr para evitar fugas de memoria)
static std::unique_ptr<ThereminAudioEngine> gEngine;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeStart(JNIEnv *env,
                                                           jobject thiz) {
  if (!gEngine) {
    gEngine = std::make_unique<ThereminAudioEngine>();
  }
  return gEngine->start();
}

JNIEXPORT void JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeStop(JNIEnv *env,
                                                          jobject thiz) {
  if (gEngine) {
    gEngine->stop();
    gEngine.reset();
  }
}

JNIEXPORT void JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeSetPitch(
    JNIEnv *env, jobject thiz, jfloat normalized) {
  if (gEngine) {
    gEngine->setPitch(normalized);
  }
}

JNIEXPORT void JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeSetVolume(
    JNIEnv *env, jobject thiz, jfloat normalized) {
  if (gEngine) {
    gEngine->setVolume(normalized);
  }
}

JNIEXPORT void JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeSetVibrato(
    JNIEnv *env, jobject thiz, jfloat normalized) {
  if (gEngine) {
    gEngine->setVibrato(normalized);
  }
}

JNIEXPORT void JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeSetOctaveRange(
    JNIEnv *env, jobject thiz, jfloat octaves) {
  if (gEngine) {
    gEngine->setOctaveRange(octaves);
  }
}

JNIEXPORT void JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeSetWaveform(JNIEnv *env,
                                                                 jobject thiz,
                                                                 jint type) {
  if (gEngine) {
    gEngine->setWaveform(type);
  }
}

JNIEXPORT jboolean JNICALL
Java_gal_theregalmin_audio_ThereminAudioEngine_nativeIsRunning(JNIEnv *env,
                                                               jobject thiz) {
  return gEngine && gEngine->isRunning();
}

} // extern "C"
