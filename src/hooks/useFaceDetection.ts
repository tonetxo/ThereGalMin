import { useCallback } from 'react';
import { useMediaPipeDetection } from './useMediaPipeDetection';

interface FaceLandmark {
  x: number;
  y: number;
  z?: number;
}

interface FaceBlendshapeCategory {
  categoryName: string;
  score: number;
}

interface FaceBlendshapes {
  categories: FaceBlendshapeCategory[];
}

interface FaceDetectionResults {
  faceBlendshapes?: FaceBlendshapes[];
  faceLandmarks?: FaceLandmark[][];
}

export function useFaceDetection(
  onMouthOpen: (normalized: number) => void
) {
  // Process the detection results and call the callback
  const handleDetection = useCallback((results: FaceDetectionResults) => {
    if (results.faceBlendshapes && results.faceBlendshapes.length > 0) {
      const blendshapes = results.faceBlendshapes[0].categories;
      const jawOpen = blendshapes.find((b) => b.categoryName === 'jawOpen');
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
  }, [onMouthOpen]);

  // Use the generic detection hook with face-specific configuration
  const { startDetection, stopDetection, initModel } = useMediaPipeDetection({
    modelAssetPath: 'https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task',
    runningMode: 'VIDEO',
    numObjects: 1,
    outputFaceBlendshapes: true,
    onDetect: handleDetection,
  });

  return { startDetection, stopDetection, initModel };
}
