package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** 把上传原簿里、导出标准表之外的本地附表拷回导出文件，供投产计划/BOM清单公式引用。 */
final class BnProdPlanExtraSheetCopier {

    private BnProdPlanExtraSheetCopier() {
    }

    static void copyExtraSheets(SXSSFWorkbook dst, String user) {
        Path original = BnProdPlanOriginalStore.file(user);
        if (dst == null || original == null) {
            return;
        }
        boolean preserveExternal = BnExternalLinksPreserver.canPreserve(original);
        try (Workbook src = WorkbookFactory.create(Files.newInputStream(original))) {
            Set<String> existing = new HashSet<>();
            for (int i = 0; i < dst.getNumberOfSheets(); i++) {
                existing.add(dst.getSheetName(i));
            }
            for (int i = 0; i < src.getNumberOfSheets(); i++) {
                String name = src.getSheetName(i);
                if (existing.contains(name) || BnSheetNames.PROD_PLAN.equals(name)) {
                    continue;
                }
                copySheet(src.getSheetAt(i), dst.createSheet(safeSheetName(dst, name)), preserveExternal);
            }
        } catch (Exception ignored) {
            // 附表拷贝失败不阻断导出
        }
    }

    private static void copySheet(Sheet src, Sheet dst, boolean preserveExternal) {
        if (src == null || dst == null) {
            return;
        }
        for (int c = 0; c < 64; c++) {
            dst.setColumnWidth(c, src.getColumnWidth(c));
        }
        int lastRow = src.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            Row srcRow = src.getRow(r);
            if (srcRow == null) {
                continue;
            }
            Row dstRow = dst.createRow(r);
            dstRow.setHeight(srcRow.getHeight());
            short lastCol = srcRow.getLastCellNum();
            for (int c = 0; c < lastCol; c++) {
                Cell from = srcRow.getCell(c);
                if (from == null) {
                    continue;
                }
                Cell to = dstRow.createCell(c);
                copyCell(from, to, preserveExternal);
            }
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress m = src.getMergedRegion(i);
            dst.addMergedRegion(m.copy());
        }
    }

    private static void copyCell(Cell from, Cell to, boolean preserveExternal) {
        CellType type = from.getCellType();
        if (type == CellType.FORMULA) {
            copyCached(from, to);
            try {
                String formula = from.getCellFormula();
                // xlsx 原件的外链部件会一并带入；否则仍只留缓存值，避免 Excel 修复。
                if (preserveExternal
                        || !com.pva.service.ArrivalPlanUploadFormulaNormalizer.isExternalFormula(formula)) {
                    BnExportCells.formulaKeepValue(to.getSheet(), to.getRowIndex() + 1, to.getColumnIndex() + 1,
                            formula, null);
                }
            } catch (RuntimeException ignored) {
                // 公式读不出时至少留下缓存值
            }
            return;
        }
        copyCached(from, to);
    }

    private static void copyCached(Cell from, Cell to) {
        CellType type = from.getCellType() == CellType.FORMULA
                ? from.getCachedFormulaResultType() : from.getCellType();
        switch (type) {
            case STRING:
                to.setCellValue(from.getStringCellValue());
                break;
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            default:
                to.setBlank();
                break;
        }
    }

    private static String safeSheetName(Workbook wb, String name) {
        String base = name == null || name.trim().isEmpty() ? "附表" : name.trim();
        if (base.length() > 31) {
            base = base.substring(0, 31);
        }
        String candidate = base;
        int n = 2;
        while (wb.getSheet(candidate) != null) {
            String suffix = "_" + n++;
            candidate = base.substring(0, Math.min(base.length(), 31 - suffix.length())) + suffix;
        }
        return candidate;
    }
}
