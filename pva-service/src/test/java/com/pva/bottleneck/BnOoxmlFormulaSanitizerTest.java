package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 落盘公式必须把 LET/FILTER/XLOOKUP 等新函数补成 {@code _xlfn.*}，
 * 否则 Excel 打开整片 #NAME?（曾因"性能优化"跳过该正则导致全表报错）。
 */
class BnOoxmlFormulaSanitizerTest {

    @Test
    void letGetsXlfnPrefix() {
        String out = BnOoxmlFormulaSanitizer.prepareForStorage("LET(x,1,x+1)");
        assertTrue(out.startsWith("_xlfn.LET("), out);
        assertFalse(out.contains("(_xlfn.LET"), out);
        assertTrue(out.contains("_xlpm.x"), "LET 变量须带 _xlpm 前缀: " + out);
    }

    @Test
    void ifsAndEomonthGetXlfnPrefix() {
        assertTrue(BnOoxmlFormulaSanitizer.prepareForStorage("IFS(A1=1,2)")
                .startsWith("_xlfn.IFS("));
        assertTrue(BnOoxmlFormulaSanitizer.prepareForStorage("IFERROR(EOMONTH(A1,0),0)")
                .contains("_xlfn.EOMONTH("));
    }

    @Test
    void alreadyPrefixedNotDoubled() {
        String out = BnOoxmlFormulaSanitizer.prepareForStorage("_xlfn.LET(x,1,x)");
        assertFalse(out.contains("_xlfn._xlfn."), out);
        assertTrue(out.startsWith("_xlfn.LET("), out);
    }

    @Test
    void plainSumifsUntouched() {
        String src = "IFERROR(SUMIFS('RD总需求'!$Z$3:$Z$11546,'RD总需求'!$F$3:$F$11546,$N8),0)";
        String out = BnOoxmlFormulaSanitizer.prepareForStorage(src);
        assertFalse(out.contains("_xlfn."), out);
    }
}
