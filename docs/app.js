import { TRANSLATIONS, isRightToLeft, pickLanguage } from './i18n.js';
import { FRAME_INTERVAL_MS, IN_TUNE_CENTS, INSTRUMENTS, TunerEngine, detectPitch } from './tuner.js';

const $ = (id) => document.getElementById(id);
const savedInstrument = load('instrument');
const savedLanguage = load('language');

let language = pickLanguage([savedLanguage ?? '', ...navigator.languages]);
let instrument = INSTRUMENTS[savedInstrument] ?? INSTRUMENTS.guitar6;
let selected = null; // manually chosen string; null = automatic mode
let reading = null;
let engine = new TunerEngine(instrument.strings);

// ---------------------------------------------------------------- language

/** Translated text with {0}, {1}... replaced by the arguments. */
const t = (key, ...args) => TRANSLATIONS[language][key].replace(/\{(\d)\}/g, (_, i) => args[i]);

/** Keeps signs, numbers and units in order inside right-to-left text. */
const leftToRight = (text) => `\u2066${text}\u2069`;

$('language').append(...Object.entries(TRANSLATIONS).map(([code, { name }]) => new Option(name, code)));
$('language').addEventListener('change', (event) => {
  language = event.target.value;
  save('language', language);
  translate();
  render();
});

/** Fills in the texts that depend only on the language. */
function translate() {
  document.documentElement.lang = language;
  document.documentElement.dir = isRightToLeft(language) ? 'rtl' : 'ltr';
  document.title = t('appName');
  $('title').textContent = t('appName');
  $('language').value = language;
  $('language').setAttribute('aria-label', t('language'));
  $('instruments').setAttribute('aria-label', t('instrument'));
  $('strings').setAttribute('aria-label', t('strings'));
  $('auto-label').textContent = t('auto');
  for (const button of $('instruments').children) button.textContent = t(button.dataset.key);
  $('message').textContent = t(message);
  $('start-button').textContent = t(message === 'rationale' || message === 'tap' ? 'start' : 'retry');
  buildStrings();
}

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
  button.dataset.key = key;
  button.addEventListener('click', () => {
    if (item === instrument) return;
    save('instrument', key);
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
    button.innerHTML = `${noteHtml(string)}<small>${string.number}</small>`;
    button.setAttribute('aria-label',
      t(string.secondary ? 'stringPair' : 'string', string.number, noteName(string) + string.octave));
    button.addEventListener('click', () => configure(instrument, string));
    return button;
  }));
}

// Storage can be blocked by the browser; choices are then simply not remembered.
function load(key) {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function save(key, value) {
  try {
    localStorage.setItem(key, value);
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

// B is called H in some countries.
const noteName = (string) => (string.note === 'B' ? t('noteB') : string.note);
const noteHtml = (string) => `${noteName(string)}<sub>${string.octave}</sub>`;
const signed = (value) => (value > 0 ? `+${value}` : value < 0 ? `−${-value}` : '0');
// Western digits everywhere, as in the note octaves and string numbers.
const hertz = (value) => leftToRight(`${value.toLocaleString(`${language}-u-nu-latn`, {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
})} Hz`);

function describe(cents) {
  if (Math.abs(cents) <= IN_TUNE_CENTS) return [t('inTune'), 'var(--in-tune)'];
  const color = Math.abs(cents) <= 20 ? 'var(--close)' : 'var(--off)';
  return [t(cents < 0 ? 'tighten' : 'loosen'), color];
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
  setText($('auto-hint'), t(selected ? 'autoOff' : 'autoOn'));

  [...$('strings').children].forEach((button, i) => {
    const string = instrument.strings[i];
    // Unison strings cannot be told apart by sound, so both light up in automatic mode.
    button.setAttribute('aria-pressed', selected ? string === selected : string.midi === reading?.string.midi);
  });

  const string = reading?.string ?? selected;
  $('note').innerHTML = string ? noteHtml(string) : '–';

  const [status, color] = reading
    ? describe(reading.cents)
    : [t('play'), 'var(--muted)'];
  setText($('status'), status);
  document.documentElement.style.setProperty('--state', color);

  setText($('cents'), reading ? t('cents', leftToRight(signed(Math.round(reading.cents)))) : '');
  setText($('frequency'), reading
    ? leftToRight(`${hertz(reading.frequency)} → ${hertz(string.frequency)}`)
    : string ? t('target', hertz(string.frequency)) : '');

  const position = Math.max(-RANGE_CENTS, Math.min(RANGE_CENTS, reading?.cents ?? 0));
  $('needle').style.transform = `rotate(${angleOf(position)}deg)`;
  $('deviation').setAttribute('d',
    position < -IN_TUNE_CENTS ? arc(position, -IN_TUNE_CENTS)
      : position > IN_TUNE_CENTS ? arc(IN_TUNE_CENTS, position) : '');
}

// ---------------------------------------------------------------- microphone

let audio = null; // { context, stream, timer, wakeLock } while listening
let starting = false;
let message = 'rationale'; // translation key of the text shown while not listening
let resumeOnReturn = false;

async function start() {
  if (audio || starting) return;
  starting = true;
  $('start-button').disabled = true;
  let stream;
  let context;
  try {
    if (!navigator.mediaDevices) throw new DOMException('Insecure context', 'NotSupportedError');
    stream = await navigator.mediaDevices.getUserMedia({
      // Voice processing distorts decaying strings.
      audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false },
    });
    // With the microphone running, browsers usually let sound processing start without a tap.
    context = new AudioContext();
    if (!(await isRunning(context))) {
      showStart('tap');
      $('start-button').disabled = false;
      await Promise.race([context.resume(), nextTap().then(() => context.resume())]);
    }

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
      showStart('disconnected');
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

/** Whether the context runs, giving it a moment to start by itself. */
async function isRunning(context) {
  await Promise.race([context.resume(), new Promise((resolve) => setTimeout(resolve, 500))]);
  return context.state === 'running';
}

const nextTap = () =>
  new Promise((resolve) => document.addEventListener('click', resolve, { once: true, capture: true }));

function showStart(key) {
  message = key;
  $('start').hidden = false;
  translate();
}

/** Translation key of the explanation for a failed start. */
function errorMessage(error) {
  switch (error.name) {
    case 'NotAllowedError': return 'notAllowed';
    case 'NotFoundError': return 'notFound';
    case 'NotSupportedError': return 'notSupported';
    default: return 'micError';
  }
}

$('start-button').addEventListener('click', start);
buildGauge();
translate();
render();

// Start listening right away; a page opened in the background waits until it is shown.
if (document.hidden) resumeOnReturn = true;
else start();
