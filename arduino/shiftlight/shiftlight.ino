// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

// Shift light firmware.
//
// Reads the engine RPM from the CAN bus and drives an APA-106 LED strip
// according to the effects programmed from the desktop application.
//
// Serial protocol (115200 baud): one JSON object per line, every command is
// answered with one JSON line {"ok":true,...} or {"ok":false,"error":"..."}.
// See README.md in the repository root for the full description.

#include <SPI.h>
#include "mcp_can.h"
#include "RPMReader.h"
#include <ArduinoJson.h>
#include <Adafruit_NeoPixel.h>
#include "Effects.h"

// On Arduino Nano R4:
// MCP2515         Arduino Nano R4
// INT             2
// SCK             13
// SI              11 MOSI
// SO              12 MISO
// CS              10
// CS              10


const long BAUD_RATE = 115200;
const int CS_PIN = 10;   // MCP2515 CS pin
const int INT_PIN = 2;   // MCP2515 INT pin
const int LED_PIN = 4;   // LED strip data pin
const int MAX_RPM = 9999;
const int PROTOCOL_VERSION = 1;

// Frame interval for LED updates.
const unsigned long FRAME_MS = 10;
// Updating the strip disables interrupts, which can make the UART drop bytes.
// The host sends a lone newline before each command; from then until the
// command has been handled, LED updates are paused. If the command never
// arrives, updates resume after this timeout.
const unsigned long SERIAL_QUIET_MS = 100;
// An RPM or welcome time sent from the desktop simulator overrides normal
// operation this long.
const unsigned long SIMULATION_TIMEOUT_MS = 2000;
// RPM recording stops by itself when the desktop app has not renewed it for
// this long, so the firmware never keeps writing to a port nobody reads.
const unsigned long LOG_TIMEOUT_MS = 3000;

RPMReader rpmReader(CS_PIN, INT_PIN);
Adafruit_NeoPixel strip(0, LED_PIN, NEO_RGB + NEO_KHZ800);
Effects effects(&strip);

bool canOk = false;
// Simulation from the desktop app: an RPM (instead of the CAN reading) or a
// point in time of the welcome pattern.
enum SimulationKind { SIM_NONE, SIM_RPM, SIM_WELCOME };
SimulationKind simulation = SIM_NONE;
int simulatedValue = 0;
unsigned long simulatedAt = 0;
// Welcome pattern playback, started at power on and by the "play" command.
bool welcomePlaying = false;
unsigned long welcomeStartedAt = 0;
unsigned long lastSerialByteAt = 0;
bool commandPending = false;  // bytes received since the last handled command
unsigned long lastFrameAt = 0;
bool showPending = true;

// RPM recording ("log" command): one line per CAN answer, {"r":[micros,canId,rpm]},
// and one per frame whose RPM differs from the last one, {"f":[micros,rpm]}.
bool logging = false;
unsigned long logRenewedAt = 0;
unsigned long logDropped = 0;  // lines skipped because the serial buffer was full
long lastLoggedRpm = -1;

const int LINE_SIZE = 192;
char line[LINE_SIZE];
int lineLength = 0;
bool lineOverflow = false;

void replyOk() {
  Serial.println(F("{\"ok\":true}"));
}

void replyError(const __FlashStringHelper* message) {
  Serial.print(F("{\"ok\":false,\"error\":\""));
  Serial.print(message);
  Serial.println(F("\"}"));
}

// Polling statistics for the desktop app's Car readout.
void replyStats() {
  JsonDocument doc;
  doc["ok"] = true;
  doc["can"] = canOk;
  doc["requests"] = rpmReader.requestsPerSecond();
  doc["answers"] = rpmReader.answersPerSecond();
  doc["failed"] = rpmReader.failedPerSecond();
  doc["rpm"] = rpmReader.lastReading();
  doc["source"] = rpmReader.sourceCanId();   // control unit used, 0 = none yet
  doc["direct"] = rpmReader.directRequests();
  serializeJson(doc, Serial);
  Serial.println();
}

void replyHello() {
  JsonDocument doc;
  doc["ok"] = true;
  doc["fw"] = "shiftlight";
  doc["version"] = PROTOCOL_VERSION;
  doc["maxLeds"] = MAX_LEDS;
  doc["maxEffects"] = effects.maxEffects();
  doc["leds"] = effects.numLeds();
  doc["effects"] = effects.numEffects();
  doc["welcome"] = effects.numWelcomeEffects();
  doc["welcomeMs"] = effects.welcomeDuration();
  doc["can"] = canOk;
  doc["rpm"] = rpmReader.getCurrentRpm();
  serializeJson(doc, Serial);
  Serial.println();
}

int hexValue(char c) {
  if (c >= '0' && c <= '9') return c - '0';
  if (c >= 'a' && c <= 'f') return c - 'a' + 10;
  if (c >= 'A' && c <= 'F') return c - 'A' + 10;
  return -1;
}

// Parses a big-endian hex string; LED i is bit i. "0B" = LEDs 0, 1 and 3.
bool parseMask(const char* hex, uint8_t* mask) {
  memset(mask, 0, MASK_BYTES);
  if (hex == nullptr) return false;
  int len = strlen(hex);
  for (int i = 0; i < len; i++) {
    int v = hexValue(hex[len - 1 - i]);
    if (v < 0) return false;
    int bit = i * 4;
    if (v != 0 && bit >= MAX_LEDS) return false;
    if (bit < MAX_LEDS) mask[bit >> 3] |= v << (bit & 7);
  }
  return true;
}

// Parses "RRGGBB".
bool parseColor(const char* hex, uint8_t* rgb) {
  if (hex == nullptr || strlen(hex) != 6) return false;
  for (int i = 0; i < 3; i++) {
    int hi = hexValue(hex[i * 2]);
    int lo = hexValue(hex[i * 2 + 1]);
    if (hi < 0 || lo < 0) return false;
    rgb[i] = hi * 16 + lo;
  }
  return true;
}

bool parsePattern(const char* name, uint8_t* pattern) {
  if (name == nullptr) return false;
  if (strcmp(name, "solid") == 0) *pattern = PATTERN_SOLID;
  else if (strcmp(name, "blink") == 0) *pattern = PATTERN_BLINK;
  else if (strcmp(name, "fade") == 0) *pattern = PATTERN_FADE;
  else return false;
  return true;
}

bool validRpm(long rpm) {
  return rpm >= 0 && rpm <= MAX_RPM;
}

void handleEffect(JsonDocument& doc) {
  Effect e;
  memset(&e, 0, sizeof(e));
  long r0 = doc["rpm"][0] | -1L;
  long r1 = doc["rpm"][1] | -1L;
  long t0 = doc["interval"][0] | 0L;
  long t1 = doc["interval"][1] | 0L;
  if (!parseMask(doc["leds"], e.mask)) return replyError(F("bad leds"));
  if (!validRpm(r0) || !validRpm(r1) || r0 > r1) return replyError(F("bad rpm"));
  if (!parseColor(doc["color"][0], e.startColor) || !parseColor(doc["color"][1], e.endColor)) return replyError(F("bad color"));
  if (!parsePattern(doc["pattern"], &e.pattern)) return replyError(F("bad pattern"));
  if (t0 < 0 || t0 > 65535 || t1 < 0 || t1 > 65535) return replyError(F("bad interval"));
  e.startRpm = r0;
  e.endRpm = r1;
  e.startInterval = t0;
  e.endInterval = t1;
  if (!effects.write(e)) return replyError(F("unexpected effect"));
  replyOk();
}

// value < 0 ends the simulation.
void simulate(SimulationKind kind, long value) {
  simulation = value < 0 ? SIM_NONE : kind;
  simulatedValue = value;
  simulatedAt = millis();
}

void startWelcome();
void showNow();

// Writes a recording line only if it fits in the serial buffer: blocking here
// would stall the LEDs, and on native USB it can block for good.
void logLine(const char* text) {
  int length = (int)strlen(text) + 2;
  if (Serial.availableForWrite() < length) {
    logDropped++;
    return;
  }
  Serial.println(text);
}

void logReading(unsigned long canId, int rpm, unsigned long us) {
  if (!logging) return;
  char text[48];
  snprintf(text, sizeof text, "{\"r\":[%lu,%lu,%d]}", us, canId, rpm);
  logLine(text);
}

void logFrameRpm(int rpm) {
  if (!logging || rpm == lastLoggedRpm) return;
  lastLoggedRpm = rpm;
  char text[40];
  snprintf(text, sizeof text, "{\"f\":[%lu,%d]}", (unsigned long)micros(), rpm);
  logLine(text);
}

// {"cmd":"log","on":true} starts or renews recording, "on":false stops it.
void handleLog(JsonDocument& doc) {
  bool on = doc["on"] | false;
  if (on && !logging) {
    logDropped = 0;
    lastLoggedRpm = -1;
  }
  logging = on;
  logRenewedAt = millis();
  JsonDocument reply;
  reply["ok"] = true;
  reply["dropped"] = logDropped;
  serializeJson(reply, Serial);
  Serial.println();
}

void handleLine(char* text) {
  JsonDocument doc;
  DeserializationError err = deserializeJson(doc, text);
  if (err) {
    return replyError(F("invalid json"));
  }
  const char* cmd = doc["cmd"];
  if (cmd == nullptr) {
    return replyError(F("missing cmd"));
  }

  if (strcmp(cmd, "hello") == 0) {
    replyHello();
  } else if (strcmp(cmd, "stats") == 0) {
    replyStats();
  } else if (strcmp(cmd, "begin") == 0) {
    long leds = doc["leds"] | -1L;
    long count = doc["effects"] | -1L;
    long welcome = doc["welcome"] | 0L;
    long welcomeMs = doc["welcomeMs"] | 0L;
    if (leds < 0 || leds > MAX_LEDS) return replyError(F("too many leds"));
    if (count < 0 || welcome < 0 || count + welcome > effects.maxEffects()) return replyError(F("too many effects"));
    if (welcomeMs < 0 || welcomeMs > MAX_WELCOME_MS) return replyError(F("bad welcome duration"));
    welcomePlaying = false;
    effects.begin(leds, count, welcome, welcomeMs);
    replyOk();
  } else if (strcmp(cmd, "effect") == 0) {
    handleEffect(doc);
  } else if (strcmp(cmd, "end") == 0) {
    if (!effects.end()) return replyError(F("program incomplete"));
    replyOk();
  } else if (strcmp(cmd, "rpm") == 0) {
    long rpm = doc["rpm"] | -1L;
    simulate(SIM_RPM, rpm > MAX_RPM ? MAX_RPM : rpm);
    showNow();
    replyOk();
  } else if (strcmp(cmd, "time") == 0) {
    long ms = doc["ms"] | -1L;
    simulate(SIM_WELCOME, ms > MAX_WELCOME_MS ? MAX_WELCOME_MS : ms);
    showNow();
    replyOk();
  } else if (strcmp(cmd, "log") == 0) {
    handleLog(doc);
  } else if (strcmp(cmd, "play") == 0) {
    simulation = SIM_NONE;
    startWelcome();
    replyOk();
  } else {
    replyError(F("unknown cmd"));
  }
}

void readSerial() {
  while (Serial.available()) {
    char c = Serial.read();
    lastSerialByteAt = millis();
    commandPending = true;
    if (c == '\n' || c == '\r') {
      if (lineOverflow) {
        replyError(F("line too long"));
      } else if (lineLength > 0) {
        line[lineLength] = '\0';
        handleLine(line);
        commandPending = false;  // done: the LEDs may update right away
      }
      lineLength = 0;
      lineOverflow = false;
    } else if (lineLength < LINE_SIZE - 1) {
      line[lineLength++] = c;
    } else {
      lineOverflow = true;
    }
  }
}

int currentRpm() {
  int rpm = canOk ? rpmReader.getCurrentRpm() : 0;
  return rpm < 0 ? 0 : rpm;
}

void startWelcome() {
  welcomePlaying = effects.numWelcomeEffects() > 0 && effects.welcomeDuration() > 0;
  welcomeStartedAt = millis();
}

// Renders the current frame: simulation from the desktop app, else the welcome
// pattern while it plays, else the normal effects for the engine RPM.
bool renderFrame(unsigned long now) {
  if (simulation != SIM_NONE && now - simulatedAt >= SIMULATION_TIMEOUT_MS) {
    simulation = SIM_NONE;
  }
  if (simulation == SIM_WELCOME) {
    return effects.render(true, simulatedValue, now);
  }
  if (simulation == SIM_RPM) {
    return effects.render(false, simulatedValue, now);
  }
  if (welcomePlaying) {
    unsigned long t = now - welcomeStartedAt;
    if (t <= effects.welcomeDuration()) {
      return effects.render(true, (int)t, now);
    }
    welcomePlaying = false;
  }
  int rpm = currentRpm();
  logFrameRpm(rpm);
  return effects.render(false, rpm, now);
}

void setup() {
  Serial.begin(BAUD_RATE);
  canOk = rpmReader.init();
  rpmReader.setReadingListener(logReading);
  strip.begin();
  effects.load();
  strip.clear();
  strip.show();
  startWelcome();
  Serial.println(F("{\"ready\":true}"));
}

// Renders a frame and shows it unless serial traffic is going on.
void frame(unsigned long now, bool serialIdle) {
  lastFrameAt = now;
  if (renderFrame(now)) {
    showPending = true;
  }
  if (showPending && serialIdle && !effects.isProgramming()) {
    strip.show();
    showPending = false;
  }
}

// Shows a simulated RPM or welcome time right away, while handling the
// command. Called before the reply is sent: the desktop app sends nothing
// while it waits for the reply, so updating the strip cannot drop serial
// bytes now. Waiting for the next 10 ms frame instead made the LEDs lag on
// boards with native USB (Nano R4), whose fast replies leave almost no idle
// time between commands while the slider is dragged.
void showNow() {
  frame(millis(), true);
}

void loop() {
  readSerial();
  if (canOk) {
    rpmReader.loop();
  }

  unsigned long now = millis();
  if (logging && now - logRenewedAt > LOG_TIMEOUT_MS) {
    logging = false;
  }
  if (now - lastFrameAt >= FRAME_MS) {
    bool serialBusy = commandPending && now - lastSerialByteAt < SERIAL_QUIET_MS;
    frame(now, !serialBusy);
  }
}
