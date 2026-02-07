/**
 * Timer service to manage timeouts and intervals
 * This helps prevent memory leaks and makes timer management more predictable
 */

export class TimerService {
  private timeouts: Map<number, number> = new Map(); // Map timeoutId to a reference count
  private intervals: Map<number, number> = new Map(); // Map intervalId to a reference count

  /**
   * Creates a timeout and tracks it
   * @param callback - Function to execute after delay
   * @param delay - Delay in milliseconds
   * @returns Timeout ID
   */
  setTimeout(callback: () => void, delay: number): number {
    const timeoutId = window.setTimeout(() => {
      callback();
      this.timeouts.delete(timeoutId);
    }, delay) as unknown as number;

    this.timeouts.set(timeoutId, 1); // Initialize reference count
    return timeoutId;
  }

  /**
   * Clears a timeout and removes it from tracking
   * @param timeoutId - ID returned by setTimeout
   */
  clearTimeout(timeoutId: number): void {
    if (this.timeouts.has(timeoutId)) {
      window.clearTimeout(timeoutId);
      this.timeouts.delete(timeoutId);
    }
  }

  /**
   * Creates an interval and tracks it
   * @param callback - Function to execute repeatedly
   * @param interval - Interval in milliseconds
   * @returns Interval ID
   */
  setInterval(callback: () => void, interval: number): number {
    const intervalId = window.setInterval(callback, interval) as unknown as number;

    this.intervals.set(intervalId, 1); // Initialize reference count
    return intervalId;
  }

  /**
   * Clears an interval and removes it from tracking
   * @param intervalId - ID returned by setInterval
   */
  clearInterval(intervalId: number): void {
    if (this.intervals.has(intervalId)) {
      window.clearInterval(intervalId);
      this.intervals.delete(intervalId);
    }
  }

  /**
   * Clears all tracked timeouts and intervals
   * Useful for cleanup when unmounting components
   */
  clearAll(): void {
    // Clear all timeouts
    for (const timeoutId of this.timeouts.keys()) {
      window.clearTimeout(timeoutId);
    }
    this.timeouts.clear();

    // Clear all intervals
    for (const intervalId of this.intervals.keys()) {
      window.clearInterval(intervalId);
    }
    this.intervals.clear();
  }
}