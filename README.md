# ThereGalMin - Theremin Galego Minimalista

ThereGalMin é unha aplicación dual (Web e Android) que implementa un theremin dixital controlado por visión por computador. Permite facer música movendo as mans no aire, sen tocar o dispositivo.

O proxecto contén dúas implementacións con enfoques lixeiramente diferentes:

1.  **Versión Web**: Baseada en React (directorio raíz).
2.  **Versión Android Nativa**: Baseada en Kotlin e Jetpack Compose (directorio `android-native/`).

---

## 🤖 Versión Android Nativa (Recomendada)

Aplicación nativa optimizada para o rendemento e a baixa latencia.

### Como funciona
A versión nativa simplificouse para usar **unha única cámara (traseira)** para un control máis ergonómico:

- **Cámara**: Usa só a cámara traseira do móbil.
- **Ton (Pitch)**: Controlado pola **distancia** da man á cámara (máis preto = máis agudo).
- **Volume**: Controlado pola **altura (eixo Y)** da man na imaxe (man arriba = máis volume).
- **Vibrato**: Controlado pola posición horizontal (eixo X).

### Características
- **Latencia ultra-baixa**: Audio inmediato grazas á motor nativo.
- **Filtros One Euro**: Algoritmos de suavizado para eliminar o "tembleque" da detección man mantendo a resposta rápida.
- **Escalas Musicais**: Permite cuantizar o son a escalas (Cromática, Maior, Menor, Blues, etc.) para tocar sempre "afinado".
- **Interface Moderna**: Visualización en tempo real con Material Design 3 e controis de Zoom, Oitavas e Forma de onda.

### Compilación
Require JDK 17+ (o proxecto xestionao automaticamente).

```bash
cd android-native
./gradlew assembleDebug
```

---

## 🌐 Versión Web (Prototipo)

A versión web orixinal é unha PWA que funciona no navegador.

### Como funciona
A diferencia da versión nativa, esta versión foi deseñada experimentalmente para usar **dúas cámaras á vez**:
- **Cámara Traseira**: Controla o ton coa distancia da man.
- **Cámara Dianteira**: Controla o volume abrindo e pechando a boca (detección facial).

*Nota: O soporte para dúas cámaras simultáneas depende moito do dispositivo e navegador móbil.*

### Inicio rápido
```bash
npm install
npm run dev
```

---

## 🛠️ Tecnoloxías

- **Android**: Kotlin, Jetpack Compose, CameraX, MediaPipe (Man), AudioTrack.
- **Web**: React 19, TypeScript, Tailwind CSS, Web Audio API, MediaPipe Vision (WASM).

## Contribución
As contribucións son benvidas. O código Android segue a arquitectura MVVM con Compose.

## Licenza
[A túa licenza]