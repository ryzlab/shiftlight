// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import org.junit.jupiter.api.Test;

import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RpmRecorderTest {

    @Test
    void writesReadingsAndFramesAsCsv() throws Exception {
        StringWriter out = new StringWriter();
        RpmRecorder r = new RpmRecorder(out);
        r.accept("{\"r\":[5000000,2024,845]}");
        r.accept("{\"f\":[5003120,847]}");
        r.accept("{\"r\":[5020500,2025,1900]}");
        assertEquals("time_ms,kind,can_id,rpm\n"
                + "0.000,reading,7E8,845\n"
                + "3.120,frame,,847\n"
                + "20.500,reading,7E9,1900\n", out.toString().replace("\r\n", "\n"));
        assertEquals(2, r.readings());
        assertEquals(1, r.frames());
    }

    @Test
    void undoesMicrosWrap() throws Exception {
        StringWriter out = new StringWriter();
        RpmRecorder r = new RpmRecorder(out);
        r.accept("{\"r\":[4294967000,2024,900]}");
        r.accept("{\"r\":[704,2024,901]}");   // 1000 us later, after micros() wrapped
        assertEquals("1.000,reading,7E8,901", out.toString().replace("\r\n", "\n").split("\n")[2]);
    }

    @Test
    void skipsGarbledLines() throws Exception {
        StringWriter out = new StringWriter();
        RpmRecorder r = new RpmRecorder(out);
        r.accept("{\"r\":[12,");
        r.accept("{\"f\":[\"x\"]}");
        r.accept("{\"f\":[100,850]}");
        assertEquals(1, r.frames());
        assertEquals(0, r.readings());
    }
}
