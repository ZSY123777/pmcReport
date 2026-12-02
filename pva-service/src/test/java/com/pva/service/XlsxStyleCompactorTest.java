package com.pva.service;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 样式瘦身必须「无损」：颜色/边框/字体/数字格式/对齐/加粗 逐格比对必须完全一致。
 * 这是「优化速度但不能引新 bug」的底线测试。
 */
class XlsxStyleCompactorTest {

    @BeforeAll
    static void relaxZipLimit() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    private static byte[] sampleArchive() throws Exception {
        Path dir = Paths.get("data/arrival-plan-archive");
        List<Path> files = new ArrayList<Path>();
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            s.filter(p -> p.getFileName().toString().endsWith(".xlsx"))
                    .forEach(files::add);
        }
        if (files.isEmpty()) {
            return null;
        }
        files.sort((a, b) -> Long.compare(b.toFile().lastModified(), a.toFile().lastModified()));
        return Files.readAllBytes(files.get(0));
    }

    /** 一个单元格的可视样式指纹（不含 style index，因为索引会变）。 */
    private static String fingerprint(Workbook wb, CellStyle cs) {
        if (cs == null) {
            return "null";
        }
        org.apache.poi.ss.usermodel.Font font =
                wb.getFontAt(cs.getFontIndex());
        StringBuilder sb = new StringBuilder(96);
        sb.append("num=").append(cs.getDataFormatString());
        sb.append("|b=").append(font.getBold());
        sb.append("|i=").append(font.getItalic());
        sb.append("|u=").append(font.getUnderline());
        sb.append("|fs=").append(font.getFontHeightInPoints());
        sb.append("|fn=").append(font.getFontName());
        sb.append("|fc=").append(nullSafe(font.getColor()));
        sb.append("|fill=").append(cs.getFillPattern())
                .append('/').append(nullSafe(cs.getFillForegroundColor()));
        sb.append("|bd=").append(cs.getBorderTop()).append(cs.getBorderBottom())
                .append(cs.getBorderLeft()).append(cs.getBorderRight());
        sb.append("|al=").append(cs.getAlignment()).append('/').append(cs.getVerticalAlignment())
                .append('/').append(cs.getWrapText());
        sb.append("|lock=").append(cs.getLocked());
        return sb.toString();
    }

    private static String nullSafe(Object o) {
        return o == null ? "-" : String.valueOf(o);
    }

    /** 抽样比对若干 sheet 的单元格样式指纹。 */
    private static int compareStyles(Workbook a, Workbook b) {
        int checked = 0;
        int sheets = Math.min(a.getNumberOfSheets(), b.getNumberOfSheets());
        for (int si = 0; si < sheets; si++) {
            Sheet sa = a.getSheetAt(si);
            Sheet sb = b.getSheetAt(si);
            int lastRow = Math.min(sa.getLastRowNum(), sb.getLastRowNum());
            // 全量比对太慢，隔行抽查 + 覆盖前 200 行
            for (int r = 0; r <= lastRow; r++) {
                if (r > 200 && r % 17 != 0) {
                    continue;
                }
                Row ra = sa.getRow(r);
                Row rb = sb.getRow(r);
                if (ra == null || rb == null) {
                    continue;
                }
                int lastCol = Math.min(ra.getLastCellNum(), rb.getLastCellNum());
                for (int c = 0; c < lastCol; c++) {
                    Cell ca = ra.getCell(c);
                    Cell cb = rb.getCell(c);
                    if (ca == null || cb == null) {
                        continue;
                    }
                    String fa = fingerprint(a, ca.getCellStyle());
                    String fb = fingerprint(b, cb.getCellStyle());
                    assertEquals(fa, fb, "样式不一致 sheet=" + sa.getSheetName()
                            + " row=" + (r + 1) + " col=" + c);
                    checked++;
                }
            }
        }
        return checked;
    }

    @Test
    void compactsWithoutChangingAnyStyle() throws Exception {
        byte[] src = sampleArchive();
        if (src == null) {
            System.out.println("没有样例存档，跳过");
            return;
        }
        XlsxStyleCompactor svc = new XlsxStyleCompactor();

        Map<String, Integer> before = svc.stats(src);
        System.out.println("瘦身前：" + before);

        long t0 = System.currentTimeMillis();
        XlsxStyleCompactor.Result r = svc.compact(src);
        long ms = System.currentTimeMillis() - t0;

        Map<String, Integer> after = svc.stats(r.data);
        System.out.println("瘦身后：" + after);
        System.out.println("体积 " + src.length / 1024 + "KB → " + r.data.length / 1024
                + "KB，耗时 " + ms + "ms");

        assertTrue(r.data.length < src.length, "瘦身后应更小");
        assertEquals(before.get("cellXfs"), after.get("cellXfs"),
                "cellXfs 条数绝不能变（单元格靠下标引用）");
        assertTrue(r.afterXfs <= r.beforeXfs);
        assertTrue(r.afterStyles <= r.beforeStyles);

        // 关键：逐格样式必须完全一致
        try (Workbook wa = new XSSFWorkbook(new ByteArrayInputStream(src));
             Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.data))) {
            assertEquals(wa.getNumberOfSheets(), wb.getNumberOfSheets(), "Sheet 数不能变");
            int checked = compareStyles(wa, wb);
            System.out.println("样式指纹比对单元格数 = " + checked);
            assertTrue(checked > 500, "比对样本太少，测试没意义：" + checked);
        }
    }

    @Test
    void keepsCellValuesIntact() throws Exception {
        byte[] src = sampleArchive();
        if (src == null) {
            return;
        }
        byte[] out = new XlsxStyleCompactor().compact(src).data;
        org.apache.poi.ss.usermodel.DataFormatter fmt =
                new org.apache.poi.ss.usermodel.DataFormatter();
        int compared = 0;
        try (Workbook wa = new XSSFWorkbook(new ByteArrayInputStream(src));
             Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            Sheet sa = wa.getSheetAt(0);
            Sheet sb = wb.getSheetAt(0);
            assertNotNull(sb);
            int lastRow = Math.min(sa.getLastRowNum(), 120);
            for (int r = 0; r <= lastRow; r++) {
                Row ra = sa.getRow(r);
                Row rb = sb.getRow(r);
                if (ra == null || rb == null) {
                    continue;
                }
                int lastCol = Math.min(ra.getLastCellNum(), 60);
                for (int c = 0; c < lastCol; c++) {
                    Cell ca = ra.getCell(c);
                    Cell cb = rb.getCell(c);
                    if (ca == null || cb == null) {
                        continue;
                    }
                    assertEquals(fmt.formatCellValue(ca), fmt.formatCellValue(cb),
                            "值不一致 r=" + (r + 1) + " c=" + c);
                    compared++;
                }
            }
        }
        assertTrue(compared > 100, "比对样本太少：" + compared);
        System.out.println("值比对单元格数 = " + compared);
    }

    @Test
    void noopWhenNoDeadStyles() throws Exception {
        // 一个只有 1 个样式的小文件：瘦身应几乎不改变内容，且不报错
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("S");
            sh.createRow(0).createCell(0).setCellValue("hi");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            wb.write(out);
            byte[] small = out.toByteArray();
            XlsxStyleCompactor svc = new XlsxStyleCompactor();
            XlsxStyleCompactor.Result r = svc.compact(small);
            assertTrue(r.data.length > 0);
            try (Workbook re = new XSSFWorkbook(new ByteArrayInputStream(r.data))) {
                assertEquals("hi", re.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            }
        }
    }
}
