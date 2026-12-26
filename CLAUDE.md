# Hex chords for Android

> **Status:** the user chose a WebView wrapper first, for sideloading only, with application ID `io.github.fuzzhawk.hexchords` and app name "Hex chords". That is what `app/` holds now; see `README.md`. The native app below has not been started.

Build a native Android app from the working web app in `reference/index.html`. The web app is the behaviour spec: where this document and the code disagree, the code wins, and tell the user.

## 1. What the app does

Hex chords is a chord progression builder on a hexagonal map.

There are two maps, switched by a Key / Discord control:

- **Key map** (the default): a wheel of the 12 keys, with seven clusters of hexes around it, one per scale degree. Each cluster holds the home chord plus ways to colour or replace it. Tensions (9, 11, 13, sus and their alterations) sit on the hex corners. Inspired by the layout of a tool called ChordSpace; don't copy its name, artwork or colours.
- **Discord map**: any chord in the centre with three rings of 36 more. Every chord in an outer ring is at least as discordant, measured from the centre, as every chord in the ring inside it.

In both:

- **Tap** a hex to hear it. On the key map, tap a corner to add that tension. **Press and hold** to open a menu: add it to the progression, replace the selected chord, or open a new map with that chord at the centre.
- The progression plays through one of 17 synths (eight general, nine for film), as block chords, strums or arpeggios, with a bass line and a 16-step, two-bar drum machine. A per-voice mixer sets the velocity, octave and mute of each chord part, and eight pads trigger chords live.
- Songs save to a library. Everything exports to a standard MIDI file.

Phone-first, portrait, dark earth-tone theme. It must work fully offline, with no account, ads, analytics or network permission.

## 2. Files in this folder

| File | Use |
|---|---|
| `reference/index.html` | The complete web app: one file, no build step, plain JavaScript. Open it in a browser to try it. |
| `reference/data.json` | Every table: chords, synth presets, kits, drum patterns, rhythms, arp settings, example songs, film scenes, ranges, defaults. Ship it as an app asset. **Do not retype it.** |
| `reference/fixtures.json` | Golden outputs from the web app: 21 discord maps, 24 key maps, chord names with tensions, 120 discord scores, random numbers, and 16 songs with voicings, events and MIDI bytes. Use as unit test resources. |
| `reference/default-song.mid` | The default song exported, for listening checks. |
| `reference/screenshots/` | Every screen at 412 dp wide. They use a fallback font; the design font is Rubik. |

Main functions in `index.html`: `discord`, `buildKey`, `buildMap`, `tweak`, `qual`, `role`, `mixed`, `voice`, `invert`, `arpSeq`, `events`, `note`, `voiceOf`, `synthWorklet`, `loadScene`, `drum`, `fire`, `tick`, `midi`, `clean`, `store`.

## 3. How to work

1. Read this file and `index.html` in full before writing code.
2. Before scaffolding, ask the user for the **application ID** (it can't change after a Play release), the app name, and whether this is for sideloading or the Play Store. Use `com.example.hexchords` until they answer.
3. Look up the current stable versions of Android Gradle Plugin, Kotlin, Compose BOM, NDK, Oboe and Room. Don't take versions from memory.
4. Work in the milestones in section 14. At the end of each, build, run the tests and stop for the user to try it on a real phone.
5. Ask before changing musical behaviour, adding a permission or adding a dependency that isn't listed here.
6. Commit at each milestone. Never commit a signing key.

## 4. Architecture

Kotlin, Jetpack Compose, one activity, with a small C++ audio engine on Oboe.

```
app/              Compose UI, ViewModels, playback service, file export
core-music/       Pure Kotlin, no Android imports: theory, map, voicing, events, MIDI, song model
core-data/        Room library, autosaved draft, backup files
audio-engine/     Kotlin facade, JNI, C++ (Oboe) synth, drums, effects, sequencer
```

Dependencies: Compose, Lifecycle, Coroutines, kotlinx.serialization, Room, Oboe, JUnit. Media3 or the platform `MediaSession` for the playback notification. Avoid a dependency injection framework; constructor injection is enough at this size.

- `core-music` is a plain JVM module, so its tests run without a device.
- **One event list drives playback and MIDI export.** `events(song)` produces it and both consume it. Never write a second implementation for either.
- The UI state is one immutable `SongState`, changed only through functions in the ViewModel. Those functions also feed undo.
- The audio thread never allocates, locks, logs or calls into the JVM. Send new event lists and parameters through a lock-free queue or an atomic pointer swap, and free old lists on another thread.

Why not a WebView: it would get the app running faster, but Web Audio timing in a WebView is weaker, background playback is unreliable, and exports need a bridge anyway. If the user wants a quick wrapper first, load `index.html` through `WebViewAssetLoader`, enable DOM storage, bundle Rubik, and replace the `a.click()` downloads with a JavaScript bridge to the system file picker.

## 5. Data model

A saved song is exactly what `clean()` returns. `defaultSong` in `data.json` is a full example. Keep the JSON keys, so backups move between web and Android in both directions.

```kotlin
@Serializable data class Chord(val r: Int, val q: String, val t: List<Int> = emptyList())   // r: pitch class 0..11, C = 0. q: chord type id. t: tensions
@Serializable data class ProgChord(val r: Int, val q: String, val t: List<Int> = emptyList(), val beats: Int, val inv: Int, val oct: Int)
```

| Field | Values |
|---|---|
| `v` | 1 |
| `trail` | 1 to 24 chords. The last one is the current map's centre |
| `prog` | 0 to 256 chords. `beats` 1..16 (the UI offers 1, 2, 3, 4, 6, 8), `inv` -4..4, `oct` -1..2 |
| `synth` `pal` `voicing` `bass` `bassPat` `mode` `rhythm` `dir` `arpPat` `arpRate` `kit` `beat` `loops` | See `enums` in `data.json`. `beat` is `own` once the grid is edited |
| `bright` `attack` `release` `reverb` `delay` `vol` `bassVol` `strumMs` `arpOct` `gate` `human` `bpm` `swing` `pump` `drumVol` | See `numericRanges`. All are 0..100 percentages except `attack` and `release` in seconds, `strumMs` in ms, `arpOct`, `gate` (10..200%) and `bpm` |
| `drums` `follow` `plain` `split` | Booleans |
| `key` | `{r, m}`, where `m` is `major` or `minor`. Songs without one take it from the first `trail` chord |
| `mix` | One entry per `voiceRoles` id: `v` velocity 0..100, `m` muted, `o` octave -2..2 |
| `pads` | Eight chords or nulls. Missing means the key's seven home chords and an empty pad |
| `low` | Lowest root note, MIDI 42..53. Default 48 |
| `grid` | Row id to 32 integers: 0 off, 1 hit, 2 soft, 3 roll |
| `mute` | Row id to `true`. Unmuted rows are absent |

Leave `t` out of the JSON when it is empty. Songs saved before tensions, keys and the mixer existed must still load and play the same notes.

Port `clean()` as the only way in from the database, a backup or the draft. It drops unknown chords, clamps numbers, and falls back to defaults. A bad file must never crash the app.

Screen state (selected chord, which map is showing, open tab, bar shown, brush, current song id) is not part of a song.

## 6. Harmony

### Chords
Pitch classes of a chord are `(r + interval) mod 12` over `chords[].intervals` plus its tensions, sorted. "Minor-ish" means the intervals include 3.

### Tensions
`tensions` in `data.json` lists what each chord type can take, as semitones above the root. A chord holds at most one ninth (13, 14, 15), one eleventh (17, 18) and one thirteenth (20, 21); adding a second replaces the first. `sus` is not stored: it switches the type between `7` and `7sus4`, dropping tensions the new type can't take. See `tweak`. Naming is in `qual`: Dm7 with 9 and 11 is Dm11, G7 with a flat 9 is G7(♭9). `names` in the fixtures covers it.

### Spelling
Names follow a reference chord: the key's tonic seventh on the key map, the **centre chord** on the discord map. Take `k = (ref.r + (3 if minor-ish else 0)) mod 12`. Use the sharp table if `k` is in `sharpKeys`, the flat table if in `flatKeys`, otherwise the mixed table. MIDI markers always use the mixed table with ASCII `#` and `b`.

### Discord score
`discord(a, b)` says how far chord `b` is from home chord `a`, clamped to 0..1:

```
cross  = mean of IC[intervalClass(x, y)] over every x in b, y in a
out    = share of b's notes outside a's scale
shared = notes of b found in a / min(size of a, size of b)
inner  = mean of IC over all pairs inside b
fifths = circle-of-fifths distance (0..6) between the two relative-major roots
bite   = chordBite[b.q], or 0

s = bite + 1.05*cross + 0.42*out + 0.5*inner + 0.2*fifths/6 - 0.14*shared
discord = clamp((s - 0.02) / 1.05, 0, 1)
```

`IC` is `intervalHarshness` (index 0..6). The home scale is chosen from `a`'s intervals: has 3 and 6, use Locrian; has 3, use natural minor; has 10, use Mixolydian; otherwise major. The score is not symmetric.

### Building the key map
`buildKey(key)` uses `keyMap` in `data.json`. Each degree lists chords as semitones from the degree's root and a type, home chord first. Clusters have fixed centres. In each, sort the slots by distance from the wheel, give the nearest to the home chord, and give the rest out in order of discord from the tonic. So distance from the wheel still means discord. Every hex shows its type's first three tensions on its corners, except tritone substitutes (6 semitones, type `7`), which show 9, ♯11 and 13.

### Building the discord map
`buildMap(centre, palette)`; follow the code closely, since order and tie-breaks matter:

1. Make every root and type in the palette, in palette order then root order 0..11, and score each.
2. Sort by discord, then plainness (stable sort). Remove chords whose pitch-class set matches the centre or an earlier chord, so C6 and Am7 never both appear.
3. Cut the sorted list into three bands at `max(9, round(0.13n))` and `max(24, round(0.46n))`. Rings hold 6, 12 and 18.
4. In each band, repeatedly take the candidate with the lowest `discord*w + 0.09*rootsUsed + 0.05*typesUsed + 0.05*plainness`, where `w` is 0.6 for the first two rings and 0.15 for the outer. Counts carry on from ring to ring. The first lowest wins.
5. Direction shows root: each chord wants the angle of its circle-of-fifths position from the centre's root, clockwise from the top. Sort by wanted angle then discord, and try every rotation of the ring's slots, keeping the one with the least total squared angular error.

Kotlin's `sortedWith` is stable, as JavaScript's sort is. JavaScript's `Math.round` rounds halves up; don't use banker's rounding (`kotlin.math.round`), use `floor(x + 0.5)`.

### Voicing
`voice(chord, previous, style)` returns MIDI notes. The root is the chord's pitch class placed between `low` and `low + 11`; the base is that root plus each interval. The numbers below are for the default `low` of 48, and move with it.

- `root`: the base as is.
- `open`: the second note raised an octave, then sorted.
- `smooth`: every inversion of the base shifted by -12, 0 and +12, with a mean between 53 and 69. Pick the lowest cost. With a previous chord: `near(new, prev) + near(prev, new) + 0.12*|mean - 61|`, where `near` is the mean distance to the closest note. Without one: `0.5*inversion + 0.5*|mean - 61|`.

The user's `inv` and `oct`, then the mixer, are applied afterwards and do **not** affect the next chord's voice leading.

### Voice mixer
`role(chord, note)` names each note's part from its interval: below 2 root, below 6 third or fourth, below 9 fifth, below 12 seventh or sixth, then the lowest tension is Tension 1 and the rest are Tension 2. `mixed()` drops muted parts, shifts octaves, removes duplicates and sorts. Velocity is scaled per part. Bass has its own row. If every part is muted, the chord makes no notes but keeps its time.

## 7. Events

`events(song, plain)` returns the loop length in beats and a sorted list of `{track, t, dur, note, vel}`. Times are in beats. Tracks are `c` chords, `b` bass, `d` drums. An empty progression with drums gives an 8-beat loop.

- **Swing** warps each half-beat: the midpoint moves later by `swing/100 * 0.125` beats. It applies to all tracks. 67% is triplet swing.
- **Strum offset** is added after swing, in milliseconds converted to beats, and capped so that a strum never fills more than 70% of the hit.
- **Humanise** shifts time by up to ±0.035 beats and cuts velocity by up to 45%, both scaled by the setting. Velocity stays within 0.05..1, and time is clamped to `0 .. loop - 0.001`.
- **Random numbers** come from the seeded generator `rng(7)`, created afresh on every call, so playback and export match. It uses 32-bit integer maths: Kotlin `Int` multiplication equals `Math.imul`, `>>>` is `ushr`, and the result is read as unsigned. The draw order matters: random arps draw before their notes, then each note draws time, then velocity.
- **Rhythms** are 16-step strings. `D` is down, `U` is up. Each hit lasts until the next, times `gate`. The pattern restarts with each chord.
- **Arps** step through the sequence from `arpSeq`, restarting on each chord, every fourth note accented.
- **Bass** plays the root between MIDI 28 and 39. The `kick` pattern plays on each chord start and each unmuted kick step within it.
- **Rolls** are three hits inside a 16th, getting louder.
- **Plain** mode ignores playing style, swing and humanise for chords, and holds the bass. Drums lose humanise but keep swing.

## 8. MIDI file

Standard MIDI File, format 1, 480 ticks per quarter note.

- Track 1: name, tempo, 4/4, and a marker with the chord name at each chord, repeated for each pass.
- Then chords on channel 1 with a General MIDI program, bass on channel 2 (the bass's `gmProgram`, or 38 if it has none), and drums on channel 10. Tracks with no notes are left out.
- With `split` on, chords become one track and channel per part: root 1, third 3, fifth 4, seventh 5, tensions 6 and 7.
- `loops` repeats the song 1, 2, 4 or 8 times.
- Before writing: cut a note short if the same pitch starts again; merge two of the same pitch on the same tick. Note-offs come before note-ons at a tick.

Match `midiHex` in the fixtures byte for byte. The web app zips its files only because its host can't save `.mid`. On Android, offer:

- **Save MIDI:** `ACTION_CREATE_DOCUMENT` with type `audio/midi`.
- **Share MIDI:** `ACTION_SEND` through a `FileProvider`, so it opens in a DAW, Drive or a file manager.
- An option to export chords, bass and drums as separate files.

File name: `hex-chords-Am9-90bpm.mid`, with `#` written as `s`. Use the song's name when it has one, with unsafe characters removed.

## 9. Audio engine

Oboe output stream, float, stereo, low latency, exclusive if available, at the device's native sample rate. Handle disconnects (headphones, Bluetooth) by reopening the stream.

### Signal path
```
chords -> chord gain --+--> duck --> master 0.8 --> limiter --> out
                       +--> reverb (convolution or FDN, 2.2 s) --> duck
                       +--> delay (dotted eighth, feedback 0.42, low-pass 2600 Hz) --> duck
bass   -> bass gain  -----> duck
drums  -> drum gain  --------------> master
```
Gains: chords `(vol/100)^1.5 * 0.95`, bass `(bassVol/100)^1.5`, drums `(drumVol/100)^1.5 * 0.8`, reverb send `reverb/100 * 1.1`, delay send `delay/100 * 0.8`. Limiter: threshold -10 dB, ratio 8:1, attack 4 ms, release 160 ms. After it, a soft ceiling: straight up to 0.7, then `0.7 + 0.3*tanh((x-0.7)/0.3)`, because the limiter lets fast peaks past full scale. Smooth every gain change over about 20 ms.

**Pump:** on each kick, when `pump` is above 0, the duck gain heads for `1 - pump/100*0.92` with a 6 ms time constant, then from 50 ms later back to 1 with a 90 ms one.

### Synth voice
All 17 synths and five basses are one voice fed by presets in `data.json`. See `voiceOf()` for the numbers and `synthWorklet()` for the voice itself, which is close to what the C++ needs. `voiceNodes()` is the same voice in browser nodes, a fallback.

- Two to five oscillators, summed into a resonant low-pass, then the amp envelope. Use band-limited saws and squares (PolyBLEP).
- Peak level `velocity * gain * 0.3`. Linear attack, exponential decay to `peak * sustain` with time constant `decay/3`, exponential release with `release/4`. A note released during its attack releases from the level it had reached.
- Filter base `cutoff * 2^((bright-50)/18) * (note/60)^1.2`, starting at `base * (1 + envAmount*2*velocity)` and falling with time constant `envDecay/2`.
- Optional FM: one sine modulator into every oscillator, its depth falling to 12%. Optional pitch vibrato.
- `attack`, `release` and `bright` come from the song for chords. Basses use their preset values. Picking a synth resets attack and release to its preset.
- Optional stereo width: oscillators alternate right and left, the outer pairs widest, with a filter for each side.
- 808 bass: pitch starts at 2.2 times the note and drops in 50 ms.

Chords can have seven notes, so allow 64 voices and steal the quietest releasing one first. Drums are synthesised in `drum()` from sines, triangles, squares and filtered noise, with four kits. The film kit also sets its own clap and bell. No samples are needed.

### Sequencer
Run it inside the audio callback, counting frames, so timing is sample-accurate. The web app's look-ahead timer (`tick`) is a browser workaround: copy its behaviour, not its method. While playing:

- Tempo changes take effect at once without a jump in musical position.
- Edits swap in a new event list and carry on from the same beat. If the loop is now shorter, wrap the position.
- Stop fades out in about 100 ms, with no clicks.
- Report the position to the UI through an atomic, corrected for output latency.

### Playing in the background
Use a foreground service of type `mediaPlayback` with a media notification (play, stop, song name). Request audio focus: stop on permanent loss, duck or pause on transient loss. Pause when headphones are unplugged (`ACTION_AUDIO_BECOMING_NOISY`).

## 10. Screens

One main screen and a library. See the screenshots.

**Main screen, from the top**
1. App name, with the song's name and "edited" when it differs from the saved copy. Songs and Save buttons.
2. The Key / Discord switch, with pickers for the key, or for the centre chord. The discord map adds the trail of maps visited: tap an entry to go back. Changing its picker starts a new trail.
3. The hex map.
4. Tabs: Sound, Voices, Strum (block, strum and arp), Drums, Pads, Export.
5. Fixed at the bottom: the chord bar (the last chord touched, its notes, tension buttons, Add), the progression strip, Play or Stop, tempo with hold-to-repeat, undo and redo. Selecting a chord opens its editor in place of the chord bar: tensions, beats, inversion, octave, move, copy, open its map, delete.

On wide screens, tablets and landscape, put the map on the left and the tabs on the right. Support edge-to-edge display and predictive back, and handle display cutouts.

**Key map**
- Hexes are double: a dark rim with the tensions, and an inner hex in the discord colour with the name. Active tensions light up, and the chord last touched gets a green outline.
- A tap within 16 map units of a hex's centre plays it; a tap near a corner label toggles that tension. Corners are small on a phone, so the chord bar and hold menu repeat every tension at full size. Tapping the same hex again keeps its tensions; another hex starts plain.
- The wheel follows the circle of fifths clockwise from C. Tap a key to change to it, or the middle to swap major and minor. Existing chords in the progression don't move.

**Voices and pads**
- Seven mixer rows: name, mute, velocity slider, octave button cycling -2..+2. Below, the root note range.
- Eight pads in two rows. Tap to play. "Set a pad" then a pad stores the chord in the bar. "Fill from the key" loads the seven home chords. Play on touch-down, with multi-touch.
- MIDI notes 36 to 43 from a connected controller play the pads (`MidiManager`, no extra permission for USB).

**Discord map**
- Pointy-top hexes; `RINGS` has the geometry. Draw on one Compose `Canvas` and do your own hit testing, using the full hex, not only the drawn shape.
- Tilt outer hexes slightly, in proportion to discord. A dot marks chords already in the progression. The chord now playing grows by 13%.
- When the centre changes, hexes pop in ring by ring, 45 ms apart. Skip it when the system has animations off.

**Press and hold: the main gesture, so get it right**
- 380 ms to open. Moving more than 12 dp first cancels, so the page still scrolls. The hex shrinks while held. Give a haptic tick when the menu opens, and play the chord if nothing is playing.
- The menu shows the chord's name, notes, Roman numeral from the centre, discord out of 100, and notes shared. It sits above the finger, or below when there is no room, and never under the finger.
- Lifting the finger leaves the menu open. Sliding onto an option and lifting chooses it.
- Tapping outside closes the menu and must not also play a hex.

**Drum grid**
- Seven rows by 16 steps, bar 1 or bar 2, with Hit, Soft and Roll brushes. Tap to toggle and drag sideways to paint, and vertical drags still scroll the page. Tapping a row's name mutes it. One drag is one undo step.
- **Film scenes** (`filmScenes`, on the Sound tab) load a progression together with its key, sound, playing style, drums and mix, reset the voice mixer, and fill the pads from the new key. One undo brings back the whole previous song.
- Loading a pattern also sets tempo, swing and kit when `follow` is on.

**Undo**
- Up to 80 steps, covering progression, trail, key, pad and grid edits. Loading a song or an example, and starting a new song, can also be undone and bring back the whole previous song. Slider moves are not undo steps.

## 11. Song library

- Room table: `id` (string), `name` (up to 80 characters), `updated` (epoch ms), `song` (JSON text).
- Save updates the open song. A song that was never saved asks for a name. Save new always makes another copy.
- Each row shows the name, a strip coloured by the discord between neighbouring chords, the first chords, tempo and date. Newest first, with search once there are seven or more.
- Rename, duplicate, delete with a second tap to confirm.
- Autosave the working draft, separately from the library, 250 ms after each change, and restore it after the app is killed.
- **Backups** match the web app: `{"app":"hex-chords","v":1,"songs":[{"name","updated","song"}]}`. Restore adds songs, skips exact duplicates (same name and content) and never overwrites. This is how songs move from the web version: Back up all there, Restore here.

## 12. Look

One dark theme, whatever the system setting. Turn off Material dynamic colour.

| Token | Hex | Use |
|---|---|---|
| `bg` | `#19140E` | Page |
| `deep` | `#0F0C08` | Bottom bar, tab track, dark text on light fills |
| `lift` | `#30271B` | Buttons, cards, empty steps |
| `beat` | `#443724` | Empty steps on beats 1 and 3 |
| `line` | `#6A5740` | Separators, muted text |
| `ink` | `#ECDFC6` | Text, selected buttons, the hold menu |
| `dim` | `#B8A587` | Secondary text |
| `go` | `#AEB97A` | Play, export, focus, playhead |
| `hot` | `#CC8244` | Save, sliders, active steps |

Hex colour runs through sand, wheat, clay, terracotta and bark (`heatStops`), interpolated in RGB over discord 0..0.8 and held after that. Text on a hex is `deep` or `ink`, whichever has more contrast. Progression chips use the discord from the chord before.

Font: Rubik 400, 500 and 700, bundled in the app under the SIL Open Font License. Check that ♭ and ♯ render, and fall back per glyph if not. Rounded corners of 10 to 16 dp, touch targets of 44 dp or more except drum steps, and no text below 13 sp at default size. Labels are in sentence case and plain words.

Make an adaptive launcher icon from the map: a pale centre hex with one ring in clay and bark, plus a monochrome layer.

## 13. Accessibility

- A Canvas is invisible to TalkBack. Give each hex its own semantics node: "E minor 7, discord 22", with a click action for hearing it and custom actions for Add, Replace and Open map.
- Drum steps announce row, step and state, with an action for each brush.
- Never show discord by colour alone. Position in the rings and the number in the menu carry it too.
- Support font scaling to 200% outside the map, and external keyboards: Space plays and stops, Ctrl+Z undoes, Ctrl+Shift+Z redoes.

## 14. Milestones

1. **Music core.** `core-music` with all fixture tests passing: maps, discord, random numbers, voicings, events, MIDI bytes. No UI.
2. **Map and progression.** Both maps, wheel, tensions, chord bar, hold gesture, strip, chord editor, undo, draft autosave. Silent.
3. **Sound.** Engine, 17 synths, bass, drums, effects, sequencer, live edits while playing.
4. **Playing panels.** Drum grid and patterns, voice mixer, pads, strum and arp settings.
5. **Library and export.** Room, backups both ways with the web app, MIDI save and share.
6. **Finish.** Background playback, audio focus, tablet layout, TalkBack, icon, release build.

Ideas for later, only if the user asks: live MIDI out to a hardware synth over USB, MIDI clock, WAV export, an Ableton Link connection.

## 15. Tests and done

**Unit tests, from `fixtures.json`**
- Every key map and discord map: same chords, degrees, rings, labels and positions (numbers within 1e-5).
- Every discord score, the first 12 random numbers, every voicing.
- Every song's events in order, and `midiHex` byte for byte. If events match but MIDI doesn't, check rounding: ticks and velocities use round-half-up.
- For every key: 29 different chords. For every root, type and palette: 37 distinct chords, with no ring overlapping the next in discord.
- `clean()` on empty, wrong-typed and oversized input. A backup round trip.

**On a real phone**
- Ten minutes of supersaw, 1/32 arp and a busy trap pattern with no dropouts. Watch Oboe's underrun count.
- Tap to sound feels immediate on a phone with low-latency audio.
- Holding a hex never opens a menu while scrolling, and scrolling is never blocked by the map.
- Playback survives screen off, a phone call, and headphones being unplugged or swapped to Bluetooth.
- The exported file opens in a DAW at the right tempo, with chords, bass and drums on separate tracks.
- A backup made in the web app restores, and those songs play the same notes.

**Release**
- Minimum Android 8.0 (API 26), so Oboe can use AAudio. Target the API level Google Play currently requires; look it up.
- Permissions: foreground service, foreground service media playback, and notifications (asked for only when playback first goes to the background). Nothing else, and no internet permission.
- R8 on, all four ABIs for Play, and an APK for sideloading. The user creates and keeps the signing key.
