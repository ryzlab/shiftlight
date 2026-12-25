// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

#ifndef RPMReader_h
#define RPMReader_h

#include <SPI.h>
#include "mcp_can.h"
#include "RpmEstimator.h"

class RPMReader {
  private:
    MCP_CAN CAN;
    volatile int currentRpm;
    byte intPin;  // MCP2515 INT: low while a received message waits to be read
    unsigned long lastRequest;
    unsigned long lastResponse;
    bool answered;  // an RPM response arrived since the last request
    // Several control units may answer the broadcast request, with slightly
    // different values (a Toyota hybrid: four, three of them in 32 RPM steps).
    // Only one of them is used: the engine (ENGINE_ID) if it answers, else the
    // first that answered. 0 = none chosen yet. If the chosen unit falls
    // silent while others answer, one of them takes over; while a unit other
    // than the engine is used, all units are asked every ENGINE_CHECK_MS so
    // the engine takes over again as soon as it answers.
    unsigned long sourceId;
    unsigned long sourceSince;  // when the unit was chosen
    unsigned long lastEngineCheck;
    // Once chosen, the request goes to that unit only (its request ID is the
    // answer ID - 8), so the others stay quiet. If it does not answer that way,
    // requests go back to all units, still using only the chosen one.
    bool direct;
    bool directFailed;
    RpmEstimator estimator;
    // Requests and answers counted in the current second, and the totals of the
    // last full second, for the desktop app's "stats" command.
    unsigned long statsStart;
    uint16_t requestCount, answerCount, failedCount;
    uint16_t requestRate, answerRate, failedRate;
    void (*readingListener)(unsigned long canId, int rpm, unsigned long micros);
    // A new request is sent as soon as the previous one is answered, but no
    // more often than this, to keep the load on the car's CAN bus down.
    static const unsigned long MIN_REQUEST_INTERVAL_MS = 20;
    // If the car does not answer, the request is repeated after this long.
    static const unsigned long RETRY_INTERVAL_MS = 100;
    // No answer for this long (ignition off): report 0 RPM.
    static const unsigned long RESPONSE_TIMEOUT_MS = 1000;
    // The engine's answer ID on 11-bit OBD-II.
    static const unsigned long ENGINE_ID = 0x7E8;
    static const unsigned long BROADCAST_ID = 0x7DF;
    // Other units answering are only chosen after waiting this long for the engine.
    static const unsigned long ENGINE_WAIT_MS = 1000;
    // A unit asked directly that stays silent this long is asked via broadcast again.
    static const unsigned long DIRECT_TIMEOUT_MS = 300;
    // Another unit takes over when the chosen one has been silent this long
    // (longer than DIRECT_TIMEOUT_MS plus a retry, so a unit that only ignores
    // direct requests is not replaced).
    static const unsigned long FAILOVER_MS = 600;
    // How often all units are asked while a unit other than the engine is used.
    static const unsigned long ENGINE_CHECK_MS = 2000;

  public:
    // Creates an instance of RPMReader
    RPMReader(byte csPin, byte intPin);
    // Call this once to initialize. Returns false if the CAN controller did not start.
    bool init();
    // Call this as often as needed to get the current RPM: the latest reading,
    // extrapolated to now from the recent rate of change (see RpmEstimator).
    // -1 until the first reading.
    int getCurrentRpm();
    // Call this to update the RPM from CAN-bus
    void loop();
    // The latest RPM answer from the car, not extrapolated; -1 until the first one.
    int lastReading() const { return currentRpm; }
    // Counts over the last full second: requests sent to the car, RPM answers
    // received, and requests the CAN controller could not send (nobody on the
    // bus acknowledged them, e.g. CAN-H/CAN-L not connected or the wrong speed).
    uint16_t requestsPerSecond() const { return requestRate; }
    uint16_t answersPerSecond() const { return answerRate; }
    uint16_t failedPerSecond() const { return failedRate; }
    // The CAN ID of the control unit whose answers are used (0 = none yet),
    // and whether requests go to it alone.
    unsigned long sourceCanId() const { return sourceId; }
    bool directRequests() const { return direct; }
    // Called for every RPM answer, with the CAN ID of the control unit that
    // sent it and the micros() time it was handled (for RPM recording).
    void setReadingListener(void (*listener)(unsigned long canId, int rpm, unsigned long micros)) {
      readingListener = listener;
    }

  private:
    void requestRPM();
    void handleAnswer(unsigned long canId, int rpm);
    void forgetSource();
    void useSource(unsigned long canId, unsigned long now);
};

#endif