#ifndef RPMReader_h
#define RPMReader_h

#include <SPI.h>
#include "mcp_can.h"

class RPMReader {
  private:
    MCP_CAN CAN;
    volatile int currentRpm;
    byte intPin;
    static volatile bool canMsgReceived;
    long pollInterval;
    unsigned long lastRequest;
    unsigned long lastResponse;
    static const unsigned long RESPONSE_TIMEOUT_MS = 1000;

  public:
    // Creates an instance of RPMReader
    RPMReader(byte csPin, byte intPin);
    // Call this once to initialize. Returns false if the CAN controller did not start.
    bool init();
    // Call this as often as needed to get the current RPM
    int getCurrentRpm();
    // Call this to update the RPM from CAN-bus
    void loop();

  private:
    static void MCP_ISR();
    void requestRPM();
};

#endif