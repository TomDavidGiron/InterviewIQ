// Tells silence from speech in a recording, so a silent one is never sent for transcription
// (the transcription model invents text for silence, and every call costs money).

export const SAMPLE_INTERVAL_MS = 100;
// Loudness (RMS of the waveform, 0..1) that counts as sound. Speech through a browser mic with its automatic
// gain is usually 0.05-0.3 and a quiet room under 0.01. The bar is set low on purpose: sending a noisy
// silence costs a little, refusing a quiet speaker would be worse.
export const SPEECH_LEVEL = 0.015;
export const MIN_SPEECH_MS = 300;
export const MIN_RECORDING_MS = 1000;

/** levels: one loudness reading per SAMPLE_INTERVAL_MS. True when the recording contains speech. */
export function hasSpeech(levels, durationMs) {
  if (durationMs < MIN_RECORDING_MS) return false;
  const loudMs = levels.filter(level => level >= SPEECH_LEVEL).length * SAMPLE_INTERVAL_MS;
  return loudMs >= MIN_SPEECH_MS;
}

export function rms(samples) {
  let sum = 0;
  for (let i = 0; i < samples.length; i++) sum += samples[i] * samples[i];
  return samples.length ? Math.sqrt(sum / samples.length) : 0;
}

/**
 * Samples the stream's loudness every SAMPLE_INTERVAL_MS and calls onLevel with each reading.
 * Returns { levels, stop }, or null when the browser has no Web Audio (the recording is then sent unchecked).
 */
export function startLevelMeter(stream, onLevel) {
  const AudioContextClass = window.AudioContext || window.webkitAudioContext;
  if (!AudioContextClass) return null;
  try {
    const context = new AudioContextClass();
    const analyser = context.createAnalyser();
    analyser.fftSize = 2048;
    context.createMediaStreamSource(stream).connect(analyser);
    const buffer = new Float32Array(analyser.fftSize);
    const levels = [];
    const timer = setInterval(() => {
      analyser.getFloatTimeDomainData(buffer);
      const level = rms(buffer);
      levels.push(level);
      onLevel?.(level);
    }, SAMPLE_INTERVAL_MS);
    return {
      levels,
      stop: () => {
        clearInterval(timer);
        context.close().catch(() => {});
      }
    };
  } catch {
    return null;
  }
}
