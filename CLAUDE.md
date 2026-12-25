# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

A configurable car shift light: a Java Swing desktop app designs LED effects and programs them over serial into an Arduino, which reads RPM from the CAN bus and drives an APA-106 LED strip. `INSTRUCTIONS.md` is the original specification; `README.md` documents usage, the file format and the serial protocol.

## Commands

Desktop app (run from `java/`, Gradle wrapper, Java 17 target):

```
./gradlew run                                   # start the app
./gradlew jar                                   # fat jar: build/libs/shiftlight-2.9.3.jar
./gradlew test                                  # all tests
./gradlew test --tests 'se.ryz.shiftlight.EffectTest.blinksWithInterpolatedInterval'   # one test
./gradlew jpackage                              # app with bundled runtime: build/jpackage/ (-PinstallerType=dmg|pkg|deb|rpm|msi|exe)
```

Firmware compile check (no arduino-cli on PATH; the Arduino IDE bundles one). Check both targets, they differ (see `CACHE_EFFECTS` below):

```
"/Applications/Arduino IDE.app/Contents/Resources/app/lib/backend/resources/arduino-cli" compile --fqbn arduino:avr:uno arduino/shiftlight
"/Applications/Arduino IDE.app/Contents/Resources/app/lib/backend/resources/arduino-cli" compile --fqbn arduino:renesas_uno:nanor4 arduino/shiftlight
```

`jpackage` packages the fat jar with a jlinked runtime of `java.base,java.desktop,jdk.unsupported` (from `jdeps`); add a module there if new code uses one. It only builds for the OS it runs on. Icons (`packaging/icon/shiftlight.{icns,ico,png}` for jpackage, `src/main/resources/icons/` for the window/Dock) are generated files: edit `packaging/icon/IconGenerator.java` and rerun `java packaging/icon/IconGenerator.java` from `java/`.

RPM extrapolation host test (`RpmEstimator` has no Arduino dependencies; keep it that way):

```
c++ -std=c++11 -Wall -Iarduino/shiftlight arduino/test/rpm_estimator_test.cpp -o /tmp/rpm_estimator_test && /tmp/rpm_estimator_test
```

Required Arduino libraries: Adafruit NeoPixel, ArduinoJson 7.x (v7 API: `JsonDocument`), mcp_can. `arduino/poll.ino` is a standalone CAN test sketch, not part of the firmware.

Licensed MIT (`LICENSE`). Every source file (Java, Arduino, Gradle, OpenSCAD) starts with `// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)` and `// SPDX-License-Identifier: MIT`; give new source files the same two lines. `THIRD-PARTY-NOTICES.md` lists every bundled and firmware library with version, copyright and license; update it when a dependency is added or upgraded. The `jar` task packs it, `LICENSE` and `java/packaging/licenses/Apache-2.0.txt` into `META-INF/` and drops the dependencies' own `META-INF/LICENSE*`/`NOTICE*`, which would otherwise collide.

## Architecture

The core concept is an **effect**: a set of LEDs, an RPM range, start/end color, a pattern (solid/blink/fade) and start/end interval (ms for one full on/off cycle). Within the range, color and interval are linearly interpolated; outside it the effect does nothing. Effects are evaluated in row order, later rows override earlier ones per LED, and LEDs touched by no active effect are off.

**This evaluation exists twice and must stay identical**: `EffectEngine` + `Effect.lerp/colorAt/intervalAt` (Java simulator) and `Effects::render` (`arduino/shiftlight/Effects.cpp`). Both use the same integer lerp `from + (to-from)*(rpm-start)/(end-start)`, a 16-bit cycle phase per effect advanced by `dt*65536/interval` *after* computing the level, phase reset to 0 when the effect is inactive, blink = on while phase < 32768, fade = triangle wave starting bright (firmware additionally applies `gamma8`). Change both sides together.

**Welcome pattern**: a second effect list (`Project.welcomeEffects`, `welcomeDurationMs` 0–5000) played once at power on. It reuses `Effect`, with `startRpm`/`endRpm` holding milliseconds, so the engine, the timeline and the serial `effect` command serve both. `AppModel` has a mode (`SHIFT_LIGHT`/`WELCOME`); UI code goes through `model.effects()`, `axisMax()`, `position()`/`setPosition()`, `format()` and `snapStep()` rather than `project.effects` or RPM constants, and listens to `axisChanged()` for mode/duration switches. In JSON files welcome effects use `startMs`/`endMs` under a `"welcome"` object.

**LED indexing**: 0-based internally (Java model, firmware mask bits), 1-based in the UI and in saved JSON files (`ProjectIO` converts). LED order in `Project.leds` is the physical strip order; removing/renumbering LEDs goes through `Project.removeLed/moveLed`, which return an old→new index map that also remaps every effect and (via `AppModel.ledsRenumbered`) the selection.

### Desktop app (`java/src/main/java/se/ryz/shiftlight`)

- `AppModel` is the shared state (project, file/dirty flag, selected LEDs, selected effect, simulator RPM) with a listener interface. `fireProjectChanged(structural)`: `true` when LEDs/effects are added, removed or reordered (the `TimelinePanel` rebuilds its rows), `false` for value edits (rows only refresh). Timeline bar dragging must fire non-structural changes, or the row being dragged is rebuilt mid-drag.
- Undo/redo lives in `AppModel`: every `fireProjectChanged` outside a drag snapshots the whole project as `ProjectIO` JSON and records an undo step only if it differs from the last one. Mouse drags that fire many changes wrap them in `beginEdit()`/`endEdit()` so the drag is one step. So any new edit needs nothing extra beyond calling `fireProjectChanged`, but anything not stored by `ProjectIO` is not undoable. `restore()` refills the existing `Project` lists (views hold the `Project` object) and keeps the selected row by index. `isDirty()` compares with the snapshot from the last save, so undoing back to it clears the `*`.
- Selecting an effect row copies its LEDs into the LED selection and loads the `EffectEditorPanel`; edits are applied only through "Update effect".
- `TimelinePanel` aligns its ruler and lanes through a fixed `INFO_WIDTH` left column and a `Scrollable` rows panel that tracks viewport width; `rpmToX/xToRpm` are the shared mapping.
- `ArduinoLink` is the serial client (jSerialComm, Gson). In `Shiftlight`, all serial I/O runs on one single-thread executor (`serialThread`), and the `link` field is only touched there. Live preview coalesces RPM sends and re-sends every second, because the firmware's simulated RPM expires after 2 s.
- UI theme is FlatLaf dark (`FlatDarkLaf.setup()` in `main`).
- `AppConfig` holds user settings in `~/.shiftlight/config.json` (`lastDirectory` for the file dialogs, `lastFile` opened at start by `Shiftlight.openLastFile`). It never throws: a missing or broken file means defaults, and unknown keys are kept when writing.

### Firmware (`arduino/shiftlight`)

- `shiftlight.ino`: serial JSON command handling (`hello`, `begin`/`effect`/`end` programming, `rpm` simulation override), frame loop every 10 ms, `strip.show()` only when the pixel hash changed.
- `Effects`: EEPROM layout version 2 (8-byte header: magic `'S','L'`, version, LED count, normal count, welcome count, welcome ms; then packed 23-byte `Effect` structs, normal first, then welcome). A header with another version is ignored, so changing the layout means reprogramming. `render(welcome, value, now)` evaluates one of the two ranges. `renderFrame()` in the sketch picks what to show: simulation from the desktop (`rpm`/`time` commands, 2 s timeout), else the welcome pattern while it plays, else normal effects at the CAN RPM. On AVR, effects are read from EEPROM on every frame rather than cached in RAM (Uno has 2 KB RAM). On other boards (`CACHE_EFFECTS`, e.g. Nano R4) the EEPROM is emulated in flash: byte reads are slow, so effects are cached in RAM by `load()`, and every separate write erases a 1 KB flash block, so write in as few `EEPROM.put` calls as possible. `begin` invalidates the header so an interrupted transfer never leaves a half-written program. Limits: `MAX_LEDS = 64`, `MAX_EFFECTS` (normal and welcome together) 48 on AVR and 255 elsewhere (one-byte counts in the header), further capped by EEPROM size (44 on an Uno), `MAX_WELCOME_MS = 5000`; the Java constants in `ArduinoLink` mirror these.
- `RPMReader`: MCP2515 over SPI, hardware filters admitting only 0x7E8–0x7EF, INT polled by level in `loop()` (no edge interrupt: on a busy bus at power on INT is already low before any interrupt is attached, no falling edge ever comes and reception stays dead, which showed as "no answer from the car" after starting the engine). OBD-II PID 0x0C, first broadcast (0x7DF), then sent only to the one control unit whose answers are used (engine 0x7E8 preferred, else the first to answer; request ID = answer ID − 8; back to broadcast if it ignores direct requests; another answering unit takes over after 600 ms of silence; while not on the engine, one broadcast every 2 s lets the engine take over again). Answers from other units are recorded but never fed to the estimator: a Toyota hybrid has four units answering with different values, and mixing them caused LED flicker. Requested again as soon as the chosen unit answers (at most every 20 ms, retried after 100 ms without an answer), reports 0 after 1 s without a response. `getCurrentRpm()` returns the latest reading extrapolated to now by `RpmEstimator` (rate averaged over the last 4 readings, at most 100 ms past the newest one; readings < 5 ms apart merge, spans < 15 ms give no rate). `init()` returns false instead of hanging, so the firmware works on the bench without CAN. It counts requests, answers and failed sends per second for the `stats` command, which the desktop's Car readout polls every second while ticked. Every answer also goes to an optional reading listener, which the sketch uses for RPM recording (`log` command).
- RPM recording is the one exception to "one reply line per command": while it is on, the firmware also sends `{"r":...}`/`{"f":...}` lines unprompted. They are written only if they fit in the serial TX buffer (`availableForWrite`), because a blocking write would stall the LEDs, and on the Nano R4 a USB write blocks for good when the host does not read. `ArduinoLink.send` hands such lines to the log listener instead of discarding them, and the desktop records in 100 ms slices on `serialThread` so other serial work interleaves.
- Pins: LED data D4, MCP2515 CS D10 / INT D2. Strip uses `NEO_RGB` ordering for the APA-106.

### Serial protocol constraints

115200 baud, one JSON object per line, each command answered by exactly one `{"ok":...}` line; the host ignores any other output (mcp_can prints debug text). `strip.show()` disables interrupts and can drop incoming UART bytes, so the host sends a bare `\n` and waits ~15 ms before every command, and the firmware pauses LED updates from the first received byte until a non-empty line has been handled (or 100 ms pass without bytes). Don't widen this pause into a fixed delay after traffic: live preview sends RPM continuously and the LEDs would lag behind the slider. For the same reason `rpm`/`time` commands render and `show()` immediately (`showNow()`) *before* replying: the host sends nothing while awaiting a reply, so that moment is always safe. Without it, boards with native USB (Nano R4) reply so fast that the 10 ms frame tick almost never finds the line idle during a drag. Opening the port resets the Arduino; `ArduinoLink.open` waits for `{"ready":true}` and then retries `hello`. Effect LED sets travel as a hex bitmask string (bit n = LED n+1) to keep lines under the firmware's 192-byte line buffer.
