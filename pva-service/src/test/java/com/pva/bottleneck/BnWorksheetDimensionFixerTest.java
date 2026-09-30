package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BnWorksheetDimensionFixerTest {

    @Test
    void expandsStaleA1Dimension() {
        String xml = "<worksheet><dimension ref=\"A1\"/><sheetData>"
                + "<row r=\"10\"><c r=\"B10\"/><c r=\"DZ562\"/></row>"
                + "</sheetData></worksheet>";
        String out = new String(BnWorksheetDimensionFixer.fix(xml.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        assertTrue(out.contains("dimension ref=\"B10:DZ562\""), out);
    }
}
