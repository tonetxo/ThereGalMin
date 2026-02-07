package gal.theregalmin.detection

import android.content.Context
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Detector de mans usando MediaPipe Hand Landmarker.
 * 
 * Detecta a distancia da man á cámara baseándose no tamaño
 * relativo da man no frame de vídeo.
 */
class HandDetector(
    private val context: Context,
    private val onHandDistance: (Float) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    /**
     * Inicializa o modelo de detección de mans.
     */
    suspend fun initialize() {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("hand_landmarker.task")
            .build()

        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.5f)
            .setMinHandPresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setResultListener { result, _ -> processResult(result) }
            .setErrorListener { error -> 
                android.util.Log.e("HandDetector", "Error: ${error.message}")
            }
            .build()

        handLandmarker = HandLandmarker.createFromOptions(context, options)
    }

    /**
     * Procesa un frame de vídeo para detectar mans.
     */
    fun detect(image: MPImage, timestampMs: Long) {
        handLandmarker?.detectAsync(image, timestampMs)
    }

    /**
     * Procesa os resultados da detección.
     * Calcula a distancia normalizada baseándose no tamaño da man.
     */
    private fun processResult(result: HandLandmarkerResult) {
        if (result.landmarks().isNotEmpty()) {
            val hand = result.landmarks()[0]
            val wrist = hand[0]
            val middleTip = hand[12]

            // Calcular tamaño da man (distancia entre pulso e punta do dedo medio)
            val dx = wrist.x() - middleTip.x()
            val dy = wrist.y() - middleTip.y()
            val handSize = sqrt(dx * dx + dy * dy)

            // Normalizar: ~0.08 (lonxe) a ~0.50 (preto)
            val minSize = 0.08f
            val maxSize = 0.50f
            val normalized = ((handSize - minSize) / (maxSize - minSize)).coerceIn(0f, 1f)

            scope.launch(Dispatchers.Main) {
                onHandDistance(normalized)
            }
        }
    }

    /**
     * Libera recursos.
     */
    fun close() {
        handLandmarker?.close()
        handLandmarker = null
    }
}
