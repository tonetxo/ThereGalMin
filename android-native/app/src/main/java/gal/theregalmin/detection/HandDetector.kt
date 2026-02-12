package gal.theregalmin.detection

import android.content.Context
import android.util.Log
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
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
    private val onHandDistance: (Float, android.graphics.RectF) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    // Scope ligado ao ciclo de vida do detector (cancelable en close())
    private var scope: CoroutineScope? = null

    companion object {
        private const val TAG = "HandDetector"
        // Constantes de normalización da distancia da man
        private const val MIN_HAND_SIZE = 0.08f
        private const val MAX_HAND_SIZE = 0.50f
    }

    /**
     * Inicializa o modelo de detección de mans.
     */
    suspend fun initialize() {
        if (scope == null || !scope!!.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        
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
                Log.e(TAG, "Error: ${error.message}")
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

            val normalized = ((handSize - MIN_HAND_SIZE) / (MAX_HAND_SIZE - MIN_HAND_SIZE)).coerceIn(0f, 1f)

            // Calcular bounding box
            val xList = hand.map { it.x() }
            val yList = hand.map { it.y() }
            val minX = xList.minOrNull() ?: 0f
            val maxX = xList.maxOrNull() ?: 1f
            val minY = yList.minOrNull() ?: 0f
            val maxY = yList.maxOrNull() ?: 1f
            
            // Un pouco de marxe
            val rect = android.graphics.RectF(minX, minY, maxX, maxY)

            scope?.launch(Dispatchers.Main) {
                onHandDistance(normalized, rect)
            }
        }
    }

    /**
     * Libera recursos e cancela coroutines pendentes.
     */
    fun close() {
        scope?.cancel()
        scope = null
        handLandmarker?.close()
        handLandmarker = null
    }
}
