import { FRAME_INTERVAL_MS, IN_TUNE_CENTS, INSTRUMENTS, TunerEngine, detectPitch } from './tuner.js';

const $ = (id) => document.getElementById(id);
const STORAGE_KEY = 'instrument';

let instrument = INSTRUMENTS[loadInstrument()];
let selected = null; // manually chosen string; null = automatic mode
let reading = null;
let engine = new TunerEngine(instrument.strings);

// ---------------------------------------------------------------- controls

function configure(newInstrument, newSelected) {
  const rebuild = newInstrument !== instrument;
  instrument = newInstrument;
  selected = newSelected;
  reading = null;
  engine = new TunerEngine(instrument.strings, selected);
  if (rebuild) buildStrings();
  render();
}

for (const [key, item] of Object.entries(INSTRUMENTS)) {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = item.label;
  button.dataset.key = key;
  button.addEventListener('click', () => {
    if (item === instrument) return;
    saveInstrument(key);
    configure(item, selected && item.strings[0]);
  });
  $('instruments').append(button);
}

$('auto').addEventListener('change', (event) => {
  configure(instrument, event.target.checked ? null : reading?.string ?? instrument.strings[0]);
});

/** One column per string; the second strings of 12-string pairs form a lower row. */
function buildStrings() {
  const columns = instrument.strings.filter((string) => !string.secondary).length;
  $('strings').style.gridTemplateColumns = `repeat(${columns}, 1fr)`;
  $('strings').replaceChildren(...instrument.strings.map((string) => {
    const button = document.createElement('button');
    button.type = 'button';
    button.innerHTML = `${noteHtml(string)}<small>${string.number}.</small>`;
    const pair = string.secondary ? ', druhá z dvojice' : '';
    button.setAttribute('aria-label', `Struna ${string.number}${pair}, tón ${string.note}${string.octave}`);
    button.addEventListener('click', () => configure(instrument, string));
    return button;
  }));
}

// Storage can be blocked by the browser; the choice is then simply not remembered.
function loadInstrument() {
  try {
    const key = localStorage.getItem(STORAGE_KEY);
    if (Object.hasOwn(INSTRUMENTS, key)) return key;
  } catch { /* use the default */ }
  return 'guitar6';
}

function saveInstrument(key) {
  try {
    localStorage.setItem(STORAGE_KEY, key);
  } catch { /* not remembered */ }
}

// ---------------------------------------------------------------- display

const RANGE_CENTS = 50; // a needle further away rests at the end of the dial
const HALF_SWEEP_DEGREES = 60;
const CENTER = { x: 175, y: 186 };
const RADIUS = 172;

const angleOf = (cents) => (cents / RANGE_CENTS) * HALF_SWEEP_DEGREES;

function pointAt(cents, radius) {
  const radians = (angleOf(cents) * Math.PI) / 180;
  return { x: CENTER.x + Math.sin(radians) * radius, y: CENTER.y - Math.cos(radians) * radius };
}

function arc(from, to) {
  const [a, b] = [pointAt(from, RADIUS), pointAt(to, RADIUS)];
  return `M${a.x},${a.y} A${RADIUS},${RADIUS} 0 0 1 ${b.x},${b.y}`;
}

function buildGauge() {
  $('track').setAttribute('d', arc(-RANGE_CENTS, RANGE_CENTS));
  $('target').setAttribute('d', arc(-IN_TUNE_CENTS, IN_TUNE_CENTS));
  let ticks = '';
  for (let cents = -50; cents <= 50; cents += 10) {
    const major = cents % 50 === 0;
    const a = pointAt(cents, RADIUS - 12);
    const b = pointAt(cents, RADIUS - (major ? 28 : 20));
    ticks += `<line x1="${a.x}" y1="${a.y}" x2="${b.x}" y2="${b.y}" stroke-width="${major ? 3 : 1.5}"/>`;
    if (major) {
      const label = pointAt(cents, RADIUS - 42);
      ticks += `<text x="${label.x}" y="${label.y}">${signed(cents)}</text>`;
    }
  }
  $('ticks').innerHTML = ticks;
}

const noteHtml = (string) => `${string.note}<sub>${string.octave}</sub>`;
const signed = (value) => (value > 0 ? `+${value}` : value < 0 ? `−${-value}` : '0');
const hertz = (value) =>
  `${value.toLocaleString('cs', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} Hz`;

function describe(cents) {
  if (Math.abs(cents) <= IN_TUNE_CENTS) return ['Naladěno', 'var(--in-tune)'];
  const color = Math.abs(cents) <= 20 ? 'var(--close)' : 'var(--off)';
  return [cents < 0 ? 'Nízko – utáhni strunu' : 'Vysoko – povol strunu', color];
}

function setText(element, text) {
  // Unchanged text is left alone so that screen readers do not repeat it on every frame.
  if (element.textContent !== text) element.textContent = text;
}

function render() {
  $('reading').hidden = !audio;
  for (const button of $('instruments').children) {
    button.setAttribute('aria-pressed', INSTRUMENTS[button.dataset.key] === instrument);
  }
  $('auto').checked = selected === null;
  setText($('auto-hint'), selected ? 'Ladíš vybranou strunu' : 'Strunu poznám podle zvuku');

  [...$('strings').children].forEach((button, i) => {
    const string = instrument.strings[i];
    // Unison strings cannot be told apart by sound, so both light up in automatic mode.
    button.setAttribute('aria-pressed', selected ? string === selected : string.midi === reading?.string.midi);
  });

  const string = reading?.string ?? selected;
  $('note').innerHTML = string ? noteHtml(string) : '–';

  const [status, color] = reading
    ? describe(reading.cents)
    : ['Zahraj na strunu', 'var(--muted)'];
  setText($('status'), status);
  document.documentElement.style.setProperty('--state', color);

  setText($('cents'), reading ? `${signed(Math.round(reading.cents))} centů` : '');
  setText($('frequency'), reading
    ? `${hertz(reading.frequency)} → ${hertz(string.frequency)}`
    : string ? `Cíl ${hertz(string.frequency)}` : '');

  const position = Math.max(-RANGE_CENTS, Math.min(RANGE_CENTS, reading?.cents ?? 0));
  $('needle').style.transform = `rotate(${angleOf(position)}deg)`;
  $('deviation').setAttribute('d',
    position < -IN_TUNE_CENTS ? arc(position, -IN_TUNE_CENTS)
      : position > IN_TUNE_CENTS ? arc(IN_TUNE_CENTS, position) : '');
}

// ---------------------------------------------------------------- microphone

let audio = null; // { context, stream, timer, wakeLock } while listening
let starting = false;
let resumeOnReturn = false;

async function start() {
  if (audio || starting) return;
  starting = true;
  $('start-button').disabled = true;
  let stream;
  let context;
  try {
    if (!navigator.mediaDevices) throw new DOMException('Insecure context', 'NotSupportedError');
    // Created before the first await so that it still counts as started by the tap.
    context = new AudioContext();
    stream = await navigator.mediaDevices.getUserMedia({
      // Voice processing distorts decaying strings.
      audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false },
    });
    await context.resume();

    const analyser = context.createAnalyser();
    analyser.fftSize = context.sampleRate > 50000 ? 8192 : 4096;
    context.createMediaStreamSource(stream).connect(analyser);
    const frame = new Float32Array(analyser.fftSize);

    const timer = setInterval(() => {
      analyser.getFloatTimeDomainData(frame);
      reading = engine.process(detectPitch(frame, context.sampleRate));
      render();
    }, FRAME_INTERVAL_MS);

    audio = { context, stream, timer, wakeLock: null };
    stream.getAudioTracks()[0].addEventListener('ended', () => {
      stop();
      showStart('Mikrofon se odpojil.');
    });
    $('start').hidden = true;
    keepScreenOn(audio);
  } catch (error) {
    stream?.getTracks().forEach((track) => track.stop());
    context?.close();
    showStart(errorMessage(error));
  } finally {
    starting = false;
    $('start-button').disabled = false;
  }
  if (document.hidden) pause();
  render();
}

function stop() {
  if (!audio) return;
  clearInterval(audio.timer);
  audio.stream.getTracks().forEach((track) => track.stop());
  audio.context.close();
  audio.wakeLock?.release();
  audio = null;
  configure(instrument, selected);
}

/** Releases the microphone while the page is in the background. */
function pause() {
  if (!audio) return;
  resumeOnReturn = true;
  stop();
}

document.addEventListener('visibilitychange', () => {
  if (document.hidden) {
    pause();
  } else if (resumeOnReturn) {
    resumeOnReturn = false;
    start();
  }
});

async function keepScreenOn(session) {
  try {
    const lock = await navigator.wakeLock.request('screen');
    if (audio === session) session.wakeLock = lock;
    else lock.release();
  } catch { /* unsupported or refused, e.g. in battery saver; tuning works without it */ }
}

function showStart(message) {
  $('message').textContent = message;
  $('start-button').textContent = 'Zkusit znovu';
  $('start').hidden = false;
}

function errorMessage(error) {
  switch (error.name) {
    case 'NotAllowedError':
      return 'Přístup k mikrofonu je zakázaný. Povol ho v nastavení stránky (ikona vlevo od adresy). '
        + 'Na firemním telefonu ho může blokovat správce.';
    case 'NotFoundError':
      return 'Nenašel jsem žádný mikrofon.';
    case 'NotSupportedError':
      return 'Prohlížeč tu mikrofon neumožňuje. Otevři stránku přes https v aktuálním prohlížeči.';
    default:
      return 'Mikrofon se nepodařilo spustit. Možná ho používá jiná aplikace.';
  }
}

$('start-button').addEventListener('click', start);
buildGauge();
buildStrings();
render();
