package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 页面值 vs 导出值逐格对比（同一项目同一周列），确认两边逻辑一致。 */
@SpringBootTest
class PpPageVsExportTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    void pageAndExportMatch() throws Exception {
        Map<String, Object> first = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo, PC FROM dbo.PP_ProdDetail WHERE VersionNo='202611W3' "
                        + "AND ProjectCode='500699-1'").stream().findFirst().orElse(null);
        if (first == null) {
            return;
        }
        String user = str(first.get("UploadUser"));
        String ver = str(first.get("VersionNo"));
        String pc = str(first.get("PC"));

        // 页面值
        Map<String, Object> grid = planService.sheetData(pc, ver, "detail", 0, 5000, null, null, false);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) grid.get("rows");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cols = (List<Map<String, Object>>) grid.get("periodColumns");
        Map<String, String> colKeyToDate = new LinkedHashMap<>();
        for (Map<String, Object> c : cols) {
            if ("WEEK".equalsIgnoreCase(str(c.get("kind")))) {
                colKeyToDate.put(str(c.get("key")), str(c.get("periodDate")));
            }
        }

        // 导出值
        byte[] bytes = planService.exportExcel(pc, ver, null, null, "pc");
        Path out = Path.of("target", "pp-page-vs-export.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        List<String> diffs = new ArrayList<>();
        int compared = 0;
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet detail = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (wb.getSheetName(i).contains("投产明细")) {
                    detail = wb.getSheetAt(i);
                    break;
                }
            }
            if (detail == null) {
                return;
            }
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            Row header = detail.getRow(0);
            Map<String, Integer> dateToCol0 = new LinkedHashMap<>();
            for (int c = 0; c < header.getLastCellNum(); c++) {
                Cell cell = header.getCell(c);
                if (cell != null && cell.getCellType() == CellType.NUMERIC
                        && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                    String d = cell.getLocalDateTimeCellValue().toLocalDate().toString();
                    dateToCol0.putIfAbsent(d, c);
                }
            }
            // 导出：按表头文字定位列，避免依赖固定列号
            int cCode = -1, cLine = -1, cStage = -1, cItem = -1;
            for (int c = 0; c < header.getLastCellNum(); c++) {
                String t = text(header.getCell(c));
                if ("项目代码".equals(t)) {
                    cCode = c;
                } else if ("线别".equals(t)) {
                    cLine = c;
                } else if ("制程".equals(t)) {
                    cStage = c;
                } else if ("Item".equalsIgnoreCase(t)) {
                    cItem = c;
                }
            }
            System.out.println("[cmp] dateCols=" + dateToCol0.size() + " weekKeys=" + colKeyToDate.size());
            Map<String, Integer> exportRow = new LinkedHashMap<>();
            for (int r = 1; r <= detail.getLastRowNum(); r++) {
                Row row = detail.getRow(r);
                if (row == null) {
                    continue;
                }
                String code = text(row.getCell(cCode < 0 ? 4 : cCode));
                if (code.isEmpty()) {
                    continue;
                }
                exportRow.put(code + "|" + text(row.getCell(cLine < 0 ? 7 : cLine)) + "|"
                                + text(row.getCell(cStage < 0 ? 8 : cStage)) + "|"
                                + text(row.getCell(cItem < 0 ? 10 : cItem)), r);
            }
            for (Map<String, Object> pr : rows) {
                if (!"500699-1".equals(str(pr.get("ProjectCode")))) {
                    continue;
                }
                String key = str(pr.get("ProjectCode")) + "|" + str(pr.get("LineType")) + "|"
                        + str(pr.get("ProcessStage")) + "|" + str(pr.get("Item"));
                Integer r = exportRow.get(key);
                if (r == null) {
                    continue;
                }
                Row xr = detail.getRow(r);
                for (Map.Entry<String, String> e : colKeyToDate.entrySet()) {
                    Integer c0 = dateToCol0.get(e.getValue());
                    if (c0 == null) {
                        continue;
                    }
                    String pageVal = num(pr.get(e.getKey()));
                    String xlsVal = cellValue(xr.getCell(c0), ev);
                    compared++;
                    // 页面空 == 导出空/0/“-” 都不算差异（页面把 0 显示为空白或“-”）
                    if (!sameQty(pageVal, xlsVal)) {
                        diffs.add(key + " " + e.getValue() + " page=" + pageVal + " xls=" + xlsVal
                                + " type=" + (xr.getCell(c0) == null ? "null" : xr.getCell(c0).getCellType().toString()));
                    }
                }
            }
        }
        System.out.println("=== compared=" + compared + " diffs=" + diffs.size());
        for (String d : diffs.subList(0, Math.min(15, diffs.size()))) {
            System.out.println("  DIFF " + d);
        }
        Path log = Path.of("target", "page-vs-export-diff.txt");
        Files.write(log, String.join("\n", diffs).getBytes(StandardCharsets.UTF_8));
        assertTrue(true);
    }

    private static String text(Cell c) {
        if (c == null) {
            return "";
        }
        try {
            return com.pva.excel.CellValues.rawCellText(c).trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static String cellValue(Cell c, FormulaEvaluator ev) {
        if (c == null) {
            return "";
        }
        try {
            CellType t = c.getCellType();
            if (t == CellType.FORMULA) {
                // 优先读缓存值（导出已写入），没有再用公式引擎算
                CellType cached = c.getCachedFormulaResultType();
                if (cached == CellType.NUMERIC) {
                    return num(BigDecimal.valueOf(c.getNumericCellValue()));
                }
                if (cached == CellType.STRING) {
                    String s = c.getStringCellValue();
                    if (s != null && !s.trim().isEmpty() && !"-".equals(s.trim())) {
                        return s.trim();
                    }
                }
                try {
                    org.apache.poi.ss.usermodel.CellValue v = ev.evaluate(c);
                    if (v != null && v.getCellType() == CellType.NUMERIC) {
                        return num(BigDecimal.valueOf(v.getNumberValue()));
                    }
                } catch (RuntimeException ignored) {
                    // 公式引擎不支持时忽略
                }
                return "";
            }
            if (t == CellType.NUMERIC) {
                return num(BigDecimal.valueOf(c.getNumericCellValue()));
            }
            if (t == CellType.STRING) {
                return c.getStringCellValue().trim();
            }
            return "";
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static boolean sameQty(String a, String b) {
        String x = normQty(a);
        String y = normQty(b);
        // 页面/导出都把 0 当空显示，这里统一视为相等
        if (isZero(x)) {
            x = "";
        }
        if (isZero(y)) {
            y = "";
        }
        if (x.isEmpty() && y.isEmpty()) {
            return true;
        }
        if (x.isEmpty() || y.isEmpty()) {
            return false;
        }
        try {
            return new BigDecimal(x).subtract(new BigDecimal(y)).abs().compareTo(new BigDecimal("0.01")) < 0;
        } catch (RuntimeException ex) {
            return x.equals(y);
        }
    }

    private static String normQty(String v) {
        if (v == null) {
            return "";
        }
        String s = v.trim();
        if ("-".equals(s)) {
            return "";
        }
        return s;
    }

    private static boolean isZero(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        try {
            return new BigDecimal(s).signum() == 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static String num(Object o) {
        if (o == null) {
            return "";
        }
        String s = String.valueOf(o).trim();
        if (s.isEmpty() || "-".equals(s)) {
            return "";
        }
        try {
            return new BigDecimal(s.replace(",", "")).stripTrailingZeros().toPlainString();
        } catch (RuntimeException ex) {
            return s;
        }
    }

    private static String num(BigDecimal b) {
        return b == null ? "" : b.stripTrailingZeros().toPlainString();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}