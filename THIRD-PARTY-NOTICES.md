# Third-party notices

Shiftlight (https://github.com/ryzlab/shiftlight) is MIT licensed (see `LICENSE`). It uses the
following third-party software, which keeps its own license.

## Bundled in the desktop application

These libraries are packed into the application jar, and with it into the packaged app (DMG,
installer). A copy of the Apache License 2.0 is included as `LICENSE-Apache-2.0.txt` next to this
file in the jar (`META-INF/`), and as `java/packaging/licenses/Apache-2.0.txt` in the source.

| Library | Version | Copyright | License |
|---|---|---|---|
| [Gson](https://github.com/google/gson) | 2.11.0 | Copyright (C) 2008 Google Inc. | Apache License 2.0 |
| [FlatLaf](https://github.com/JFormDesigner/FlatLaf) | 3.5.4 | Copyright 2019 FormDev Software GmbH | Apache License 2.0 |
| [jSerialComm](https://github.com/Fazecast/jSerialComm) | 2.11.4 | Copyright (C) 2012-2025 Fazecast, Inc. | Apache License 2.0 or GNU LGPL 3.0, used here under the Apache License 2.0 |

The packaged app also contains a Java runtime built from OpenJDK with `jlink`. Its licenses are in
the runtime's `legal/` folder (on macOS:
`Shiftlight.app/Contents/runtime/Contents/Home/legal/`).

## Used by the firmware

These Arduino libraries are not part of this repository: the Arduino IDE installs them, and the
firmware is compiled from source by whoever uploads it.

| Library | Version | Copyright | License |
|---|---|---|---|
| [Adafruit NeoPixel](https://github.com/adafruit/Adafruit_NeoPixel) | 1.16.0 | Adafruit Industries | GNU LGPL 3.0 |
| [mcp_can](https://github.com/coryjfowler/MCP_CAN_lib) | 1.5.1 | Copyright (c) 2012 Seeed Technology Inc., (c) 2017 Cory J. Fowler | GNU LGPL 3.0 |
| [ArduinoJson](https://arduinojson.org) | 7.x | Copyright © 2014-2026 Benoit Blanchon | MIT |
