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
    private val onHandResult: (Float?, android.graphics.RectF?) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    // Scope ligado ao ciclo de vida do detector (cancelable en close())
    private var scope: CoroutineScope? = null

    companion object {
        private const val TAG = "HandDetector"
        // Constantes de normalización baseadas no tamaño da PALMA (máis estable que a man completa)
        // Aumentamos significativamente o rango para evitar que sature ao achegarse
        // 0.03f = Man moi lonxe (brazo estirado)
        // 0.70f = Man moi cerca (ocupando gran parte da pantalla)
        private const val MIN_HAND_SIZE = 0.03f
        private const val MAX_HAND_SIZE = 0.70f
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
     * Calcula a distancia normalizada baseándose no tamaño da palma (máis estable)
     * e a posición baseándose no centroide da palma.
     */
    private fun processResult(result: HandLandmarkerResult) {
        if (result.landmarks().isNotEmpty()) {
            val hand = result.landmarks()[0]
            
            // Usamos puntos estruturais ríxidos (pulso e nós) para evitar o jitter dos movementos dos dedos
            // 0: Wrist, 5: IndexMcp, 9: MiddleMcp, 13: RingMcp, 17: PinkyMcp
            val wrist = hand[0]
            val middleMcp = hand[9]

            // 1. CÁLCULO DE DISTANCIA (Z) - Estabilidade crítica
            // Usamos a distancia Pulso -> Medio MCP (altura da palma)
            // Isto evita que 'z' cambie ao fechar o puño ou mover os dedos.
            val dx = wrist.x() - middleMcp.x()
            val dy = wrist.y() - middleMcp.y()
            val palmSize = sqrt(dx * dx + dy * dy)

            val normalized = ((palmSize - MIN_HAND_SIZE) / (MAX_HAND_SIZE - MIN_HAND_SIZE)).coerceIn(0f, 1f)

            // 2. CÁLCULO DE POSICIÓN (X, Y) - Estabilidade crítica
            // Calculamos o centroide da palma (promedio dos nós e pulso)
            // Isto é moito máis estable que o centro do bounding box, que baila cos dedos.
            val palmX = (hand[0].x() + hand[5].x() + hand[9].x() + hand[13].x() + hand[17].x()) / 5f
            val palmY = (hand[0].y() + hand[5].y() + hand[9].y() + hand[13].y() + hand[17].y()) / 5f

            // Construímos un RectF centrado no punto estable da palma.
            // Mantemos as dimensións reais da man para o feedback visual,
            // pero ancoramos o centro á palma para control preciso.
            val xList = hand.map { it.x() }
            val yList = hand.map { it.y() }
            val width = (xList.maxOrNull() ?: 0f) - (xList.minOrNull() ?: 0f)
            val height = (yList.maxOrNull() ?: 0f) - (yList.minOrNull() ?: 0f)
            
            val stableRect = android.graphics.RectF(
                palmX - width / 2,
                palmY - height / 2,
                palmX + width / 2,
                palmY + height / 2
            )

            scope?.launch(Dispatchers.Main) {
                onHandResult(normalized, stableRect)
            }
        } else {
            scope?.launch(Dispatchers.Main) {
                onHandResult(null, null)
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
