export class ThereminEngine {
  private audioCtx: AudioContext | null = null;
  private oscillator: OscillatorNode | null = null;
  private gainNode: GainNode | null = null;
  private isRunning = false;

  private minFreq = 130;  // C3
  private maxFreq = 1047; // C6

  async start() {
    if (this.isRunning) return;

    this.audioCtx = new (window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext)();

    // On mobile, AudioContext often starts suspended
    if (this.audioCtx.state === 'suspended') {
      await this.audioCtx.resume();
    }

    // Wait until it's truly running
    if (this.audioCtx.state !== 'running') {
      await new Promise<void>((resolve, reject) => {
        let attempts = 0;
        const check = () => {
          attempts++;
          if (this.audioCtx && this.audioCtx.state === 'running') {
            resolve();
          } else if (attempts > 30) {
            reject(new Error('No se pudo iniciar el motor de audio. Asegúrate de interactuar con la pantalla.'));
          } else {
            setTimeout(check, 100);
          }
        };
        this.audioCtx!.addEventListener('statechange', () => {
          if (this.audioCtx?.state === 'running') resolve();
        });
        check();
      });
    }

    this.oscillator = this.audioCtx.createOscillator();
    this.oscillator.type = 'sine';
    this.oscillator.frequency.setValueAtTime(220, this.audioCtx.currentTime);

    this.gainNode = this.audioCtx.createGain();
    this.gainNode.gain.setValueAtTime(0, this.audioCtx.currentTime);

    this.oscillator.connect(this.gainNode);
    this.gainNode.connect(this.audioCtx.destination);

    this.oscillator.start();
    this.isRunning = true;
  }

  setPitch(normalized: number) {
    if (!this.oscillator || !this.audioCtx || this.audioCtx.state !== 'running') return;
    const clamped = Math.max(0, Math.min(1, normalized));
    const freq = this.minFreq * Math.pow(this.maxFreq / this.minFreq, clamped);
    this.oscillator.frequency.setTargetAtTime(freq, this.audioCtx.currentTime, 0.08);
  }

  setVolume(normalized: number) {
    if (!this.gainNode || !this.audioCtx || this.audioCtx.state !== 'running') return;
    const clamped = Math.max(0, Math.min(1, normalized));
    // Apply curve for more natural feel
    const vol = clamped * clamped * 0.6;
    this.gainNode.gain.setTargetAtTime(vol, this.audioCtx.currentTime, 0.08);
  }

  setWaveform(type: OscillatorType) {
    if (!this.oscillator) return;
    this.oscillator.type = type;
  }

  stop() {
    try {
      if (this.oscillator) {
        this.oscillator.stop();
        this.oscillator.disconnect();
      }
    } catch {
      // ignore
    }
    try {
      if (this.gainNode) this.gainNode.disconnect();
    } catch {
      // ignore
    }
    try {
      if (this.audioCtx && this.audioCtx.state !== 'closed') this.audioCtx.close();
    } catch {
      // ignore
    }
    this.oscillator = null;
    this.gainNode = null;
    this.audioCtx = null;
    this.isRunning = false;
  }

  static getFreqFromPitch(normalized: number): number {
    const minFreq = 130;
    const maxFreq = 1047;
    return minFreq * Math.pow(maxFreq / minFreq, Math.max(0, Math.min(1, normalized)));
  }

  static getNoteFromPitch(normalized: number): string {
    const freq = ThereminEngine.getFreqFromPitch(normalized);
    const noteNames = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
    const noteNum = 12 * Math.log2(freq / 440) + 69;
    const note = Math.round(noteNum);
    const name = noteNames[((note % 12) + 12) % 12];
    const octave = Math.floor(note / 12) - 1;
    return `${name}${octave}`;
  }
}
