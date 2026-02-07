/**
 * Servizo de temporizador para xestionar timeouts e intervalos
 * Isto axuda a previr fugas de memoria e fai que a xestión de temporizadores sexa máis previsible
 */

export class TimerService {
  private timeouts: Map<number, number> = new Map(); // Mapea timeoutId a unha conta de referencia
  private intervals: Map<number, number> = new Map(); // Mapea intervalId a unha conta de referencia

  /**
   * Crea un timeout e rexístrao
   * @param callback - Función a executar despois do atraso
   * @param delay - Atraso en milisegundos
   * @returns ID do timeout
   */
  setTimeout(callback: () => void, delay: number): number {
    const timeoutId = window.setTimeout(() => {
      callback();
      this.timeouts.delete(timeoutId);
    }, delay) as unknown as number;

    this.timeouts.set(timeoutId, 1); // Inicializa a conta de referencia
    return timeoutId;
  }

  /**
   * Limpa un timeout e eliminao do rexistro
   * @param timeoutId - ID devolto por setTimeout
   */
  clearTimeout(timeoutId: number): void {
    if (this.timeouts.has(timeoutId)) {
      window.clearTimeout(timeoutId);
      this.timeouts.delete(timeoutId);
    }
  }

  /**
   * Crea un intervalo e rexístrao
   * @param callback - Función a executar repetidamente
   * @param interval - Intervalo en milisegundos
   * @returns ID do intervalo
   */
  setInterval(callback: () => void, interval: number): number {
    const intervalId = window.setInterval(callback, interval) as unknown as number;

    this.intervals.set(intervalId, 1); // Inicializa a conta de referencia
    return intervalId;
  }

  /**
   * Limpa un intervalo e eliminao do rexistro
   * @param intervalId - ID devolto por setInterval
   */
  clearInterval(intervalId: number): void {
    if (this.intervals.has(intervalId)) {
      window.clearInterval(intervalId);
      this.intervals.delete(intervalId);
    }
  }

  /**
   * Limpa todos os timeouts e intervalos rexistrados
   * Útil para limpar cando se desmontan compoñentes
   */
  clearAll(): void {
    // Limpa todos os timeouts
    for (const timeoutId of this.timeouts.keys()) {
      window.clearTimeout(timeoutId);
    }
    this.timeouts.clear();

    // Limpa todos os intervalos
    for (const intervalId of this.intervals.keys()) {
      window.clearInterval(intervalId);
    }
    this.intervals.clear();
  }
}