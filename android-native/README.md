# TheReGalMin - Theremin Android Nativo

Aplicación Android nativa dun theremin controlado por xestos, usando visión por computador e síntese de audio de baixa latencia.

## Estado Actual

**Versión:** 1.0.0 | **SDK:** 26-35 | **NDK:** r27 | **Última sesión:** 2026-02-12

### Funcionalidades implementadas

| Funcionalidade | Estado | Notas |
|---|---|---|
| Detección de mans (MediaPipe) | ✅ | Hand Landmarker con 21 puntos |
| Control de Ton (distancia da man) | ✅ | Mapeamento exponencial C3→C6 |
| Control de Volume (altura da man) | ✅ | Eixo Y corrixido para rotación 90° |
| Glissando suave | ✅ | Cutoff 15Hz no motor C++ |
| Vibrato con dedos | ✅ | Detección punta dedo medio (landmark 12) |
| Cuantización musical | ✅ | 7 escalas: Cromática, Maior, Menor, Penta M/m, Blues, Árabe |
| Selector de forma de onda | ✅ | Seno, Cadrado, Serra, Triángulo |
| Control de Zoom | ✅ | Slider horizontal, sincronizado ao iniciar |
| Cor dinámica do recadro | ✅ | Azul (vol=0) → Vermello (vol=1) |
| Soporte 16KB Android 15+ | ✅ | NDK r27 + flags CMake + enable16kBPages |
| Audio de baixa latencia | ✅ | Oboe/AAudio (~10ms) |

### Pendente / Ideas futuras

- [ ] Probar en dispositivos reais con 16KB page size
- [ ] Axustar sensibilidade do vibrato tras probas reais
- [ ] Engadir máis escalas musicais (Húngara, Xaponesa, etc.)
- [ ] Indicador visual da nota actual cando está cuantizado
- [ ] Modo paisaxe
- [ ] Gravación de audio

## Arquitectura

```
android-native/app/src/main/
├── cpp/
│   ├── CMakeLists.txt              # Build nativo con Oboe + 16KB alignment
│   └── ThereminAudioEngine.cpp     # Oscilador Oboe con suavizado independente de SR
├── java/gal/theregalmin/
│   ├── MainActivity.kt             # Punto de entrada
│   ├── audio/
│   │   └── ThereminAudioEngine.kt  # Bridge JNI ao motor C++
│   ├── camera/
│   │   └── CameraManager.kt       # CameraX (cámara traseira)
│   ├── detection/
│   │   ├── HandDetector.kt         # MediaPipe Hand Landmarker
│   │   └── FaceDetector.kt         # (sen uso, mantido por compatibilidade)
│   ├── ui/
│   │   ├── ThereminScreen.kt       # UI principal + lóxica de control
│   │   └── theme/
│   │       ├── Color.kt            # Paleta de cores
│   │       └── Theme.kt            # Tema Material3
│   └── utils/
│       └── OneEuroFilter.kt        # Filtro de suavizado adaptativo
└── res/                            # Recursos Android
```

## Construción

```bash
# Debug APK
./gradlew assembleDebug

# Release AAB (Play Store)
./gradlew bundleRelease
```

## Dependencias principais

| Dependencia | Versión | Propósito |
|---|---|---|
| Oboe | 1.8.1 | Audio de baixa latencia (C++) |
| MediaPipe tasks-vision | 0.10.21 | Detección de mans |
| CameraX | 1.3.4 | Xestión de cámara |
| Jetpack Compose | BOM 2024.06 | Interface de usuario |
| NDK | r27 | Compilación nativa con soporte 16KB |

## Historial de commits recentes

```
559abc0 Selector de escalas musicais, vibrato con dedos, e axustes de UI compacta
7ec18aa Melloras UI e 16KB: cor dinámica volume, eixo corrixido, zoom sincronizado
bc68ff7 Melloras no Theremin: glissando suave, cuantización e control de Zoom
eaf8bd1 Refactor: Single camera hand control (Pitch & Volume) + Zoom
e66ada9 feat: Dual camera support and visual hand indicator
```
