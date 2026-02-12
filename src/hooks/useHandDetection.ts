import { useCallback } from 'react';
import { useMediaPipeDetection } from './useMediaPipeDetection';

interface Landmark {
  x: number;
  y: number;
  z?: number;
}

interface HandDetectionResults {
  landmarks?: Landmark[][];
}

export function useHandDetection(
  onHandDistance: (normalized: number) => void
) {
  // Process the detection results and call the callback
  const handleDetection = useCallback((results: HandDetectionResults) => {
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
  }, [onHandDistance]);

  // Use the generic detection hook with hand-specific configuration
  const { startDetection, stopDetection, initModel } = useMediaPipeDetection({
    modelAssetPath: 'https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task',
    runningMode: 'VIDEO',
    numObjects: 1,
    onDetect: handleDetection,
  });

  return { startDetection, stopDetection, initModel };
}
