import { useRef, useCallback, useEffect } from 'react';
import { HandLandmarker, FilesetResolver } from '@mediapipe/tasks-vision';

const DETECT_INTERVAL_MS = 120; // ~8 FPS - much lighter on mobile

export function useHandDetection(
  onHandDistance: (normalized: number) => void
) {
  const handLandmarkerRef = useRef<HandLandmarker | null>(null);
  const intervalRef = useRef<number>(0);
  const isActiveRef = useRef(false);

  const initModel = useCallback(async () => {
    const vision = await FilesetResolver.forVisionTasks(
      'https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.22/wasm'
    );
    handLandmarkerRef.current = await HandLandmarker.createFromOptions(vision, {
      baseOptions: {
        modelAssetPath: 'https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task',
      },
      runningMode: 'VIDEO',
      numHands: 1,
    });
  }, []);

  const startDetection = useCallback((video: HTMLVideoElement) => {
    if (!handLandmarkerRef.current) return;
    isActiveRef.current = true;

    let lastVideoTime = -1;

    // Use setInterval for throttled, consistent frame rate
    intervalRef.current = window.setInterval(() => {
      if (!isActiveRef.current || !handLandmarkerRef.current) return;
      if (video.readyState < 2 || video.videoWidth === 0) return;
      
      if (video.currentTime === lastVideoTime) return;
      lastVideoTime = video.currentTime;

      try {
        const results = handLandmarkerRef.current.detectForVideo(video, performance.now());

        if (results.landmarks && results.landmarks.length > 0) {
          const hand = results.landmarks[0];
          const wrist = hand[0];
          const middleTip = hand[12];

          const dx = wrist.x - middleTip.x;
          const dy = wrist.y - middleTip.y;
          const handSize = Math.sqrt(dx * dx + dy * dy);

          // handSize: ~0.08 (far) to ~0.55 (close)
          const minSize = 0.08;
          const maxSize = 0.50;
          const normalized = Math.max(0, Math.min(1, (handSize - minSize) / (maxSize - minSize)));
          onHandDistance(normalized);
        }
      } catch (e) {
        console.warn('Hand detection error:', e);
      }
    }, DETECT_INTERVAL_MS);
  }, [onHandDistance]);

  const stopDetection = useCallback(() => {
    isActiveRef.current = false;
    if (intervalRef.current) {
      clearInterval(intervalRef.current);
      intervalRef.current = 0;
    }
  }, []);

  useEffect(() => {
    return () => {
      stopDetection();
      if (handLandmarkerRef.current) {
        handLandmarkerRef.current.close();
        handLandmarkerRef.current = null;
      }
    };
  }, [stopDetection]);

  return { startDetection, stopDetection, initModel };
}
