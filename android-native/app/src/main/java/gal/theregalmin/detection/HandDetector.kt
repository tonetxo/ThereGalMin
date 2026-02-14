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
import kotlin.math.pow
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
        // Constantes de normalización para o rango útil de distancia
        // 0.08f = Man lonxe (brazo estirado, posición cómoda)
        // 0.45f = Man cerca (sen saturar o detector)
        private const val MIN_HAND_SIZE = 0.08f
        private const val MAX_HAND_SIZE = 0.45f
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
            .setMinHandDetectionConfidence(0.35f)
            .setMinHandPresenceConfidence(0.35f)
            .setMinTrackingConfidence(0.3f)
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
            
            // Usamos puntos que capturan o movemento dos dedos para permitir vibrato
            // 0: Wrist, 12: Middle Fingertip (en vez de MCP, para captar movemento dos dedos)
            val wrist = hand[0]
            val middleTip = hand[12]

            // 1. CÁLCULO DE DISTANCIA (Z) - Incluíndo dedos para vibrato
            // Usamos a distancia Pulso -> Punta do dedo medio
            // Así, mover os dedos cambia o tamaño percibido -> vibrato
            val dx = wrist.x() - middleTip.x()
            val dy = wrist.y() - middleTip.y()
            val palmSize = sqrt(dx * dx + dy * dy)

            val raw = ((palmSize - MIN_HAND_SIZE) / (MAX_HAND_SIZE - MIN_HAND_SIZE)).coerceIn(0f, 1f)
            
            // Compensación de perspectiva: a cámara comprime o rango lonxe
            // e expande o cercano. pow(1.5) lineariza a resposta.
            // Lonxe (raw baixo): menos sensible → máis controlable
            // Cerca (raw alto): máis sensible → mellor resolución
            val normalized = raw.toDouble().pow(1.5).toFloat()

            // 2. CÁLCULO DE POSICIÓN (X, Y) - Centroide da palma (estable)
            // Promedio dos nós (MCP) e pulso para máxima estabilidade
            val palmX = (hand[0].x() + hand[5].x() + hand[9].x() + hand[13].x() + hand[17].x()) / 5f
            val palmY = (hand[0].y() + hand[5].y() + hand[9].y() + hand[13].y() + hand[17].y()) / 5f

            // Construímos un RectF centrado no centroide da palma.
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
