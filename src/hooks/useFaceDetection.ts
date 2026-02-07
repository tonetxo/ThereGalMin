import { useRef, useCallback, useEffect } from 'react';
import { FaceLandmarker, FilesetResolver } from '@mediapipe/tasks-vision';

const DETECT_INTERVAL_MS = 120; // ~8 FPS

export function useFaceDetection(
  onMouthOpen: (normalized: number) => void
) {
  const faceLandmarkerRef = useRef<FaceLandmarker | null>(null);
  const intervalRef = useRef<number>(0);
  const isActiveRef = useRef(false);

  const initModel = useCallback(async () => {
    const vision = await FilesetResolver.forVisionTasks(
      'https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.22/wasm'
    );
    faceLandmarkerRef.current = await FaceLandmarker.createFromOptions(vision, {
      baseOptions: {
        modelAssetPath: 'https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task',
      },
      runningMode: 'VIDEO',
      numFaces: 1,
      outputFaceBlendshapes: true,
    });
  }, []);

  const startDetection = useCallback((video: HTMLVideoElement) => {
    if (!faceLandmarkerRef.current) return;
    isActiveRef.current = true;

    // Offset by half interval so hand and face don't process on the same frame
    setTimeout(() => {
      let lastVideoTime = -1;

      intervalRef.current = window.setInterval(() => {
        if (!isActiveRef.current || !faceLandmarkerRef.current) return;
        if (video.readyState < 2 || video.videoWidth === 0) return;

        if (video.currentTime === lastVideoTime) return;
        lastVideoTime = video.currentTime;

        try {
          const results = faceLandmarkerRef.current.detectForVideo(video, performance.now());

          if (results.faceBlendshapes && results.faceBlendshapes.length > 0) {
            const blendshapes = results.faceBlendshapes[0].categories;
            const jawOpen = blendshapes.find(b => b.categoryName === 'jawOpen');
            if (jawOpen) {
              // jawOpen.score: 0 (closed) to ~0.7+ (wide open)
              // Amplify and clamp
              const normalized = Math.max(0, Math.min(1, jawOpen.score * 2.0));
              onMouthOpen(normalized);
            }
          } else if (results.faceLandmarks && results.faceLandmarks.length > 0) {
            // Fallback: use raw landmarks
            const lm = results.faceLandmarks[0];
            const upperLip = lm[13];
            const lowerLip = lm[14];
            const mouthGap = Math.abs(lowerLip.y - upperLip.y);
            const normalized = Math.max(0, Math.min(1, (mouthGap - 0.01) / 0.06));
            onMouthOpen(normalized);
          }
        } catch (e) {
          console.warn('Face detection error:', e);
        }
      }, DETECT_INTERVAL_MS);
    }, DETECT_INTERVAL_MS / 2);
  }, [onMouthOpen]);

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
      if (faceLandmarkerRef.current) {
        faceLandmarkerRef.current.close();
        faceLandmarkerRef.current = null;
      }
    };
  }, [stopDetection]);

  return { startDetection, stopDetection, initModel };
}
