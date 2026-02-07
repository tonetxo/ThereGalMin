import { useState, useRef, useCallback, useEffect } from 'react';
import { ThereminEngine } from './audio/ThereminEngine';
import { useHandDetection } from './hooks/useHandDetection';
import { useFaceDetection } from './hooks/useFaceDetection';

type AppState = 'idle' | 'loading' | 'playing';
type WaveType = OscillatorType;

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
  const rearStreamRef = useRef<MediaStream | null>(null);
  const frontStreamRef = useRef<MediaStream | null>(null);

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

  const handDetection = useHandDetection(onHandDistance);
  const faceDetection = useFaceDetection(onMouthOpen);

  const stopAll = useCallback(() => {
    handDetection.stopDetection();
    faceDetection.stopDetection();
    engineRef.current?.stop();
    engineRef.current = null;
    rearStreamRef.current?.getTracks().forEach(t => t.stop());
    rearStreamRef.current = null;
    frontStreamRef.current?.getTracks().forEach(t => t.stop());
    frontStreamRef.current = null;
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
           throw new Error('A. Este theremin no puede acceder a las cámaras dentro de un iframe/embebido. Ábrelo en una pestaña nueva (sin “embed=true”).');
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

      // 2 & 3. Try to load cameras (fallback to single camera if needed)
      setLoadingMsg('Activando cámaras...');
      
      try {
        if (videoDevices.length >= 2) {
          // Attempt both
          rearStreamRef.current = await startCamera('environment', rearVideoRef.current);
          frontStreamRef.current = await startCamera('user', frontVideoRef.current);
        } else {
          // Only 1 camera -> use it for both
          rearStreamRef.current = await startCamera('user', rearVideoRef.current);
          frontStreamRef.current = rearStreamRef.current;
          frontVideoRef.current.srcObject = frontStreamRef.current;
        }
      } catch (camErr) {
        console.warn('Error with dual cameras, falling back to single camera:', camErr);
        // Fallback: If dual cameras failed (e.g. DOMException), try just ONE camera
        if (rearStreamRef.current) rearStreamRef.current.getTracks().forEach(t => t.stop());
        if (frontStreamRef.current) frontStreamRef.current.getTracks().forEach(t => t.stop());
        
        rearStreamRef.current = await startCamera('user', rearVideoRef.current);
        frontStreamRef.current = rearStreamRef.current;
        frontVideoRef.current.srcObject = frontStreamRef.current;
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

  useEffect(() => {
    return () => {
      stopAll();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const freq = ThereminEngine.getFreqFromPitch(pitch);
  const note = ThereminEngine.getNoteFromPitch(pitch);
  const hue = (1 - pitch) * 240;

  const waveforms: { type: WaveType; icon: string; label: string }[] = [
    { type: 'sine', icon: '∿', label: 'Seno' },
    { type: 'triangle', icon: '△', label: 'Triang' },
    { type: 'sawtooth', icon: '⩘', label: 'Sierra' },
    { type: 'square', icon: '⊓', label: 'Cuadra' },
  ];

  return (
    <div className="min-h-[100dvh] bg-gray-950 text-white flex flex-col relative overflow-hidden">
      {/* Background glow */}
      {state === 'playing' && (
        <div
          className="absolute inset-0 transition-all duration-500 pointer-events-none"
          style={{
            background: `radial-gradient(ellipse at 50% 40%, hsla(${hue}, 80%, 40%, ${volume * 0.4}) 0%, transparent 60%)`,
          }}
        />
      )}

      {/* ─── IDLE SCREEN ─── */}
      {state === 'idle' && (
        <div className="flex-1 flex flex-col items-center justify-center px-6 py-8 gap-6">
          <div className="text-6xl">🎵</div>
          <h1 className="text-3xl font-black bg-gradient-to-r from-violet-400 to-pink-400 bg-clip-text text-transparent">
            Theremin Móvil
          </h1>

          <div className="text-gray-400 text-sm text-center max-w-xs space-y-2">
            <p>
              📷 <span className="text-amber-400">Cámara trasera</span>: acerca/aleja la mano para controlar el <strong>tono</strong>.
            </p>
            <p>
              🤳 <span className="text-emerald-400">Cámara frontal</span>: abre/cierra la boca para controlar el <strong>volumen</strong>.
            </p>
          </div>

          {/* Waveform selector */}
          <div className="w-full max-w-xs">
            <p className="text-[11px] text-gray-500 uppercase tracking-widest text-center mb-2">Forma de onda</p>
            <div className="grid grid-cols-4 gap-2">
              {waveforms.map(w => (
                <button
                  key={w.type}
                  onClick={() => setWaveform(w.type)}
                  className={`py-2.5 rounded-xl text-sm font-semibold transition-all ${
                    waveform === w.type
                      ? 'bg-violet-600 text-white shadow-lg shadow-violet-600/40 scale-105'
                      : 'bg-gray-800 text-gray-400 active:bg-gray-700'
                  }`}
                >
                  <div className="text-lg">{w.icon}</div>
                  <div className="text-[10px] mt-0.5">{w.label}</div>
                </button>
              ))}
            </div>
          </div>

          <button
            onClick={startTheremin}
            className="w-full max-w-xs py-4 bg-gradient-to-r from-violet-600 to-pink-600 active:from-violet-500 active:to-pink-500 rounded-2xl text-lg font-bold shadow-2xl shadow-violet-800/30 active:scale-95 transition-transform"
          >
            ▶ Iniciar Theremin
          </button>

          {errorMsg && (
            <div className="bg-red-900/60 border border-red-700 rounded-xl p-4 text-sm text-red-100 max-w-xs w-full flex flex-col gap-3 items-center text-center">
              <p>{errorMsg}</p>
              {errorMsg.includes('iframe') && (
                <a 
                  href={window.location.href.replace('embed=true', '')}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="px-4 py-2 bg-red-700 hover:bg-red-600 rounded-lg font-bold text-white shadow-lg w-full"
                >
                  Abrir en pestaña nueva
                </a>
              )}
            </div>
          )}

          <p className="text-[11px] text-gray-600 text-center max-w-xs">
            Se necesitan permisos de ambas cámaras. Los modelos de IA se descargan la primera vez (~5 MB).
          </p>
        </div>
      )}

      {/* ─── LOADING SCREEN ─── */}
      {state === 'loading' && (
        <div className="flex-1 flex flex-col items-center justify-center px-6 gap-5">
          <div className="relative">
            <div className="w-16 h-16 border-4 border-violet-500 border-t-transparent rounded-full animate-spin" />
            <div className="absolute inset-0 flex items-center justify-center text-2xl">🎵</div>
          </div>
          <p className="text-gray-300 text-sm animate-pulse text-center">{loadingMsg}</p>
          <button
            onClick={stopAll}
            className="text-xs text-gray-500 underline"
          >
            Cancelar
          </button>
        </div>
      )}

      {/* ─── PLAYING SCREEN ─── */}
      {state === 'playing' && (
        <div className="flex-1 flex flex-col items-center px-4 pt-4 pb-2 gap-3">
          {/* Top bar */}
          <div className="flex items-center justify-between w-full">
            <h1 className="text-sm font-bold text-gray-400">🎵 Theremin</h1>
            <button
              onClick={stopAll}
              className="px-4 py-1.5 bg-red-600/80 active:bg-red-700 rounded-lg text-sm font-medium"
            >
              ■ Detener
            </button>
          </div>

          {/* Note + frequency */}
          <div className="text-center mt-2">
            <div
              className="text-7xl font-black transition-colors duration-300"
              style={{ color: `hsl(${hue}, 75%, 60%)` }}
            >
              {note}
            </div>
            <div className="text-gray-500 text-sm mt-1">{Math.round(freq)} Hz</div>
          </div>

          {/* Pitch bar */}
          <div className="w-full max-w-sm">
            <div className="flex justify-between items-center text-xs mb-1">
              <span className="text-amber-400">✋ Tono (mano trasera)</span>
              <span className={handDetected ? 'text-green-400 font-medium' : 'text-gray-600'}>
                {handDetected ? 'Detectada' : 'Sin mano'}
              </span>
            </div>
            <div className="h-5 bg-gray-800 rounded-full overflow-hidden">
              <div
                className="h-full rounded-full transition-all duration-150 ease-out"
                style={{
                  width: `${Math.max(2, pitch * 100)}%`,
                  background: `linear-gradient(90deg, hsl(240,60%,45%), hsl(${hue},80%,55%))`,
                }}
              />
            </div>
          </div>

          {/* Volume bar */}
          <div className="w-full max-w-sm">
            <div className="flex justify-between items-center text-xs mb-1">
              <span className="text-emerald-400">😮 Volumen (boca frontal)</span>
              <span className={faceDetected ? 'text-green-400 font-medium' : 'text-gray-600'}>
                {faceDetected ? 'Detectada' : 'Sin cara'}
              </span>
            </div>
            <div className="h-5 bg-gray-800 rounded-full overflow-hidden">
              <div
                className="h-full bg-gradient-to-r from-emerald-800 to-emerald-400 rounded-full transition-all duration-150 ease-out"
                style={{ width: `${Math.max(2, volume * 100)}%` }}
              />
            </div>
          </div>

          {/* Visual orb */}
          <div className="flex-1 flex items-center justify-center w-full">
            <div className="relative w-44 h-44 flex items-center justify-center">
              {/* Outer ring */}
              <div
                className="absolute inset-0 rounded-full border-2 transition-all duration-300"
                style={{
                  borderColor: `hsla(${hue}, 70%, 55%, ${0.2 + volume * 0.8})`,
                  transform: `scale(${0.6 + volume * 0.4})`,
                  boxShadow: `0 0 ${volume * 60}px hsla(${hue}, 70%, 50%, ${volume * 0.5})`,
                }}
              />
              {/* Inner glow */}
              <div
                className="absolute rounded-full transition-all duration-300"
                style={{
                  width: `${20 + volume * 80}%`,
                  height: `${20 + volume * 80}%`,
                  background: `radial-gradient(circle, hsla(${hue}, 80%, 50%, ${volume * 0.5}), transparent 70%)`,
                }}
              />
              <span className="text-5xl z-10 select-none">{volume > 0.15 ? '🎵' : '🔇'}</span>
            </div>
          </div>

          {/* Waveform quick switch */}
          <div className="grid grid-cols-4 gap-2 w-full max-w-sm">
            {waveforms.map(w => (
              <button
                key={w.type}
                onClick={() => setWaveform(w.type)}
                className={`py-2 rounded-xl text-sm font-semibold transition-all ${
                  waveform === w.type
                    ? 'bg-violet-600 text-white'
                    : 'bg-gray-800/60 text-gray-500 active:bg-gray-700'
                }`}
              >
                {w.icon}
              </button>
            ))}
          </div>

          {/* Camera previews */}
          <div className="flex gap-3 mt-1">
            <div className="text-center">
              <p className="text-[10px] text-gray-600 mb-0.5">Trasera</p>
              <div className="relative">
                <video
                  className="w-20 h-16 rounded-lg object-cover border border-gray-700/50"
                  ref={(el) => {
                    if (el && rearStreamRef.current && el.srcObject !== rearStreamRef.current) {
                      el.srcObject = rearStreamRef.current;
                      el.play().catch(() => {});
                    }
                  }}
                  playsInline
                  muted
                />
                <div className={`absolute top-0.5 right-0.5 w-2 h-2 rounded-full ${handDetected ? 'bg-green-400' : 'bg-gray-700'}`} />
              </div>
            </div>
            <div className="text-center">
              <p className="text-[10px] text-gray-600 mb-0.5">Frontal</p>
              <div className="relative">
                <video
                  className="w-20 h-16 rounded-lg object-cover border border-gray-700/50 -scale-x-100"
                  ref={(el) => {
                    if (el && frontStreamRef.current && el.srcObject !== frontStreamRef.current) {
                      el.srcObject = frontStreamRef.current;
                      el.play().catch(() => {});
                    }
                  }}
                  playsInline
                  muted
                />
                <div className={`absolute top-0.5 right-0.5 w-2 h-2 rounded-full ${faceDetected ? 'bg-green-400' : 'bg-gray-700'}`} />
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Hidden video elements used for AI detection (need real size for MediaPipe) */}
      <video
        ref={rearVideoRef}
        className="fixed -left-[9999px] -top-[9999px]"
        style={{ width: 320, height: 240 }}
        playsInline
        muted
        autoPlay
      />
      <video
        ref={frontVideoRef}
        className="fixed -left-[9999px] -top-[9999px]"
        style={{ width: 320, height: 240 }}
        playsInline
        muted
        autoPlay
      />
    </div>
  );
}
