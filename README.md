# GuitarTuner

Ladička pro Android (8.0+) – 6strunná kytara, 12strunná kytara a ukulele.

- **Automatický režim** pozná podle zvuku, kterou strunu ladíš.
- **Ruční režim** – klepni na strunu a ladička měří jen vůči ní. Hodí se, když je struna hodně rozladěná.
- **Ručička** ukazuje odchylku od správného tónu v centech (100 centů = půltón). Do ±5 centů je naladěno.

Používá se standardní ladění (A4 = 440 Hz) a české názvy tónů (H místo B):

| Nástroj | Struny |
| --- | --- |
| Kytara, 6 strun | E2 A2 D3 G3 H3 E4 |
| Kytara, 12 strun | E2/E3 A2/A3 D3/D4 G3/G4 H3/H3 E4/E4 |
| Ukulele | G4 C4 E4 A4 |

Zvuk se zpracovává jen v telefonu, aplikace nemá přístup k internetu.

## Webová verze

Složka `docs/` obsahuje stejnou ladičku jako statickou stránku bez sestavování, pro telefony, kam nejde instalovat APK.
Mikrofon funguje jen přes `https` nebo na `localhost`:

```
python3 -m http.server -d docs     # http://localhost:8000
node --test web-test/tuner.test.mjs
```

Zveřejnění: Settings → Pages → Deploy from a branch → větev a složka `/docs`.

Logika v `docs/tuner.js` odpovídá Kotlin třídám níže; změny ladění dělej na obou místech.

## Sestavení

Otevři projekt v Android Studiu, nebo spusť (JDK 17+, Android SDK 36):

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

## Kód

- `PitchDetector` – výška tónu z mikrofonu (algoritmus YIN)
- `TunerEngine` – vyhlazení a rozpoznání struny
- `Instrument` – nástroje a jejich ladění
- `ui/` – obrazovka v Jetpack Compose
