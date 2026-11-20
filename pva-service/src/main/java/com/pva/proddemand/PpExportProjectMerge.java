package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.RegionUtil;
import org.apache.poi.ss.usermodel.BorderStyle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 导出：先按行写满项目字段，再竖向合并。合并格里每一行都留着原值，筛选 PC 时整块行都会出来。 */
final class PpExportProjectMerge {

    private PpExportProjectMerge() {
    }

    /** 良率等 sheet：去掉数据区竖向合并，一行一格。 */
    static void clearMetaMerges(Sheet sheet, int dataStartRow1, int dataEndRow1, PpSheetLayout layout) {
        if (sheet == null || dataEndRow1 < dataStartRow1) {
            return;
        }
        clearDataRowHMerge(sheet, dataStartRow1, dataEndRow1);
        if (layout == null) {
            return;
        }
        clearDataMergesInColumns(sheet, dataStartRow1 - 1, dataEndRow1 - 1, layout.metaMergeColStart0(),
                layout.metaMergeColEnd0());
    }

    /** 页面数据区一格一值：清掉数据行上的横向合并（如 BH2:BK2 这类月份带残留）。 */
    static void clearDataRowHMerge(Sheet sheet, int dataStartRow1, int dataEndRow1) {
        if (sheet == null || dataEndRow1 < dataStartRow1) {
            return;
        }
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            org.apache.poi.ss.util.CellRangeAddress rg = sheet.getMergedRegion(i);
            if (rg == null) {
                continue;
            }
            if (rg.getFirstRow() < dataStartRow1 - 1 || rg.getLastRow() > dataEndRow1 - 1) {
                continue;
            }
            if (rg.getFirstColumn() != rg.getLastColumn()) {
                try {
                    sheet.removeMergedRegion(i);
                } catch (RuntimeException ignored) {
                    // 已移除
                }
            }
        }
    }

    /** 投产明细：前列按 Plan Input / Real Input / Plan Output 三行合并；制程周期不合并。 */
    static void applyDetail(Sheet sheet, int dataStartRow1, int dataEndRow1, PpSheetLayout layout,
                            List<Map<String, Object>> rowMetaInOrder) {
        if (sheet == null || layout == null || rowMetaInOrder == null || rowMetaInOrder.size() < 2) {
            return;
        }
        if (dataEndRow1 <= dataStartRow1) {
            return;
        }
        clearDataMergesInColumns(sheet, dataStartRow1 - 1, dataEndRow1 - 1, layout.metaMergeColStart0(),
                layout.metaMergeColEnd0());
        PpDetailMerges.merge(layout, rowMetaInOrder, dataStartRow1, (col0, r0, r1) -> {
            if (r1 <= r0) {
                return;
            }
            sheet.addMergedRegion(new CellRangeAddress(r0 - 1, r1 - 1, col0, col0));
        });
        writeMetaFollowFormulas(sheet, layout, dataStartRow1, rowMetaInOrder);
        // 页面上制程周期 / 优先级整块合并（值可不同，取首行），这里按表头强制补一次。
        forceMergeTextBlockColumns(sheet, layout, dataStartRow1, dataEndRow1, rowMetaInOrder);
    }

    /**
     * 假合并区第 2、3 行（Real Input / Plan Output）：项目字段改为 {@code =上一行同列}，不再复制文本。
     */
    static void writeMetaFollowFormulas(Sheet sheet, PpSheetLayout layout, int dataStartRow1,
                                        List<Map<String, Object>> metas) {
        if (sheet == null || layout == null || metas == null || metas.size() < 2) {
            return;
        }
        int i = 0;
        while (i < metas.size()) {
            String key = PpDetailMerges.trioKey(metas.get(i));
            int j = i + 1;
            while (j < metas.size() && key.equals(PpDetailMerges.trioKey(metas.get(j)))) {
                j++;
            }
            if (j - i >= 2) {
                for (int k = i + 1; k < j; k++) {
                    int row1 = dataStartRow1 + k;
                    setMetaFollowRowFormulas(sheet, layout, row1, row1 - 1);
                }
            }
            i = j;
        }
    }

    /** XML 导出：合并后写入「=上一行同列」。 */
    static void writeMetaFollowFormulasXml(PpExportXmlFill.SheetXml xml, PpSheetLayout layout, int dataStartRow1,
                                           List<Map<String, Object>> metas) {
        if (xml == null || layout == null || metas == null || metas.size() < 2) {
            return;
        }
        int i = 0;
        while (i < metas.size()) {
            String key = PpDetailMerges.trioKey(metas.get(i));
            int j = i + 1;
            while (j < metas.size() && key.equals(PpDetailMerges.trioKey(metas.get(j)))) {
                j++;
            }
            if (j - i >= 2) {
                for (int k = i + 1; k < j; k++) {
                    int row1 = dataStartRow1 + k;
                    int prevRow1 = row1 - 1;
                    for (int col0 = layout.metaMergeColStart0(); col0 <= layout.metaMergeColEnd0(); col0++) {
                        if (col0 == layout.processSubCol || col0 == layout.priorityCol) {
                            continue;
                        }
                        String ref = PpExportTemplateTrim.columnName(col0 + 1) + prevRow1;
                        xml.setFormula(row1, col0 + 1, ref);
                    }
                }
            }
            i = j;
        }
    }

    private static void setMetaFollowRowFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, int prevRow1) {
        Row row = sheet.getRow(excelRow1 - 1);
        if (row == null) {
            row = sheet.createRow(excelRow1 - 1);
        }
        for (int col0 = layout.metaMergeColStart0(); col0 <= layout.metaMergeColEnd0(); col0++) {
            // 制程周期 / 优先级是文本列：写 =上一行 会变成 0（首行为空时），保持空白。
            if (isTextMetaColumn(sheet, col0, layout)) {
                continue;
            }
            Cell cell = row.getCell(col0);
            if (cell == null) {
                cell = row.createCell(col0);
            }
            String ref = PpExportTemplateTrim.columnName(col0 + 1) + prevRow1;
            cell.setCellFormula(ref);
        }
        clearFollowFormulasOnTextColumns(sheet, layout);
    }

    /** 按表头文字判断制程周期 / 优先级（列号可能因删列而失效）。 */
    private static boolean isTextMetaColumn(Sheet sheet, int col0, PpSheetLayout layout) {
        if (col0 == layout.processSubCol || (layout.priorityCol >= 0 && col0 == layout.priorityCol)) {
            return true;
        }
        Row header = sheet.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return false;
        }
        Cell cell = header.getCell(col0);
        String label = cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell).trim();
        return label.contains("制程周期") || label.contains("制程细分") || label.contains("优先级")
                || "ProcessSub".equalsIgnoreCase(label) || "PriorityLevel".equalsIgnoreCase(label);
    }

    /**
     * 兜底：制程周期 / 优先级列一旦出现跟随公式，首行空时会被算成 0（页面是空白），一并清空。
     */
    static void clearFollowFormulasOnTextColumns(Sheet sheet, PpSheetLayout layout) {
        Row header = sheet.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return;
        }
        int last = Math.min(header.getLastCellNum(), 40);
        int lastRow0 = sheet.getLastRowNum();
        for (int c = 0; c < last; c++) {
            if (!isTextMetaColumn(sheet, c, layout)) {
                continue;
            }
            for (int r = PpPlanSheetRows.DATA_START_ROW_0; r <= lastRow0; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                    cell.setBlank();
                }
            }
        }
    }

    static void apply(Sheet sheet, int dataStartRow1, int dataEndRow1, PpSheetLayout layout,
                        List<Map<String, Object>> rowMetaInOrder) {
        if (sheet == null || layout == null || rowMetaInOrder == null || rowMetaInOrder.isEmpty()) {
            return;
        }
        if (dataEndRow1 <= dataStartRow1) {
            return;
        }
        clearDataMergesInColumns(sheet, dataStartRow1 - 1, dataEndRow1 - 1, layout.metaMergeColStart0(),
                layout.metaMergeColEnd0());

        int blockStart = 0;
        while (blockStart < rowMetaInOrder.size()) {
            String key = projectGroupKey(rowMetaInOrder.get(blockStart));
            int blockEnd = blockStart + 1;
            while (blockEnd < rowMetaInOrder.size()
                    && key.equals(projectGroupKey(rowMetaInOrder.get(blockEnd)))) {
                blockEnd++;
            }
            if (blockEnd - blockStart > 1) {
                int r0 = dataStartRow1 + blockStart;
                int r1 = dataStartRow1 + blockEnd - 1;
                for (int c = layout.metaMergeColStart0(); c <= layout.metaMergeColEnd0(); c++) {
                    if (!columnUniform(rowMetaInOrder, blockStart, blockEnd, c, layout)) {
                        continue;
                    }
                    CellRangeAddress region = new CellRangeAddress(r0 - 1, r1 - 1, c, c);
                    sheet.addMergedRegion(region);
                }
            }            blockStart = blockEnd;
        }
        // 页面上制程周期 / 优先级是整块合并的，按表头定位后强制补一次，
        // 避免布局列号与删列后的物理列不一致导致漏合并。
        forceMergeTextBlockColumns(sheet, layout, dataStartRow1, dataEndRow1, rowMetaInOrder);
    }

    private static void forceMergeTextBlockColumns(Sheet sheet, PpSheetLayout layout, int dataStartRow1,
                                                   int dataEndRow1, List<Map<String, Object>> rowMetaInOrder) {
        Row header = sheet.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return;
        }
        List<Integer> targets = new ArrayList<>();
        int limit = Math.min(header.getLastCellNum(), 40);
        for (int c = 0; c < limit; c++) {
            Cell cell = header.getCell(c);
            String label = cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell).trim();
            // 只合并优先级；制程周期页面不合并（每行各自的值）
            if (label.contains("优先级") || "PriorityLevel".equalsIgnoreCase(label)) {
                targets.add(c);
            }
        }
        if (targets.isEmpty()) {
            return;
        }
        for (int col0 : targets) {
            int row = 0;
            while (row < rowMetaInOrder.size()) {
                String key = projectGroupKey(rowMetaInOrder.get(row));
                int end = row + 1;
                while (end < rowMetaInOrder.size()
                        && key.equals(projectGroupKey(rowMetaInOrder.get(end)))) {
                    end++;
                }
                if (end - row > 1) {
                    int r0 = dataStartRow1 + row;
                    int r1 = dataStartRow1 + end - 1;
                    CellRangeAddress region = new CellRangeAddress(r0 - 1, r1 - 1, col0, col0);
                    // 先清掉该区间已有的同列合并，再重建（避免 hasMerge 误判或与旧区间重叠）
                    for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
                        CellRangeAddress rg = sheet.getMergedRegion(i);
                        if (rg == null) {
                            continue;
                        }
                        boolean sameColumn = rg.getFirstColumn() == col0 && rg.getLastColumn() == col0;
                        boolean overlaps = rg.getFirstRow() <= region.getLastRow()
                                && region.getFirstRow() <= rg.getLastRow();
                        if (sameColumn && overlaps) {
                            try {
                                sheet.removeMergedRegion(i);
                            } catch (RuntimeException ignored) {
                                // continue
                            }
                        }
                    }
                    try {
                        sheet.addMergedRegion(region);
                        RegionUtil.setBorderTop(BorderStyle.THIN, region, sheet);
                        RegionUtil.setBorderBottom(BorderStyle.THIN, region, sheet);
                        RegionUtil.setBorderLeft(BorderStyle.THIN, region, sheet);
                        RegionUtil.setBorderRight(BorderStyle.THIN, region, sheet);
                    } catch (RuntimeException ignored) {
                        // 与已有合并冲突时跳过
                    }
                }
                row = end;
            }
        }
    }

    private static boolean hasMerge(Sheet sheet, CellRangeAddress want) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress rg = sheet.getMergedRegion(i);
            if (rg == null) {
                continue;
            }
            if (rg.getFirstRow() == want.getFirstRow() && rg.getLastRow() == want.getLastRow()
                    && rg.getFirstColumn() == want.getFirstColumn()
                    && rg.getLastColumn() == want.getLastColumn()) {
                return true;
            }
        }
        return false;
    }

    /** 同一项目组（不含 Item）。组内相同的前列合并成一个值。 */
    private static String projectGroupKey(Map<String, Object> meta) {
        return str(meta.get("PC")) + '\u0001'
                + str(meta.get("ProductFamily")) + '\u0001'
                + str(meta.get("PM")) + '\u0001'
                + str(meta.get("ProjectName")) + '\u0001'
                + str(meta.get("ProjectCode")) + '\u0001'
                + str(meta.get("LineType")) + '\u0001'
                + str(meta.get("ProcessStage"));
    }

    private static boolean columnUniform(List<Map<String, Object>> rows, int from, int to, int col0,
                                         PpSheetLayout layout) {
        // 页面上制程周期 / 优先级是整块合并的：组内只要有值就合并（保留首行值），
        // 不要求每行相同（-4/-1 这种本来就不同）。
        String v0 = valueAt(rows.get(from), col0, layout);
        boolean textBlockCol = col0 == layout.processSubCol
                || (layout.priorityCol >= 0 && col0 == layout.priorityCol)
                || isCycleOrPriorityColumnByHeader(rows, col0, layout);
        if (textBlockCol) {
            for (int i = from; i < to; i++) {
                String v = valueAt(rows.get(i), col0, layout);
                if (v != null && !v.isEmpty()) {
                    return true;
                }
            }
            return v0 != null && !v0.isEmpty();
        }
        String first = null;
        for (int i = from; i < to; i++) {
            String v = valueAt(rows.get(i), col0, layout);
            if (first == null) {
                first = v;
            } else if (!first.equals(v)) {
                return false;
            }
        }
        return first != null && !first.isEmpty();
    }

    /** 表头文字判定（列号可能因删列/重解析失效）：制程周期、优先级。 */
    private static boolean isCycleOrPriorityColumnByHeader(List<Map<String, Object>> rows, int col0,
                                                           PpSheetLayout layout) {
        for (Map<String, Object> meta : rows) {
            String label = str(meta.get("__header_" + col0));
            if (!label.isEmpty()) {
                return label.contains("制程周期") || label.contains("制程细分")
                        || label.contains("优先级");
            }
        }
        return false;
    }

    private static String valueAt(Map<String, Object> meta, int col0, PpSheetLayout layout) {
        if (col0 == layout.pcCol) {
            return str(meta.get("PC"));
        }
        if (col0 == layout.productFamilyCol) {
            return str(meta.get("ProductFamily"));
        }
        if (col0 == layout.pmCol) {
            return str(meta.get("PM"));
        }
        if (col0 == layout.projectNameCol) {
            return str(meta.get("ProjectName"));
        }
        if (col0 == layout.projectCodeCol) {
            return str(meta.get("ProjectCode"));
        }
        if (col0 == layout.batchQtyCol) {
            return str(meta.get("BatchQty"));
        }
        if (col0 == layout.lineTypeCol) {
            return str(meta.get("LineType"));
        }
        if (col0 == layout.processStageCol) {
            return str(meta.get("ProcessStage"));
        }
        if (col0 == layout.processSubCol) {
            return str(meta.get("ProcessSub"));
        }
        if (layout.priorityCol >= 0 && col0 == layout.priorityCol) {
            return str(meta.get("PriorityLevel"));
        }
        return "";
    }

    private static void clearDataMergesInColumns(Sheet sheet, int dataStartRow0, int dataEndRow0, int colStart0,
                                                 int colEnd0) {
        int n = sheet.getNumMergedRegions();
        if (n == 0) {
            return;
        }
        int[] drop = new int[n];
        int dropCount = 0;
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getLastRow() < dataStartRow0 || region.getFirstRow() > dataEndRow0) {
                continue;
            }
            if (region.getLastColumn() < colStart0 || region.getFirstColumn() > colEnd0) {
                continue;
            }
            drop[dropCount++] = i;
        }
        for (int k = dropCount - 1; k >= 0; k--) {
            sheet.removeMergedRegion(drop[k]);
        }
    }

    private static void applyRegionBorder(Sheet sheet, CellRangeAddress region) {
        RegionUtil.setBorderTop(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderBottom(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderLeft(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderRight(BorderStyle.THIN, region, sheet);
    }

    static Map<String, Object> metaFromDbRow(Map<String, Object> dbRow) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (dbRow == null) {
            return meta;
        }
        meta.put("JoinColA", dbRow.get("JoinColA"));
        meta.put("JoinColB", dbRow.get("JoinColB"));
        meta.put("JoinColC", dbRow.get("JoinColC"));
        meta.put("JoinColD", dbRow.get("JoinColD"));
        for (PpProdDetailDiffMeta.Field f : PpProdDetailDiffMeta.FIELDS) {
            meta.put(f.key(), dbRow.get(f.key()));
        }
        return meta;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
