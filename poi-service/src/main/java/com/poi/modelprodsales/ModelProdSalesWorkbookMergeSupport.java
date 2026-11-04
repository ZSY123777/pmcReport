package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;

/**
 * 将公共 Excel 与多人个人 Excel 合并为一个临时工作簿，供机种产销引擎统一扫描。
 */
public final class ModelProdSalesWorkbookMergeSupport {

    private static final Set<String> RESERVED_SHEETS = Set.of(
            ModelProdSalesConstants.SHEET_PLANT_MASTER,
            ModelProdSalesConstants.SHEET_SALES_FORECAST,
            ModelProdSalesConstants.SHEET_YIELD_CYCLE
    );

    private ModelProdSalesWorkbookMergeSupport() {
    }

    public static byte[] merge(byte[] publicBytes, List<byte[]> personalBytes) throws Exception {
        try (XSSFWorkbook dest = new XSSFWorkbook()) {
            Set<String> usedNames = new HashSet<>();

            if (publicBytes != null && publicBytes.length > 0) {
                try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(publicBytes, "机种产销公共文件")) {
                    copyWorkbookInto(dest, wb, usedNames, true);
                }
            }

            if (personalBytes != null) {
                int idx = 0;
                for (byte[] bytes : personalBytes) {
                    if (bytes == null || bytes.length == 0) {
                        continue;
                    }
                    idx++;
                    try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "机种产销个人文件#" + idx)) {
                        copyWorkbookInto(dest, wb, usedNames, false);
                    }
                }
            }

            try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                dest.write(out);
                return out.toByteArray();
            }
        }
    }

    /**
     * 内存合并公共簿与适配后的月集成簿。
     * 若 {@code publicWb} 已是 {@link XSSFWorkbook}，则在其上追加适配表并<strong>返回同一实例</strong>
     * （5001 等透传 Sheet 不再二次拷贝，以免主题色丢失）。此时调用方不应再 close publicWb。
     */
    public static XSSFWorkbook mergeWorkbooks(Workbook publicWb, Workbook adaptedBundleWb) throws Exception {
        Set<String> usedNames = new HashSet<>();
        if (publicWb instanceof XSSFWorkbook) {
            XSSFWorkbook dest = (XSSFWorkbook) publicWb;
            for (int i = 0; i < dest.getNumberOfSheets(); i++) {
                usedNames.add(dest.getSheetName(i));
            }
            if (adaptedBundleWb != null) {
                copyWorkbookInto(dest, adaptedBundleWb, usedNames, false);
            }
            return dest;
        }
        XSSFWorkbook dest = new XSSFWorkbook();
        try {
            if (publicWb != null) {
                copyWorkbookInto(dest, publicWb, usedNames, true);
            }
            if (adaptedBundleWb != null) {
                copyWorkbookInto(dest, adaptedBundleWb, usedNames, false);
            }
            return dest;
        } catch (Exception ex) {
            dest.close();
            throw ex;
        }
    }

    private static void copyWorkbookInto(XSSFWorkbook dest, Workbook src, Set<String> usedNames,
                                         boolean keepReservedOriginalName) {
        Map<CellStyle, CellStyle> styleMap = new HashMap<>();
        for (int i = 0; i < src.getNumberOfSheets(); i++) {
            Sheet srcSheet = src.getSheetAt(i);
            String srcName = srcSheet.getSheetName();
            String destName = resolveDestSheetName(srcName, usedNames, keepReservedOriginalName);
            if (destName == null) {
                continue;
            }
            Sheet destSheet = dest.createSheet(destName);
            copySheet(srcSheet, destSheet, dest, styleMap, keepReservedOriginalName);
            usedNames.add(destName);
        }
    }

    private static String resolveDestSheetName(String srcName, Set<String> usedNames,
                                               boolean keepReservedOriginalName) {
        if (srcName == null || srcName.isBlank()) {
            srcName = "Sheet";
        }
        if (ModelProdSalesConstants.isGeneratedOutputSheet(srcName)) {
            return null;
        }
        if (RESERVED_SHEETS.contains(srcName)) {
            // 公共或月集成适配后的旧三 Sheet：簿内首次出现保留原名
            if (!usedNames.contains(srcName)) {
                return srcName;
            }
            return null;
        }
        String base = WorkbookUtilSafe.safe(srcName);
        String candidate = base;
        int seq = 2;
        while (usedNames.contains(candidate)) {
            candidate = WorkbookUtilSafe.trimToExcelLimit(base + "_" + seq);
            seq++;
        }
        return candidate;
    }

    private static void copySheet(Sheet src, Sheet dest, Workbook destWb, Map<CellStyle, CellStyle> styleMap,
                                  boolean keepMerges) {
        int maxCol = 0;
        for (int r = 0; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.createRow(r);
            if (srcRow == null) {
                continue;
            }
            destRow.setHeight(srcRow.getHeight());
            short lastCellNum = srcRow.getLastCellNum();
            if (lastCellNum > maxCol) {
                maxCol = lastCellNum;
            }
            for (int c = 0; c < lastCellNum; c++) {
                Cell srcCell = srcRow.getCell(c);
                if (srcCell == null) {
                    continue;
                }
                Cell destCell = destRow.createCell(c);
                copyCellValue(srcCell, destCell);
                if (srcCell.getCellStyle() != null) {
                    CellStyle destStyle = styleMap.computeIfAbsent(srcCell.getCellStyle(), style -> {
                        CellStyle cloned = destWb.createCellStyle();
                        cloned.cloneStyleFrom(style);
                        return cloned;
                    });
                    destCell.setCellStyle(destStyle);
                }
            }
        }
        for (int c = 0; c < maxCol; c++) {
            dest.setColumnWidth(c, src.getColumnWidth(c));
            dest.setColumnHidden(c, src.isColumnHidden(c));
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress merged = src.getMergedRegion(i);
            dest.addMergedRegion(merged.copy());
        }
        dest.setDisplayGridlines(src.isDisplayGridlines());
        dest.setDefaultColumnWidth(src.getDefaultColumnWidth());
        dest.setDefaultRowHeight(src.getDefaultRowHeight());
        dest.setDefaultRowHeightInPoints(src.getDefaultRowHeightInPoints());
    }

    private static void copyCellValue(Cell srcCell, Cell destCell) {
        CellType type = srcCell.getCellType();
        switch (type) {
            case STRING:
                destCell.setCellValue(srcCell.getStringCellValue());
                break;
            case NUMERIC:
                destCell.setCellValue(srcCell.getNumericCellValue());
                break;
            case BOOLEAN:
                destCell.setCellValue(srcCell.getBooleanCellValue());
                break;
            case FORMULA:
                try {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(destCell, ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(srcCell));
                } catch (Exception ex) {
                    CellType cached = srcCell.getCachedFormulaResultType();
                    if (cached == CellType.NUMERIC) {
                        destCell.setCellValue(srcCell.getNumericCellValue());
                    } else if (cached == CellType.STRING) {
                        destCell.setCellValue(srcCell.getStringCellValue());
                    } else if (cached == CellType.BOOLEAN) {
                        destCell.setCellValue(srcCell.getBooleanCellValue());
                    } else {
                        destCell.setBlank();
                    }
                }
                break;
            case BLANK:
                destCell.setBlank();
                break;
            default:
                destCell.setBlank();
                break;
        }
    }

    private static final class WorkbookUtilSafe {
        private WorkbookUtilSafe() {
        }

        private static String safe(String name) {
            String cleaned = name.replaceAll("[\\\\/?*\\[\\]:]", "_").trim();
            if (cleaned.isEmpty()) {
                cleaned = "Sheet";
            }
            return trimToExcelLimit(cleaned);
        }

        private static String trimToExcelLimit(String name) {
            return name.length() <= 31 ? name : name.substring(0, 31);
        }
    }
}
