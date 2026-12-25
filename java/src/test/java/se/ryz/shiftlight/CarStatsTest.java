// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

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

    @Test
    void showsControlUnitUsed() {
        assertEquals("Car: 50 requests/s · 50 answers/s · 1312 rpm from 7E8",
                describe("{\"ok\":true,\"can\":true,\"requests\":50,\"answers\":50,\"failed\":0,\"rpm\":1312,\"source\":2024,\"direct\":true}"));
        assertEquals("Car: 48 requests/s · 192 answers/s · 1312 rpm from 7EB (asking all units)",
                describe("{\"ok\":true,\"can\":true,\"requests\":48,\"answers\":192,\"failed\":0,\"rpm\":1312,\"source\":2027,\"direct\":false}"));
    }
}
