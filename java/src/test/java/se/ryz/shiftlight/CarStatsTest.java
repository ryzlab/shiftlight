package se.ryz.shiftlight;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CarStatsTest {

    private static String describe(String json) {
        JsonObject stats = JsonParser.parseString(json).getAsJsonObject();
        return ArduinoLink.describeCarStats(stats);
    }

    @Test
    void carAnswering() {
        assertEquals("Car: 42 requests/s · 41 answers/s · 3150 rpm",
                describe("{\"ok\":true,\"can\":true,\"requests\":42,\"answers\":41,\"failed\":0,\"rpm\":3150}"));
    }

    @Test
    void carNotAnswering() {
        assertEquals("Car: 10 requests/s · 0 answers/s · no answer from the car",
                describe("{\"ok\":true,\"can\":true,\"requests\":10,\"answers\":0,\"failed\":0,\"rpm\":-1}"));
    }

    @Test
    void requestsNotSent() {
        assertEquals("Car: 0 requests/s · 0 answers/s · 9 not sent (CAN bus not connected?)",
                describe("{\"ok\":true,\"can\":true,\"requests\":0,\"answers\":0,\"failed\":9,\"rpm\":-1}"));
    }

    @Test
    void noCanBoard() {
        assertEquals("Car: CAN board not found",
                describe("{\"ok\":true,\"can\":false,\"requests\":0,\"answers\":0,\"failed\":0,\"rpm\":-1}"));
    }
}
