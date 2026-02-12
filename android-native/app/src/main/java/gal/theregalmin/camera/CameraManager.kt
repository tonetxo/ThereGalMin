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
import gal.theregalmin.detection.FaceDetector
import gal.theregalmin.detection.HandDetector
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Xestor de cámara con CameraX.
 * 
 * Usa a cámara dianteira para detección simultánea de mans e cara,
 * aproveitando que MediaPipe pode detectar ambas nunha única cámara
 * frontal (man apuntando á cara).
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
        private const val DETECTION_INTERVAL_MS = 33L // ~30 FPS para resposta rápida
    }

    private var lastDetectionTime = 0L
    
    /**
     * Inicia as cámaras e os detectores.
     * Tenta usar modo dual (traseira + dianteira) se é soportado.
     * 
     * Configuración deseada:
     * - Traseira: Detección de man (Ton) + Vista previa
     * - Dianteira: Detección de cara (Volume)
     */
    suspend fun startCamera(previewView: PreviewView): Boolean = 
        suspendCancellableCoroutine { continuation ->
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            
            cameraProviderFuture.addListener({
                try {
                    cameraProvider = cameraProviderFuture.get()
                    val provider = cameraProvider ?: throw IllegalStateException("CameraProvider null")
                    
                    // 1. Verificar soporte de cámaras concurrentes
                    val availableConcurrentCameraInfos = provider.availableConcurrentCameraInfos
                    val dualCameraInfo = availableConcurrentCameraInfos.firstOrNull { infos ->
                        infos.any { it.lensFacing == CameraSelector.LENS_FACING_BACK } &&
                        infos.any { it.lensFacing == CameraSelector.LENS_FACING_FRONT }
                    }

                    if (dualCameraInfo != null) {
                        Log.i(TAG, "Dual camera support detected. Initializing concurrent mode.")
                        setupDualCameras(provider, dualCameraInfo, previewView)
                    } else {
                        Log.w(TAG, "No dual camera support found. Falling back to single camera (Front).")
                        // Fallback: Usar só a frontal como antes (ou traseira se o usuario prefire, pero frontal era o default)
                        // Para cumprir "traseira controla ton", se non hai dual, teríamos que elexir unha.
                        // O código orixinal usaba frontal para ambos. Mantemos iso como fallback seguro.
                        setupSingleCamera(provider, previewView)
                    }
                    
                    continuation.resume(true)
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Camera initialization failed: ${e.message}")
                    continuation.resumeWithException(e)
                }
            }, ContextCompat.getMainExecutor(context))
        }

    private fun setupDualCameras(
        provider: ProcessCameraProvider,
        cameraInfos: List<androidx.camera.core.CameraInfo>,
        previewView: PreviewView
    ) {
        // Seleccionar as cámaras específicas do par concurrente
        val backCameraInfo = cameraInfos.first { it.lensFacing == CameraSelector.LENS_FACING_BACK }
        val frontCameraInfo = cameraInfos.first { it.lensFacing == CameraSelector.LENS_FACING_FRONT }
        
        val backSelector = CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_BACK).build()
        val frontSelector = CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_FRONT).build()

        // --- Back Camera: Hand Detection + Preview ---
        // Back camera: Non-mirrored
        previewView.scaleX = 1f
        
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        
        val backAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build().also { analysis ->
                analysis.setAnalyzer(executor) { imageProxy ->
                   processImage(imageProxy, isBackCamera = true)
                }
            }
            
        val backConfig = androidx.camera.core.ConcurrentCamera.SingleCameraConfig(
            backSelector,
            androidx.camera.core.UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(backAnalysis)
                .build(),
            lifecycleOwner
        )

        // --- Front Camera: Face Detection (Volume) ---
        // Nota: Sen vista previa para a frontal para aforrar espazo en pantalla, 
        // ou poderiamos engadir un pequeno PiP na UI se se desexa.
        val frontAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build().also { analysis ->
                analysis.setAnalyzer(executor) { imageProxy ->
                    processImage(imageProxy, isBackCamera = false)
                }
            }

        val frontConfig = androidx.camera.core.ConcurrentCamera.SingleCameraConfig(
            frontSelector,
            androidx.camera.core.UseCaseGroup.Builder()
                .addUseCase(frontAnalysis)
                .build(),
            lifecycleOwner
        )

        provider.unbindAll()
        provider.bindToLifecycle(listOf(backConfig, frontConfig))
        Log.i(TAG, "Dual cameras bound to lifecycle")
    }

    private fun setupSingleCamera(provider: ProcessCameraProvider, previewView: PreviewView) {
        // Front camera: Mirrored
        previewView.scaleX = -1f

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        
        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build().also { analysis ->
                analysis.setAnalyzer(executor) { imageProxy ->
                    // En modo single (frontal), tentamos detectar ambos
                    processImageSingle(imageProxy)
                }
            }
            
        val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
        
        provider.unbindAll()
        provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
        Log.i(TAG, "Single camera (Front) bound to lifecycle")
    }
    
    private fun processImage(imageProxy: androidx.camera.core.ImageProxy, isBackCamera: Boolean) {
        val currentTime = System.currentTimeMillis()
        // Simple throttle se fose necesario, pero MediaPipe é rápido.
        // Aquí confiamos na estratexia KEEP_ONLY_LATEST
        
        try {
            val bitmap = imageProxy.toBitmap()
            val mpImage = BitmapImageBuilder(bitmap).build()
            val timestamp = imageProxy.imageInfo.timestamp / 1000 // μs to ms
            
            if (isBackCamera) {
                // Back -> Hand -> Pitch
                handDetector.detect(mpImage, timestamp)
            } else {
                // Front -> Face -> Volume
                faceDetector.detect(mpImage, timestamp)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing frame (isBack=$isBackCamera): ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun processImageSingle(imageProxy: androidx.camera.core.ImageProxy) {
        try {
            val bitmap = imageProxy.toBitmap()
            val mpImage = BitmapImageBuilder(bitmap).build()
            val timestamp = imageProxy.imageInfo.timestamp / 1000 
            
            // Tenta ambos na mesma imaxe
            handDetector.detect(mpImage, timestamp)
            faceDetector.detect(mpImage, timestamp)
        } catch (e: Exception) {
            Log.e(TAG, "Error processing single frame: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    /**
     * Detén a cámara e libera recursos.
     * Usa shutdownNow() para interromper tarefas en curso inmediatamente.
     */
    fun stopCamera() {
        cameraProvider?.unbindAll()
        executor.shutdownNow()
    }
}
