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

  private:
    static void MCP_ISR();
    void requestRPM();
};

#endif