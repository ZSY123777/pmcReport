package com.pva.service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** PVA_QuarterlyFeePgRule Excel 导出 / 全表替换导入 */
final class QuarterlyReportFeePgRuleExcel {

    static final int TOP_SORT_MAX = 5;

    private static final String[] HEADERS = {
        "产品组", "TOP排序", "项目汇总", "项目合并", "备注"
    };

    private QuarterlyReportFeePgRuleExcel() {}

    static byte[] export(List<Map<String, Object>> rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("项目分布规则");
            Row h = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                h.createCell(i).setCellValue(HEADERS[i]);
            }
            int r = 1;
            for (Map<String, Object> row : rows) {
                Row data = sheet.createRow(r++);
                data.createCell(0).setCellValue(str(row.get("BucketLabel")));
                data.createCell(1).setCellValue(intVal(row.get("TopSort")));
                data.createCell(2).setCellValue(str(row.get("ProjectSummary")));
                data.createCell(3).setCellValue(str(row.get("ProjectMerge")));
                data.createCell(4).setCellValue(str(row.get("Remark")));
            }
            for (int i = 0; i < HEADERS.length; i++) {
                sheet.autoSizeColumn(i);
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    static List<Map<String, Object>> parse(InputStream in) throws Exception {
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sheet == null) {
                return List.of();
            }
            Row header = sheet.getRow(0);
            if (header == null) {
                throw new IllegalArgumentException("Excel 缺少表头行");
            }
            Map<String, Integer> col = mapHeader(header, fmt);
            if (!col.containsKey("bucketLabel") || !col.containsKey("projectSummary")) {
                throw new IllegalArgumentException("表头须含：产品组、TOP排序、项目汇总（或 BucketLabel / ProjectSummary）");
            }
            List<Map<String, Object>> out = new ArrayList<>();
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlankRow(row, fmt, col)) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("bucketLabel", cell(row, col.get("bucketLabel"), fmt));
                m.put("topSort", parseTopSort(cell(row, col.get("topSort"), fmt)));
                m.put("projectSummary", cell(row, col.get("projectSummary"), fmt));
                if (col.containsKey("projectMerge")) {
                    m.put("projectMerge", cell(row, col.get("projectMerge"), fmt));
                } else {
                    m.put("projectMerge", "");
                }
                if (col.containsKey("remark")) {
                    m.put("remark", cell(row, col.get("remark"), fmt));
                }
                out.add(m);
            }
            return out;
        }
    }

    private static Map<String, Integer> mapHeader(Row header, DataFormatter fmt) {
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < header.getLastCellNum(); i++) {
            String raw = fmt.formatCellValue(header.getCell(i)).trim();
            if (raw.isEmpty()) {
                continue;
            }
            String key = normalizeHeader(raw);
            if (key != null) {
                col.put(key, i);
            }
        }
        return col;
    }

    private static String normalizeHeader(String h) {
        String s = h.trim().toLowerCase();
        if ("产品组".equals(h) || "bucketlabel".equals(s) || "分组名".equals(h)) {
            return "bucketLabel";
        }
        if ("top排序".equals(h) || "topsort".equals(s)) {
            return "topSort";
        }
        if ("项目汇总".equals(h) || "projectsummary".equals(s)) {
            return "projectSummary";
        }
        if ("项目合并".equals(h) || "projectmerge".equals(s)) {
            return "projectMerge";
        }
        if ("备注".equals(h) || "remark".equals(s)) {
            return "remark";
        }
        return null;
    }

    private static int parseTopSort(String s) {
        if (s == null || s.trim().isEmpty()) {
            return 1;
        }
        try {
            int n = (int) Double.parseDouble(s.trim());
            if (n < 1 || n > TOP_SORT_MAX) {
                throw new IllegalArgumentException("TOP排序须为 1~" + TOP_SORT_MAX + "，实际: " + s);
            }
            return n;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("TOP排序无效: " + s);
        }
    }

    private static boolean isBlankRow(Row row, DataFormatter fmt, Map<String, Integer> col) {
        for (Integer idx : col.values()) {
            String v = cell(row, idx, fmt);
            if (v != null && !v.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String cell(Row row, Integer colIdx, DataFormatter fmt) {
        if (colIdx == null) {
            return "";
        }
        Cell c = row.getCell(colIdx);
        return c == null ? "" : fmt.formatCellValue(c).trim();
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static int intVal(Object v) {
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
