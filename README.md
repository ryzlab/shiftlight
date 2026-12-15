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
./gradlew jar                 # build/libs/shiftlight-1.0-SNAPSHOT.jar (runs with java -jar)
./gradlew test
./gradlew jpackage            # desktop app with bundled Java runtime, see below
```

`./gradlew jpackage` builds a stand-alone application that needs no installed Java, using the
JDK's `jpackage` tool: `build/jpackage/Shiftlight.app` on macOS and `build/jpackage/Shiftlight/` on
Linux and Windows. Add `-PinstallerType=<type>` for an installer instead: `dmg` or `pkg` on macOS,
`deb` or `rpm` on Linux, `msi` or `exe` on Windows (needs the WiX toolset). Build on the OS you are
packaging for, with Gradle running on JDK 17 or newer.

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
   **Program** to store the effects in the Arduino's EEPROM.

**File** menu: New, Open, Save and Save As. Files are JSON.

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
  ]
}
```

## Arduino firmware

`arduino/shiftlight/` – open `shiftlight.ino` in the Arduino IDE. It needs these libraries:
*Adafruit NeoPixel*, *ArduinoJson* (7.x) and *mcp_can*.

Pins: LED data on D4, MCP2515 CS on D10 and INT on D2 (see the top of `shiftlight.ino`). The CAN
bus runs at 500 kbit/s and RPM is polled with OBD-II PID 0x0C. If no CAN controller answers, the
firmware still starts, so it can be programmed and tested on the bench.

Limits: 64 LEDs. The number of effects depends on the EEPROM size: 44 on an Uno or Nano, 48 on
boards with more EEPROM.

### Serial protocol

115200 baud. Each message is one JSON object on its own line. Every command gets one reply line:
`{"ok":true,...}` or `{"ok":false,"error":"..."}`. Lines that are not replies, such as debug output,
are ignored. At startup the firmware prints `{"ready":true}`.

| Command | Meaning |
|---|---|
| `{"cmd":"hello"}` | Reply: firmware name, limits, stored LED and effect counts |
| `{"cmd":"begin","leds":13,"effects":2}` | Start programming; the stored program is invalidated |
| `{"cmd":"effect","leds":"B","rpm":[1000,2000],"color":["0000FF","FF0000"],"pattern":"blink","interval":[1000,100]}` | One effect, sent in row order. `leds` is a hex bit mask: bit n = LED n+1 |
| `{"cmd":"end"}` | Commit the program to EEPROM |
| `{"cmd":"rpm","rpm":4500}` | Simulated RPM for 2 s (live preview); `-1` returns to the CAN reading |

Before each command the desktop application sends a single newline and waits briefly. Updating the
LED strip blocks interrupts and can drop serial bytes, so the firmware pauses LED updates from that
newline until the command has been handled (at most 100 ms if no command follows).
