import { useRef, useCallback, useEffect } from 'react';
import { FaceLandmarker, HandLandmarker, FilesetResolver } from '@mediapipe/tasks-vision';
import { TimerService } from '../utils/TimerService';

// Define types for our detection functions
type DetectionCallback<T> = (results: T) => void;
type LandmarkerInstance = HandLandmarker | FaceLandmarker;

interface DetectionHookConfig<T> {
  modelAssetPath: string;
  runningMode: 'VIDEO' | 'IMAGE';
  numObjects?: number;
  outputFaceBlendshapes?: boolean;
  onDetect: DetectionCallback<T>;
}

const DETECT_INTERVAL_MS = 120; // ~8 FPS - Optimizado para rendemento en dispositivos móbiles

export function useMediaPipeDetection<T>(
  config: DetectionHookConfig<T>
) {
  const landmarkerRef = useRef<LandmarkerInstance | null>(null);
  const timerServiceRef = useRef<TimerService>(new TimerService());
  const isActiveRef = useRef(false);

  const initModel = useCallback(async () => {
    const vision = await FilesetResolver.forVisionTasks(
      'https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.32/wasm'
    );
    
    // Create options based on the type of detection
    const options: {
      baseOptions: {
        modelAssetPath: string;
      };
      runningMode: 'VIDEO' | 'IMAGE';
      numHands?: number;
      outputFaceBlendshapes?: boolean;
    } = {
      baseOptions: {
        modelAssetPath: config.modelAssetPath,
      },
      runningMode: config.runningMode,
    };
    
    // Add specific options based on detection type
    if (config.numObjects !== undefined) {
      options.numHands = config.numObjects;
    }
    if (config.outputFaceBlendshapes !== undefined) {
      options.outputFaceBlendshapes = config.outputFaceBlendshapes;
    }
    
    // Determine the type of landmarker to create
    if (config.modelAssetPath.includes('hand')) {
      landmarkerRef.current = await HandLandmarker.createFromOptions(vision, options) as LandmarkerInstance;
    } else {
      landmarkerRef.current = await FaceLandmarker.createFromOptions(vision, options) as LandmarkerInstance;
    }
  }, [config.modelAssetPath, config.runningMode, config.numObjects, config.outputFaceBlendshapes]);

  const startDetection = useCallback((video: HTMLVideoElement) => {
    if (!landmarkerRef.current) return;
    isActiveRef.current = true;

    let lastVideoTime = -1;

    // Use setInterval for throttled, consistent frame rate
    timerServiceRef.current.setInterval(() => {
      if (!isActiveRef.current || !landmarkerRef.current) return;
      if (video.readyState < 2 || video.videoWidth === 0) return;

      if (video.currentTime === lastVideoTime) return;
      lastVideoTime = video.currentTime;

      try {
        // Detect based on running mode
        const results = landmarkerRef.current.detectForVideo(video, performance.now());
        
        // Call the provided detection callback
        config.onDetect(results as T);
      } catch (e) {
        console.warn('MediaPipe detection error:', e);
      }
    }, DETECT_INTERVAL_MS);
  }, [config.onDetect]);

  const stopDetection = useCallback(() => {
    isActiveRef.current = false;
    timerServiceRef.current.clearAll();
  }, []);

  useEffect(() => {
    return () => {
      stopDetection();
      if (landmarkerRef.current) {
        landmarkerRef.current.close();
        landmarkerRef.current = null;
      }
      // Clean up timer service
      timerServiceRef.current.clearAll();
    };
  }, [stopDetection]);

  return { startDetection, stopDetection, initModel };
}