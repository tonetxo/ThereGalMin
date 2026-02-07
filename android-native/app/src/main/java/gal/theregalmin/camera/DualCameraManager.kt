package gal.theregalmin.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import gal.theregalmin.detection.FaceDetector
import gal.theregalmin.detection.HandDetector
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Xestor de cámaras duais con CameraX usando ConcurrentCamera API.
 * 
 * Usa cámara traseira para detección de mans (ton)
 * e cámara dianteira para detección facial (volume).
 */
class DualCameraManager(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val handDetector: HandDetector,
    private val faceDetector: FaceDetector
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var concurrentCamera: ConcurrentCamera? = null
    private val handExecutor = Executors.newSingleThreadExecutor()
    private val faceExecutor = Executors.newSingleThreadExecutor()
    
    companion object {
        private const val TAG = "DualCameraManager"
        private const val DETECTION_INTERVAL_MS = 100L // ~10 FPS
    }

    private var lastHandDetectionTime = 0L
    private var lastFaceDetectionTime = 0L
    
    /**
     * Inicia as dúas cámaras e os detectores.
     */
    suspend fun startCameras(
        backPreviewView: PreviewView,
        frontPreviewView: PreviewView
    ): Boolean = suspendCancellableCoroutine { continuation ->
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        
        cameraProviderFuture.addListener({
            try {
                cameraProvider = cameraProviderFuture.get()
                
                // Comprobar soporte de cámaras concorrentes
                val concurrentCameraInfos = cameraProvider?.availableConcurrentCameraInfos
                val supportsConcurrent = concurrentCameraInfos?.any { infos ->
                    infos.any { it.lensFacing == CameraSelector.LENS_FACING_BACK } &&
                    infos.any { it.lensFacing == CameraSelector.LENS_FACING_FRONT }
                } ?: false
                
                Log.i(TAG, "Concurrent cameras support: $supportsConcurrent")
                Log.i(TAG, "Available concurrent configs: ${concurrentCameraInfos?.size ?: 0}")
                
                // Limpar antes de configurar
                cameraProvider?.unbindAll()
                
                if (supportsConcurrent) {
                    setupConcurrentCameras(backPreviewView, frontPreviewView)
                } else {
                    Log.w(TAG, "Concurrent cameras not supported, using single camera mode")
                    setupSingleCamera(frontPreviewView)
                }
                
                continuation.resume(true)
                
            } catch (e: Exception) {
                Log.e(TAG, "Camera initialization failed: ${e.message}", e)
                continuation.resumeWithException(e)
            }
        }, ContextCompat.getMainExecutor(context))
    }
    
    /**
     * Configura as dúas cámaras usando ConcurrentCamera API.
     */
    private fun setupConcurrentCameras(backPreviewView: PreviewView, frontPreviewView: PreviewView) {
        Log.i(TAG, "Setting up concurrent cameras...")
        
        val provider = cameraProvider ?: return
        
        // === CÁMARA TRASEIRA (man/ton) ===
        val backPreview = Preview.Builder()
            .build()
            .also { it.setSurfaceProvider(backPreviewView.surfaceProvider) }
        
        val backImageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(handExecutor) { imageProxy ->
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastHandDetectionTime >= DETECTION_INTERVAL_MS) {
                        lastHandDetectionTime = currentTime
                        try {
                            val bitmap = imageProxy.toBitmap()
                            val mpImage = BitmapImageBuilder(bitmap).build()
                            val timestamp = imageProxy.imageInfo.timestamp / 1000
                            handDetector.detect(mpImage, timestamp)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error processing back camera frame: ${e.message}")
                        }
                    }
                    imageProxy.close()
                }
            }
        
        val backUseCaseGroup = UseCaseGroup.Builder()
            .addUseCase(backPreview)
            .addUseCase(backImageAnalysis)
            .build()
        
        val backSingleCameraConfig = ConcurrentCamera.SingleCameraConfig(
            CameraSelector.DEFAULT_BACK_CAMERA,
            backUseCaseGroup,
            lifecycleOwner
        )
        
        // === CÁMARA DIANTEIRA (cara/volume) ===
        val frontPreview = Preview.Builder()
            .build()
            .also { it.setSurfaceProvider(frontPreviewView.surfaceProvider) }
        
        val frontImageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(faceExecutor) { imageProxy ->
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastFaceDetectionTime >= DETECTION_INTERVAL_MS) {
                        lastFaceDetectionTime = currentTime
                        try {
                            val bitmap = imageProxy.toBitmap()
                            val mpImage = BitmapImageBuilder(bitmap).build()
                            val timestamp = imageProxy.imageInfo.timestamp / 1000
                            faceDetector.detect(mpImage, timestamp)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error processing front camera frame: ${e.message}")
                        }
                    }
                    imageProxy.close()
                }
            }
        
        val frontUseCaseGroup = UseCaseGroup.Builder()
            .addUseCase(frontPreview)
            .addUseCase(frontImageAnalysis)
            .build()
        
        val frontSingleCameraConfig = ConcurrentCamera.SingleCameraConfig(
            CameraSelector.DEFAULT_FRONT_CAMERA,
            frontUseCaseGroup,
            lifecycleOwner
        )
        
        // Vincular ambas cámaras simultaneamente usando ConcurrentCamera
        concurrentCamera = provider.bindToLifecycle(
            listOf(backSingleCameraConfig, frontSingleCameraConfig)
        )
        
        Log.i(TAG, "Concurrent cameras started successfully")
    }
    
    /**
     * Modo fallback: só cámara dianteira para ambas deteccións.
     */
    private fun setupSingleCamera(previewView: PreviewView) {
        Log.i(TAG, "Setting up single camera (fallback mode)...")
        
        val preview = Preview.Builder()
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }
        
        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(handExecutor) { imageProxy ->
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastHandDetectionTime >= DETECTION_INTERVAL_MS) {
                        lastHandDetectionTime = currentTime
                        try {
                            val bitmap = imageProxy.toBitmap()
                            val mpImage = BitmapImageBuilder(bitmap).build()
                            val timestamp = imageProxy.imageInfo.timestamp / 1000
                            
                            // Detectar ambos no mesmo frame
                            handDetector.detect(mpImage, timestamp)
                            faceDetector.detect(mpImage, timestamp)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error processing frame: ${e.message}")
                        }
                    }
                    imageProxy.close()
                }
            }
        
        cameraProvider?.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_FRONT_CAMERA,
            preview,
            imageAnalysis
        )
        
        Log.i(TAG, "Single camera started successfully")
    }

    /**
     * Detén as cámaras e libera recursos.
     */
    fun stopCameras() {
        concurrentCamera = null
        cameraProvider?.unbindAll()
        handExecutor.shutdown()
        faceExecutor.shutdown()
    }
}
