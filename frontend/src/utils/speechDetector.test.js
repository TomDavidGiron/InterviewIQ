import { hasSpeech, rms, SAMPLE_INTERVAL_MS } from "./speechDetector";

// n readings at a given loudness
const readings = (n, level) => Array(n).fill(level);

describe("hasSpeech", () => {
  it("rejects silence", () => {
    expect(hasSpeech(readings(30, 0), 3000)).toBe(false);
  });

  it("rejects quiet room noise", () => {
    expect(hasSpeech(readings(30, 0.004), 3000)).toBe(false);
  });

  it("rejects a single click or bump", () => {
    expect(hasSpeech([...readings(15, 0.003), 0.4, 0.2, ...readings(13, 0.003)], 3000)).toBe(false);
  });

  it("accepts a short spoken answer between pauses", () => {
    expect(hasSpeech([...readings(10, 0.003), ...readings(8, 0.08), ...readings(10, 0.003)], 2800)).toBe(true);
  });

  it("accepts a quiet speaker", () => {
    expect(hasSpeech(readings(20, 0.02), 2000)).toBe(true);
  });

  it("rejects recordings under a second, like an accidental double click", () => {
    expect(hasSpeech(readings(8, 0.2), 8 * SAMPLE_INTERVAL_MS)).toBe(false);
  });
});

describe("rms", () => {
  it("measures loudness", () => {
    expect(rms(new Float32Array([0, 0, 0, 0]))).toBe(0);
    expect(rms(new Float32Array([0.5, -0.5, 0.5, -0.5]))).toBeCloseTo(0.5);
    expect(rms(new Float32Array([]))).toBe(0);
  });
});
