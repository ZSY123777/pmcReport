package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 重新集成时：从同机种已有输出表，按料号复制备注列（B 列）<strong>显示值</strong>与单元格样式到新输出表。
 * <p>备注一律落成纯值，不复制公式。机种归属以输出表 DY1 完整机种名为准（Sheet 名可能截断）。
 */
public final class BottleneckRemarkCopier {

    private static final Pattern PAREN_SUFFIX = Pattern.compile("（\\d+）$");

    private BottleneckRemarkCopier() {
    }

    /**
     * @return 成功复制的备注单元格数
     */
    public static int copyRemarksFromPriorSheet(BottleneckIntegrateContext ctx, String modelKey,
                                                 Sheet newSheet, BottleneckIntegrateOpLog opLog) {
        if (ctx == null || newSheet == null || modelKey == null || modelKey.isBlank()) {
            return 0;
        }
        Workbook wb = ctx.getWorkbook();
        if (wb == null) {
            return 0;
        }
        BottleneckOutputColumnMap cols = ctx.getOutCols();
        if (cols == null) {
            cols = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(cols);
        }
        Sheet prior = findPriorOutputSheet(wb, modelKey, newSheet.getSheetName(), cols);
        if (prior == null) {
            return 0;
        }
        Map<String, RemarkSnapshot> priorByPn = indexRemarkByPn(prior, cols);
        if (priorByPn.isEmpty()) {
            return 0;
        }
        int copied = applyRemarkByPn(newSheet, cols, priorByPn, wb);
        if (copied > 0 && opLog != null) {
            opLog.step("remark", "从旧表「" + prior.getSheetName() + "」复制备注 "
                    + copied + " 格 → 新表「" + newSheet.getSheetName() + "」"
                    + "（机种=" + modelKey.trim() + "）");
        }
        return copied;
    }

    static Sheet findPriorOutputSheet(Workbook wb, String modelKey, String excludeSheetName) {
        return findPriorOutputSheet(wb, modelKey, excludeSheetName, null);
    }

    static Sheet findPriorOutputSheet(Workbook wb, String modelKey, String excludeSheetName,
                                       BottleneckOutputColumnMap cols) {
        if (wb == null || modelKey == null || modelKey.isBlank()) {
            return null;
        }
        String want = modelKeyNorm(modelKey);
        String exclude = excludeSheetName == null ? "" : excludeSheetName.trim();
        Sheet best = null;
        int bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            if (!BottleneckSheetResolver.isOutputSheet(sh)) {
                continue;
            }
            String name = sh.getSheetName();
            if (name == null || name.trim().equalsIgnoreCase(exclude)) {
                continue;
            }
            if (!sheetBelongsToModel(sh, want, cols)) {
                continue;
            }
            int rank = sheetPreferRank(name);
            if (rank < bestRank) {
                bestRank = rank;
                best = sh;
                if (rank == 0) {
                    break;
                }
            }
        }
        return best;
    }

    /**
     * 机种归属：优先 DY1 完整机种；旧表无落点时回退扫「项目」列常量；不再用截断 Sheet 名判断归属。
     */
    static boolean sheetBelongsToModel(Sheet sh, String modelKeyNorm, BottleneckOutputColumnMap cols) {
        if (sh == null || modelKeyNorm == null || modelKeyNorm.isEmpty()) {
            return false;
        }
        String stamped = readStampedModelKey(sh);
        if (!stamped.isEmpty()) {
            return modelKeyNorm.equals(modelKeyNorm(stamped));
        }
        return legacySheetMatchesModelByItemCol(sh, modelKeyNorm, cols);
    }

    /** 读取输出表完整机种（DY1）；空表示旧版未落点。 */
    static String readStampedModelKey(Sheet sh) {
        if (sh == null) {
            return "";
        }
        return BottleneckExcelUtils.normalizeText(
                BottleneckExcelUtils.cellString(sh, 0, BottleneckConstants.OUTPUT_SHEET_MODEL_KEY_COL - 1)).trim();
    }

    /**
     * 旧输出表兼容：料号块「项目」列写的是完整机种常量（组头行为 PCBA/COC/Module）。
     * 精确相等才算同机种，避免 contains 误匹配。
     */
    private static boolean legacySheetMatchesModelByItemCol(Sheet sh, String modelKeyNorm,
                                                             BottleneckOutputColumnMap cols) {
        if (sh == null || modelKeyNorm.isEmpty()) {
            return false;
        }
        int itemCol = cols != null && cols.item() > 0
                ? cols.item() - 1
                : BottleneckConstants.COL_ITEM - 1;
        int lastRow = Math.min(sh.getLastRowNum() + 1, BottleneckConstants.OUT_ROW_DATA_START + 200);
        for (int r = BottleneckConstants.OUT_ROW_DATA_START; r <= lastRow; r++) {
            String item = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(sh, r - 1, itemCol)).trim();
            if (item.isEmpty() || isProcGroupLabel(item)) {
                continue;
            }
            if (modelKeyNorm.equals(modelKeyNorm(item))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isProcGroupLabel(String item) {
        String u = item.toUpperCase(Locale.ROOT);
        return "PCBA".equals(u) || "COC".equals(u) || "MODULE".equals(u)
                || BottleneckConstants.ITEM_PCBA.equalsIgnoreCase(item);
    }

    /** 同机种多张旧表时的优先级：无（n）后缀优先，否则更小的 n。 */
    private static int sheetPreferRank(String sheetName) {
        if (sheetName == null) {
            return Integer.MAX_VALUE;
        }
        String trimmed = sheetName.trim();
        int suffixN = parseParenSuffix(trimmed);
        if (suffixN < 2) {
            return 0;
        }
        return suffixN;
    }

    private static int parseParenSuffix(String sheetName) {
        Matcher m = PAREN_SUFFIX.matcher(sheetName == null ? "" : sheetName.trim());
        if (!m.find()) {
            return -1;
        }
        try {
            return Integer.parseInt(m.group().replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String modelKeyNorm(String modelKey) {
        return BottleneckExcelUtils.normalizeText(modelKey == null ? "" : modelKey).trim()
                .toUpperCase(Locale.ROOT);
    }

    private static Map<String, RemarkSnapshot> indexRemarkByPn(Sheet sheet, BottleneckOutputColumnMap cols) {
        Map<String, RemarkSnapshot> out = new HashMap<>();
        if (sheet == null || cols == null) {
            return out;
        }
        int pnCol = cols.pn() - 1;
        int remarkCol = cols.remark() - 1;
        int lastRow = sheet.getLastRowNum() + 1;
        int r = BottleneckConstants.OUT_ROW_DATA_START;
        while (r <= lastRow) {
            if (!hasPnOnRow(sheet, r - 1, pnCol)) {
                r++;
                continue;
            }
            for (int o = 0; o < BottleneckConstants.BLOCK_SIZE; o++) {
                int rowIdx = r - 1 + o;
                if (rowIdx > sheet.getLastRowNum()) {
                    break;
                }
                String pn = cellPn(sheet, rowIdx, pnCol);
                if (pn.isEmpty()) {
                    continue;
                }
                Cell remarkCell = cellAt(sheet, rowIdx, remarkCol);
                if (remarkCell == null || isBlankRemark(remarkCell, sheet, rowIdx, remarkCol)) {
                    continue;
                }
                out.putIfAbsent(pnKey(pn), new RemarkSnapshot(remarkCell));
            }
            r += BottleneckConstants.BLOCK_SIZE;
        }
        return out;
    }

    private static int applyRemarkByPn(Sheet sheet, BottleneckOutputColumnMap cols,
                                        Map<String, RemarkSnapshot> priorByPn, Workbook wb) {
        int copied = 0;
        int pnCol = cols.pn() - 1;
        int remarkCol = cols.remark() - 1;
        int lastRow = sheet.getLastRowNum() + 1;
        int r = BottleneckConstants.OUT_ROW_DATA_START;
        while (r <= lastRow) {
            if (!hasPnOnRow(sheet, r - 1, pnCol)) {
                r++;
                continue;
            }
            for (int o = 0; o < BottleneckConstants.BLOCK_SIZE; o++) {
                int rowIdx = r - 1 + o;
                if (rowIdx > sheet.getLastRowNum()) {
                    break;
                }
                String pn = cellPn(sheet, rowIdx, pnCol);
                if (pn.isEmpty()) {
                    continue;
                }
                RemarkSnapshot snap = priorByPn.get(pnKey(pn));
                if (snap == null) {
                    continue;
                }
                Row row = sheet.getRow(rowIdx);
                if (row == null) {
                    row = sheet.createRow(rowIdx);
                }
                Cell dest = row.getCell(remarkCol);
                if (dest == null) {
                    dest = row.createCell(remarkCol);
                }
                snap.applyTo(dest, wb);
                copied++;
            }
            r += BottleneckConstants.BLOCK_SIZE;
        }
        return copied;
    }

    private static boolean hasPnOnRow(Sheet sh, int rowIdx, int pnColIdx) {
        String pn = cellPn(sh, rowIdx, pnColIdx);
        return !pn.isEmpty();
    }

    private static String cellPn(Sheet sh, int rowIdx, int pnColIdx) {
        return BottleneckExcelUtils.normalizeText(
                BottleneckExcelUtils.cellString(sh, rowIdx, pnColIdx)).trim();
    }

    private static Cell cellAt(Sheet sh, int rowIdx, int colIdx) {
        Row row = sh.getRow(rowIdx);
        return row == null ? null : row.getCell(colIdx);
    }

    private static boolean isBlankRemark(Cell cell, Sheet sheet, int rowIdx, int colIdx) {
        if (cell == null) {
            return true;
        }
        String text = BottleneckExcelUtils.normalizeText(
                BottleneckExcelUtils.cellString(sheet, rowIdx, colIdx)).trim();
        return text.isEmpty();
    }

    private static String pnKey(String pn) {
        return pn == null ? "" : pn.trim().toUpperCase(Locale.ROOT);
    }

    private static final class RemarkSnapshot {
        private final Cell src;

        RemarkSnapshot(Cell src) {
            this.src = src;
        }

        void applyTo(Cell dest, Workbook wb) {
            if (src == null || dest == null) {
                return;
            }
            BottleneckExcelUtils.copyCellAsValue(src, dest, wb);
        }
    }
}
