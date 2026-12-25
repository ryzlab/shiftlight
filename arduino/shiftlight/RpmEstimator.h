// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

#ifndef RpmEstimator_h
#define RpmEstimator_h

#include <stdint.h>

// Estimates the current RPM between CAN readings by extrapolating from the
// last few readings. Readings arrive 10-50 times a second; without this the
// LEDs would step and lag up to one polling interval behind the engine.
//
// The rate of change is averaged over the last HISTORY readings to smooth out
// noise. Extrapolation stops MAX_EXTRAPOLATION_US after the newest reading, so
// the estimate cannot run away when the car stops answering.
//
// A rate over a very short time is mostly noise: a reading that arrives less
// than MIN_READING_GAP_US after the previous one replaces it, and readings
// spanning less than MIN_SPAN_US give no rate at all.
//
// Kept free of Arduino and CAN code so it can be tested on a computer.
class RpmEstimator {
  public:
    static const uint8_t HISTORY = 4;
    // How far past the newest reading the estimate may go.
    static const uint32_t MAX_EXTRAPOLATION_US = 100000UL;
    // Readings spread over longer than this are too old to give a rate.
    static const uint32_t MAX_HISTORY_SPAN_US = 500000UL;
    // Readings closer together than this count as one (the later one wins).
    static const uint32_t MIN_READING_GAP_US = 5000UL;
    // Readings spanning less than this are too close together to give a rate.
    static const uint32_t MIN_SPAN_US = 15000UL;
    // Highest RPM an OBD-II reading can express (65535 / 4).
    static const int32_t MAX_RPM = 16383;

    RpmEstimator() { reset(); }

    // Forgets all readings (e.g. when the car stops answering).
    void reset() {
      count = 0;
      next = 0;
    }

    // Adds a reading taken at time nowUs (from micros()). rpm is 0..16383.
    void add(int rpm, uint32_t nowUs) {
      if (count > 0) {
        uint8_t newest = (next + HISTORY - 1) % HISTORY;
        if (nowUs - times[newest] < MIN_READING_GAP_US) {
          times[newest] = nowUs;
          rpms[newest] = (int16_t)rpm;
          return;
        }
      }
      times[next] = nowUs;
      rpms[next] = (int16_t)rpm;
      next = (next + 1) % HISTORY;
      if (count < HISTORY) {
        count++;
      }
    }

    // Estimated RPM at time nowUs. Without at least two usable readings, the
    // newest reading (or fallback if there is none) is returned unchanged.
    int32_t estimate(uint32_t nowUs, int32_t fallback) const {
      if (count == 0) {
        return fallback;
      }
      uint8_t newest = (next + HISTORY - 1) % HISTORY;
      int32_t latest = rpms[newest];
      if (count < 2) {
        return latest;
      }
      uint8_t oldest = (next + HISTORY - count) % HISTORY;
      uint32_t span = times[newest] - times[oldest];
      if (span < MIN_SPAN_US || span > MAX_HISTORY_SPAN_US) {
        return latest;
      }
      uint32_t age = nowUs - times[newest];
      if (age > MAX_EXTRAPOLATION_US) {
        age = MAX_EXTRAPOLATION_US;
      }
      // Fits in 32 bits: |rpm difference| <= 16383, age <= 100000.
      int32_t delta = ((int32_t)rpms[newest] - (int32_t)rpms[oldest]) * (int32_t)age / (int32_t)span;
      int32_t rpm = latest + delta;
      if (rpm < 0) return 0;
      if (rpm > MAX_RPM) return MAX_RPM;
      return rpm;
    }

  private:
    uint32_t times[HISTORY];  // micros(), wraps every ~71 minutes; differences stay correct
    int16_t rpms[HISTORY];
    uint8_t count;
    uint8_t next;
};

#endif
