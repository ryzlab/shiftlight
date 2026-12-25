#include "RPMReader.h"

volatile bool RPMReader::canMsgReceived = false;

RPMReader::RPMReader(byte csPin, byte intPin) : CAN(csPin), intPin(intPin) {
  currentRpm = -1;
  lastRequest = 0;
  lastResponse = 0;
  answered = false;
  statsStart = 0;
  requestCount = answerCount = failedCount = 0;
  requestRate = answerRate = failedRate = 0;
  readingListener = nullptr;
}

bool RPMReader::init() {
  if (CAN.begin(MCP_STDEXT, CAN_500KBPS, MCP_8MHZ) == CAN_OK) {
    CAN.setMode(MCP_NORMAL);
    delay(100);

    // Attach INT pin
    pinMode(intPin, INPUT);
    attachInterrupt(digitalPinToInterrupt(intPin), RPMReader::MCP_ISR, FALLING);
    return true;
  }
  // Keep running without CAN so the LEDs can still be programmed and simulated.
  return false;
}

void RPMReader::requestRPM() {
  // Mode 01, PID 0C = RPM
  byte txData[8] = {0x02, 0x01, 0x0C, 0, 0, 0, 0, 0};
  if (CAN.sendMsgBuf(0x7DF, 0, 8, txData) == CAN_OK) {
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

  // Handle incoming CAN frames
  if (canMsgReceived) {
    canMsgReceived = false;

    long unsigned rxId;
    unsigned char len;
    unsigned char buf[8];

    while (CAN.checkReceive() == CAN_MSGAVAIL) {
      if (CAN.readMsgBuf(&rxId, &len, buf) == CAN_OK) {

        // Filter for RPM responses
        if (rxId >= 0x7E8 && rxId <= 0x7EF) {
          if (len >= 5 && buf[1] == 0x41 && buf[2] == 0x0C) {
            int rpm = ((buf[3] * 256) + buf[4]) / 4;
            currentRpm = rpm;
            lastResponse = millis();
            answered = true;
            answerCount++;
            unsigned long us = micros();
            estimator.add(rpm, us);
            if (readingListener != nullptr) {
              readingListener(rxId & 0x1FFFFFFFUL, rpm, us);
            }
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

  // Ask again as soon as the car has answered (at most every
  // MIN_REQUEST_INTERVAL_MS), or after RETRY_INTERVAL_MS without an answer.
  unsigned long sinceRequest = now - lastRequest;
  if ((answered && sinceRequest >= MIN_REQUEST_INTERVAL_MS) || sinceRequest >= RETRY_INTERVAL_MS) {
    requestRPM();
    lastRequest = now;
    answered = false;
  }
}

// Interrupt service routine
void RPMReader::MCP_ISR() {
  canMsgReceived = true;
}



