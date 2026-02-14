import { useState, useRef, useCallback, useEffect } from 'react';
import { ThereminEngine } from './audio/ThereminEngine';
import { useHandDetection } from './hooks/useHandDetection';
import { useFaceDetection } from './hooks/useFaceDetection';
import { useSmoothedDetection } from './hooks/useSmoothedDetection';

type AppState = 'idle' | 'loading' | 'playing';

// Constantes de configuración
const SMOOTHING_FACTOR = 0.3;
const DETECTION_TIMEOUT_MS = 600;

export function App() {
  const [state, setState] = useState<AppState>('idle');
  const [pitch, setPitch] = useState(0);
  const [volume, setVolume] = useState(0);
  const [loadingMsg, setLoadingMsg] = useState('');
  const [waveform, setWaveform] = useState<OscillatorType>('sine');
  const [handDetected, setHandDetected] = useState(false);
  const [faceDetected, setFaceDetected] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  const engineRef = useRef<ThereminEngine | null>(null);
  const rearVideoRef = useRef<HTMLVideoElement | null>(null);
  const frontVideoRef = useRef<HTMLVideoElement | null>(null);
  const cameraStreamRef = useRef<MediaStream | null>(null);

  const onHandDistance = useSmoothedDetection({
    smoothingFactor: SMOOTHING_FACTOR,
    detectionTimeoutMs: DETECTION_TIMEOUT_MS,
    onValueChange: setPitch,
    onDetectionStatusChange: setHandDetected,
    onEngineUpdate: (value) => engineRef.current?.setPitch(value),
  });

  const onMouthOpen = useSmoothedDetection({
    smoothingFactor: SMOOTHING_FACTOR,
    detectionTimeoutMs: DETECTION_TIMEOUT_MS,
    onValueChange: setVolume,
    onDetectionStatusChange: setFaceDetected,
    onEngineUpdate: (value) => engineRef.current?.setVolume(value),
  });

  // Pasar callbacks directamente aos hooks de detección (sen capa intermedia)
  const handDetection = useHandDetection(onHandDistance);
  const faceDetection = useFaceDetection(onMouthOpen);

  const stopAll = useCallback(() => {
    handDetection.stopDetection();
    faceDetection.stopDetection();
    engineRef.current?.stop();
    engineRef.current = null;

    // Limpiar stream de cámara frontal si existe
    if (frontVideoRef.current) {
      const frontStream = frontVideoRef.current.srcObject as MediaStream | null;
      if (frontStream && frontStream !== cameraStreamRef.current) {
        frontStream.getTracks().forEach(t => t.stop());
      }
      frontVideoRef.current.srcObject = null;
    }

    // Limpiar stream de cámara trasera
    if (rearVideoRef.current) {
      rearVideoRef.current.srcObject = null;
    }

    cameraStreamRef.current?.getTracks().forEach(t => t.stop());
    cameraStreamRef.current = null;

    setState('idle');
    setPitch(0);
    setVolume(0);
  }, [handDetection, faceDetection]);

  // Limpar recursos ao desmontar o compoñente
  useEffect(() => {
    return () => { stopAll(); };
  }, [stopAll]);


  const startTheremin = async () => {
    try {
      setState('loading');
      setErrorMsg('');

      // Ask for base permissions first to unlock device enumeration
      try {
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
          throw new Error('O teu navegador non soporta acceso á cámara ou estás nun contorno non seguro.');
        }
        const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
        stream.getTracks().forEach(t => t.stop());
      } catch {
        if (window.self !== window.top) {
          throw new Error('Esta aplicación non pode acceder ás cámaras dentro dun iframe. Ábreo nunha pestana nova.');
        } else {
          throw new Error('Permiso de cámara denegado. Precísase cámara para funcionar.');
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
        throw new Error('Non se detectaron cámaras no dispositivo');
      }

      // 2. Load camera for hand detection
      setLoadingMsg('Activando cámara...');

      // Allow user to select camera if multiple are available
      let selectedDevice;
      if (videoDevices.length > 1) {
        // Usar a cámara traseira se está dispoñible, senón a primeira
        selectedDevice = videoDevices.find(d => d.label.toLowerCase().includes('back') || d.label.toLowerCase().includes('traseira')) || videoDevices[0];
      } else {
        selectedDevice = videoDevices[0];
      }

      const videoConstraints: MediaTrackConstraints = {
        ...(selectedDevice ? { deviceId: { exact: selectedDevice.deviceId } } : {}),
        width: { ideal: 320 },
        height: { ideal: 240 },
        frameRate: { ideal: 15 },
      };

      const constraints: MediaStreamConstraints = {
        video: videoConstraints,
        audio: false,
      };

      const stream = await navigator.mediaDevices.getUserMedia(constraints);
      rearVideoRef.current.srcObject = stream;
      cameraStreamRef.current = stream;

      // Mirror the rear camera feed for better user experience
      if (rearVideoRef.current) {
        rearVideoRef.current.style.transform = 'scaleX(-1)';
      }

      // Inicializar cámara frontal para detección facial
      setLoadingMsg('Activando cámara facial...');
      const frontDeviceIndex = videoDevices.findIndex(d =>
        (d.label.toLowerCase().includes('front') || d.label.toLowerCase().includes('dianteira')) &&
        d.deviceId !== selectedDevice!.deviceId
      );

      if (frontDeviceIndex >= 0 && frontVideoRef.current) {
        const frontConstraints: MediaStreamConstraints = {
          video: {
            deviceId: { exact: videoDevices[frontDeviceIndex].deviceId },
            width: { ideal: 320 },
            height: { ideal: 240 },
            frameRate: { ideal: 15 }
          },
          audio: false,
        };
        try {
          const frontStream = await navigator.mediaDevices.getUserMedia(frontConstraints);
          frontVideoRef.current.srcObject = frontStream;
        } catch {
          // Si falla la cámara frontal, usar la misma que la trasera
          if (frontVideoRef.current) {
            frontVideoRef.current.srcObject = stream;
          }
        }
      } else if (frontVideoRef.current) {
        // Fallback: usar el mismo stream para detección facial
        frontVideoRef.current.srcObject = stream;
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
      <h1 className="text-4xl font-galicia mb-2">ThereGalMin</h1>
      <p className="text-gray-400 mb-6">Controla el sonido con gestos</p>

      {/* Vídeo da cámara traseira (visible) */}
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
              <p>{loadingMsg || 'Agardando inicio...'}</p>
            </div>
          </div>
        )}
      </div>

      {/* Vídeo da cámara dianteira (oculto, para detección facial) */}
      <video
        ref={frontVideoRef}
        autoPlay
        playsInline
        muted
        style={{ position: 'absolute', width: 0, height: 0, overflow: 'hidden' }}
      />

      {/* Status indicators */}
      <div className="flex space-x-4 mb-6">
        <div className={`px-4 py-2 rounded-full ${handDetected ? 'bg-green-600' : 'bg-gray-700'}`}>
          Man: {handDetected ? 'Detectada' : 'Non detectada'}
        </div>
        <div className={`px-4 py-2 rounded-full ${faceDetected ? 'bg-green-600' : 'bg-gray-700'}`}>
          Boca: {faceDetected ? 'Aberta' : 'Pechada'}
        </div>
      </div>

      {/* Pitch and volume visualization */}
      <div className="w-full max-w-md mb-6">
        <div className="mb-2">
          <label className="block text-sm font-medium mb-1">Ton ({Math.round(pitch * 100)}%)</label>
          <div className="h-4 bg-gray-700 rounded-full overflow-hidden">
            <div
              className="h-full bg-gradient-to-r from-blue-500 to-purple-500"
              style={{ width: `${pitch * 100}%` }}
            ></div>
          </div>
        </div>
        <div>
          <label className="block text-sm font-medium mb-1">Volume ({Math.round(volume * 100)}%)</label>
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
          onChange={(e) => setWaveform(e.target.value as OscillatorType)}
          className="w-full p-2 mb-4 bg-gray-800 text-white rounded border border-gray-700"
          disabled={state === 'playing'}
        >
          <option value="sine">Seno</option>
          <option value="square">Cadrado</option>
          <option value="sawtooth">Dente de serra</option>
          <option value="triangle">Triángulo</option>
        </select>

        <button
          onClick={togglePlay}
          className={`w-full py-3 px-6 rounded-full font-bold text-lg transition-colors ${state === 'playing'
            ? 'bg-red-500 hover:bg-red-600'
            : 'bg-green-500 hover:bg-green-600'
            }`}
        >
          {state === 'playing' ? 'Deter' : 'Iniciar'}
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