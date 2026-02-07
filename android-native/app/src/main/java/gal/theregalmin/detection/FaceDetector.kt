package gal.theregalmin.detection

import android.content.Context
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    private val scope = CoroutineScope(Dispatchers.IO)

    /**
     * Inicializa o modelo de detección facial.
     */
    suspend fun initialize() {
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
                android.util.Log.e("FaceDetector", "Error: ${error.message}")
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
                // jawOpen.score: 0 (pechada) a ~0.7+ (moi aberta)
                // Amplificar e limitar a 0-1
                val normalized = (jawOpen.score() * 2.0f).coerceIn(0f, 1f)
                
                scope.launch(Dispatchers.Main) {
                    onMouthOpen(normalized)
                }
            }
        } else if (result.faceLandmarks().isNotEmpty()) {
            // Fallback: usar landmarks directamente
            val landmarks = result.faceLandmarks()[0]
            val upperLip = landmarks[13]
            val lowerLip = landmarks[14]
            val mouthGap = kotlin.math.abs(lowerLip.y() - upperLip.y())
            val normalized = ((mouthGap - 0.01f) / 0.06f).coerceIn(0f, 1f)
            
            scope.launch(Dispatchers.Main) {
                onMouthOpen(normalized)
            }
        }
    }

    /**
     * Libera recursos.
     */
    fun close() {
        faceLandmarker?.close()
        faceLandmarker = null
    }
}
