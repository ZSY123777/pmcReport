package com.poi.workorder;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellCopyPolicy;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 工单导出：后端 POI 生成 xlsx。工单号合并来自 M 列格式刷（复制样式和合并区域，不改 A 列已有值）。
 */
@Service
public class WorkOrderExcelExportService {

    private static final int FORMAT_SOURCE_COL = 12;
    private static final String[] WEBFETCH2_HEADERS = {
            "工单号", "Process", "Type", "Input", "OutPut",
            "1st Yield", "Final Yield", "Online", "IPR", "NG Offline", "Exc OutPut"
    };
    private static final String[] WEBFETCH_HEADERS = {
            "工单号", "Process", "Type", "Sub process",
            "Pit Time", "Outbound", "Input", "Final OutPut", "1st Yield", "Final Yield"
    };
    private static final String[] UPLOAD_LIST_HEADERS = {"序号", "工单号", "状态", "错误信息"};

    public ResponseEntity<byte[]> export(String pageType, List<WorkOrderBatchJobItemView> items,
                                         List<String> selectedOrderNos, String fileName) throws Exception {
        return export(pageType, items, selectedOrderNos, null, fileName);
    }

    /**
     * @param selectedOrderNos 勾选导出时的工单号；空则导出全部结果行
     * @param uploadedOrderNos 提交时上传的完整工单清单（「上传工单列表」sheet 留档）
     */
    public ResponseEntity<byte[]> export(String pageType, List<WorkOrderBatchJobItemView> items,
                                         List<String> selectedOrderNos, List<String> uploadedOrderNos,
                                         String fileName) throws Exception {
        List<WorkOrderBatchJobItemView> selected = filterItems(items, selectedOrderNos);
        List<String> uploadList = normalizeUploadedOrderNos(uploadedOrderNos, selected, items);
        if (selected.isEmpty() && uploadList.isEmpty()) {
            throw new IllegalArgumentException("没有可导出的内容");
        }
        boolean webFetch2 = "webFetch2".equalsIgnoreCase(pageType);
        int orderCol = 0;
        String name = StringUtils.hasText(fileName) ? fileName.trim() : "工单导出.xlsx";
        if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            name = name + ".xlsx";
        }

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle centerStyle = createCenterStyle(workbook);
            CellStyle pctStyle = createPercentStyle(workbook);

            writeUploadListSheet(workbook, headerStyle, uploadList, items);
            if (!selected.isEmpty()) {
                XSSFSheet dataSheet = workbook.createSheet("导出内容");
                writeDataSheet(dataSheet, headerStyle, pctStyle, selected, webFetch2, orderCol);
                mergeFormatSourceColumn(dataSheet, centerStyle, orderCol);
                formatPaintFromM(dataSheet, orderCol);
                applyWidthsAndHeader(dataSheet, headerStyle, webFetch2, orderCol);
            }

            return buildExcelResponse(workbook, name);
        }
    }

    private List<String> normalizeUploadedOrderNos(List<String> uploadedOrderNos,
                                                   List<WorkOrderBatchJobItemView> selected,
                                                   List<WorkOrderBatchJobItemView> allItems) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (uploadedOrderNos != null) {
            for (String orderNo : uploadedOrderNos) {
                if (StringUtils.hasText(orderNo)) {
                    set.add(orderNo.trim());
                }
            }
        }
        if (!set.isEmpty()) {
            return new ArrayList<>(set);
        }
        // 旧任务无 orderNos 时，退回结果行工单号，保证至少能留档
        List<WorkOrderBatchJobItemView> source = (allItems != null && !allItems.isEmpty()) ? allItems : selected;
        if (source != null) {
            for (WorkOrderBatchJobItemView item : source) {
                if (item != null && StringUtils.hasText(item.getOrderNo())) {
                    set.add(item.getOrderNo().trim());
                }
            }
        }
        return new ArrayList<>(set);
    }

    private List<WorkOrderBatchJobItemView> filterItems(List<WorkOrderBatchJobItemView> items, List<String> orderNos) {
        if (items == null) {
            return new ArrayList<>();
        }
        if (orderNos == null || orderNos.isEmpty()) {
            return new ArrayList<>(items);
        }
        Set<String> wanted = new LinkedHashSet<>();
        for (String orderNo : orderNos) {
            if (StringUtils.hasText(orderNo)) {
                wanted.add(orderNo.trim());
            }
        }
        List<WorkOrderBatchJobItemView> selected = new ArrayList<>();
        for (WorkOrderBatchJobItemView item : items) {
            if (item != null && wanted.contains(item.getOrderNo())) {
                selected.add(item);
            }
        }
        return selected;
    }

    private void writeUploadListSheet(XSSFWorkbook workbook, CellStyle headerStyle,
                                      List<String> uploadedOrderNos, List<WorkOrderBatchJobItemView> items) {
        XSSFSheet sheet = workbook.createSheet("上传工单列表");
        Row header = sheet.createRow(0);
        for (int i = 0; i < UPLOAD_LIST_HEADERS.length; i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(UPLOAD_LIST_HEADERS[i]);
            cell.setCellStyle(headerStyle);
        }
        Map<String, WorkOrderBatchJobItemView> byOrder = new java.util.HashMap<>();
        if (items != null) {
            for (WorkOrderBatchJobItemView item : items) {
                if (item != null && StringUtils.hasText(item.getOrderNo())) {
                    byOrder.putIfAbsent(item.getOrderNo().trim(), item);
                }
            }
        }
        int r = 1;
        for (String orderNo : uploadedOrderNos) {
            Row row = sheet.createRow(r);
            row.createCell(0).setCellValue(r);
            row.createCell(1).setCellValue(nullToEmpty(orderNo));
            WorkOrderBatchJobItemView item = byOrder.get(orderNo);
            if (item == null) {
                row.createCell(2).setCellValue("未执行");
                row.createCell(3).setCellValue("");
            } else {
                row.createCell(2).setCellValue(Boolean.TRUE.equals(item.getSuccess()) ? "成功" : "失败");
                row.createCell(3).setCellValue(nullToEmpty(item.getErrorMessage()));
            }
            r++;
        }
        sheet.setColumnWidth(0, 8 * 256);
        sheet.setColumnWidth(1, 16 * 256);
        sheet.setColumnWidth(2, 10 * 256);
        sheet.setColumnWidth(3, 48 * 256);
        sheet.createFreezePane(0, 1);
    }

    private void writeDataSheet(XSSFSheet sheet, CellStyle headerStyle, CellStyle pctStyle,
                                List<WorkOrderBatchJobItemView> items, boolean webFetch2, int orderCol) {
        String[] headers = webFetch2 ? WEBFETCH2_HEADERS : WEBFETCH_HEADERS;
        Row header = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }
        int r = 1;
        for (WorkOrderBatchJobItemView item : items) {
            List<Map<String, Object>> rows = item.getRows() == null ? new ArrayList<>() : item.getRows();
            if (rows.isEmpty()) {
                continue;
            }
            for (Map<String, Object> data : rows) {
                Row row = sheet.createRow(r++);
                if (webFetch2) {
                    row.createCell(0).setCellValue(nullToEmpty(item.getOrderNo()));
                    row.createCell(1).setCellValue(text(data, "process"));
                    row.createCell(2).setCellValue(text(data, "type"));
                    setNumeric(row.createCell(3), data.get("input"));
                    setNumeric(row.createCell(4), data.get("output"));
                    setPercent(row.createCell(5), data.get("firstYield"), pctStyle);
                    setPercent(row.createCell(6), data.get("finalYield"), pctStyle);
                    setNumeric(row.createCell(7), data.get("online"));
                    setNumeric(row.createCell(8), data.get("ipr"));
                    setNumeric(row.createCell(9), data.get("ngOffline"));
                    setNumeric(row.createCell(10), data.get("excOutput"));
                } else {
                    row.createCell(0).setCellValue(nullToEmpty(item.getOrderNo()));
                    row.createCell(1).setCellValue(text(data, "process"));
                    row.createCell(2).setCellValue(text(data, "type"));
                    row.createCell(3).setCellValue(text(data, "subProcess"));
                    setNumeric(row.createCell(4), data.get("pitTime"));
                    setNumeric(row.createCell(5), data.get("outbound"));
                    setNumeric(row.createCell(6), data.get("input"));
                    setNumeric(row.createCell(7), data.get("finalOutPut"));
                    setPercent(row.createCell(8), data.get("firstYield"), pctStyle);
                    setPercent(row.createCell(9), data.get("finalYield"), pctStyle);
                }
                ensureOrderValue(row, orderCol, item.getOrderNo());
            }
        }
        sheet.createFreezePane(0, 1);
    }

    private void mergeFormatSourceColumn(XSSFSheet sheet, CellStyle centerStyle, int orderCol) {
        int lastRow = sheet.getLastRowNum();
        if (lastRow < 1) {
            return;
        }
        int start = 1;
        while (start <= lastRow) {
            String orderNo = cellText(sheet, start, orderCol);
            int end = start;
            while (end + 1 <= lastRow && orderNo.equals(cellText(sheet, end + 1, orderCol))) {
                end++;
            }
            Row startRow = sheet.getRow(start);
            if (startRow == null) {
                startRow = sheet.createRow(start);
            }
            Cell source = startRow.getCell(FORMAT_SOURCE_COL);
            if (source == null) {
                source = startRow.createCell(FORMAT_SOURCE_COL);
            }
            source.setCellStyle(centerStyle);
            if (end > start) {
                for (int r = start + 1; r <= end; r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        row = sheet.createRow(r);
                    }
                    if (row.getCell(FORMAT_SOURCE_COL) == null) {
                        Cell blank = row.createCell(FORMAT_SOURCE_COL);
                        blank.setCellStyle(centerStyle);
                    }
                }
                sheet.addMergedRegion(new CellRangeAddress(start, end, FORMAT_SOURCE_COL, FORMAT_SOURCE_COL));
            }
            start = end + 1;
        }
    }

    /**
     * Excel「格式刷」在 POI 中的对应操作：以 M 列为源，把样式和合并区域刷到工单号列，不覆盖工单号值。
     */
    private void formatPaintFromM(XSSFSheet sheet, int destCol) {
        int lastRow = sheet.getLastRowNum();
        if (lastRow < 1) {
            return;
        }
        List<CellRangeAddress> sourceMerges = new ArrayList<>();
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstColumn() == FORMAT_SOURCE_COL && region.getLastColumn() == FORMAT_SOURCE_COL) {
                sourceMerges.add(region.copy());
            }
        }

        CellCopyPolicy paintPolicy = new CellCopyPolicy.Builder()
                .cellValue(false)
                .cellFormula(false)
                .cellStyle(true)
                .mergedRegions(false)
                .copyHyperlink(false)
                .rowHeight(false)
                .condenseRows(false)
                .mergeHyperlink(false)
                .build();

        for (int r = 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            Cell src = row.getCell(FORMAT_SOURCE_COL);
            Cell dest = row.getCell(destCol);
            if (!(src instanceof XSSFCell) || !(dest instanceof XSSFCell)) {
                continue;
            }
            ((XSSFCell) dest).copyCellFrom(src, paintPolicy);
        }

        for (CellRangeAddress source : sourceMerges) {
            CellRangeAddress painted = new CellRangeAddress(
                    source.getFirstRow(), source.getLastRow(), destCol, destCol);
            if (!containsMergedRegion(sheet, painted)) {
                sheet.addMergedRegion(painted);
            }
        }
    }

    private void applyWidthsAndHeader(XSSFSheet sheet, CellStyle headerStyle, boolean webFetch2, int orderCol) {
        if (webFetch2) {
            int[] widths = {16, 36, 10, 10, 10, 12, 12, 10, 8, 12, 12};
            for (int i = 0; i < widths.length; i++) {
                sheet.setColumnWidth(i, widths[i] * 256);
            }
        } else {
            int[] widths = {16, 18, 10, 18, 10, 10, 10, 14, 12, 12};
            for (int i = 0; i < widths.length; i++) {
                sheet.setColumnWidth(i, widths[i] * 256);
            }
        }
        sheet.setColumnWidth(orderCol, 16 * 256);
        sheet.setColumnWidth(FORMAT_SOURCE_COL, 12 * 256);
        Row header = sheet.getRow(0);
        if (header != null) {
            for (int i = 0; i < header.getLastCellNum(); i++) {
                Cell cell = header.getCell(i);
                if (cell != null) {
                    cell.setCellStyle(headerStyle);
                }
            }
        }
    }

    private CellStyle createHeaderStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(new byte[] {(byte) 0xC6, (byte) 0xEF, (byte) 0xCE}, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        Font font = workbook.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.DARK_GREEN.getIndex());
        style.setFont(font);
        return style;
    }

    private CellStyle createCenterStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    private CellStyle createPercentStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setDataFormat(workbook.createDataFormat().getFormat("0.00%"));
        style.setAlignment(HorizontalAlignment.CENTER);
        return style;
    }

    private void ensureOrderValue(Row row, int orderCol, String orderNo) {
        Cell cell = row.getCell(orderCol);
        if (cell == null) {
            cell = row.createCell(orderCol);
        }
        cell.setCellValue(nullToEmpty(orderNo));
    }

    private String cellText(XSSFSheet sheet, int rowIndex, int col) {
        Row row = sheet.getRow(rowIndex);
        if (row == null || row.getCell(col) == null) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            double num = cell.getNumericCellValue();
            if (num == Math.floor(num)) {
                return String.valueOf((long) num);
            }
            return String.valueOf(num);
        }
        return cell.getStringCellValue() == null ? "" : cell.getStringCellValue();
    }

    private boolean containsMergedRegion(XSSFSheet sheet, CellRangeAddress target) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress existing = sheet.getMergedRegion(i);
            if (existing.getFirstRow() == target.getFirstRow()
                    && existing.getLastRow() == target.getLastRow()
                    && existing.getFirstColumn() == target.getFirstColumn()
                    && existing.getLastColumn() == target.getLastColumn()) {
                return true;
            }
        }
        return false;
    }

    private void setNumeric(Cell cell, Object value) {
        Double num = toDouble(value);
        if (num != null) {
            cell.setCellValue(num);
        } else if (value != null) {
            cell.setCellValue(String.valueOf(value));
        } else {
            cell.setCellValue("");
        }
    }

    private void setPercent(Cell cell, Object value, CellStyle pctStyle) {
        Double num = toDouble(value);
        if (num != null) {
            cell.setCellValue(num / 100.0);
            cell.setCellStyle(pctStyle);
        } else if (value != null) {
            cell.setCellValue(String.valueOf(value));
        } else {
            cell.setCellValue("");
        }
    }

    private Double toDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String text(Map<String, Object> data, String key) {
        if (data == null || data.get(key) == null) {
            return "";
        }
        return String.valueOf(data.get(key));
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private ResponseEntity<byte[]> buildExcelResponse(XSSFWorkbook workbook, String fileName) throws Exception {
        byte[] bytes;
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            workbook.write(bos);
            bytes = bos.toByteArray();
        }
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8.name()).replace("+", "%20");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded);
        return ResponseEntity.ok().headers(headers).body(bytes);
    }
}
