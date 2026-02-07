// Constants for audio calculations
export const MIN_FREQ = 130;  // C3
export const MAX_FREQ = 1047; // C6

/**
 * Calculates the frequency based on a normalized value (0-1)
 * @param normalized - Normalized value between 0 and 1
 * @returns Frequency in Hz
 */
export function calculateFrequency(normalized: number): number {
  const clamped = Math.max(0, Math.min(1, normalized));
  return MIN_FREQ * Math.pow(MAX_FREQ / MIN_FREQ, clamped);
}

/**
 * Calculates the volume based on a normalized value (0-1)
 * @param normalized - Normalized value between 0 and 1
 * @returns Volume level
 */
export function calculateVolume(normalized: number): number {
  const clamped = Math.max(0, Math.min(1, normalized));
  // Apply curve for more natural feel
  return clamped * clamped * 0.6;
}

/**
 * Converts a normalized pitch value to a musical note
 * @param normalized - Normalized value between 0 and 1
 * @returns Musical note as a string (e.g. 'C4')
 */
export function getNoteFromPitch(normalized: number): string {
  const freq = calculateFrequency(normalized);
  const noteNames = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
  const noteNum = 12 * Math.log2(freq / 440) + 69;
  const note = Math.round(noteNum);
  const name = noteNames[((note % 12) + 12) % 12];
  const octave = Math.floor(note / 12) - 1;
  return `${name}${octave}`;
}