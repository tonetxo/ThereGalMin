package gal.theregalmin.audio

/**
 * Motor de audio de theremin con latencia mínima.
 * 
 * Esta clase é un wrapper de Kotlin para o motor de audio nativo C++ (Oboe).
 * Proporciona control de frecuencia, volume e tipo de onda.
 */
class ThereminAudioEngine {

    companion object {
        init {
            System.loadLibrary("theregalmin_audio")
        }
    }

    /**
     * Tipos de forma de onda dispoñibles.
     */
    enum class WaveformType(val value: Int) {
        SINE(0),
        SQUARE(1),
        SAWTOOTH(2),
        TRIANGLE(3)
    }

    /**
     * Inicia o motor de audio.
     * @return true se se iniciou correctamente
     */
    fun start(): Boolean = nativeStart()

    /**
     * Detén o motor de audio e libera recursos.
     */
    fun stop() = nativeStop()

    /**
     * Establece o ton (frecuencia).
     * @param normalized Valor normalizado de 0.0 a 1.0 (C3 a C6)
     */
    fun setPitch(normalized: Float) = nativeSetPitch(normalized)

    /**
     * Establece o volume.
     * @param normalized Valor normalizado de 0.0 (silencio) a 1.0 (máximo)
     */
    fun setVolume(normalized: Float) = nativeSetVolume(normalized)

    /**
     * Establece a forma de onda do oscilador.
     */
    fun setWaveform(type: WaveformType) = nativeSetWaveform(type.value)

    /**
     * Establece a intensidade do vibrato.
     * @param normalized Valor normalizado de 0.0 (sen vibrato) a 1.0 (vibrato máximo)
     */
    fun setVibrato(normalized: Float) = nativeSetVibrato(normalized)

    /**
     * Establece o rango de octavas.
     * @param octaves Número de octavas (2.0 a 4.0)
     */
    fun setOctaveRange(octaves: Float) = nativeSetOctaveRange(octaves)

    /**
     * Comproba se o motor está en execución.
     */
    fun isRunning(): Boolean = nativeIsRunning()

    // Funcións nativas (JNI)
    private external fun nativeStart(): Boolean
    private external fun nativeStop()
    private external fun nativeSetPitch(normalized: Float)
    private external fun nativeSetVolume(normalized: Float)
    private external fun nativeSetVibrato(normalized: Float)
    private external fun nativeSetOctaveRange(octaves: Float)
    private external fun nativeSetWaveform(type: Int)
    private external fun nativeIsRunning(): Boolean
}
