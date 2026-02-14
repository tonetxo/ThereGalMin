package gal.theregalmin.ui

import android.util.Log
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView
import gal.theregalmin.R
import gal.theregalmin.audio.ThereminAudioEngine
import gal.theregalmin.camera.CameraManager
import gal.theregalmin.detection.HandDetector
import gal.theregalmin.ui.theme.*
import gal.theregalmin.utils.OneEuroFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "ThereminScreen"

/**
 * Pantalla principal do Theremin.
 * Usa cámara frontal para detectar man (ton) e cara (volume) simultaneamente.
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
    var quantizationAmount by remember { mutableFloatStateOf(0f) }
    var selectedScale by remember { mutableStateOf(MusicalScale.CHROMATIC) }
    var zoomLevel by remember { mutableFloatStateOf(0f) }
    var octaveRange by remember { mutableFloatStateOf(3f) }
    var torchEnabled by remember { mutableStateOf(false) }

    // Referencias aos compoñentes
    val audioEngine = remember { ThereminAudioEngine() }
    var cameraManager by remember { mutableStateOf<CameraManager?>(null) }
    val previewViewRef = remember { mutableStateOf<PreviewView?>(null) }

    var handBoundingBox by remember { mutableStateOf<android.graphics.RectF?>(null) }

    // Filtros de suavizado (One Euro Filter)
    // Pitch: minCutoff baixo para glissando suave, beta moderado para resposta
    val pitchFilter = remember { OneEuroFilter(minCutoff = 0.3f, beta = 0.15f, dCutoff = 1.0f) }
    // Volume: beta baixo para evitar clicks
    val volumeFilter = remember { OneEuroFilter(minCutoff = 1.0f, beta = 0.05f, dCutoff = 1.0f) }

    // Callbacks de detección
    val handDetector = remember {
        HandDetector(context) { normalizedSize, rect ->
            if (normalizedSize != null && rect != null) {
                // Pitch: Baseado no tamaño (distancia)
                var targetPitch = pitchFilter.filter(normalizedSize)
                
                // Lóxica de Cuantización por escala (Interpolación lineal)
                if (quantizationAmount > 0f) {
                    val quantized = quantizeToScale(targetPitch, selectedScale)
                    // Interpolamos entre o pitch orixinal e o cuantizado segundo a cantidade
                    targetPitch = targetPitch + (quantized - targetPitch) * quantizationAmount
                }
                
                pitch = targetPitch
                
                // Volume: Eixo Y da pantalla = Eixo X do modelo (rotación 90° CW)
                // centerX() baixo (man arriba) -> Volume alto
                // centerX() alto (man abaixo) -> Volume baixo
                val rawVolume = 1.0f - rect.centerX()
                val filteredVolume = volumeFilter.filter(rawVolume)
                volume = filteredVolume.coerceIn(0f, 1f)
                
                
                handDetected = true
                handBoundingBox = rect
                
                audioEngine.setPitch(pitch)
                audioEngine.setVolume(volume)

                // Vibrato: Eixo X da pantalla = Eixo Y do modelo (invertido)
                // Esquerda (Y=1) -> Vibrato 0
                // Dereita (Y=0) -> Vibrato 1
                val vibrato = (1.0f - rect.centerY()).coerceIn(0f, 1f)
                audioEngine.setVibrato(vibrato)

            } else {
                // Sen man: Silencio
                handDetected = false
                handBoundingBox = null
                
                // Forzamos volume e vibrato a 0
                volume = 0f
                audioEngine.setVolume(0f)
                audioEngine.setVibrato(0f)
                
                // Reiniciamos filtros para evitar "arrastre" ao volver detectar
                // (Opcional, pero recomendable se hai moito salto)
            }
        }
    }
    
    // Iniciar theremin
    fun startTheremin(previewView: PreviewView) {
        scope.launch {
            try {
                isLoading = true
                errorMessage = null
                Log.d(TAG, "Starting theremin...")

                // 1. Iniciar audio
                loadingMessage = context.getString(R.string.loading_audio)
                if (!audioEngine.start()) {
                    throw Exception("Error ao iniciar o motor de audio")
                }
                audioEngine.setWaveform(selectedWaveform)

                // 2. Iniciar detector
                loadingMessage = context.getString(R.string.loading_ai_hands)
                handDetector.initialize()
                
                // 3. Pequeno delay para PreviewView
                delay(100)

                // 4. Iniciar cámara
                loadingMessage = context.getString(R.string.loading_camera)
                // Agora só pasamos o handDetector
                cameraManager = CameraManager(context, lifecycleOwner, handDetector)
                cameraManager?.startCamera(previewView)
                cameraManager?.startCamera(previewView)
                cameraManager?.setZoom(zoomLevel) // Sincronizar co slider (0 = gran angular)
                audioEngine.setOctaveRange(octaveRange)

                isLoading = false
                isPlaying = true
                Log.d(TAG, "Theremin started successfully")

            } catch (e: Exception) {
                Log.e(TAG, "Error: ${e.message}", e)
                errorMessage = e.message ?: "Erro descoñecido"
                isLoading = false
                isPlaying = false
            }
        }
    }

    // Deter theremin
    fun stopTheremin() {
        audioEngine.stop()
        cameraManager?.stopCamera()
        cameraManager = null
        handDetector.close() // Só pechamos o de mans
        isPlaying = false
        pitch = 0f
        volume = 0f
        handDetected = false
    }

    // Actualizar parámetros non-tempo-real
    LaunchedEffect(selectedWaveform, octaveRange) {
        if (isPlaying) {
            audioEngine.setWaveform(selectedWaveform)
            audioEngine.setOctaveRange(octaveRange)
        }
    }

    // Limpeza
    DisposableEffect(Unit) {
        onDispose { stopTheremin() }
    }

    // UI
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Título
        Text(
            text = "ThereGalMin",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        
        Text(
            text = "✋ Control total coa man (Distancia=Ton, Altura=Volume)",
            fontSize = 14.sp,
            color = Gray400,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Vista de cámara
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, Purple500, RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).also { pv ->
                        previewViewRef.value = pv
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            


            // Overlay de detección de mans (Canvas)
            if (handDetected && handBoundingBox != null) {
                val box = handBoundingBox!!
                // Cor dinámica: Azul (vol=0) -> Vermello (vol=1)
                val boxColor = androidx.compose.ui.graphics.lerp(Blue500, Red500, volume)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cvWidth = size.width
                    val cvHeight = size.height
                    
                    // X axis (Screen) <- Inverted Y axis (Model)
                    val left = (1f - box.bottom) * cvWidth
                    val right = (1f - box.top) * cvWidth
                    
                    // Y axis (Screen) <- X axis (Model)
                    val top = box.left * cvHeight
                    val bottom = box.right * cvHeight
                    
                    // Debuxar recadro con cor dinámica
                    drawRoundRect(
                        color = boxColor,
                        topLeft = androidx.compose.ui.geometry.Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f, 16f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 8f)
                    )
                }
            }

            if (!isPlaying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isLoading) {
                            CircularProgressIndicator(color = Purple500)
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text(
                            text = if (isLoading) loadingMessage else "Preme Iniciar",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp
                        )
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))

        // Indicadores e Controis: ZOOM
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Zoom", fontSize = 14.sp, color = Color.White, modifier = Modifier.width(60.dp))
            Slider(
                value = zoomLevel,
                onValueChange = { 
                    zoomLevel = it
                    cameraManager?.setZoom(it)
                },
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Gray700
                )
            )
            Text("${(zoomLevel * 100).toInt()}%", fontSize = 12.sp, color = Gray400, modifier = Modifier.width(40.dp))
            // Botón de linterna
            IconButton(
                onClick = {
                    torchEnabled = !torchEnabled
                    cameraManager?.setTorch(torchEnabled)
                },
                modifier = Modifier.size(36.dp)
            ) {
                Text(
                    text = if (torchEnabled) "🔦" else "🔎",
                    fontSize = 18.sp
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))

        // Barras de control
        Column(modifier = Modifier.fillMaxWidth()) {
            // CONTROL: Rango de Octavas (2 a 4)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Rango", fontSize = 14.sp, color = Color.White, modifier = Modifier.width(60.dp))
                Slider(
                    value = octaveRange,
                    onValueChange = { 
                        octaveRange = it
                        if (isPlaying) audioEngine.setOctaveRange(it) 
                    },
                    valueRange = 2f..4f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Gray700
                    )
                )
                Text(String.format("%.1f Oct", octaveRange), fontSize = 12.sp, color = Gray400, modifier = Modifier.width(50.dp))
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // CONTROL: Cuantización (Slider progresivo)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cuant.", fontSize = 14.sp, color = Color.White, modifier = Modifier.width(60.dp))
                Slider(
                    value = quantizationAmount,
                    onValueChange = { quantizationAmount = it },
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Purple500,
                        activeTrackColor = Purple500,
                        inactiveTrackColor = Gray700
                    )
                )
                Text("${(quantizationAmount * 100).toInt()}%", fontSize = 12.sp, color = Gray400, modifier = Modifier.width(40.dp))
            }
        }
        
        Spacer(modifier = Modifier.height(8.dp))

        // Selectores: Onda e Escala
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WaveformSelector(
                selected = selectedWaveform,
                onSelect = { selectedWaveform = it },
                enabled = true,
                modifier = Modifier.weight(1f)
            )
            ScaleSelector(
                selected = selectedScale,
                onSelect = { selectedScale = it },
                enabled = true,
                modifier = Modifier.weight(1f)
            )
        }
        
        Spacer(modifier = Modifier.height(16.dp))

        // Botón
        Button(
            onClick = { 
                if (isPlaying) stopTheremin() 
                else previewViewRef.value?.let { startTheremin(it) }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = if (isPlaying) Red500 else Green500),
            enabled = !isLoading
        ) {
            Text(
                text = if (isPlaying) "⏹ Deter" else "▶ Iniciar",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
        // Erro
        errorMessage?.let { error ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = error, color = Red500, fontSize = 12.sp)
        }
    }
}



@Composable
fun StatusChip(text: String, isActive: Boolean) {
    Surface(shape = CircleShape, color = if (isActive) Green600 else Gray700) {
        Text(text = text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), 
             color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
    }
}

@Composable
fun ProgressBar(progress: Float, gradient: List<androidx.compose.ui.graphics.Color>, modifier: Modifier = Modifier) {
    Box(modifier = modifier.height(12.dp).clip(RoundedCornerShape(6.dp)).background(Gray700)) {
        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f))
            .background(Brush.horizontalGradient(gradient)))
    }
}

/**
 * Escalas musicais: cada unha definida polos seus intervalos en semitonos.
 * Os intervalos repítense cada 12 semitonos (1 octava).
 */
enum class MusicalScale(val label: String, val intervals: List<Int>) {
    CHROMATIC("Cromática", listOf(0,1,2,3,4,5,6,7,8,9,10,11)),
    MAJOR("Maior", listOf(0,2,4,5,7,9,11)),
    MINOR("Menor", listOf(0,2,3,5,7,8,10)),
    PENTATONIC_MAJ("Penta M", listOf(0,2,4,7,9)),
    PENTATONIC_MIN("Penta m", listOf(0,3,5,7,10)),
    BLUES("Blues", listOf(0,3,5,6,7,10)),
    ARABIC("Árabe", listOf(0,1,4,5,7,8,11))
}

/**
 * Cuantiza un pitch normalizado (0..1) á nota máis próxima da escala.
 * Mapea 0..1 a 36 semitonos (3 octavas) e busca o intervalo máis cercano.
 */
fun quantizeToScale(normalizedPitch: Float, scale: MusicalScale): Float {
    val totalSemitones = 36f // 3 octavas
    val pitchInSemitones = normalizedPitch * totalSemitones
    
    // Buscar a nota da escala máis próxima
    var bestNote = 0f
    var bestDist = Float.MAX_VALUE
    
    for (octave in 0..2) {
        for (interval in scale.intervals) {
            val note = (octave * 12 + interval).toFloat()
            val dist = kotlin.math.abs(pitchInSemitones - note)
            if (dist < bestDist) {
                bestDist = dist
                bestNote = note
            }
        }
    }
    // Tamén comprobar a nota 36 (C6)
    val dist36 = kotlin.math.abs(pitchInSemitones - totalSemitones)
    if (dist36 < bestDist) bestNote = totalSemitones
    
    return (bestNote / totalSemitones).coerceIn(0f, 1f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaveformSelector(
    selected: ThereminAudioEngine.WaveformType,
    onSelect: (ThereminAudioEngine.WaveformType) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val labels = mapOf(
        ThereminAudioEngine.WaveformType.SINE to "Seno",
        ThereminAudioEngine.WaveformType.SQUARE to "Cadrado",
        ThereminAudioEngine.WaveformType.SAWTOOTH to "Serra",
        ThereminAudioEngine.WaveformType.TRIANGLE to "Triángulo"
    )
    
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = labels[selected] ?: "", onValueChange = {}, readOnly = true, enabled = enabled,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth().height(50.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Purple500, unfocusedBorderColor = Gray700)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            labels.forEach { (waveform, label) ->
                DropdownMenuItem(text = { Text(label, fontSize = 13.sp) }, onClick = { onSelect(waveform); expanded = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScaleSelector(
    selected: MusicalScale,
    onSelect: (MusicalScale) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected.label, onValueChange = {}, readOnly = true, enabled = enabled,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth().height(50.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Orange500, unfocusedBorderColor = Gray700)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MusicalScale.entries.forEach { scale ->
                DropdownMenuItem(text = { Text(scale.label, fontSize = 13.sp) }, onClick = { onSelect(scale); expanded = false })
            }
        }
    }
}
