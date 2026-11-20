package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 分机种 Sheet 名：必须保留完整机种名，不能把前缀型号截掉。 */
class BnSheetNameForModelTest {

    /** 现场反馈：12.8T NPO 8DR8 ILS ICA,688,POC 被截成 " NPO 8DR8 ILS ICA,688,POC"。 */
    @Test
    void keepsFullNameUnder31() {
        String model = "12.8T NPO 8DR8 ILS ICA,688,POC";
        String sheet = BnExcelRef.sheetNameForModel(model);
        assertEquals(model, sheet, "30 字的机种名要完整保留（Excel 上限 31）");
        assertTrue(sheet.startsWith("12.8T"), "前缀型号不能被切掉: " + sheet);
        assertTrue(sheet.length() <= BnExcelRef.EXCEL_SHEET_NAME_MAX, sheet);
    }

    @Test
    void otherRealNamesAllIntact() {
        String[] names = {
                "1.6T FR4+ 6km,TFLN,666",
                "6.4T NPO 4DR8 ILS,655",
                "e7 NPO ILS Gen1,Sipho,688",
                " NPO ILS Gen1.1,Sipho,688",
                "800G OSFP CDGR4+ Gen2"
        };
        for (String n : names) {
            assertEquals(n.trim(), BnExcelRef.sheetNameForModel(n), n);
        }
    }

    /** 超过 31 字才截断，且保留开头（型号在前面）。 */
    @Test
    void truncatesOnlyBeyondExcelLimit() {
        String longName = "12.8T NPO 8DR8 ILS ICA,688,POC EXTRA-LONG-TAIL";
        String sheet = BnExcelRef.sheetNameForModel(longName);
        assertEquals(BnExcelRef.EXCEL_SHEET_NAME_MAX, sheet.length(), sheet);
        assertTrue(sheet.startsWith("12.8T NPO"), "超长截断也应保留开头: " + sheet);
    }

    /** 非法字符替换为下划线，末尾/开头空白去掉。 */
    @Test
    void illegalCharsReplaced() {
        assertEquals("A_B_C", BnExcelRef.sheetNameForModel("A/B:C"));
        assertEquals("机型", BnExcelRef.sheetNameForModel("   "));
    }
}
