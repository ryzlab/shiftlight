#ifndef Effects_h
#define Effects_h

#include <Arduino.h>
#include <Adafruit_NeoPixel.h>

// Maximum number of LEDs supported in a strip. Each effect stores one bit per LED.
const uint8_t MAX_LEDS = 64;
const uint8_t MASK_BYTES = MAX_LEDS / 8;
// Upper bound for effects (normal + welcome) kept in RAM-side state (blink
// phase). The real limit also depends on the EEPROM size, see maxEffects().
const uint8_t MAX_EFFECTS = 48;

enum Pattern : uint8_t {
  PATTERN_SOLID = 0,
  PATTERN_BLINK = 1,
  PATTERN_FADE = 2
};

// Longest welcome pattern, in milliseconds.
const uint16_t MAX_WELCOME_MS = 5000;

// One effect row as stored in EEPROM. For welcome effects startRpm/endRpm hold
// the start and end time in milliseconds since power on.
struct Effect {
  uint8_t mask[MASK_BYTES];   // bit i set = LED i (0-based) is affected
  uint16_t startRpm;
  uint16_t endRpm;
  uint8_t startColor[3];      // r, g, b
  uint8_t endColor[3];        // r, g, b
  uint8_t pattern;            // Pattern
  uint16_t startInterval;     // ms for one full on/off cycle at startRpm
  uint16_t endInterval;       // ms for one full on/off cycle at endRpm
};

class Effects {
  public:
    Effects(Adafruit_NeoPixel* strip);

    // Loads the stored program from EEPROM. Returns false if none is stored.
    bool load();

    // Programming sequence: begin(), write() once per effect (all normal
    // effects first, then the welcome effects), end().
    bool begin(uint8_t numLeds, uint8_t normalCount, uint8_t welcomeCount, uint16_t welcomeMs);
    bool write(const Effect& effect);
    bool end();
    bool isProgramming() const { return programming; }

    // Evaluates the normal effects for an RPM, or the welcome effects for a
    // time in ms, and updates the strip pixels. Returns true if any pixel
    // changed since the previous call.
    bool render(bool welcome, int value, unsigned long nowMs);

    uint8_t numLeds() const { return ledCount; }
    uint8_t numEffects() const { return effectCount; }
    uint8_t numWelcomeEffects() const { return welcomeCount; }
    uint16_t welcomeDuration() const { return welcomeMs; }
    // Effects that fit in EEPROM, normal and welcome together.
    uint8_t maxEffects() const;

  private:
    Adafruit_NeoPixel* strip;
    uint8_t ledCount;
    uint8_t effectCount;
    uint8_t welcomeCount;
    uint16_t welcomeMs;
    bool programming;
    uint8_t expectedEffects;
    uint8_t receivedEffects;
    uint16_t phase[MAX_EFFECTS];  // 0..65535 = one full blink/fade cycle
    unsigned long lastRenderMs;
    uint32_t lastHash;

    static int effectAddress(uint8_t index);
    void writeHeader(bool valid);
};

#endif
