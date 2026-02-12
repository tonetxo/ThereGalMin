package gal.theregalmin.detection

import android.content.Context
import android.util.Log
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Detector de cara usando MediaPipe Face Landmarker.
 * 
 * Detecta a apertura da boca usando os blendshapes faciais
 * para controlar o volume do theremin.
 */
class FaceDetector(
    private val context: Context,
    private val onMouthOpen: (Float) -> Unit
) {
    private var faceLandmarker: FaceLandmarker? = null
    // Scope ligado ao ciclo de vida do detector (cancelable en close())
    private var scope: CoroutineScope? = null

    companion object {
        private const val TAG = "FaceDetector"
        // Multiplicador para amplificar o score de jawOpen (rango 0..~0.7 -> 0..1)
        private const val JAW_OPEN_AMPLIFIER = 2.0f
        // Constantes para fallback con landmarks directos
        private const val MOUTH_GAP_MIN = 0.01f
        private const val MOUTH_GAP_RANGE = 0.06f
    }

    /**
     * Inicializa o modelo de detección facial.
     */
    suspend fun initialize() {
        if (scope == null || !scope!!.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("face_landmarker.task")
            .build()

        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumFaces(1)
            .setMinFaceDetectionConfidence(0.5f)
            .setMinFacePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setOutputFaceBlendshapes(true)
            .setResultListener { result, _ -> processResult(result) }
            .setErrorListener { error ->
                Log.e(TAG, "Error: ${error.message}")
            }
            .build()

        faceLandmarker = FaceLandmarker.createFromOptions(context, options)
    }

    /**
     * Procesa un frame de vídeo para detectar caras.
     */
    fun detect(image: MPImage, timestampMs: Long) {
        faceLandmarker?.detectAsync(image, timestampMs)
    }

    /**
     * Procesa os resultados da detección.
     * Extrae o blendshape "jawOpen" para determinar a apertura da boca.
     */
    private fun processResult(result: FaceLandmarkerResult) {
        val blendshapes = result.faceBlendshapes()
        if (blendshapes.isPresent && blendshapes.get().isNotEmpty()) {
            val faceBlendshapes = blendshapes.get()[0]
            
            // Buscar o blendshape "jawOpen"
            val jawOpen = faceBlendshapes.find { it.categoryName() == "jawOpen" }
            if (jawOpen != null) {
                val normalized = (jawOpen.score() * JAW_OPEN_AMPLIFIER).coerceIn(0f, 1f)
                
                scope?.launch(Dispatchers.Main) {
                    onMouthOpen(normalized)
                }
            }
        } else if (result.faceLandmarks().isNotEmpty()) {
            // Fallback: usar landmarks directamente
            val landmarks = result.faceLandmarks()[0]
            val upperLip = landmarks[13]
            val lowerLip = landmarks[14]
            val mouthGap = kotlin.math.abs(lowerLip.y() - upperLip.y())
            val normalized = ((mouthGap - MOUTH_GAP_MIN) / MOUTH_GAP_RANGE).coerceIn(0f, 1f)
            
            scope?.launch(Dispatchers.Main) {
                onMouthOpen(normalized)
            }
        }
    }

    /**
     * Libera recursos e cancela coroutines pendentes.
     */
    fun close() {
        scope?.cancel()
        scope = null
        faceLandmarker?.close()
        faceLandmarker = null
    }
}
