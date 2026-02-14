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
    private val handDetector: HandDetector
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private val executor = Executors.newSingleThreadExecutor()
    private var camera: androidx.camera.core.Camera? = null
    
    companion object {
        private const val TAG = "CameraManager"
    }

    /**
     * Inicia a cámara traseira para detección de mans.
     */
    suspend fun startCamera(previewView: PreviewView): Boolean = 
        suspendCancellableCoroutine { continuation ->
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            
            cameraProviderFuture.addListener({
                try {
                    cameraProvider = cameraProviderFuture.get()
                    val provider = cameraProvider ?: throw IllegalStateException("CameraProvider null")
                    
                    setupCamera(provider, previewView)
                    
                    continuation.resume(true)
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Camera initialization failed: ${e.message}")
                    continuation.resumeWithException(e)
                }
            }, ContextCompat.getMainExecutor(context))
        }

    /**
     * Establece o zoom da cámara (0.0 a 1.0).
     * Limitamos o rango máximo a 0.65 (65% do zoom total).
     */
    fun setZoom(ratio: Float) {
        camera?.cameraControl?.setLinearZoom(ratio * 0.65f)
    }

    private fun setupCamera(provider: ProcessCameraProvider, previewView: PreviewView) {
        // Back camera: Non-mirrored
        previewView.scaleX = 1f

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        
        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build().also { analysis ->
                analysis.setAnalyzer(executor) { imageProxy ->
                    processImage(imageProxy)
                }
            }
            
        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        
        provider.unbindAll()
        camera = provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
        Log.i(TAG, "Back camera bound to lifecycle")
    }
    
    private fun processImage(imageProxy: androidx.camera.core.ImageProxy) {
        try {
            val bitmap = imageProxy.toBitmap() ?: return // Null check safety
            val mpImage = BitmapImageBuilder(bitmap).build()
            val timestamp = imageProxy.imageInfo.timestamp / 1000 // μs to ms
            
            handDetector.detect(mpImage, timestamp)
        } catch (e: Exception) {
            Log.e(TAG, "Error processing frame: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    /**
     * Activa ou desactiva a lanterna (flash).
     */
    fun setTorch(enabled: Boolean) {
        camera?.cameraControl?.enableTorch(enabled)
    }

    /**
     * Detén a cámara e libera recursos.
     */
    fun stopCamera() {
        cameraProvider?.unbindAll()
        executor.shutdownNow()
    }
}
