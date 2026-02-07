package gal.theregalmin.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import gal.theregalmin.detection.FaceDetector
import gal.theregalmin.detection.HandDetector
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Xestor de cámaras con CameraX.
 * 
 * Configura a cámara traseira para detección de mans
 * e a cámara dianteira para detección facial.
 * 
 * Nota: Android non soporta nativamente dúas cámaras simultáneas
 * en todos os dispositivos. Nesta implementación usamos só a cámara
 * dianteira para simplicidade e alternamos entre detección de man
 * e cara aproveitando que MediaPipe pode detectar ambas nunha
 * única cámara frontal (man apuntando á cara).
 */
class CameraManager(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val handDetector: HandDetector,
    private val faceDetector: FaceDetector
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private val executor = Executors.newSingleThreadExecutor()
    
    companion object {
        private const val TAG = "CameraManager"
        private const val DETECTION_INTERVAL_MS = 100L // ~10 FPS para conservar batería
    }

    private var lastDetectionTime = 0L
    private var useHandDetection = true // Alternar entre man e cara
    
    /**
     * Inicia a cámara e os detectores.
     */
    suspend fun startCamera(previewView: PreviewView): Boolean = 
        suspendCancellableCoroutine { continuation ->
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            
            cameraProviderFuture.addListener({
                try {
                    cameraProvider = cameraProviderFuture.get()
                    
                    // Preview
                    val preview = Preview.Builder()
                        .build()
                        .also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                    
                    // Análise de imaxe para detección
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                        .also { analysis ->
                            analysis.setAnalyzer(executor) { imageProxy ->
                                val currentTime = System.currentTimeMillis()
                                
                                // Limitar frecuencia de detección
                                if (currentTime - lastDetectionTime >= DETECTION_INTERVAL_MS) {
                                    lastDetectionTime = currentTime
                                    
                                    try {
                                        val bitmap = imageProxy.toBitmap()
                                        val mpImage = BitmapImageBuilder(bitmap).build()
                                        val timestamp = imageProxy.imageInfo.timestamp / 1000 // μs to ms
                                        
                                        // Detectar man e cara en cada frame
                                        handDetector.detect(mpImage, timestamp)
                                        faceDetector.detect(mpImage, timestamp)
                                        
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Error processing frame: ${e.message}")
                                    }
                                }
                                
                                imageProxy.close()
                            }
                        }
                    
                    // Usar cámara dianteira (máis práctico para o usuario)
                    val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                    
                    // Liberar usos anteriores
                    cameraProvider?.unbindAll()
                    
                    // Vincular ao ciclo de vida
                    cameraProvider?.bindToLifecycle(
                        lifecycleOwner,
                        cameraSelector,
                        preview,
                        imageAnalysis
                    )
                    
                    Log.i(TAG, "Camera started successfully")
                    continuation.resume(true)
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Camera initialization failed: ${e.message}")
                    continuation.resumeWithException(e)
                }
            }, ContextCompat.getMainExecutor(context))
        }

    /**
     * Detén a cámara e libera recursos.
     */
    fun stopCamera() {
        cameraProvider?.unbindAll()
        executor.shutdown()
    }
}
