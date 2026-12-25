// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

#include "Effects.h"
#include <EEPROM.h>

// EEPROM layout:
//   0..1  magic 'S','L'
//   2     layout version
//   3     number of LEDs
//   4     number of normal effects
//   5     number of welcome effects
//   6..7  welcome duration in ms (little endian)
//   8..   normal effects, then welcome effects, sizeof(Effect) bytes each
static const uint8_t MAGIC_0 = 'S';
static const uint8_t MAGIC_1 = 'L';
static const uint8_t LAYOUT_VERSION = 2;
static const int HEADER_SIZE = 8;

Effects::Effects(Adafruit_NeoPixel* strip)
  : strip(strip), ledCount(0), effectCount(0), welcomeCount(0), welcomeMs(0), programming(false),
    expectedEffects(0), receivedEffects(0), lastRenderMs(0), lastHash(0) {
  memset(phase, 0, sizeof(phase));
}

uint8_t Effects::maxEffects() const {
  int fit = (int)((EEPROM.length() - HEADER_SIZE) / sizeof(Effect));
  return fit < MAX_EFFECTS ? (uint8_t)fit : MAX_EFFECTS;
}

int Effects::effectAddress(uint8_t index) {
  return HEADER_SIZE + (int)index * (int)sizeof(Effect);
}

bool Effects::load() {
  ledCount = 0;
  effectCount = 0;
  welcomeCount = 0;
  welcomeMs = 0;
  if (EEPROM.read(0) != MAGIC_0 || EEPROM.read(1) != MAGIC_1 || EEPROM.read(2) != LAYOUT_VERSION) {
    return false;
  }
  uint8_t leds = EEPROM.read(3);
  uint8_t count = EEPROM.read(4);
  uint8_t welcome = EEPROM.read(5);
  uint16_t duration = EEPROM.read(6) | (EEPROM.read(7) << 8);
  if (leds > MAX_LEDS || count + welcome > maxEffects() || duration > MAX_WELCOME_MS) {
    return false;
  }
  ledCount = leds;
  effectCount = count;
  welcomeCount = welcome;
  welcomeMs = duration;
#ifdef CACHE_EFFECTS
  for (int i = 0; i < count + welcome; i++) {
    EEPROM.get(effectAddress(i), cache[i]);
  }
#endif
  strip->updateLength(ledCount);
  memset(phase, 0, sizeof(phase));
  lastHash = 0xFFFFFFFF;
  return true;
}

void Effects::readEffect(uint8_t index, Effect& effect) const {
#ifdef CACHE_EFFECTS
  effect = cache[index];
#else
  EEPROM.get(effectAddress(index), effect);
#endif
}

void Effects::writeHeader(bool valid) {
  // Written in one put(): on boards with flash-emulated EEPROM (R4) every
  // separate write erases and rewrites a whole flash block.
  uint8_t header[HEADER_SIZE] = {
    valid ? MAGIC_0 : (uint8_t)0xFF,
    valid ? MAGIC_1 : (uint8_t)0xFF,
    LAYOUT_VERSION,
    ledCount,
    effectCount,
    welcomeCount,
    (uint8_t)(welcomeMs & 0xFF),
    (uint8_t)(welcomeMs >> 8)
  };
  EEPROM.put(0, header);
}

bool Effects::begin(uint8_t numLeds, uint8_t normalCount, uint8_t welcome, uint16_t duration) {
  if (numLeds > MAX_LEDS || normalCount + welcome > maxEffects() || duration > MAX_WELCOME_MS) {
    return false;
  }
  // Invalidate the stored program until end() has been received, so a broken
  // transfer never leaves a half-written program behind.
  ledCount = numLeds;
  effectCount = normalCount;
  welcomeCount = welcome;
  welcomeMs = duration;
  writeHeader(false);
  expectedEffects = normalCount + welcome;
  receivedEffects = 0;
  programming = true;
  strip->clear();
  strip->show();
  return true;
}

bool Effects::write(const Effect& effect) {
  if (!programming || receivedEffects >= expectedEffects) {
    return false;
  }
  EEPROM.put(effectAddress(receivedEffects), effect);
  receivedEffects++;
  return true;
}

bool Effects::end() {
  if (!programming) {
    return false;
  }
  programming = false;
  if (receivedEffects != expectedEffects) {
    load();
    return false;
  }
  writeHeader(true);
  return load();
}

bool Effects::render(bool welcome, int value, unsigned long nowMs) {
  unsigned long dt = nowMs - lastRenderMs;
  lastRenderMs = nowMs;
  if (dt > 1000) {
    dt = 1000;
  }

  strip->clear();
  if (!programming) {
    uint8_t first = welcome ? effectCount : 0;
    uint8_t last = welcome ? effectCount + welcomeCount : effectCount;
    for (uint8_t i = first; i < last; i++) {
      Effect e;
      readEffect(i, e);

      if (value < (int)e.startRpm || value > (int)e.endRpm) {
        phase[i] = 0;  // restart the cycle next time the effect becomes active
        continue;
      }

      long span = (long)e.endRpm - (long)e.startRpm;
      long pos = (long)value - (long)e.startRpm;
      #define LERP(a, b) (span == 0 ? (long)(a) : (long)(a) + ((long)(b) - (long)(a)) * pos / span)

      uint8_t r = LERP(e.startColor[0], e.endColor[0]);
      uint8_t g = LERP(e.startColor[1], e.endColor[1]);
      uint8_t b = LERP(e.startColor[2], e.endColor[2]);

      uint8_t level = 255;
      if (e.pattern != PATTERN_SOLID) {
        long interval = LERP(e.startInterval, e.endInterval);
        if (interval < 20) {
          interval = 20;
        }
        uint16_t p = phase[i];
        if (e.pattern == PATTERN_BLINK) {
          level = p < 32768U ? 255 : 0;
        } else {
          // Triangle wave: full brightness at the start of the cycle, dark in the middle.
          uint16_t tri = p < 32768U ? (uint16_t)((32767U - p) * 2U) : (uint16_t)((p - 32768U) * 2U);
          level = Adafruit_NeoPixel::gamma8(tri >> 8);
        }
        phase[i] = p + (uint16_t)((uint32_t)dt * 65536UL / (uint32_t)interval);
      }
      #undef LERP

      r = (uint16_t)r * level / 255;
      g = (uint16_t)g * level / 255;
      b = (uint16_t)b * level / 255;

      for (uint8_t led = 0; led < ledCount; led++) {
        if (e.mask[led >> 3] & (1 << (led & 7))) {
          strip->setPixelColor(led, r, g, b);  // later effects override earlier ones
        }
      }
    }
  }

  // FNV-1a over the pixel buffer, so the caller only needs to show() on change.
  uint32_t hash = 2166136261UL;
  const uint8_t* pixels = strip->getPixels();
  for (uint16_t i = 0; i < strip->numPixels() * 3U; i++) {
    hash = (hash ^ pixels[i]) * 16777619UL;
  }
  bool changed = hash != lastHash;
  lastHash = hash;
  return changed;
}
