import { useState, useRef, useCallback, useEffect } from 'react';
import { ThereminEngine } from './audio/ThereminEngine';
import { useHandDetection } from './hooks/useHandDetection';
import { useFaceDetection } from './hooks/useFaceDetection';

type AppState = 'idle' | 'loading' | 'playing';
type WaveType = OscillatorType;

// Gesture controller to manage gesture detection logic separately from UI
class GestureController {
  private onHandDistance: (normalized: number) => void;
  private onMouthOpen: (normalized: number) => void;
  
  constructor(
    onHandDistance: (normalized: number) => void,
    onMouthOpen: (normalized: number) => void
  ) {
    this.onHandDistance = onHandDistance;
    this.onMouthOpen = onMouthOpen;
  }

  // Process hand gesture data
  handleHandGesture(normalized: number) {
    this.onHandDistance(normalized);
  }

  // Process face gesture data
  handleFaceGesture(normalized: number) {
    this.onMouthOpen(normalized);
  }
}

export function App() {
  const [state, setState] = useState<AppState>('idle');
  const [pitch, setPitch] = useState(0);
  const [volume, setVolume] = useState(0);
  const [loadingMsg, setLoadingMsg] = useState('');
  const [waveform, setWaveform] = useState<WaveType>('sine');
  const [handDetected, setHandDetected] = useState(false);
  const [faceDetected, setFaceDetected] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  const engineRef = useRef<ThereminEngine | null>(null);
  const rearVideoRef = useRef<HTMLVideoElement | null>(null);
  const frontVideoRef = useRef<HTMLVideoElement | null>(null);
  const cameraStreamRef = useRef<MediaStream | null>(null);

  const handTimerRef = useRef(0);
  const faceTimerRef = useRef(0);

  // Smoothed values for display
  const smoothPitchRef = useRef(0);
  const smoothVolRef = useRef(0);

  const onHandDistance = useCallback((normalized: number) => {
    smoothPitchRef.current += (normalized - smoothPitchRef.current) * 0.3;
    const v = smoothPitchRef.current;
    setPitch(v);
    setHandDetected(true);
    clearTimeout(handTimerRef.current);
    handTimerRef.current = window.setTimeout(() => setHandDetected(false), 600);
    engineRef.current?.setPitch(v);
  }, []);

  const onMouthOpen = useCallback((normalized: number) => {
    smoothVolRef.current += (normalized - smoothVolRef.current) * 0.3;
    const v = smoothVolRef.current;
    setVolume(v);
    setFaceDetected(true);
    clearTimeout(faceTimerRef.current);
    faceTimerRef.current = window.setTimeout(() => setFaceDetected(false), 600);
    engineRef.current?.setVolume(v);
  }, []);

  // Initialize gesture controller
  const gestureController = new GestureController(onHandDistance, onMouthOpen);

  const handDetection = useHandDetection((normalized: number) => {
    gestureController.handleHandGesture(normalized);
  });
  const faceDetection = useFaceDetection((normalized: number) => {
    gestureController.handleFaceGesture(normalized);
  });

  const stopAll = useCallback(() => {
    handDetection.stopDetection();
    faceDetection.stopDetection();
    engineRef.current?.stop();
    engineRef.current = null;
    cameraStreamRef.current?.getTracks().forEach(t => t.stop());
    cameraStreamRef.current = null;
    setState('idle');
    setPitch(0);
    setVolume(0);
  }, [handDetection, faceDetection]);

  const startCamera = async (
    facingMode: string,
    videoEl: HTMLVideoElement
  ): Promise<MediaStream> => {
    const constraints: MediaStreamConstraints = {
      video: {
        facingMode: { ideal: facingMode },
        width: { ideal: 320 },
        height: { ideal: 240 },
        frameRate: { ideal: 15 },
      },
      audio: false,
    };

    const stream = await navigator.mediaDevices.getUserMedia(constraints);
    videoEl.srcObject = stream;
    await videoEl.play();

    // Wait for video to actually produce frames
    await new Promise<void>((resolve) => {
      let attempts = 0;
      const check = () => {
        attempts++;
        if (videoEl.readyState >= 2 && videoEl.videoWidth > 0) {
          resolve();
        } else if (attempts > 50) { // Timeout after 5s
          resolve(); // Resolve anyway, detection will fail gracefully
        } else {
          setTimeout(check, 100);
        }
      };
      check();
    });

    return stream;
  };

  const startTheremin = async () => {
    try {
      setState('loading');
      setErrorMsg('');

      // Ask for base permissions first to unlock device enumeration
      try {
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
          throw new Error('Tu navegador no soporta acceso a la cámara o estás en un entorno no seguro.');
        }
        const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
        stream.getTracks().forEach(t => t.stop());
      } catch (err: any) {
        if (window.self !== window.top) {
           throw new Error('A. Este theremin no puede acceder a las cámaras dentro de un iframe/embebido. Ábrelo en una pestaña nueva (sin "embed=true").');
        } else {
           throw new Error('B. Permiso de cámara denegado. Se necesita cámara para funcionar.');
        }
      }

      // 1. Audio (must be triggered from user gesture)
      setLoadingMsg('Iniciando audio...');
      const engine = new ThereminEngine();
      await engine.start();
      engine.setWaveform(waveform);
      engineRef.current = engine;

      if (!rearVideoRef.current || !frontVideoRef.current) {
        throw new Error('Video elements not found');
      }

      // Check available cameras
      const devices = await navigator.mediaDevices.enumerateDevices();
      const videoDevices = devices.filter(d => d.kind === 'videoinput');

      if (videoDevices.length === 0) {
        throw new Error('No se detectaron cámaras en el dispositivo');
      }

      // 2. Load camera for hand detection
      setLoadingMsg('Activando cámara...');

      // Allow user to select camera if multiple are available
      let selectedDevice;
      if (videoDevices.length > 1) {
        // In a real implementation, you would show a UI to select the camera
        // For now, we'll use the first rear-facing camera if available, otherwise the first camera
        selectedDevice = videoDevices.find(d => d.facingMode === 'environment') || videoDevices[0];
      } else {
        selectedDevice = videoDevices[0];
      }
      
      const deviceId = selectedDevice ? { deviceId: { exact: selectedDevice.deviceId } } : true;
      
      const constraints: MediaStreamConstraints = {
        video: {
          ...deviceId,
          width: { ideal: 320 },
          height: { ideal: 240 },
          frameRate: { ideal: 15 },
        },
        audio: false,
      };

      const stream = await navigator.mediaDevices.getUserMedia(constraints);
      rearVideoRef.current.srcObject = stream;
      cameraStreamRef.current = stream;
      
      // Mirror the rear camera feed for better user experience
      if (rearVideoRef.current) {
        rearVideoRef.current.style.transform = 'scaleX(-1)';
      }

      // 4. Hand model
      setLoadingMsg('Cargando IA de manos...');
      await handDetection.initModel();

      // 5. Face model
      setLoadingMsg('Cargando IA facial...');
      await faceDetection.initModel();

      // 6. Start detection loops (throttled)
      setLoadingMsg('¡Arrancando!');
      handDetection.startDetection(rearVideoRef.current);
      faceDetection.startDetection(frontVideoRef.current);

      setState('playing');
    } catch (err) {
      console.error(err);
      setErrorMsg(err instanceof Error ? err.message : String(err));
      stopAll();
    }
  };

  useEffect(() => {
    if (engineRef.current) {
      engineRef.current.setWaveform(waveform);
    }
  }, [waveform]);

  const togglePlay = () => {
    if (state === 'playing') {
      stopAll();
    } else {
      startTheremin();
    }
  };

  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-gray-900 text-white p-4">
      <h1 className="text-3xl font-bold mb-2">GalTheremin</h1>
      <p className="text-gray-400 mb-6">Controla el sonido con gestos</p>

      {/* Video containers */}
      <div className="relative w-full max-w-md aspect-video bg-black rounded-lg overflow-hidden mb-4 border-2 border-purple-500">
        {state === 'playing' ? (
          <video
            ref={rearVideoRef}
            autoPlay
            playsInline
            muted
            className="w-full h-full object-cover"
          />
        ) : (
          <div className="w-full h-full flex items-center justify-center">
            <div className="text-center">
              <div className="inline-block animate-spin rounded-full h-8 w-8 border-t-2 border-b-2 border-purple-500 mb-2"></div>
              <p>{loadingMsg || 'Esperando inicio...'}</p>
            </div>
          </div>
        )}
      </div>

      {/* Status indicators */}
      <div className="flex space-x-4 mb-6">
        <div className={`px-4 py-2 rounded-full ${handDetected ? 'bg-green-600' : 'bg-gray-700'}`}>
          Mano: {handDetected ? 'Detectada' : 'No detectada'}
        </div>
        <div className={`px-4 py-2 rounded-full ${faceDetected ? 'bg-green-600' : 'bg-gray-700'}`}>
          Boca: {faceDetected ? 'Abierta' : 'Cerrada'}
        </div>
      </div>

      {/* Pitch and volume visualization */}
      <div className="w-full max-w-md mb-6">
        <div className="mb-2">
          <label className="block text-sm font-medium mb-1">Tono ({Math.round(pitch * 100)}%)</label>
          <div className="h-4 bg-gray-700 rounded-full overflow-hidden">
            <div 
              className="h-full bg-gradient-to-r from-blue-500 to-purple-500"
              style={{ width: `${pitch * 100}%` }}
            ></div>
          </div>
        </div>
        <div>
          <label className="block text-sm font-medium mb-1">Volumen ({Math.round(volume * 100)}%)</label>
          <div className="h-4 bg-gray-700 rounded-full overflow-hidden">
            <div 
              className="h-full bg-gradient-to-r from-green-500 to-yellow-500"
              style={{ width: `${volume * 100}%` }}
            ></div>
          </div>
        </div>
      </div>

      {/* Controls */}
      <div className="flex flex-col items-center w-full max-w-md">
        <select
          value={waveform}
          onChange={(e) => setWaveform(e.target.value as WaveType)}
          className="w-full p-2 mb-4 bg-gray-800 text-white rounded border border-gray-700"
          disabled={state === 'playing'}
        >
          <option value="sine">Sine</option>
          <option value="square">Square</option>
          <option value="sawtooth">Sawtooth</option>
          <option value="triangle">Triangle</option>
        </select>

        <button
          onClick={togglePlay}
          className={`w-full py-3 px-6 rounded-full font-bold text-lg transition-colors ${
            state === 'playing'
              ? 'bg-red-500 hover:bg-red-600'
              : 'bg-green-500 hover:bg-green-600'
          }`}
        >
          {state === 'playing' ? 'Detener' : 'Iniciar'}
        </button>

        {errorMsg && (
          <div className="mt-4 p-3 bg-red-900 text-red-100 rounded-lg w-full text-center">
            {errorMsg}
          </div>
        )}
      </div>
    </div>
  );
}