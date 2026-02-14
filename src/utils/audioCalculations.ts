// Constantes para cálculos de audio
export const MIN_FREQ = 130;  // C3
export const MAX_FREQ = 1047; // C6

/**
 * Calcula a frecuencia baseada nun valor normalizado (0-1)
 * @param normalized - Valor normalizado entre 0 e 1
 * @returns Frecuencia en Hz
 */
export function calculateFrequency(normalized: number): number {
    const clamped = Math.max(0, Math.min(1, normalized));
    return MIN_FREQ * Math.pow(MAX_FREQ / MIN_FREQ, clamped);
}

/**
 * Calcula o volume baseado nun valor normalizado (0-1)
 * @param normalized - Valor normalizado entre 0 e 1
 * @returns Nivel de volume
 */
export function calculateVolume(normalized: number): number {
    const clamped = Math.max(0, Math.min(1, normalized));
    // Aplicar curva para unha sensación máis natural
    return clamped * clamped * 0.6;
}
