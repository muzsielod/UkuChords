# Ukulele Chords (Android)

Learn every ukulele chord, easiest first. The app listens through the microphone, and the neck diagram
turns **green** on strings that sound right and **red** on strings that don't.

* ~260 chords (major, minor, 6, 7, maj7, m7, dim, aug, sus, add9, 9, 11, 13 ...), each with its easiest practical fingering
* Sorted by difficulty (fingers, barres, stretch, position); chords of similar difficulty come in random order,
  and neighbours never share a root (C -> Am -> F, not C -> C7 -> Cmaj7)
* Mark chords as learned (remembered), skip with Next, jump anywhere via the Chords list; Settings can filter the list to unlearned chords only
* Tuning chosen on first start and remembered: standard GCEA, low G, baritone, D tuning, or custom. All chord shapes are recomputed for the tuning
* **Progressions tab**: 400+ practice progressions of 5-6 chords (every key, major and minor) to train chord changes.
  Easiest first (chord difficulty + how far the fingers must travel between chords), shuffled inside blocks of similar
  difficulty. Play the highlighted chord: its tile turns green (and the next chord is highlighted) when it sounds right,
  red when it doesn't. Tap a tile to jump to it; Restart, Skip chord and Next are below. Finished progressions are
  remembered, and Settings can limit progressions to chords you marked as learned

* **Picking tab**: graded open-string fingerpicking drills (string order and timing), from simple four-note walks to longer rolls. Progress is saved per tuning.
* **Strumming tab**: graded down/up rhythm patterns, from steady quarter-note downs to syncopated grooves. The microphone checks stroke attacks and timing; D/U direction is visual guidance because a mono phone microphone cannot reliably identify physical stroke direction. Progress is saved per tuning.
* Screen stays on while the app is open; portrait and landscape layouts

## Build without a PC
1. Create a GitHub repository and upload everything from this folder (keep the folder structure,
   including `.github/workflows/build.yml` and `app/debug.keystore`).
2. Open the **Actions** tab -> **Build APK** -> run it (it also runs on every push).
3. Download the `Ukulele-Chords-APK` artifact (a zip containing `app-debug.apk`) and install it.

The APK is always signed with the same committed debug key, so new builds install over old ones. Keep the existing app installed and install the new APK over it; do not uninstall first. The application ID stays `com.ukulele.chords`, the shared-preferences file stays `ukulele`, and the signing key is unchanged, so learned chords, progression progress, tuning, pattern progress, and settings are retained during normal APK updates. Each update must use a higher `versionCode` than the APK already installed.

## Tuning the detection
All detection constants are at the top of `ChordAnalyzer.kt`:
`TP` (how loud a note must be compared with the strongest one; lower = more forgiving),
`TF` / `TF2` (how strong a wrong note must be before a string is called wrong).
