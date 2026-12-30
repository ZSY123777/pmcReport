package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户导入件按人员留存；导出时用原件覆盖「投产计划」「BOM清单」两张 Sheet。
 *
 * <p>入库仍按值计算，其他 Sheet 和汇总/分机种公式仍由数据库生成；
 * 只有这两张 Sheet 使用用户原件，保留原公式与缓存值。</p>
 */
final class BnPreservedSheetCopier {

    private static final List<String> PRESERVED = Arrays.asList(
            BnSheetNames.PROD_PLAN, BnSheetNames.BOM_LIST);

    private BnPreservedSheetCopier() {
    }

    static void copyPreservedSheets(SXSSFWorkbook dst, String user) {
        if (dst == null) {
            return;
        }
        Path original = BnProdPlanOriginalStore.file(user);
        if (original == null) {
            return;
        }
        boolean preserveExternal = BnExternalLinksPreserver.canPreserve(original);
        try (Workbook src = WorkbookFactory.create(Files.newInputStream(original))) {
            for (String name : PRESERVED) {
                Sheet source = src.getSheet(name);
                if (source == null) {
                    continue;
                }
                int index = dst.getSheetIndex(name);
                BnFormulaRegistry registry = BnExportSession.registry();
                if (registry != null) {
                    registry.removeSheet(name);
                }
                // 不能删 Sheet 再重建：SXSSF 的 worksheet 文件名会留洞，公式注入按 sheet 序号对不上。
                // 直接清空原 Sheet 内容再写入，保留 sheetId 和顺序。
                Sheet target = index >= 0 ? dst.getSheetAt(index) : dst.createSheet(name);
                clearSheet(target);
                copySheet(source, target, preserveExternal);
            }
        } catch (Exception ignored) {
            // 原件读取失败时保留数据库生成的 Sheet，不阻断导出
        }
    }

    private static void clearSheet(Sheet sheet) {
        for (int r = sheet.getLastRowNum(); r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row != null) {
                sheet.removeRow(row);
            }
        }
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            sheet.removeMergedRegion(i);
        }
        if (sheet.getPaneInformation() != null) {
            sheet.createFreezePane(0, 0);
        }
    }

    private static void copySheet(Sheet src, Sheet dst, boolean preserveExternal) {
        Map<Integer, CellStyle> styles = new HashMap<Integer, CellStyle>();
        dst.setDisplayGridlines(src.isDisplayGridlines());
        dst.setDefaultRowHeight(src.getDefaultRowHeight());
        dst.setDefaultColumnWidth(src.getDefaultColumnWidth());
        int maxCol = 0;
        for (int r = 0; r <= src.getLastRowNum(); r++) {
            Row sourceRow = src.getRow(r);
            if (sourceRow == null) {
                continue;
            }
            Row targetRow = dst.createRow(r);
            targetRow.setHeight(sourceRow.getHeight());
            targetRow.setZeroHeight(sourceRow.getZeroHeight());
            short last = sourceRow.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell from = sourceRow.getCell(c);
                if (from == null) {
                    continue;
                }
                Cell to = targetRow.createCell(c);
                CellStyle style = styles.get((int) from.getCellStyle().getIndex());
                if (style == null) {
                    style = dst.getWorkbook().createCellStyle();
                    style.cloneStyleFrom(from.getCellStyle());
                    // cloneStyleFrom 会带源工作簿的 xfId；目标簿只有默认 cellStyleXfs，
                    // xfId=1/2 会变成悬空引用，Excel 直接判坏。
                    if (style instanceof org.apache.poi.xssf.usermodel.XSSFCellStyle) {
                        ((org.apache.poi.xssf.usermodel.XSSFCellStyle) style).getCoreXf().setXfId(0);
                    }
                    styles.put((int) from.getCellStyle().getIndex(), style);
                }
                to.setCellStyle(style);
                copyCell(from, to, preserveExternal);
                maxCol = Math.max(maxCol, c);
            }
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress region = src.getMergedRegion(i);
            dst.addMergedRegion(region.copy());
        }
        int lastCol = Math.max(maxCol, 63);
        for (int c = 0; c <= lastCol; c++) {
            dst.setColumnWidth(c, src.getColumnWidth(c));
            dst.setColumnHidden(c, src.isColumnHidden(c));
        }
        if (src.getPaneInformation() != null) {
            // POI 的 horizontalSplit 是行分割、verticalSplit 是列分割；createFreezePane 参数顺序相反。
            dst.createFreezePane(
                    src.getPaneInformation().getVerticalSplitPosition(),
                    src.getPaneInformation().getHorizontalSplitPosition(),
                    src.getPaneInformation().getVerticalSplitLeftColumn(),
                    src.getPaneInformation().getHorizontalSplitTopRow());
        }
    }

    private static void copyCell(Cell from, Cell to, boolean preserveExternal) {
        if (from.getCellType() == CellType.FORMULA) {
            String formula;
            try {
                formula = from.getCellFormula();
            } catch (RuntimeException ex) {
                formula = null;
            }
            copyCachedValue(from, to);
            if (formula != null) {
                // xlsx 原件的外链部件会由 BnExternalLinksPreserver 一并带入；
                // 无法携带外链部件时仍退回缓存值，避免 Excel 把公式当坏记录删掉。
                if (preserveExternal
                        || !com.pva.service.ArrivalPlanUploadFormulaNormalizer.isExternalFormula(formula)) {
                    BnExportCells.formulaKeepValue(to.getSheet(), to.getRowIndex() + 1,
                            to.getColumnIndex() + 1, formula, to.getCellStyle());
                }
            }
            return;
        }
        copyCachedValue(from, to);
    }

    private static void copyCachedValue(Cell from, Cell to) {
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
            case ERROR:
                to.setCellErrorValue(from.getErrorCellValue());
                break;
            default:
                to.setBlank();
                break;
        }
    }
}