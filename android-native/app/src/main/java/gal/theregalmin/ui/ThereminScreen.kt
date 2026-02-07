package gal.theregalmin.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView
import gal.theregalmin.R
import gal.theregalmin.audio.ThereminAudioEngine
import gal.theregalmin.camera.DualCameraManager
import gal.theregalmin.detection.FaceDetector
import gal.theregalmin.detection.HandDetector
import gal.theregalmin.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "ThereminScreen"

/**
 * Pantalla principal do Theremin con dúas cámaras.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThereminScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Estado da app
    var isPlaying by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var loadingMessage by remember { mutableStateOf("") }
    var pitch by remember { mutableFloatStateOf(0f) }
    var volume by remember { mutableFloatStateOf(0f) }
    var handDetected by remember { mutableStateOf(false) }
    var faceDetected by remember { mutableStateOf(false) }
    var selectedWaveform by remember { mutableStateOf(ThereminAudioEngine.WaveformType.SINE) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Referencias aos compoñentes
    val audioEngine = remember { ThereminAudioEngine() }
    var dualCameraManager by remember { mutableStateOf<DualCameraManager?>(null) }
    
    // PreviewViews para ambas cámaras
    val backPreviewViewRef = remember { mutableStateOf<PreviewView?>(null) }
    val frontPreviewViewRef = remember { mutableStateOf<PreviewView?>(null) }

    // Callbacks de detección
    val handDetector = remember {
        HandDetector(context) { normalized ->
            pitch = pitch + (normalized - pitch) * 0.3f
            handDetected = true
            audioEngine.setPitch(pitch)
        }
    }
    
    val faceDetector = remember {
        FaceDetector(context) { normalized ->
            volume = volume + (normalized - volume) * 0.3f
            faceDetected = normalized > 0.1f
            audioEngine.setVolume(volume)
        }
    }

    // Iniciar theremin con dúas cámaras
    fun startTheremin(backPreview: PreviewView, frontPreview: PreviewView) {
        scope.launch {
            try {
                isLoading = true
                errorMessage = null
                Log.d(TAG, "Starting theremin with dual cameras...")

                // 1. Iniciar audio
                loadingMessage = context.getString(R.string.loading_audio)
                if (!audioEngine.start()) {
                    throw Exception("Error ao iniciar o motor de audio")
                }
                audioEngine.setWaveform(selectedWaveform)
                Log.d(TAG, "Audio started")

                // 2. Iniciar detectores
                loadingMessage = context.getString(R.string.loading_ai_hands)
                handDetector.initialize()
                Log.d(TAG, "Hand detector initialized")
                
                loadingMessage = context.getString(R.string.loading_ai_face)
                faceDetector.initialize()
                Log.d(TAG, "Face detector initialized")

                // 3. Pequeno delay para asegurar que PreviewViews están listos
                delay(200)

                // 4. Iniciar dúas cámaras
                loadingMessage = context.getString(R.string.loading_camera)
                Log.d(TAG, "Creating DualCameraManager...")
                dualCameraManager = DualCameraManager(context, lifecycleOwner, handDetector, faceDetector)
                
                Log.d(TAG, "Starting dual cameras...")
                dualCameraManager?.startCameras(backPreview, frontPreview)
                Log.d(TAG, "Dual cameras started successfully")

                isLoading = false
                isPlaying = true

            } catch (e: Exception) {
                Log.e(TAG, "Error starting theremin: ${e.message}", e)
                errorMessage = e.message ?: "Erro descoñecido"
                isLoading = false
                isPlaying = false
            }
        }
    }

    // Deter theremin
    fun stopTheremin() {
        Log.d(TAG, "Stopping theremin...")
        audioEngine.stop()
        dualCameraManager?.stopCameras()
        dualCameraManager = null
        handDetector.close()
        faceDetector.close()
        isPlaying = false
        pitch = 0f
        volume = 0f
        handDetected = false
        faceDetected = false
    }

    // Actualizar forma de onda
    LaunchedEffect(selectedWaveform) {
        if (isPlaying) {
            audioEngine.setWaveform(selectedWaveform)
        }
    }

    // Limpeza ao saír
    DisposableEffect(Unit) {
        onDispose {
            stopTheremin()
        }
    }

    // UI
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Título
        Text(
            text = "ThereGalMin",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        
        Spacer(modifier = Modifier.height(8.dp))

        // === DÚAS VISTAS DE CÁMARA ===
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Cámara traseira (man/ton)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "📹 Ton (Man)",
                    fontSize = 12.sp,
                    color = Blue500,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(2.dp, if (handDetected) Blue500 else Gray700, RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).also { pv ->
                                backPreviewViewRef.value = pv
                                Log.d(TAG, "Back PreviewView created")
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    
                    if (!isPlaying) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(BackgroundDark.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cámara\ntraseira",
                                color = Gray400,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                ProgressBar(
                    progress = pitch,
                    gradient = listOf(Blue500, Purple500)
                )
                Text(
                    text = "${(pitch * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = if (handDetected) Blue500 else Gray400
                )
            }
            
            // Cámara dianteira (cara/volume)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "🎤 Volume (Boca)",
                    fontSize = 12.sp,
                    color = Green500,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(2.dp, if (faceDetected) Green500 else Gray700, RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).also { pv ->
                                pv.scaleX = -1f // Espellar cámara frontal
                                frontPreviewViewRef.value = pv
                                Log.d(TAG, "Front PreviewView created")
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    
                    if (!isPlaying) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(BackgroundDark.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cámara\ndianteira",
                                color = Gray400,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                ProgressBar(
                    progress = volume,
                    gradient = listOf(Green500, Yellow500)
                )
                Text(
                    text = "${(volume * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = if (faceDetected) Green500 else Gray400
                )
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))

        // Indicadores de estado
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatusChip(
                text = if (handDetected) "✋ Man" else "✋ —",
                isActive = handDetected
            )
            StatusChip(
                text = if (faceDetected) "👄 Aberta" else "👄 Pechada",
                isActive = faceDetected
            )
        }
        
        Spacer(modifier = Modifier.height(12.dp))

        // Selector de forma de onda
        WaveformSelector(
            selected = selectedWaveform,
            onSelect = { selectedWaveform = it },
            enabled = !isPlaying
        )
        
        Spacer(modifier = Modifier.height(12.dp))

        // Estado de carga
        if (isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(8.dp)
            ) {
                CircularProgressIndicator(
                    color = Purple500,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = loadingMessage,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Botón principal
        Button(
            onClick = { 
                if (isPlaying) {
                    stopTheremin()
                } else {
                    val backPv = backPreviewViewRef.value
                    val frontPv = frontPreviewViewRef.value
                    if (backPv != null && frontPv != null) {
                        startTheremin(backPv, frontPv)
                    } else {
                        errorMessage = "PreviewViews non están listos"
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isPlaying) Red500 else Green500
            ),
            enabled = !isLoading
        ) {
            Text(
                text = if (isPlaying) "⏹ Deter" else "▶ Iniciar",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Mensaxe de erro
        errorMessage?.let { error ->
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = Red500.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = error,
                    color = Red500,
                    modifier = Modifier.padding(8.dp),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun StatusChip(text: String, isActive: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (isActive) Green600 else Gray700
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp
        )
    }
}

@Composable
fun ProgressBar(progress: Float, gradient: List<androidx.compose.ui.graphics.Color>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Gray700)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(Brush.horizontalGradient(gradient))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaveformSelector(
    selected: ThereminAudioEngine.WaveformType,
    onSelect: (ThereminAudioEngine.WaveformType) -> Unit,
    enabled: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = when (selected) {
                ThereminAudioEngine.WaveformType.SINE -> "〰 Seno"
                ThereminAudioEngine.WaveformType.SQUARE -> "⬛ Cadrado"
                ThereminAudioEngine.WaveformType.SAWTOOTH -> "📐 Dente de serra"
                ThereminAudioEngine.WaveformType.TRIANGLE -> "△ Triángulo"
            },
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Purple500,
                unfocusedBorderColor = Gray700
            )
        )
        
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            ThereminAudioEngine.WaveformType.entries.forEach { waveform ->
                DropdownMenuItem(
                    text = {
                        Text(
                            when (waveform) {
                                ThereminAudioEngine.WaveformType.SINE -> "〰 Seno"
                                ThereminAudioEngine.WaveformType.SQUARE -> "⬛ Cadrado"
                                ThereminAudioEngine.WaveformType.SAWTOOTH -> "📐 Dente de serra"
                                ThereminAudioEngine.WaveformType.TRIANGLE -> "△ Triángulo"
                            }
                        )
                    },
                    onClick = {
                        onSelect(waveform)
                        expanded = false
                    }
                )
            }
        }
    }
}
