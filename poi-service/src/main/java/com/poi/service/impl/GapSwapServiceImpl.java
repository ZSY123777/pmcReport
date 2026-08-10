package com.poi.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * GAP 行对调服务
 */
@Slf4j
@Service
public class GapSwapServiceImpl {

    private static final int TARGET_COLUMN_J = 9; // J列(0-based)
    private static final String GAP_TEXT = "产出GAP";
    private static final String MODULE_TEXT = "模块产出";

    public ResponseEntity<byte[]> processAndBuildDownload(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || (!originalName.endsWith(".xlsx") && !originalName.endsWith(".xls"))) {
            throw new IllegalArgumentException("只支持Excel文件格式(.xlsx, .xls)");
        }

        byte[] bytes = file.getBytes();
        int totalSwap = 0;
        byte[] outputBytes;

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                totalSwap += processSheet(workbook.getSheetAt(i));
            }

            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                workbook.write(bos);
                outputBytes = bos.toByteArray();
            }
        }

        String downloadName = buildProcessedName(originalName);
        String encodedName = URLEncoder.encode(downloadName, StandardCharsets.UTF_8.name()).replace("+", "%20");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.add("Content-Disposition",
                "attachment; filename=\"" + encodedName + "\"; filename*=UTF-8''" + encodedName);
        headers.add("X-Swap-Count", String.valueOf(totalSwap));

        log.info("GAP对调完成: file={}, swaps={}", originalName, totalSwap);
        return ResponseEntity.ok().headers(headers).body(outputBytes);
    }

    private int processSheet(Sheet sheet) {
        if (sheet == null) {
            return 0;
        }
        int firstRow = sheet.getFirstRowNum();
        int lastRow = sheet.getLastRowNum();
        if (lastRow < firstRow) {
            return 0;
        }

        int swapCount = 0;
        for (int r = firstRow; r <= lastRow; r++) {
            if (!isTargetText(normalizeCellText(sheet, r, TARGET_COLUMN_J), GAP_TEXT)) {
                continue;
            }

            int moduleRow = -1;
            for (int k = r + 1; k <= lastRow; k++) {
                if (isTargetText(normalizeCellText(sheet, k, TARGET_COLUMN_J), MODULE_TEXT)) {
                    moduleRow = k;
                    break;
                }
            }

            if (moduleRow == -1) {
                continue;
            }

            swapRowFromColumn(sheet, r, moduleRow, TARGET_COLUMN_J);
            swapCount++;
            // 已完成一次配对，跳过被交换到 moduleRow 位置的那一行，避免被再次当作 GAP 继续匹配
            r = moduleRow;
        }

        return swapCount;
    }

    private String normalizeCellText(Sheet sheet, int rowIdx, int colIdx) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return "";
        }

        String text;
        if (cell.getCellType() == CellType.STRING) {
            text = cell.getStringCellValue();
        } else if (cell.getCellType() == CellType.FORMULA) {
            text = "=" + cell.getCellFormula();
        } else {
            DataFormatter formatter = new DataFormatter();
            text = formatter.formatCellValue(cell);
        }

        if (text == null) {
            return "";
        }
        text = text.trim();
        if (text.startsWith("'")) {
            text = text.substring(1).trim();
        }
        return text;
    }

    private boolean isTargetText(String raw, String target) {
        if (raw == null) {
            return false;
        }
        String v = raw.trim();
        if (v.startsWith("'")) {
            v = v.substring(1).trim();
        }
        if (v.startsWith("=")) {
            v = v.substring(1).trim();
        }
        // 兼容全角空格和普通空格
        v = v.replace("\u3000", "").replace(" ", "");
        String t = target.replace("\u3000", "").replace(" ", "");
        return t.equals(v);
    }

    private void swapRowFromColumn(Sheet sheet, int rowAIdx, int rowBIdx, int startCol) {
        if (rowAIdx == rowBIdx) {
            return;
        }

        Row rowA = sheet.getRow(rowAIdx);
        Row rowB = sheet.getRow(rowBIdx);
        if (rowA == null && rowB == null) {
            return;
        }

        int maxA = rowA == null ? -1 : rowA.getLastCellNum();
        int maxB = rowB == null ? -1 : rowB.getLastCellNum();
        int maxCol = Math.max(maxA, maxB);
        if (maxCol <= startCol) {
            return;
        }

        Row targetA = rowA == null ? sheet.createRow(rowAIdx) : rowA;
        Row targetB = rowB == null ? sheet.createRow(rowBIdx) : rowB;

        for (int c = startCol; c < maxCol; c++) {
            Cell a = targetA.getCell(c);
            Cell b = targetB.getCell(c);
            CellSnapshot sa = CellSnapshot.from(a);
            CellSnapshot sb = CellSnapshot.from(b);

            if (a != null) {
                targetA.removeCell(a);
            }
            if (b != null) {
                targetB.removeCell(b);
            }

            if (sb != null) {
                sb.applyTo(targetA.createCell(c));
            }
            if (sa != null) {
                sa.applyTo(targetB.createCell(c));
            }
        }
    }

    private static class CellSnapshot {
        private final CellType type;
        private final Object value;
        private final String formula;
        private final CellStyle style;
        private final Comment comment;
        private final Hyperlink hyperlink;

        private CellSnapshot(CellType type, Object value, String formula, CellStyle style, Comment comment, Hyperlink hyperlink) {
            this.type = type;
            this.value = value;
            this.formula = formula;
            this.style = style;
            this.comment = comment;
            this.hyperlink = hyperlink;
        }

        static CellSnapshot from(Cell cell) {
            if (cell == null) {
                return null;
            }
            CellType type = cell.getCellType();
            Object value = null;
            String formula = null;
            switch (type) {
                case STRING:
                    value = cell.getStringCellValue();
                    break;
                case NUMERIC:
                    value = cell.getNumericCellValue();
                    break;
                case BOOLEAN:
                    value = cell.getBooleanCellValue();
                    break;
                case ERROR:
                    value = cell.getErrorCellValue();
                    break;
                case FORMULA:
                    formula = cell.getCellFormula();
                    break;
                case BLANK:
                default:
                    break;
            }
            return new CellSnapshot(type, value, formula, cell.getCellStyle(), cell.getCellComment(), cell.getHyperlink());
        }

        void applyTo(Cell cell) {
            if (style != null) {
                cell.setCellStyle(style);
            }
            if (comment != null) {
                cell.setCellComment(comment);
            }
            if (hyperlink != null) {
                cell.setHyperlink(hyperlink);
            }
            switch (type) {
                case STRING:
                    cell.setCellValue((String) value);
                    break;
                case NUMERIC:
                    cell.setCellValue((Double) value);
                    break;
                case BOOLEAN:
                    cell.setCellValue((Boolean) value);
                    break;
                case ERROR:
                    cell.setCellErrorValue((Byte) value);
                    break;
                case FORMULA:
                    cell.setCellFormula(formula);
                    break;
                case BLANK:
                default:
                    cell.setBlank();
            }
        }
    }

    private String buildProcessedName(String name) {
        int idx = name.lastIndexOf('.');
        if (idx < 0) {
            return name + "_已处理.xlsx";
        }
        return name.substring(0, idx) + "_已处理" + name.substring(idx);
    }
}

