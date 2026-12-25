# shiftlight

A configurable shift light: an Arduino reads engine RPM from the CAN bus and drives a strip of
APA-106 LEDs. A Java Swing desktop application is used to design the light effects and program
them into the Arduino.

```
java/      desktop application (Gradle)
arduino/   Arduino firmware (arduino/shiftlight/shiftlight.ino)
kicad/     PCB
```

## Desktop application

```
cd java
./gradlew run                 # start the application
./gradlew jar                 # build/libs/shiftlight-2.9.4.jar (runs with java -jar)
./gradlew test
./gradlew jpackage            # desktop app with bundled Java runtime, see below
```

`./gradlew jpackage` builds a stand-alone application that needs no installed Java, using the
JDK's `jpackage` tool. Add `-PinstallerType=<type>` for an installer instead. Build on the OS you
are packaging for, with Gradle running on JDK 17 or newer. Run the commands from `java/`; results
land in `java/build/jpackage/`:

| Platform | Command | Result |
|---|---|---|
| macOS | `./gradlew jpackage` | `Shiftlight.app` |
| | `./gradlew jpackage -PinstallerType=dmg` (or `pkg`) | `Shiftlight-<version>.dmg` (or `.pkg`) |
| Linux | `./gradlew jpackage` | `Shiftlight/`, run `Shiftlight/bin/Shiftlight` |
| | `./gradlew jpackage -PinstallerType=deb` | `shiftlight_<version>-1_amd64.deb` |
| | `./gradlew jpackage -PinstallerType=rpm` | `shiftlight-<version>-1.x86_64.rpm` |
| Windows | `gradlew.bat jpackage` | `Shiftlight\Shiftlight.exe` |
| | `gradlew.bat jpackage -PinstallerType=msi` (or `exe`) | `Shiftlight-<version>.msi` (or `.exe`) |

`<version>` is the version in `java/build.gradle`. Each `jpackage` run empties `build/jpackage/`
first, so copy an installer elsewhere before building again. On Linux, `.deb` needs `dpkg-deb` and
`fakeroot`, and `.rpm` needs `rpmbuild` (the `rpm-build` package). Windows installers need the WiX
Toolset, see below. The app is not signed: on another Mac, open it the first time with right-click
→ **Open**.

### Building on Windows

Run the commands from the `java` folder with `gradlew.bat` instead of `./gradlew`, with a JDK 17 or
newer installed (for example Temurin from adoptium.net).

* `gradlew.bat jpackage` builds the folder `build\jpackage\Shiftlight\` with `Shiftlight.exe`. It
  carries its own Java runtime and needs no WiX: run it from there, or zip the folder to hand it on.
  There is no Start-menu entry or uninstaller; deleting the folder removes it.
* `gradlew.bat jpackage -PinstallerType=msi` (or `exe`) builds an installer,
  `build\jpackage\Shiftlight-<version>.msi`, which adds a Start-menu entry and a desktop shortcut
  and lets the user pick the install folder. This needs the WiX Toolset.

Installing WiX: JDK 17 and 21 need **WiX 3.x** (3.14 is the latest); WiX 4 and 5 only work with
JDK 24 or newer (`dotnet tool install --global wix`).

1. Install it with `winget install --id WiXToolset.WiXToolset`, or download `wix314.exe` (or
   `wix314-binaries.zip`, nothing to install) from github.com/wixtoolset/wix3/releases. If the
   installer asks for .NET Framework 3.5, turn it on under Control Panel → Programs → Turn Windows
   features on or off.
2. Open a new command prompt and run `candle -?`. If it is not found, add the folder holding
   `candle.exe` (usually `C:\Program Files (x86)\WiX Toolset v3.14\bin`) to `Path` in the user
   environment variables, and open a new command prompt.

The application icon is drawn in code by `java/packaging/icon/IconGenerator.java`. After changing
it, regenerate the icon files from the `java/` directory with
`java packaging/icon/IconGenerator.java`.

1. **LED layout** – place the LEDs as they sit on the dash. The number of a LED is its position in
   the strip. Double-click to add, drag to move, click to toggle selection, drag on empty space to
   select several, right-click to renumber or delete.
2. **Effect** – with LEDs selected, set start/end RPM, start/end color, pattern (solid, blink,
   fade) and start/end interval, then press **Add effect**. Select a row to load it into the form;
   **Update effect** writes the form back into it.
3. **Effects** – one row per effect, with clone, delete and move up/down buttons. The bar on the
   RPM axis can be dragged to move the range, or by its ends to change start/end RPM (snaps to
   50 RPM, hold Alt for 1 RPM). Click or drag in the ruler to set the simulator RPM.
4. **Simulator** – drag the RPM slider (0–9999) or press **Sweep** to see the effects. With
   **Show on Arduino** the connected shift light follows the slider as well.
5. **Program** – pick the serial port (a newly plugged in Arduino appears automatically) and press
   **Program** to store the effects and the welcome pattern in the Arduino's EEPROM.

### Welcome pattern

The welcome pattern is an animation that plays once when the Arduino is powered on, before the
shift light starts. Switch between editing the shift light and the welcome pattern with
**Shift light** / **Welcome pattern** in the toolbar. In welcome mode everything works as above,
except that the axis is time instead of RPM:

* **Duration (s)** in the toolbar sets the length, 0–5 s in steps of 0.1 s. 0 means no welcome
  pattern. Making it shorter cuts effects that end later.
* Start and end are times in seconds. Timeline bars snap to 0.1 s (hold Alt for 0.01 s).
* In the simulator, **Play** plays the pattern once from the start. **Show on Arduino** shows the
  slider position on the real LEDs.
* **Arduino → Play welcome pattern** plays the stored pattern on the Arduino without restarting it.
* **Car** (bottom right) shows, once a second, how many RPM requests the Arduino sent to the car in
  the last second, how many the car answered, and the last RPM it reported. "No answer from the car"
  or requests "not sent" point at the CAN wiring, speed or crystal setting. Ticking it connects to
  the Arduino, which restarts an Uno (not a Nano R4).
* **Arduino → Record RPM…** records what the Arduino reads from the car into a CSV file until
  **Stop recording RPM**, to look for jumps or noise in the readings:

  ```
  time_ms,kind,can_id,rpm
  0.000,reading,7E8,845
  3.120,frame,,847
  ```

  `reading` is an answer from the car, with the CAN ID of the control unit that sent it (more than
  one ID means several units answer). `frame` is the RPM the LEDs were drawn with, whenever it
  changed: the reading extrapolated to that moment. If both are steady while the LEDs flicker, look
  at the wiring (ground, data line, power) instead.

**File** menu: New, Open, Save and Save As. Files are JSON. The open and save dialogs start in the
folder last used, and at start the application opens the file last opened or saved (a new
project if that file is gone). Both are remembered in `~/.shiftlight/config.json`.

**Edit** menu: Undo (Cmd/Ctrl+Z) and Redo (Cmd/Ctrl+Shift+Z, or Ctrl+Y on Windows and Linux) for
all changes to LEDs, effects and the welcome pattern. A whole drag is one step. Selecting LEDs or
effects is not an edit and is not undone.

### How effects are evaluated

For a given RPM the effects are evaluated top to bottom. An effect is active when
`startRpm <= rpm <= endRpm`; its color and interval are interpolated linearly between the start
and end values. A later row overrides earlier rows for the LEDs it affects. LEDs that no active
effect affects are off.

* **Solid** – steady light.
* **Blink** – on for the first half of each interval, off for the second.
* **Fade** – fades out and back in over each interval.

The interval is the time for one full cycle in milliseconds. The firmware and the simulator use the
same integer arithmetic, so the simulator shows what the car will show.

### File format

LED numbers are 1-based, as in the UI.

```json
{
  "format": "shiftlight",
  "version": 1,
  "leds": [ { "x": 40, "y": 60 }, { "x": 80, "y": 60 } ],
  "effects": [
    { "leds": [1, 2, 4], "startRpm": 1000, "endRpm": 2000,
      "startColor": "#0000FF", "endColor": "#FF0000",
      "pattern": "blink", "startInterval": 1000, "endInterval": 100 }
  ],
  "welcome": {
    "durationMs": 3000,
    "effects": [
      { "leds": [1, 2, 3], "startMs": 0, "endMs": 1000,
        "startColor": "#000000", "endColor": "#00FF00",
        "pattern": "solid", "startInterval": 1000, "endInterval": 100 }
    ]
  }
}
```

Files saved before the welcome pattern existed have no `"welcome"` object; they load with no
welcome pattern.

## Arduino firmware

`arduino/shiftlight/` – open `shiftlight.ino` in the Arduino IDE. It needs these libraries:
*Adafruit NeoPixel*, *ArduinoJson* (7.x) and *mcp_can*.

Pins: LED data on D4, MCP2515 CS on D10 and INT on D2 (see the top of `shiftlight.ino`). The CAN
bus runs at 500 kbit/s and RPM is requested with OBD-II PID 0x0C. The MCP2515's filters let only
OBD-II answers (IDs 0x7E8–0x7EF) through, and the firmware reads them whenever INT is low. A new request goes out as soon as
the car answers the previous one, at most every 20 ms (50 times a second); without an answer it is
repeated after 100 ms.

The first request goes to all control units (CAN ID 0x7DF). Several may answer, with slightly
different values: in a Toyota hybrid four units do, three of them in 32 RPM steps, and mixing them
made the LEDs flicker. The firmware therefore uses one unit: the engine (answer ID 0x7E8), or if it
does not answer within a second, the first unit that did. From then on it asks that unit alone
(answer ID − 8, e.g. 0x7E0), and goes back to asking all units, still using only the chosen one, if
it gets no answer that way. If the chosen unit stops answering while others still do, one of them
takes over after 0.6 s, so the LEDs keep showing RPM. While a unit other than the engine is used,
all units are asked every 2 s, and the engine takes over as soon as it answers (for example when it
starts up later than the others). When no unit answers for a second (ignition off), RPM is 0 and
the firmware chooses again. The **Car** readout shows the unit used, e.g. `1312 rpm from 7E8`.

Between readings the firmware estimates the RPM from its recent rate of
change, so the LEDs move smoothly and climbing RPM shows up sooner; it extrapolates at most 100 ms
past the last reading, ignores readings only a few ms apart and needs readings spanning at least 15 ms
for a rate. If no CAN controller answers, the firmware still starts, so it can be
programmed and tested on the bench.

Limits: 64 LEDs and a welcome pattern of up to 5 s. The number of effects, shift light and welcome
pattern together, depends on the board:

| Board | Effects |
|---|---|
| Uno, Nano and other ATmega328P boards | 44 (1 KB EEPROM) |
| Mega 2560 | 48 (firmware limit for AVR boards, set by their RAM) |
| Nano R4, Uno R4 | 255 (most the EEPROM header can hold) |

The app asks the connected board for its limit when programming.

The Nano R4 needs the *Arduino UNO R4 Boards* package (`arduino:renesas_uno`). Its EEPROM is
emulated in flash and slow to read byte by byte, so on non-AVR boards the firmware keeps a copy of
the effects in RAM. It has native USB, so opening the serial port does not restart it; the app then
takes about 2.5 s to connect while it waits for a start-up message that never comes.

At power on the firmware plays the welcome pattern once, then shows the shift light effects for
the engine RPM. A program stored by an earlier firmware version (without the welcome pattern) is
not loaded; program the Arduino again after updating the firmware.

### Serial protocol

115200 baud. Each message is one JSON object on its own line. Every command gets one reply line:
`{"ok":true,...}` or `{"ok":false,"error":"..."}`. Lines that are not replies, such as debug output,
are ignored. At startup the firmware prints `{"ready":true}`.

| Command | Meaning |
|---|---|
| `{"cmd":"hello"}` | Reply: firmware name, limits, stored LED and effect counts, welcome pattern |
| `{"cmd":"begin","leds":13,"effects":2,"welcome":3,"welcomeMs":3000}` | Start programming: LED count, shift light effects, welcome effects and welcome duration in ms. The stored program is invalidated |
| `{"cmd":"effect","leds":"B","rpm":[1000,2000],"color":["0000FF","FF0000"],"pattern":"blink","interval":[1000,100]}` | One effect, sent in row order: shift light effects first, then welcome effects, where `rpm` holds start and end time in ms. `leds` is a hex bit mask: bit n = LED n+1 |
| `{"cmd":"end"}` | Commit the program to EEPROM |
| `{"cmd":"rpm","rpm":4500}` | Simulated RPM for 2 s (live preview); `-1` returns to normal |
| `{"cmd":"time","ms":1200}` | Show the welcome pattern at this time for 2 s (live preview); `-1` returns to normal |
| `{"cmd":"play"}` | Play the stored welcome pattern now |
| `{"cmd":"log","on":true}` | Start or renew RPM recording (it stops by itself 3 s after the last renewal; `"on":false` stops it). The reply's `dropped` counts lines skipped because the serial buffer was full. While on, the firmware sends `{"r":[micros,canId,rpm]}` for every answer from the car and `{"f":[micros,rpm]}` when the RPM used for the LEDs changes |
| `{"cmd":"stats"}` | RPM polling in the last second: `{"ok":true,"can":true,"requests":42,"answers":42,"failed":0,"rpm":3150,"source":2024,"direct":true}` (`answers` counts every unit that answered; `failed`: requests the CAN controller could not send; `rpm`: last answer used, -1 = none; `source`: CAN ID of the unit used, 0 = none yet; `direct`: requests go to it alone) |

Before each command the desktop application sends a single newline and waits briefly. Updating the
LED strip blocks interrupts and can drop serial bytes, so the firmware pauses LED updates from that
newline until the command has been handled (at most 100 ms if no command follows).

## License

MIT, see [LICENSE](LICENSE). Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight).

The firmware uses Adafruit NeoPixel and mcp_can (LGPL-3.0) and ArduinoJson (MIT); the desktop
application bundles Gson and FlatLaf (Apache-2.0) and jSerialComm (Apache-2.0 or LGPL-3.0). They keep
their own licenses; see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md), which the build also packs
into the jar (`META-INF/`) together with `LICENSE` and the Apache License text.
