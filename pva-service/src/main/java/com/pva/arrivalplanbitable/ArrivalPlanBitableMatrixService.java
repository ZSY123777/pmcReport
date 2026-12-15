package com.pva.arrivalplanbitable;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
public class ArrivalPlanBitableMatrixService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ArrivalPlanBitableStore store;

    public ArrivalPlanBitableMatrixService(ArrivalPlanBitableStore store) {
        this.store = store;
    }

    public Map<String, Object> buildMatrix() {
        List<ArrivalPlanBitableStore.ArrivalPlanBitableRow> rows = store.loadAll();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        List<ArrivalPlanBitablePeriods.DataColumn> columns =
                ArrivalPlanBitablePeriods.buildFixedTwelveMonthColumns(today);
        Set<String> fixedKeys = new LinkedHashSet<>();
        for (ArrivalPlanBitablePeriods.DataColumn col : columns) {
            fixedKeys.add(col.key);
        }

        Map<String, Map<String, BigDecimal>> pivot = new TreeMap<>();
        for (ArrivalPlanBitableStore.ArrivalPlanBitableRow r : rows) {
            String key = ArrivalPlanBitablePeriods.columnKeyForStoredRow(r);
            if (key.isEmpty() || !fixedKeys.contains(key)) {
                continue;
            }
            Map<String, BigDecimal> line = pivot.computeIfAbsent(r.partNo, k -> new LinkedHashMap<>());
            line.merge(key, r.quantity, BigDecimal::add);
        }

        List<Map<String, Object>> matrixRows = new ArrayList<>();
        for (Map.Entry<String, Map<String, BigDecimal>> e : pivot.entrySet()) {
            Map<String, Object> line = new LinkedHashMap<>();
            String pn = e.getKey();
            line.put("aux", "到料计划 - " + pn);
            line.put("partNo", pn);
            Map<String, Object> values = new LinkedHashMap<>();
            for (ArrivalPlanBitablePeriods.DataColumn col : columns) {
                BigDecimal v;
                if (col.isMonthSummary()) {
                    // 月汇总 = 该月各周段合计（直接算值，不依赖前端/Excel 公式）
                    v = BigDecimal.ZERO;
                    for (String srcKey : col.sourceKeys) {
                        v = v.add(e.getValue().getOrDefault(srcKey, BigDecimal.ZERO));
                    }
                } else {
                    v = e.getValue().getOrDefault(col.key, BigDecimal.ZERO);
                }
                values.put(col.key, v);
            }
            line.put("values", values);
            matrixRows.add(line);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("periods", ArrivalPlanBitablePeriods.toJsonPeriods(columns));
        out.put("rows", matrixRows);
        out.put("rowCount", matrixRows.size());
        out.put("rawRowCount", rows.size());
        out.put("lastSync", store.lastSync());
        return out;
    }

    public String exportXlsxFileName() {
        int seq = store.successfulSyncCountToday() + 1;
        return ArrivalPlanBitableExportNames.xlsxName(LocalDate.now(ZoneId.of("Asia/Shanghai")), seq);
    }

    public String exportXlsxFileNameForNotify(int sequenceOfDay) {
        return ArrivalPlanBitableExportNames.xlsxName(
                LocalDate.now(ZoneId.of("Asia/Shanghai")), sequenceOfDay);
    }

    public byte[] exportXlsx() throws Exception {
        Map<String, Object> matrix = buildMatrix();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> periods = (List<Map<String, Object>>) matrix.get("periods");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) matrix.get("rows");

        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ArrivalPlanBitableExportLayout.SHEET_NAME);
            XSSFCellStyle header = headerStyle(wb);
            XSSFCellStyle monthHeader = monthHeaderStyle(wb);
            XSSFCellStyle textBody = bodyTextStyle(wb);
            XSSFCellStyle numBody = bodyNumStyle(wb);

            int periodStartCol = 2;
            int lastCol = periodStartCol + Math.max(periods.size(), 1) - 1;

            Row rowYear = sheet.createRow(0);
            Row rowWeek = sheet.createRow(1);
            setHeaderCell(rowYear, 0, "辅助列", header);
            setHeaderCell(rowWeek, 0, "辅助列", header);
            setHeaderCell(rowYear, 1, "料号", header);
            setHeaderCell(rowWeek, 1, "料号", header);
            sheet.addMergedRegion(new CellRangeAddress(0, 1, 0, 0));
            sheet.addMergedRegion(new CellRangeAddress(0, 1, 1, 1));

            int weekEndCol = periodStartCol - 1;
            int monthGroupStart = -1;
            int monthGroupEnd = -1;
            for (Map<String, Object> p : periods) {
                if ("month".equals(String.valueOf(p.get("kind")))) {
                    monthGroupEnd = periodStartCol + ((Number) p.get("colNo")).intValue() - 1;
                    if (monthGroupStart < 0) {
                        monthGroupStart = monthGroupEnd;
                    }
                } else {
                    weekEndCol = periodStartCol + ((Number) p.get("colNo")).intValue() - 1;
                }
            }

            // 周列：第 1 行按年份合并
            int col = periodStartCol;
            String lastYear = null;
            int yearMergeStart = col;
            for (Map<String, Object> p : periods) {
                boolean monthCol = "month".equals(String.valueOf(p.get("kind")));
                String year = String.valueOf(p.get("year"));
                String label = String.valueOf(p.get("displayLabel"));
                setHeaderCell(rowYear, col, "", header);
                if (monthCol) {
                    int y = Integer.parseInt(year);
                    int m = ((Number) p.get("month")).intValue();
                    setMonthHeaderCell(rowWeek, col, y, m, monthHeader);
                } else {
                    setHeaderCell(rowWeek, col, label, header);
                }
                if (monthCol) {
                    col++;
                    continue;
                }
                if (!year.equals(lastYear)) {
                    if (lastYear != null && col - 1 >= yearMergeStart) {
                        setHeaderCell(rowYear, yearMergeStart, lastYear, header);
                        if (col - 1 > yearMergeStart) {
                            sheet.addMergedRegion(new CellRangeAddress(0, 0, yearMergeStart, col - 1));
                        }
                    }
                    yearMergeStart = col;
                    lastYear = year;
                }
                col++;
            }
            if (lastYear != null && weekEndCol >= yearMergeStart) {
                setHeaderCell(rowYear, yearMergeStart, lastYear, header);
                if (weekEndCol > yearMergeStart) {
                    sheet.addMergedRegion(new CellRangeAddress(0, 0, yearMergeStart, weekEndCol));
                }
            }

            // 月汇总列：第 1 行合并成「月度汇总」
            if (monthGroupStart >= 0) {
                setHeaderCell(rowYear, monthGroupStart, "月度汇总", header);
                for (int mc = monthGroupStart + 1; mc <= monthGroupEnd; mc++) {
                    setHeaderCell(rowYear, mc, "", header);
                }
                if (monthGroupEnd > monthGroupStart) {
                    sheet.addMergedRegion(new CellRangeAddress(0, 0, monthGroupStart, monthGroupEnd));
                }
            }

            int r = 2;
            for (Map<String, Object> line : rows) {
                Row data = sheet.createRow(r++);
                setTextCell(data, 0, String.valueOf(line.get("aux")), textBody);
                setTextCell(data, 1, String.valueOf(line.get("partNo")), textBody);
                @SuppressWarnings("unchecked")
                Map<String, Object> values = (Map<String, Object>) line.get("values");
                int c = periodStartCol;
                for (Map<String, Object> p : periods) {
                    String pk = String.valueOf(p.get("key"));
                    Object raw = values == null ? null : values.get(pk);
                    BigDecimal v = raw instanceof BigDecimal ? (BigDecimal) raw : parseBD(raw);
                    Cell cell = data.createCell(c++);
                    cell.setCellStyle(v == null || v.compareTo(BigDecimal.ZERO) == 0 ? textBody : numBody);
                    if (v != null && v.compareTo(BigDecimal.ZERO) != 0) {
                        cell.setCellValue(qtyAsLong(v));
                    }
                }
            }
            sheet.createFreezePane(periodStartCol, 2);
            sheet.setColumnWidth(0, 6000);
            sheet.setColumnWidth(1, 4000);
            for (int ci = periodStartCol; ci <= lastCol; ci++) {
                sheet.setColumnWidth(ci, 3200);
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static long qtyAsLong(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP).longValue();
    }

    private static void setHeaderCell(Row row, int col, String text, XSSFCellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellStyle(style);
        if (text != null && !text.isEmpty()) {
            cell.setCellValue(text);
        }
    }

    /** 月汇总表头：单元格值为月初日期，显示为 Jan-27（与瓶颈导出/到料计划库一致）。 */
    private static void setMonthHeaderCell(Row row, int col, int year, int month, XSSFCellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellStyle(style);
        Date firstOfMonth = Date.from(LocalDate.of(year, month, 1).atStartOfDay(ZONE).toInstant());
        cell.setCellValue(firstOfMonth);
    }

    private static void setTextCell(Row row, int col, String text, XSSFCellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellStyle(style);
        if (text != null && !text.isEmpty()) {
            cell.setCellValue(text);
        }
    }

    private static XSSFCellStyle headerStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setBold(true);
        f.setColor(IndexedColors.WHITE.getIndex());
        s.setFont(f);
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 0x5B, (byte) 0x9B, (byte) 0xD5}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        thinBorder(s);
        return s;
    }

    /** 与瓶颈/需求汇总导出一致：英文月缩写 + 连字符 + 两位年 */
    private static final String FMT_MONTH_HEADER = "[$-409]mmm\\-yy;@";

    private static XSSFCellStyle monthHeaderStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = headerStyle(wb);
        DataFormat df = wb.createDataFormat();
        s.setDataFormat(df.getFormat(FMT_MONTH_HEADER));
        return s;
    }

    private static XSSFCellStyle bodyTextStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        thinBorder(s);
        return s;
    }

    private static XSSFCellStyle bodyNumStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        DataFormat df = wb.createDataFormat();
        s.setDataFormat(df.getFormat("#,##0"));
        s.setAlignment(HorizontalAlignment.RIGHT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        thinBorder(s);
        return s;
    }

    private static void thinBorder(XSSFCellStyle s) {
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
        s.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        s.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        s.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        s.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
    }

    private static BigDecimal parseBD(Object raw) {
        if (raw == null) {
            return BigDecimal.ZERO;
        }
        if (raw instanceof BigDecimal) {
            return (BigDecimal) raw;
        }
        try {
            return new BigDecimal(String.valueOf(raw));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }
}