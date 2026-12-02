package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把界面上编辑过的单元格写回 xlsx。
 *
 * <p>设计原则：</p>
 * <ul>
 *   <li><b>只改值，不碰样式</b>：写值用 POI 的 setCellValue，原单元格的
 *       边框/底色/字体/合并全部保留 —— 这正是「像 Excel 保存那样」的关键。</li>
 *   <li><b>只写改过的格子</b>：前端只提交 dirty 单元格，避免整表重写。</li>
 *   <li><b>行号用 rowMap 还原</b>：过滤视图里「界面第 5 行」可能是
 *       「Excel 第 137 行」，必须按映射表换算。</li>
 *   <li><b>只允许改本人行</b>：后端二次校验采购列，防止越权。</li>
 * </ul>
 */
@Slf4j
@Service
public class ArrivalPlanCellWriter {

    /** 一条编辑记录。 */
    public static class Edit {
        /** Luckysheet 行下标（0-based，界面上看到的行） */
        public int row;
        /** 列下标（0-based） */
        public int col;
        /** 新值（字符串；null/空串表示清空） */
        public String value;
    }

    /** 保存结果。 */
    public static class SaveResult {
        public byte[] bytes;
        public int written;
        public List<String> skipped = new ArrayList<String>();
    }

    /**
     * 把编辑写回工作簿字节。
     *
     * @param xlsx      原始文件字节
     * @param sheetName 目标 sheet
     * @param edits     编辑列表
     * @param rowMap    过滤视图的行号映射（新行下标 → 原行号 0-based）；null 表示恒等
     * @param viewer    登录人（会取中文名）；null 表示不校验（管理员/上传人）
     */
    public SaveResult apply(byte[] xlsx, String sheetName, List<Edit> edits,
                            List<Integer> rowMap, String viewer) throws Exception {
        SaveResult result = new SaveResult();
        if (edits == null || edits.isEmpty()) {
            result.bytes = xlsx;
            return result;
        }
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        boolean checkOwner = me != null && !me.isEmpty();

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                throw new IllegalArgumentException("找不到这个 Sheet：" + sheetName);
            }

            DataFormatter fmt = new DataFormatter();
            int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(sheet, fmt);
            int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(sheet, headerRow, fmt);

            // 合并区摊平（采购列跨行合并时下面几行值为空）
            Map<Integer, String> mergedOwner = new LinkedHashMap<Integer, String>();
            if (checkOwner && ownerCol >= 0) {
                for (org.apache.poi.ss.util.CellRangeAddress range : sheet.getMergedRegions()) {
                    if (ownerCol < range.getFirstColumn() || ownerCol > range.getLastColumn()) {
                        continue;
                    }
                    String v = ownerOf(sheet.getRow(range.getFirstRow()), ownerCol, fmt);
                    if (v.isEmpty()) {
                        continue;
                    }
                    for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                        mergedOwner.put(r, v);
                    }
                }
            }

            for (Edit e : edits) {
                if (e == null || e.row < 0 || e.col < 0) {
                    continue;
                }
                int realRow = e.row;
                // 行号模式：界面行号 == Excel 行号（0-based），直接使用
                if (realRow <= headerRow) {
                    result.skipped.add("第" + (realRow + 1) + "行是表头，不可改");
                    continue;
                }
                if (checkOwner && ownerCol >= 0) {
                    String owner = ownerValueOf(sheet, realRow, ownerCol, fmt, mergedOwner);
                    if (owner.isEmpty()
                            || !ArrivalPlanArchiveFilter.plainName(owner).equalsIgnoreCase(me)) {
                        result.skipped.add("第" + (realRow + 1) + "行不是你的（采购="
                                + (owner.isEmpty() ? "空" : owner) + "）");
                        continue;
                    }
                }
                if (ownerCol >= 0 && e.col == ownerCol) {
                    result.skipped.add("第" + (realRow + 1) + "行的采购列不可改");
                    continue;
                }

                Row row = sheet.getRow(realRow);
                if (row == null) {
                    row = sheet.createRow(realRow);
                }
                Cell cell = row.getCell(e.col);
                if (cell == null) {
                    cell = row.createCell(e.col);
                }
                writeValue(cell, e.value);
                result.written++;
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream(
                    Math.max(8192, xlsx.length / 2));
            wb.write(bos);
            result.bytes = bos.toByteArray();
        }
        log.info("单元格写回完成 sheet={} 提交={} 写入={} 跳过={}",
                sheetName, edits.size(), result.written, result.skipped.size());
        return result;
    }

    /** 按值类型写入：数字写数字，其余写字符串；空值清空内容但保留样式。 */
    private static void writeValue(Cell cell, String value) {
        if (value == null || value.isEmpty()) {
            cell.setBlank();
            return;
        }
        String s = value.trim();
        if (s.matches("-?\\d+(\\.\\d+)?")) {
            try {
                cell.setCellValue(Double.parseDouble(s));
                return;
            } catch (NumberFormatException ignore) {
                // 落到字符串
            }
        }
        cell.setCellValue(s);
    }

    private static String ownerOf(Row row, int ownerCol, DataFormatter fmt) {
        if (row == null || ownerCol < 0) {
            return "";
        }
        Cell c = row.getCell(ownerCol);
        if (c == null) {
            return "";
        }
        CellType t = c.getCellType();
        if (t == CellType.FORMULA) {
            t = c.getCachedFormulaResultType();
        }
        if (t == CellType.NUMERIC) {
            double d = c.getNumericCellValue();
            return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
        }
        String s = fmt.formatCellValue(c);
        return s == null ? "" : s.trim();
    }

    /** 取采购值，兼容 =C9 这种沿用上一行的公式。 */
    private static String ownerValueOf(Sheet sheet, int rowIdx, int col, DataFormatter fmt,
                                       Map<Integer, String> mergedOwner) {
        if (mergedOwner != null && mergedOwner.containsKey(rowIdx)) {
            return mergedOwner.get(rowIdx);
        }
        return traceUp(sheet, rowIdx, col, fmt, 0);
    }

    /** 递归向上追溯同行引用公式，最多 50 层。 */
    private static String traceUp(Sheet sheet, int rowIdx, int col, DataFormatter fmt, int depth) {
        if (depth > 50 || rowIdx < 0) {
            return "";
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        String text = ownerOf(row, col, fmt);
        if (!text.isEmpty()) {
            return text;
        }
        // 缓存为空：可能是 =C9 这类公式，尝试往上找
        if (cell.getCellType() != CellType.FORMULA) {
            return "";
        }
        String f;
        try {
            f = cell.getCellFormula();
        } catch (Exception e) {
            return "";
        }
        if (f == null) {
            return "";
        }
        // 去掉 = 和 $ 后再匹配，兼容 C2 / $C$2
        String ref = f.replace("=", "").replace("$", "").trim()
                .toUpperCase(java.util.Locale.ROOT);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^([A-Z]+)(\\d+)$").matcher(ref);
        if (!m.matches()) {
            return "";
        }
        int refCol = 0;
        for (int i = 0; i < m.group(1).length(); i++) {
            refCol = refCol * 26 + (m.group(1).charAt(i) - 'A' + 1);
        }
        refCol -= 1;
        int refRow = Integer.parseInt(m.group(2)) - 1;
        if (refCol != col || refRow >= rowIdx) {
            return "";
        }
        return traceUp(sheet, refRow, col, fmt, depth + 1);
    }
}