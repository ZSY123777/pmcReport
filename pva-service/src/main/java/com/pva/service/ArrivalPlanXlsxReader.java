package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 解析上传的 xlsx。
 *
 * <p>原先用正则直接啃 sheet XML，只要文件是 Excel/WPS 另存的（sharedStrings 索引、
 * 富文本、自闭合标签、多 worksheet 顺序等任一不同）就会读错列，进而在导入时把所有行
 * 误判成「新增行」疯狂插行。这里统一改用 POI，按单元格类型取值。</p>
 */
public final class ArrivalPlanXlsxReader {

    private ArrivalPlanXlsxReader() {
    }

    /** 解析出来的行（0=表头行；每行按列索引存值，缺失列为 null） */
    public static final class Parsed {
        public List<List<String>> rows = new ArrayList<>();
    }

    /** colLetter -> 0-based 列号 */
    static int colOf(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            n = n * 26 + (Character.toUpperCase(letters.charAt(i)) - 'A' + 1);
        }
        return n - 1;
    }

    public static Parsed parse(byte[] bytes) throws IOException {
        Parsed p = new Parsed();
        if (bytes == null || bytes.length == 0) {
            throw new IOException("上传的文件是空的");
        }
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = pickSheet(wb);
            if (sheet == null) {
                throw new IOException("xlsx 里没有工作表");
            }
            DataFormatter fmt = new DataFormatter();
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                List<String> line = new ArrayList<>();
                if (row != null) {
                    int lastCol = Math.max(row.getLastCellNum(), 0);
                    for (int c = 0; c < lastCol; c++) {
                        line.add(cellText(row.getCell(c), fmt));
                    }
                }
                p.rows.add(line);
            }
            return p;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("解析 xlsx 失败：" + e.getMessage(), e);
        }
    }

    /** 第一个可见的非空工作表（跳过隐藏的公式源表） */
    private static Sheet pickSheet(Workbook wb) {
        Sheet firstNonNull = null;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            if (s == null || wb.isSheetHidden(i) || wb.isSheetVeryHidden(i)) {
                continue;
            }
            if (s.getPhysicalNumberOfRows() == 0) {
                continue;
            }
            if (firstNonNull == null) {
                firstNonNull = s;
            }
            // 到料计划表：A 列表头是「项目」
            Row hdr = s.getRow(0);
            if (hdr != null) {
                String a0 = cellText(hdr.getCell(0), new DataFormatter());
                if (a0.contains("项目")) {
                    return s;
                }
            }
        }
        return firstNonNull;
    }

    /** 数值去掉多余的 .0；日期按 yyyy/M/d 还原（表头周区间可能被 Excel 存成日期） */
    private static String cellText(Cell cell, DataFormatter fmt) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            if (DateUtil.isCellDateFormatted(cell)) {
                try {
                    java.util.Date dt = cell.getDateCellValue();
                    java.time.LocalDate ld = dt.toInstant()
                            .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                    return ld.getYear() + "/" + ld.getMonthValue() + "/" + ld.getDayOfMonth();
                } catch (Exception ignore) {
                    // 落到数字
                }
            }
            return ArrivalPlanXlsx.numText(d);
        }
        if (type == CellType.STRING) {
            String s = cell.getStringCellValue();
            return s == null ? "" : s.trim();
        }
        if (type == CellType.BOOLEAN) {
            return cell.getBooleanCellValue() ? "TRUE" : "FALSE";
        }
        if (type == CellType.BLANK) {
            return "";
        }
        // 兜底（ERROR 等）：统一走公共实现，避免公式被读成 "C13" 这类文本
        return ArrivalPlanArchiveFilter.cellText(cell, fmt);
    }
}
