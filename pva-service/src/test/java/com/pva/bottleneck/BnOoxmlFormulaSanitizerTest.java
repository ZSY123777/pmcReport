package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOoxmlFormulaSanitizerTest {

    @Test
    void injectThenResanitizeKeepsPlantArray() {
        String raw = "LET(plants,{\"1000\",\"2000\",\"5000\"},flag,\"是\",rd,1,mfg,0,rd+mfg)";
        String injected = BnOoxmlFormulaSanitizer.formatFormulaBodyForXmlStorage(raw);
        String logical = BnOoxmlFormulaSanitizer.decodeFormulaBodyFromXml(injected);
        String resanitized = BnOoxmlFormulaSanitizer.prepareFormulaBodyForResanitize(logical);
        assertTrue(resanitized.contains("{\"1000\",\"2000\",\"5000\"}"), resanitized);
        assertFalse(resanitized.contains("_xlpm.\"2000\""), resanitized);
    }

    @Test
    void greaterThanEntityRoundTripKeepsOperator() {
        assertEquals("A1>=0", BnOoxmlFormulaSanitizer.decodeFormulaBodyFromXml("A1&gt;=0"));
        assertEquals("A1>0", BnOoxmlFormulaSanitizer.decodeFormulaBodyFromXml("A1&gt;0"));
        String stored = BnOoxmlFormulaSanitizer.formatFormulaBodyForXmlStorage(
                "IFERROR(IF(SUMPRODUCT((H1&gt;0)*(EOMONTH(H1,0)&gt;=TODAY())),1,0),0)");
        assertFalse(stored.contains(">;"), stored);
        assertTrue(stored.contains("H1>0"), stored);
        assertTrue(stored.contains("_xlfn.EOMONTH"), stored);
    }
}
