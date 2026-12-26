# Ukulele Chords

An Android practice app for learning ukulele chords, chord changes, fingerpicking, and strumming. It listens to the instrument through the phone microphone and gives live visual and text feedback. Audio is analyzed on-device.

## Features

### Chords

- Builds a library of practical chord shapes across major, minor, seventh, suspended, diminished, augmented, and extended chord qualities.
- Ranks shapes from easier to harder using fingering effort, barre use, fret span, and neck position. Similar-difficulty chords are shuffled to keep practice varied.
- Shows a fretboard diagram and listens for the notes on each string. Correct notes are marked green; incorrect or missing notes are marked red.
- Mark chords as learned, move between exercises, or jump to any chord from the list. Settings can filter the list to unlearned chords and reshuffle the order.

### Progressions

- Provides hundreds of five- and six-chord progressions in major and minor keys.
- Orders progressions by chord difficulty and the amount of movement between successive chord shapes, then shuffles within similar-difficulty groups.
- Highlights the current chord. Play it correctly to advance; tap a chord tile to jump to it, or restart/skip a chord.
- Marked-complete progressions are remembered. An optional setting limits exercises to progressions made entirely from chords marked learned.

### Fingerpicking

- Sixteen exercises use familiar P-I-M-A fingerstyle ideas: forward/reverse rolls, P-I-M-I and P-M-I-M returns, alternating-thumb bass, arpeggio waves, and a 3/4 waltz roll.
- P = thumb on string 4, I = index on string 3, M = middle on string 2, and A = ring finger on string 1. The guide shows both the finger cue and the selected tuning’s note name for each string.
- Exercises are ordered by level and by increasing note/rhythm complexity within each level, from one-note-per-beat rolls to eighth-note patterns.
- Tap **Rhythm** for a silent visual metronome: each beat and subdivision lights up at the exercise tempo, including rests. Use **Back**, **Try again**, and **Next pattern** to navigate the exercises.
- The microphone checks that individual open strings are picked in the expected order and at the displayed tempo. A correctly completed pattern is marked complete. These drills use open strings rather than evaluating a fretted chord shape.

### Strumming

- Fifteen exercises cover quarter-note and eighth-note strokes, down-up pairs, 3/4 waltz patterns, the common D-DU-UDU island/Calypso groove, and syncopated upstroke variations.
- D and U indicate the taught downstroke/upstroke; dots indicate rests. Each exercise shows its meter, beat count, and subdivision cues. The microphone checks attack count and timing against the displayed rhythm and marks a correctly performed pattern complete.
- Tap **Rhythm** to animate the beat guide at the pattern tempo; play only on lit D/U cells and let the rests pass.
- A phone’s mono microphone cannot reliably identify physical stroke direction, so the app does not claim to verify whether a stroke was physically down or up.

### Tuner

- Displays the nearest musical note, measured frequency, and cents offset while a single ukulele string rings, with a large visual needle showing flat, sharp, and in-tune positions.
- Uses normalized autocorrelation peak selection, selected-open-string harmonic anchoring, and short-term note/cents smoothing to reduce unstable readings and common octave errors.
- Works with the selected tuning, including the low-G and baritone ranges. Pitch analysis runs locally from the microphone.

### Chord recognizer

- Listens for a four-string strum and estimates the chord name from the detected harmonic spectrum.
- Holds the leading chord candidate until a different candidate is stable across several analysis frames, reducing rapid flicker.
- Shows the matching chord fingering diagram using the same ukulele fretboard layout as the Chords learner. Room noise, muted strings, strong overtones, and overlapping notes can still affect recognition.

### Play — chord runner

- A timed practice game sends individual-note or chord targets toward a clearly marked finish line. The screen tells you exactly what to play; for chord rounds, it also shows the chord fingering diagram. Pluck the displayed note or form and strum the target chord before it reaches the finish.
- Correct targets earn points; streaks, best streak, accuracy, and missed targets are tracked during the run. The lane explains that the moving target must be played before it reaches FINISH.
- Choose a subset of chords from the app's chord library, or practise the full library. Use a fixed selected order or a shuffled sequence.
- Five difficulty levels change the starting time window and how quickly targets accelerate.

### Tuning and practice settings

- Choose standard high-G GCEA, low-G GCEA, baritone DGBE, D tuning ADF#B, or enter a custom four-string tuning. Chords and note detection use the selected tuning.
- Tuning, learned chords, completed progressions and patterns, and settings are remembered on the device. Practice completion is tracked separately for each tuning.
- All seven tabs share one horizontal, side-scrollable row, keeping navigation compact on narrow screens. The selected tab is brought into view automatically.
- The screen stays on while the app is open. Portrait and landscape layouts are supported.
- Microphone permission is needed for audio feedback. Use a tuned instrument, a quiet room, and place the phone near the ukulele for best results.
- The Settings menu includes tuning, practice tips, progress reset, chord/progression ordering options, and the relevant learned-item filters.

## Build and install

### Build APK with GitHub Actions

1. Push this repository to GitHub with its folder structure intact, including `.github/workflows/build.yml` and `app/debug.keystore`.
2. Open **Actions** → **Build APK** → **Run workflow**. The workflow also runs on pushes.
3. Download the `Ukulele-Chords-APK` artifact and install `app-debug.apk` on an Android device.

### Build locally

Install JDK 17, Android SDK platform/build tools 34, and Gradle 8.7, then run:

```sh
gradle testDebugUnitTest assembleDebug
```

The APK is signed with the repository’s fixed debug key so subsequent builds can update the installed app without uninstalling it. Keep the application ID (`com.ukulele.chords`), preferences name (`ukulele`), and signing key unchanged to retain local practice progress. Increase `versionCode` in `app/build.gradle.kts` for each installed update.

## Audio detection tuning

Chord recognition thresholds are defined near the top of `app/src/main/java/com/ukulele/chords/ChordAnalyzer.kt`:

- `TP`: minimum expected-note level relative to the strongest detected note; lowering it is more forgiving.
- `TF` / `TF2`: thresholds for identifying a wrong note on a string.

Pattern timing and open-string recognition are implemented in `PatternAudioTracker.kt`.


## Disclaimer

**Development status and validation.** Ukulele Chords is an evolving practice app. Chord generation, fingering-difficulty estimates, progression ordering, pitch detection, fingerpicking and strumming recognition, timing checks, and live feedback depend on the Android device, microphone, audio processing, background noise, room acoustics, instrument condition, playing technique, and tempo. Results may be incomplete, delayed, or inaccurate. Successful builds and automated tests do not validate every device, instrument, tuning, or playing style.

**Practice and instrument safety.** Use the app as a practice aid, not as a definitive assessment of musical performance or a substitute for careful listening and qualified instruction. Check tuning and instrument information independently when needed. Do not force strings or tune an instrument beyond its safe range.

**No warranty or liability.** This software is provided “AS IS”, without warranties or guarantees of any kind. To the fullest extent permitted by applicable law, the author and contributors disclaim responsibility and liability for loss or damage arising from its installation, use, inaccurate detection, failure, or inability to operate, including damage to phones, microphones, instruments, strings, audio equipment, data, or other products. Nothing in this notice excludes liability that cannot lawfully be excluded.

**Reuse and licensing.** Original project-authored source code and materials are licensed under **GNU GPL-2.0-or-later**; see `LICENSE`. Third-party dependencies and files carrying their own license or attribution notices remain under their respective terms. Preserve all required copyright and attribution notices.

## License

Original project-authored source code and materials are licensed under **GNU GPL-2.0-or-later**; see `LICENSE`. Third-party dependencies and files carrying their own license or attribution notices remain under their respective terms.
