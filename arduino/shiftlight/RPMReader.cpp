// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

#include "RPMReader.h"

RPMReader::RPMReader(byte csPin, byte intPin) : CAN(csPin), intPin(intPin) {
  currentRpm = -1;
  lastRequest = 0;
  lastResponse = 0;
  answered = false;
  statsStart = 0;
  requestCount = answerCount = failedCount = 0;
  requestRate = answerRate = failedRate = 0;
  readingListener = nullptr;
  forgetSource();
}

void RPMReader::forgetSource() {
  sourceId = 0;
  sourceSince = 0;
  lastEngineCheck = 0;
  direct = false;
  directFailed = false;
}

// Uses this unit's answers from now on. Readings from different units must not
// be mixed in the estimator, so its history starts afresh.
void RPMReader::useSource(unsigned long canId, unsigned long now) {
  sourceId = canId;
  sourceSince = now;
  lastEngineCheck = now;
  direct = false;
  directFailed = false;
  estimator.reset();
}

bool RPMReader::init() {
  if (CAN.begin(MCP_STDEXT, CAN_500KBPS, MCP_8MHZ) == CAN_OK) {
    // Accept only OBD-II answers (standard IDs 0x7E8-0x7EF) into the receive
    // buffers. Everything else the car sends, a lot with the engine running,
    // is dropped by the MCP2515 itself. Standard IDs go in bits 16-26 here;
    // the low 16 bits (first two data bytes) are not compared.
    const unsigned long ANSWER_MASK = 0x07F80000UL;
    const unsigned long ANSWER_FILTER = 0x07E80000UL;
    CAN.init_Mask(0, 0, ANSWER_MASK);
    CAN.init_Filt(0, 0, ANSWER_FILTER);
    CAN.init_Filt(1, 0, ANSWER_FILTER);
    CAN.init_Mask(1, 0, ANSWER_MASK);
    for (byte f = 2; f <= 5; f++) {
      CAN.init_Filt(f, 0, ANSWER_FILTER);
    }
    pinMode(intPin, INPUT_PULLUP);
    CAN.setMode(MCP_NORMAL);
    return true;
  }
  // Keep running without CAN so the LEDs can still be programmed and simulated.
  return false;
}

void RPMReader::requestRPM() {
  // Mode 01, PID 0C = RPM
  byte txData[8] = {0x02, 0x01, 0x0C, 0, 0, 0, 0, 0};
  // While a unit other than the engine is used, ask all units now and then,
  // so the engine is noticed when it answers (e.g. it started up later).
  unsigned long now = millis();
  bool engineCheck = direct && sourceId != ENGINE_ID && now - lastEngineCheck >= ENGINE_CHECK_MS;
  if (engineCheck) {
    lastEngineCheck = now;
  }
  unsigned long id = direct && !engineCheck ? sourceId - 8 : BROADCAST_ID;
  if (CAN.sendMsgBuf(id, 0, 8, txData) == CAN_OK) {
    requestCount++;
  } else {
    failedCount++;
  }
}

int RPMReader::getCurrentRpm() {
  if (currentRpm <= 0) {
    return currentRpm;
  }
  return (int)estimator.estimate(micros(), currentRpm);
}

void RPMReader::loop() {
  unsigned long statsNow = millis();
  if (statsNow - statsStart >= 1000) {
    requestRate = requestCount;
    answerRate = answerCount;
    failedRate = failedCount;
    requestCount = answerCount = failedCount = 0;
    statsStart += 1000;
    if (statsNow - statsStart >= 1000) {
      // loop() was not called for a while: start counting afresh.
      statsStart = statsNow;
    }
  }

  // Read received frames whenever INT is low. Checking the level, not waiting
  // for a falling edge, matters: if messages arrive before the first check (a
  // busy bus at power on, e.g. a restart while the engine is cranking), INT is
  // already low and no edge ever comes, so an edge interrupt would never fire.
  if (digitalRead(intPin) == LOW) {

    long unsigned rxId;
    unsigned char len;
    unsigned char buf[8];

    while (CAN.checkReceive() == CAN_MSGAVAIL) {
      if (CAN.readMsgBuf(&rxId, &len, buf) == CAN_OK) {

        // Filter for RPM responses
        if (rxId >= 0x7E8 && rxId <= 0x7EF) {
          if (len >= 5 && buf[1] == 0x41 && buf[2] == 0x0C) {
            handleAnswer(rxId & 0x1FFFFFFFUL, ((buf[3] * 256) + buf[4]) / 4);
          }
        }

      }
    }
  }

  unsigned long now = millis();

  // No answer from the ECU for a while (engine/ignition off): report 0 RPM
  if (currentRpm > 0 && now - lastResponse > RESPONSE_TIMEOUT_MS) {
    currentRpm = 0;
    estimator.reset();
  }
  // The chosen unit does not answer when asked directly: ask all units again.
  if (direct && now - lastResponse > DIRECT_TIMEOUT_MS) {
    direct = false;
    directFailed = true;
  }
  // The chosen unit stopped answering (ignition off): choose again from
  // whichever units answer next.
  if (sourceId != 0 && now - lastResponse > RESPONSE_TIMEOUT_MS) {
    forgetSource();
  }

  // Ask again as soon as the car has answered (at most every
  // MIN_REQUEST_INTERVAL_MS), or after RETRY_INTERVAL_MS without an answer.
  unsigned long sinceRequest = now - lastRequest;
  if ((answered && sinceRequest >= MIN_REQUEST_INTERVAL_MS) || sinceRequest >= RETRY_INTERVAL_MS) {
    requestRPM();
    lastRequest = now;
    answered = false;
  }
}

void RPMReader::handleAnswer(unsigned long canId, int rpm) {
  unsigned long us = micros();
  unsigned long now = millis();
  answerCount++;
  if (readingListener != nullptr) {
    // Every answer is recorded, also from the units that are not used.
    readingListener(canId, rpm, us);
  }
  bool engineReturns = canId == ENGINE_ID && sourceId != ENGINE_ID;
  bool sourceSilent = sourceId != 0 && canId != sourceId && now - lastResponse > FAILOVER_MS;
  if (sourceId == 0 || engineReturns || sourceSilent) {
    // First answer, the engine after another unit, or a unit that still
    // answers while the chosen one has gone quiet.
    useSource(canId, now);
  }
  if (canId != sourceId) {
    return;
  }
  // Ask the chosen unit directly: at once for the engine, and for another unit
  // only once the engine has had time to answer the broadcast.
  if (!direct && !directFailed && (sourceId == ENGINE_ID || now - sourceSince >= ENGINE_WAIT_MS)) {
    direct = true;
  }
  currentRpm = rpm;
  lastResponse = now;
  answered = true;
  estimator.add(rpm, us);
}
