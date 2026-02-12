import { useCallback, useRef } from 'react';

interface UseSmoothedDetectionParams {
  smoothingFactor: number;
  detectionTimeoutMs: number;
  onValueChange: (value: number) => void;
  onDetectionStatusChange: (detected: boolean) => void;
  onEngineUpdate: (value: number) => void;
}

export function useSmoothedDetection({
  smoothingFactor,
  detectionTimeoutMs,
  onValueChange,
  onDetectionStatusChange,
  onEngineUpdate,
}: UseSmoothedDetectionParams) {
  const smoothedValueRef = useRef(0);
  const timerRef = useRef(0);

  const callback = useCallback((normalized: number) => {
    smoothedValueRef.current += (normalized - smoothedValueRef.current) * smoothingFactor;
    const smoothedValue = smoothedValueRef.current;
    
    onValueChange(smoothedValue);
    onDetectionStatusChange(true);
    
    clearTimeout(timerRef.current);
    timerRef.current = window.setTimeout(() => onDetectionStatusChange(false), detectionTimeoutMs);
    
    onEngineUpdate(smoothedValue);
  }, [smoothingFactor, detectionTimeoutMs, onValueChange, onDetectionStatusChange, onEngineUpdate]);

  return callback;
}