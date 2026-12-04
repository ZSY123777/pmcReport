package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
                    copyWorkbookInto(dest, wb, usedNames, true, false);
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
                        copyWorkbookInto(dest, wb, usedNames, false, false);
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
     * <p>适配中间簿不含厂别结果页；会跳过 {@link ModelProdSalesConstants#isGeneratedOutputSheet}。
     */
    public static XSSFWorkbook mergeWorkbooks(Workbook publicWb, Workbook adaptedBundleWb) throws Exception {
        return mergeOntoPublic(publicWb, adaptedBundleWb, false);
    }

    /**
     * 生成收尾：以公共簿为底，拷入<strong>已生成终表</strong>（含项目、分厂）。
     * 与 {@link #mergeWorkbooks} 不同：<strong>不跳过</strong>厂别结果页；
     * 且<strong>保留公式与列组合</strong>（不把公式落成缓存值）。
     * public 为 XSSF 时返回同一实例（5001 不二次拷贝）。
     * <p>新路径优先用 {@link #appendSheetsOnto}（终表为底只挂公共），避免整本重拷。
     */
    public static XSSFWorkbook mergeFinalResultOntoPublic(Workbook publicWb, Workbook finalResultWb)
            throws Exception {
        return mergeOntoPublic(publicWb, finalResultWb, true);
    }

    /**
     * 把 {@code src} 里的 Sheet 追加到 {@code dest}（同名跳过）。
     * 不改 dest 已有页：公式、列组合、冻结原样保留。追加页可落成数值。
     */
    public static void appendSheetsOnto(Workbook dest, Workbook src) {
        if (!(dest instanceof XSSFWorkbook) || src == null) {
            return;
        }
        XSSFWorkbook destX = (XSSFWorkbook) dest;
        Set<String> usedNames = new HashSet<>();
        for (int i = 0; i < destX.getNumberOfSheets(); i++) {
            usedNames.add(destX.getSheetName(i));
        }
        Map<CellStyle, CellStyle> styleMap = new HashMap<>();
        for (int i = 0; i < src.getNumberOfSheets(); i++) {
            Sheet srcSheet = src.getSheetAt(i);
            if (srcSheet == null) {
                continue;
            }
            String srcName = srcSheet.getSheetName();
            if (srcName == null || srcName.isBlank() || usedNames.contains(srcName.trim())) {
                continue;
            }
            String destName = WorkbookUtilSafe.safe(srcName.trim());
            if (usedNames.contains(destName)) {
                continue;
            }
            Sheet destSheet = destX.createSheet(destName);
            copySheet(srcSheet, destSheet, destX, styleMap, true, false);
            usedNames.add(destName);
        }
    }

    private static XSSFWorkbook mergeOntoPublic(Workbook publicWb, Workbook otherWb,
                                               boolean allowGeneratedOutput) throws Exception {
        Set<String> usedNames = new HashSet<>();
        if (publicWb instanceof XSSFWorkbook) {
            XSSFWorkbook dest = (XSSFWorkbook) publicWb;
            for (int i = 0; i < dest.getNumberOfSheets(); i++) {
                usedNames.add(dest.getSheetName(i));
            }
            if (otherWb != null) {
                copyWorkbookInto(dest, otherWb, usedNames, false, allowGeneratedOutput);
            }
            return dest;
        }
        XSSFWorkbook dest = new XSSFWorkbook();
        try {
            if (publicWb != null) {
                copyWorkbookInto(dest, publicWb, usedNames, true, allowGeneratedOutput);
            }
            if (otherWb != null) {
                copyWorkbookInto(dest, otherWb, usedNames, false, allowGeneratedOutput);
            }
            return dest;
        } catch (Exception ex) {
            dest.close();
            throw ex;
        }
    }

    private static void copyWorkbookInto(XSSFWorkbook dest, Workbook src, Set<String> usedNames,
                                         boolean keepReservedOriginalName,
                                         boolean preserveGeneratedFormulas) {
        Map<CellStyle, CellStyle> styleMap = new HashMap<>();
        for (int i = 0; i < src.getNumberOfSheets(); i++) {
            Sheet srcSheet = src.getSheetAt(i);
            String srcName = srcSheet.getSheetName();
            String destName = resolveDestSheetName(
                    srcName, usedNames, keepReservedOriginalName, preserveGeneratedFormulas);
            if (destName == null) {
                continue;
            }
            Sheet destSheet = dest.createSheet(destName);
            copySheet(srcSheet, destSheet, dest, styleMap, keepReservedOriginalName,
                    preserveGeneratedFormulas);
            usedNames.add(destName);
        }
    }

    private static String resolveDestSheetName(String srcName, Set<String> usedNames,
                                               boolean keepReservedOriginalName,
                                               boolean allowGeneratedOutput) {
        if (srcName == null || srcName.isBlank()) {
            srcName = "Sheet";
        }
        if (!allowGeneratedOutput && ModelProdSalesConstants.isGeneratedOutputSheet(srcName)) {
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
                                  boolean keepMerges, boolean preserveFormulas) {
        int maxCol = 0;
        for (int r = 0; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.createRow(r);
            if (srcRow == null) {
                continue;
            }
            destRow.setHeight(srcRow.getHeight());
            if (srcRow.getZeroHeight()) {
                destRow.setZeroHeight(true);
            }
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
                copyCellValue(srcCell, destCell, preserveFormulas);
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
        copyColumnOutline(src, dest, maxCol);
        if (keepMerges) {
            for (int i = 0; i < src.getNumMergedRegions(); i++) {
                CellRangeAddress merged = src.getMergedRegion(i);
                dest.addMergedRegion(merged.copy());
            }
        } else {
            for (int i = 0; i < src.getNumMergedRegions(); i++) {
                CellRangeAddress merged = src.getMergedRegion(i);
                dest.addMergedRegion(merged.copy());
            }
        }
        dest.setDisplayGridlines(src.isDisplayGridlines());
        dest.setDefaultColumnWidth(src.getDefaultColumnWidth());
        dest.setDefaultRowHeight(src.getDefaultRowHeight());
        dest.setDefaultRowHeightInPoints(src.getDefaultRowHeightInPoints());
        if (src.getPaneInformation() != null) {
            dest.createFreezePane(src.getPaneInformation().getVerticalSplitPosition(),
                    src.getPaneInformation().getHorizontalSplitPosition());
        }
    }

    /**
     * 终表挂公共时必须保留项目/分厂公式；适配合并仍落缓存值（套识别依赖）。
     */
    private static void copyCellValue(Cell srcCell, Cell destCell, boolean preserveFormulas) {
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
                if (preserveFormulas) {
                    String formula = srcCell.getCellFormula();
                    if (formula != null && !formula.isEmpty()) {
                        try {
                            // 只写公式，不要再 setCellValue（会清掉公式）。打开 Excel 会重算。
                            destCell.setCellFormula(formula);
                            break;
                        } catch (Exception ignore) {
                            // 落值回退
                        }
                    }
                }
                // 跨簿适配：共享字符串索引对新簿无效；直写公式会清缓存，套识别读空。落成计算值。
                try {
                    switch (srcCell.getCachedFormulaResultType()) {
                        case NUMERIC:
                            destCell.setCellValue(srcCell.getNumericCellValue());
                            break;
                        case STRING:
                            destCell.setCellValue(srcCell.getStringCellValue());
                            break;
                        case BOOLEAN:
                            destCell.setCellValue(srcCell.getBooleanCellValue());
                            break;
                        default:
                            destCell.setBlank();
                            break;
                    }
                } catch (Exception ex) {
                    destCell.setBlank();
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

    /** 拷贝列大纲（组合 +/-）。只 setColumnWidth 不会带 outlineLevel。 */
    private static void copyColumnOutline(Sheet src, Sheet dest, int maxCol) {
        if (!(src instanceof XSSFSheet) || !(dest instanceof XSSFSheet) || maxCol <= 0) {
            return;
        }
        XSSFSheet srcX = (XSSFSheet) src;
        XSSFSheet destX = (XSSFSheet) dest;
        CTWorksheet srcCt = srcX.getCTWorksheet();
        CTWorksheet destCt = destX.getCTWorksheet();
        if (srcCt == null || destCt == null) {
            return;
        }
        if (srcCt.isSetSheetPr()) {
            CTSheetPr srcPr = srcCt.getSheetPr();
            CTSheetPr destPr = destCt.isSetSheetPr() ? destCt.getSheetPr() : destCt.addNewSheetPr();
            if (srcPr.isSetOutlinePr()) {
                if (destPr.isSetOutlinePr()) {
                    destPr.unsetOutlinePr();
                }
                destPr.addNewOutlinePr().set(srcPr.getOutlinePr());
            }
        }
        if (srcCt.isSetSheetFormatPr()) {
            CTSheetFormatPr srcFmt = srcCt.getSheetFormatPr();
            CTSheetFormatPr destFmt = destCt.isSetSheetFormatPr()
                    ? destCt.getSheetFormatPr() : destCt.addNewSheetFormatPr();
            if (srcFmt.isSetOutlineLevelCol()) {
                destFmt.setOutlineLevelCol(srcFmt.getOutlineLevelCol());
            }
            if (srcFmt.isSetOutlineLevelRow()) {
                destFmt.setOutlineLevelRow(srcFmt.getOutlineLevelRow());
            }
        }
        while (destCt.sizeOfColsArray() > 0) {
            destCt.removeCols(0);
        }
        if (srcCt.sizeOfColsArray() <= 0) {
            return;
        }
        for (int i = 0; i < srcCt.sizeOfColsArray(); i++) {
            CTCols srcCols = srcCt.getColsArray(i);
            if (srcCols == null) {
                continue;
            }
            CTCols destCols = destCt.addNewCols();
            for (CTCol srcCol : srcCols.getColArray()) {
                if (srcCol == null) {
                    continue;
                }
                CTCol destCol = destCols.addNewCol();
                destCol.set(srcCol);
            }
        }
        destX.setDisplayGuts(srcX.getDisplayGuts());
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
