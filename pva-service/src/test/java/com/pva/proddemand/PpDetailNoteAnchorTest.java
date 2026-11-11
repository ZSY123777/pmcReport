package com.pva.proddemand;

import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 批注单元：库里一条批注 → 导出格子上一个批注，批注框钉在格子旁边。 */
class PpDetailNoteAnchorTest {

    @Test
    void everyMarkedNoteIsOnItsCell() throws Exception {
        Map<String, String> marks = new LinkedHashMap<>();
        marks.put("241\t52", "可靠性回归验证 减少机台");
        marks.put("10\t3", "另一条批注");

        byte[] raw;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            XSSFSheet sheet = wb.createSheet("投产明细（填写）");
            sheet.createRow(240).createCell(51).setCellValue(87);
            sheet.createRow(9).createCell(2).setCellValue(1);
            PpDetailNotes.writeMarked(sheet, marks);
            wb.write(bos);
            raw = bos.toByteArray();
        }
        byte[] finished = PpExportZipPost.finish(raw);

        String comments = partContaining(finished, "xl/comments");
        String vml = partContaining(finished, "vmlDrawing");

        assertTrue(comments.contains("可靠性回归验证 减少机台"), comments);
        assertTrue(comments.contains("另一条批注"), comments);
        assertTrue(comments.contains("ref=\"AZ241\""), comments);
        assertTrue(comments.contains("ref=\"C10\""), comments);

        // 批注框钉在格子右侧：x:Anchor 从 col0+1 开始
        assertTrue(vml.contains("<x:Row>240</x:Row>"), vml);
        assertTrue(vml.contains("<x:Column>51</x:Column>"), vml);
        assertTrue(vml.contains("52, 15, 240, 10, 55, 15, 244, 16"), vml);
        assertTrue(vml.contains("<x:Row>9</x:Row>"), vml);
        assertTrue(vml.contains("<x:Column>2</x:Column>"), vml);
        // Excel 画框只认 style 里的 margin/width/height，必须有
        assertTrue(vml.contains("margin-left:"), vml);
        assertTrue(vml.contains("margin-top:"), vml);
        assertTrue(vml.contains("width:"), vml);
        assertTrue(vml.contains("height:"), vml);
        assertFalse(vml.contains("1, 15, 0, 2, 3, 15, 3, 16"), vml);
    }

    private static String partContaining(byte[] xlsx, String namePart) throws Exception {
        StringBuilder all = new StringBuilder();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().contains(namePart)) {
                    all.append(new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        return all.toString();
    }
}
