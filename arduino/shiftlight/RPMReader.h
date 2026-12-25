#ifndef RPMReader_h
#define RPMReader_h

#include <SPI.h>
#include "mcp_can.h"
#include "RpmEstimator.h"

class RPMReader {
  private:
    MCP_CAN CAN;
    volatile int currentRpm;
    byte intPin;
    static volatile bool canMsgReceived;
    unsigned long lastRequest;
    unsigned long lastResponse;
    bool answered;  // an RPM response arrived since the last request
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
    // Called for every RPM answer, with the CAN ID of the control unit that
    // sent it and the micros() time it was handled (for RPM recording).
    void setReadingListener(void (*listener)(unsigned long canId, int rpm, unsigned long micros)) {
      readingListener = listener;
    }

  private:
    static void MCP_ISR();
    void requestRPM();
};

#endif