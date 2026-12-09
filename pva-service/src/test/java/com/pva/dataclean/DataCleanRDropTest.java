package com.pva.dataclean;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 验证 r 坐标省略真的生效（合成一个小 sheet）。 */
class DataCleanRDropTest {

    @Test
    void consecutiveCellsLoseRAttr() throws Exception {
        String xml = "<?xml version=\"1.0\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetData>"
                + "<row r=\"1\"><c r=\"A1\" s=\"1\"><v>1</v></c><c r=\"B1\" s=\"1\"><v>2</v></c>"
                + "<c r=\"D1\" s=\"1\"><v>4</v></c></row>"
                + "<row r=\"2\"><c r=\"A2\" s=\"1\"><v>1</v></c><c r=\"B2\" s=\"1\"><v>2</v></c></row>"
                + "</sheetData></worksheet>";
        DataCleanXlsxService svc = new DataCleanXlsxService();
        java.lang.reflect.Method m = DataCleanXlsxService.class.getDeclaredMethod(
                "cleanWorksheet", java.io.InputStream.class, java.io.OutputStream.class,
                String.class, int[].class);
        m.setAccessible(true);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        m.invoke(svc, new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),
                bos, "s", new int[]{0, 0, 0, 0, 0});
        String out = new String(bos.toByteArray(), StandardCharsets.UTF_8);
        System.out.println(out);
        // A1/B1/A2/B2 连续（含行首 A 列）→ 省略；D1 跳列 → 保留 r
        assertTrue(out.contains("<row r=\"1\"><c s=\"1\"><v>1</v></c><c s=\"1\"><v>2</v></c>"),
                "consecutive dropped");
        assertTrue(out.contains("<c r=\"D1\""), "D1 keeps r");
    }
}
