// Tuning logic without any browser API. Mirrors Instrument.kt, PitchDetector.kt and TunerEngine.kt.

const NOTE_NAMES = ['C', 'C♯', 'D', 'D♯', 'E', 'F', 'F♯', 'G', 'G♯', 'A', 'A♯', 'H'];

export const IN_TUNE_CENTS = 5;

/** `secondary` marks the second string of a pair on a 12-string guitar; midi 69 = A4 = 440 Hz. */
function makeString(number, midi, secondary = false) {
  return {
    number,
    midi,
    secondary,
    note: NOTE_NAMES[midi % 12],
    octave: Math.floor(midi / 12) - 1,
    frequency: 440 * 2 ** ((midi - 69) / 12),
  };
}

const GUITAR = [40, 45, 50, 55, 59, 64]; // E2 A2 D3 G3 H3 E4
const guitar = GUITAR.map((midi, i) => makeString(6 - i, midi));
// The four lower pairs are tuned in octaves, the two upper ones in unison.
const guitarPairs = GUITAR.map((midi, i) => makeString(6 - i, i < 4 ? midi + 12 : midi, true));

export const INSTRUMENTS = {
  guitar6: { label: '6 strun', strings: guitar },
  guitar12: { label: '12 strun', strings: [...guitar, ...guitarPairs] },
  ukulele: { label: 'Ukulele', strings: [67, 60, 64, 69].map((midi, i) => makeString(4 - i, midi)) },
};

export const centsBetween = (frequency, target) => 1200 * Math.log2(frequency / target);

const YIN_THRESHOLD = 0.15;
const SILENCE_RMS = 0.0015;

/**
 * Pitch of the frame in Hz using the YIN algorithm, or null when it is too quiet or has no clear
 * pitch. The mean is removed from `frame` in place.
 */
export function detectPitch(frame, sampleRate, minFrequency = 55, maxFrequency = 1000) {
  const minLag = Math.floor(sampleRate / maxFrequency);
  const maxLag = Math.floor(sampleRate / minFrequency);
  const window = frame.length - maxLag - 1;

  let mean = 0;
  for (const sample of frame) mean += sample;
  mean /= frame.length;
  let energy = 0;
  for (let i = 0; i < frame.length; i++) {
    frame[i] -= mean;
    energy += frame[i] * frame[i];
  }
  if (Math.sqrt(energy / frame.length) < SILENCE_RMS) return null;

  const difference = new Float32Array(maxLag + 2);
  let runningSum = 0;
  for (let lag = 1; lag <= maxLag + 1; lag++) {
    let sum = 0;
    for (let i = 0; i < window; i++) {
      const d = frame[i] - frame[i + lag];
      sum += d * d;
    }
    runningSum += sum;
    difference[lag] = runningSum > 0 ? (sum * lag) / runningSum : 1;
  }

  let lag = minLag;
  while (lag <= maxLag && difference[lag] >= YIN_THRESHOLD) lag++;
  if (lag > maxLag) return null;
  while (lag < maxLag && difference[lag + 1] < difference[lag]) lag++;
  // A dip cut off by either end of the range is not a real period.
  if (lag === minLag || lag === maxLag) return null;

  // Parabola through the minimum gives sub-sample precision.
  const [a, b, c] = [difference[lag - 1], difference[lag], difference[lag + 1]];
  const curvature = a - 2 * b + c;
  return sampleRate / (curvature > 0 ? lag + (a - c) / (2 * curvature) : lag);
}

/** How often to feed the engine; the frame counts below are based on it. */
export const FRAME_INTERVAL_MS = 30;
const HISTORY_SIZE = 7;
const MIN_HISTORY = 3;
const HOLD_FRAMES = 50;
const JUMP_CENTS = 80;
const JUMP_FRAMES = 4;
const SWITCH_CENTS = 30;
const MAX_AUTO_CENTS = 500;

/** Turns raw pitches into a steady reading; with `selected` null it recognises the string itself. */
export class TunerEngine {
  #strings;
  #selected;
  #history = [];
  #outliers = 0;
  #silentFrames = 0;
  #reading = null;

  constructor(strings, selected = null) {
    this.#strings = strings;
    this.#selected = selected;
  }

  /** Takes the next pitch (null = nothing heard), returns { string, frequency, cents } or null. */
  process(frequency) {
    if (frequency === null || !this.#isPlausible(frequency)) {
      // Keep the last value for a moment so that it can be read after the string fades.
      if (++this.#silentFrames >= HOLD_FRAMES) {
        this.#history = [];
        this.#outliers = 0;
        this.#reading = null;
      }
      return this.#reading;
    }
    this.#silentFrames = 0;

    if (this.#history.length && Math.abs(centsBetween(frequency, this.#median())) > JUMP_CENTS) {
      // One odd frame is a glitch, several in a row mean another string was played.
      if (++this.#outliers < JUMP_FRAMES) return this.#reading;
      this.#history = [];
    }
    this.#outliers = 0;
    this.#history.push(frequency);
    if (this.#history.length > HISTORY_SIZE) this.#history.shift();
    if (this.#history.length < MIN_HISTORY) return this.#reading;

    const smoothed = this.#median();
    const string = this.#selected ?? this.#recognise(smoothed);
    this.#reading = { string, frequency: smoothed, cents: centsBetween(smoothed, string.frequency) };
    return this.#reading;
  }

  #isPlausible(frequency) {
    return this.#selected !== null || distance(frequency, this.#nearest(frequency)) <= MAX_AUTO_CENTS;
  }

  #recognise(frequency) {
    const nearest = this.#nearest(frequency);
    const current = this.#reading?.string;
    if (!current) return nearest;
    // Do not flicker between two strings when the pitch is about halfway between them.
    return distance(frequency, current) - distance(frequency, nearest) > SWITCH_CENTS ? nearest : current;
  }

  #nearest(frequency) {
    return this.#strings.reduce((best, s) => (distance(frequency, s) < distance(frequency, best) ? s : best));
  }

  #median() {
    return [...this.#history].sort((a, b) => a - b)[this.#history.length >> 1];
  }
}

const distance = (frequency, string) => Math.abs(centsBetween(frequency, string.frequency));
