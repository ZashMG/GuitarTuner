// Run with: node --test web-test/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { TRANSLATIONS, pickLanguage } from '../docs/i18n.js';
import { INSTRUMENTS, TunerEngine, centsBetween, detectPitch } from '../docs/tuner.js';

const strings = Object.values(INSTRUMENTS).flatMap((instrument) => instrument.strings);
const detuned = (string, cents) => string.frequency * 2 ** (cents / 1200);

/** `harmonics` are amplitudes of the 1st, 2nd, ... harmonic. */
function tone(frequency, sampleRate, harmonics, noise = 0) {
  let seed = 1;
  const random = () => ((seed = (seed * 48271) % 2147483647) / 2147483647) * 2 - 1;
  return Float32Array.from({ length: 4096 }, (_, i) => {
    const t = i / sampleRate;
    const wave = harmonics.reduce((sum, a, k) => sum + a * Math.sin(2 * Math.PI * frequency * (k + 1) * t + k), 0);
    return 0.1 * Math.exp(-2 * t) * wave + noise * random();
  });
}

function play(engine, frequency, frames = 10) {
  let reading;
  for (let i = 0; i < frames; i++) reading = engine.process(frequency);
  return reading;
}

test('instruments have the standard tuning', () => {
  const notes = (key) => INSTRUMENTS[key].strings.map((s) => s.note + s.octave).join(' ');
  assert.equal(notes('guitar6'), 'E2 A2 D3 G3 B3 E4');
  assert.equal(notes('guitar12'), 'E2 A2 D3 G3 B3 E4 E3 A3 D4 G4 B3 E4');
  assert.equal(notes('ukulele'), 'G4 C4 E4 A4');
});

for (const sampleRate of [44100, 48000]) {
  test(`detects every string at ${sampleRate} Hz, also out of tune or with a weak fundamental`, () => {
    for (const string of strings) {
      for (const cents of [-150, -40, 0, 40, 150]) {
        const frequency = detuned(string, cents);
        const pitch = detectPitch(tone(frequency, sampleRate, [1, 0.6, 0.4, 0.2, 0.1], 0.003), sampleRate);
        assert.ok(Math.abs(centsBetween(pitch, frequency)) < 1.5, `${frequency} Hz detected as ${pitch}`);
      }
    }
    for (const { frequency } of INSTRUMENTS.guitar6.strings) {
      const pitch = detectPitch(tone(frequency, sampleRate, [0.1, 1, 0.7, 0.5, 0.2]), sampleRate);
      assert.ok(Math.abs(centsBetween(pitch, frequency)) < 1.5, `${frequency} Hz detected as ${pitch}`);
    }
  });
}

test('reports nothing for silence and noise', () => {
  assert.equal(detectPitch(new Float32Array(4096), 48000), null);
  assert.equal(detectPitch(tone(110, 48000, [], 0.2), 48000), null);
});

test('automatic mode recognises detuned strings, follows a change and ignores a glitch', () => {
  for (const instrument of Object.values(INSTRUMENTS)) {
    for (const string of instrument.strings) {
      for (const cents of [-60, 0, 60]) {
        const reading = play(new TunerEngine(instrument.strings), detuned(string, cents));
        assert.equal(reading.string.midi, string.midi);
        assert.ok(Math.abs(reading.cents - cents) < 0.01);
      }
    }
  }
  const [e, a] = INSTRUMENTS.guitar6.strings;
  const engine = new TunerEngine(INSTRUMENTS.guitar6.strings);
  play(engine, e.frequency);
  assert.equal(play(engine, e.frequency * 2, 2).string, e);
  assert.equal(play(engine, a.frequency).string, a);
});

test('manual mode compares with the selected string and the reading fades after silence', () => {
  const [e, a] = INSTRUMENTS.guitar6.strings;
  const engine = new TunerEngine(INSTRUMENTS.guitar6.strings, e);
  const reading = play(engine, a.frequency);
  assert.equal(reading.string, e);
  assert.ok(Math.abs(reading.cents - 500) < 0.01);
  assert.equal(play(engine, null, 20), reading);
  assert.equal(play(engine, null, 100), null);
});

test('all languages have the same texts and placeholders', () => {
  const shape = (texts) => Object.entries(texts)
    .map(([key, text]) => key + (text.match(/\{\d\}/g) ?? []).sort().join(''));
  for (const [code, texts] of Object.entries(TRANSLATIONS)) {
    assert.deepEqual(shape(texts), shape(TRANSLATIONS.en), code);
    assert.ok(Object.values(texts).every(Boolean), code);
  }
});

test('language follows the preferences and falls back to English', () => {
  assert.equal(pickLanguage(['', 'pt-BR', 'en']), 'pt');
  assert.equal(pickLanguage(['de-DE', 'cs']), 'cs');
  assert.equal(pickLanguage(['in-ID']), 'id');
  assert.equal(pickLanguage(['ja']), 'en');
});
