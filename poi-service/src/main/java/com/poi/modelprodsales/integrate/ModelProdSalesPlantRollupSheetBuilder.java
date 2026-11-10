package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 最终「产销汇总」历史实现：曾对各「产销xxxx」同格相加。
 * <p>现已改为在 {@link ModelProdSalesIntegrateEngine} 中用
 * {@link ModelProdSalesSheetBuilder} 直链「项目汇总」生成，与厂别 Sheet 互不干扰。
 * 本类保留 {@link #groupByProductKey} 等工具方法供兼容/诊断。</p>
 */
public final class ModelProdSalesPlantRollupSheetBuilder {

    private ModelProdSalesPlantRollupSheetBuilder() {
    }

    /** 某一厂别 Sheet 上某产品套的块起点（0-based 行） */
    public static final class PlantBlockRef {
        public final String sheetName;
        public final int blockStartRow0;
        public final ModelProdSalesRecord record;

        public PlantBlockRef(String sheetName, int blockStartRow0, ModelProdSalesRecord record) {
            this.sheetName = sheetName;
            this.blockStartRow0 = blockStartRow0;
            this.record = record;
        }
    }

    /**
     * @param groups 套实例（同源行）→ 各厂别块引用；同唯一键多套各成一组，不合并
     */
    public static void build(XSSFWorkbook wb, List<Integer> years,
                             Map<String, List<PlantBlockRef>> groups,
                             ModelProdSalesIntegrateLog log) {
        if (wb == null || groups == null || groups.isEmpty()) {
            return;
        }
        String name = ModelProdSalesConstants.SUMMARY_SHEET_NAME;
        int existing = wb.getSheetIndex(name);
        if (existing >= 0) {
            wb.removeSheetAt(existing);
        }
        Sheet sheet = wb.createSheet(name);
        ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        writeHeaders(sheet, years, cols, styles);

        List<ModelProdSalesRecord> representative = new ArrayList<ModelProdSalesRecord>();
        List<List<PlantBlockRef>> groupList = new ArrayList<List<PlantBlockRef>>();
        for (Map.Entry<String, List<PlantBlockRef>> e : groups.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            groupList.add(e.getValue());
            representative.add(e.getValue().get(0).record);
        }

        int blockStart = ModelProdSalesLayout.ROW_DATA_START - 1;
        for (int g = 0; g < groupList.size(); g++) {
            List<PlantBlockRef> refs = groupList.get(g);
            ModelProdSalesRecord sample = representative.get(g);
            writeOneRollupBlock(sheet, cols, styles, blockStart, sample, refs);
            blockStart += ModelProdSalesLayout.ROWS_PER_BLOCK;
        }

        int lastDataRow0 = blockStart - 1;
        if (lastDataRow0 >= ModelProdSalesLayout.ROW_DATA_START - 1) {
            sheet.setAutoFilter(new CellRangeAddress(
                    ModelProdSalesLayout.ROW_HEADER - 1, lastDataRow0,
                    0, cols.totalCols() - 1));
        }
        ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                sheet, cols, styles, lastDataRow0, name);
        ModelProdSalesColumnGrouping.apply(sheet, cols);
        if (log != null) {
            log.info("已生成「" + name + "」：产品套 " + groupList.size()
                    + "（由 " + countRefs(groupList) + " 个厂别块相加）");
        }
    }

    private static int countRefs(List<List<PlantBlockRef>> groups) {
        int n = 0;
        for (List<PlantBlockRef> g : groups) {
            n += g.size();
        }
        return n;
    }

    /**
     * 按写出顺序收集：厂别 Sheet 内第 i 套 → blockStart。
     */
    public static Map<String, List<PlantBlockRef>> groupByProductKey(
            List<String> plantIds,
            List<ModelProdSalesRecord> allRecords) {
        Map<String, List<PlantBlockRef>> out = new LinkedHashMap<String, List<PlantBlockRef>>();
        if (plantIds == null || allRecords == null) {
            return out;
        }
        for (String plantId : plantIds) {
            List<ModelProdSalesRecord> plantRecords = new ArrayList<ModelProdSalesRecord>();
            for (ModelProdSalesRecord r : allRecords) {
                if (r != null && plantId.equals(r.getRatio())) {
                    plantRecords.add(r);
                }
            }
            String sheetName = ModelProdSalesConstants.plantOutputSheetName(plantId);
            for (int i = 0; i < plantRecords.size(); i++) {
                ModelProdSalesRecord r = plantRecords.get(i);
                int blockStart = ModelProdSalesLayout.ROW_DATA_START - 1
                        + i * ModelProdSalesLayout.ROWS_PER_BLOCK;
                String key = r.suiteInstanceId();
                if (key == null || key.isEmpty()) {
                    key = r.productUniqueKey();
                }
                if (key == null || key.isEmpty()) {
                    key = r.unionKey();
                }
                List<PlantBlockRef> list = out.get(key);
                if (list == null) {
                    list = new ArrayList<PlantBlockRef>();
                    out.put(key, list);
                }
                list.add(new PlantBlockRef(sheetName, blockStart, r));
            }
        }
        return out;
    }

    private static void writeHeaders(Sheet sheet, List<Integer> years,
                                     ModelProdSalesColumnMap cols, ModelProdSalesStyles styles) {
        ModelProdSalesSheetBuilder.writeHeaders(sheet, years, cols, styles);
    }

    private static void writeOneRollupBlock(Sheet sheet, ModelProdSalesColumnMap cols,
                                            ModelProdSalesStyles styles, int blockStart,
                                            ModelProdSalesRecord sample,
                                            List<PlantBlockRef> refs) {
        int blockEnd = blockStart + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
        fillKeys(sheet, blockStart, sample);
        mergeFixed(sheet, blockStart, blockEnd, styles);

        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            int r = blockStart + i;
            boolean accent = i >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
            Row row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            row.setHeightInPoints(18f);
            Cell itemCell = getOrCreate(row, ModelProdSalesHeaderCatalog.plantCategoryColIndex());
            itemCell.setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            itemCell.setCellStyle(styles.itemLabel(accent));

            // 周 = SUM(厂别)；月 = SUM(本行四周)；Total = SUM(本行各月)
            int excelRow = r + 1;
            Cell total = getOrCreate(row, cols.bridgeTotalCol());
            total.setCellStyle(styles.blockNumeric(accent));
            String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
            String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    total, ModelProdSalesExcelFormula.sumMonthRangeCoerced(monthFirst, monthLast, excelRow));

            // bridge others（当前仅备注）留空
            for (int c = cols.bridgeStart() + 1; c <= cols.bridgeEnd(); c++) {
                Cell cell = getOrCreate(row, c);
                cell.setCellStyle(styles.blockPlain());
            }
            if (cols.spacerLeft() >= 0) {
                getOrCreate(row, cols.spacerLeft()).setCellStyle(styles.blockPlain());
            }
            if (cols.spacerRight() >= 0) {
                getOrCreate(row, cols.spacerRight()).setCellStyle(styles.blockPlain());
            }
            List years = cols.getYears();
            for (int yi = 0; yi < years.size(); yi++) {
                for (int month = 1; month <= 12; month++) {
                    int monthCol = cols.monthCol(yi, month);
                    int weekFirst = cols.weekCol(yi, month, 0);
                    int weekLast = cols.weekColEnd(yi, month);
                    for (int w = 0; w < 4; w++) {
                        int weekCol = cols.weekCol(yi, month, w);
                        writeDyn(row, weekCol, styles, accent, refs, i);
                    }
                    Cell monthCell = getOrCreate(row, monthCol);
                    monthCell.setCellStyle(styles.periodNumeric(accent));
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                            monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekFirst, weekLast, excelRow));
                }
            }
        }
        mergeRemark(sheet, cols, blockStart, blockEnd, styles);
    }

    private static void mergeRemark(Sheet sheet, ModelProdSalesColumnMap cols,
                                    int blockStart, int blockEnd, ModelProdSalesStyles styles) {
        if (sheet == null || cols == null || blockEnd <= blockStart) {
            return;
        }
        int remarkCol = cols.bridgeEnd();
        if (remarkCol < 0 || remarkCol == cols.bridgeTotalCol()) {
            return;
        }
        CellStyle style = styles.blockPlain();
        String top = ModelProdSalesCellReader.read(sheet, blockStart, remarkCol);
        for (int r = blockStart; r <= blockEnd; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            Cell cell = getOrCreate(row, remarkCol);
            cell.setCellStyle(style);
            if (r > blockStart && top != null && !top.isEmpty()) {
                String cur = ModelProdSalesCellReader.read(sheet, r, remarkCol);
                if (cur == null || cur.isEmpty()) {
                    cell.setCellValue(top);
                }
            }
        }
        ModelProdSalesSheetBuilder.removeOverlappingMerges(sheet, blockStart, blockEnd, remarkCol, remarkCol);
        ModelProdSalesSheetBuilder.addMergeQuietly(sheet, blockStart, blockEnd, remarkCol, remarkCol);
    }

    private static void writeDyn(Row row, int col, ModelProdSalesStyles styles, boolean accent,
                                 List<PlantBlockRef> refs, int itemIdx) {
        Cell cell = getOrCreate(row, col);
        cell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, sumPlantCells(refs, itemIdx, col));
    }

    private static String sumPlantCells(List<PlantBlockRef> refs, int itemIdx, int col0) {
        if (refs == null || refs.isEmpty()) {
            return ModelProdSalesExcelFormula.literalDash();
        }
        String[] cellRefs = new String[refs.size()];
        for (int i = 0; i < refs.size(); i++) {
            PlantBlockRef ref = refs.get(i);
            int excelRow = ref.blockStartRow0 + itemIdx + 1;
            String sheet = "'" + ref.sheetName.replace("'", "''") + "'";
            String cell = ModelProdSalesExcelUtils.cellRef(col0, excelRow);
            cellRefs[i] = sheet + "!" + cell;
        }
        // 文本「-」当 0；全 0 显示「-」；多行错落
        return ModelProdSalesExcelFormula.sumRefsCoerced(cellRefs);
    }

    private static void fillKeys(Sheet sheet, int blockStart, ModelProdSalesRecord record) {
        if (record == null) {
            return;
        }
        Row row = sheet.getRow(blockStart);
        if (row == null) {
            row = sheet.createRow(blockStart);
        }
        if (record.hasFixedFields()) {
            String[] headers = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            for (int i = 0; i < headers.length; i++) {
                if (headers[i] == null || headers[i].isEmpty()
                        || ModelProdSalesLayout.isCategoryHeader(headers[i])) {
                    continue;
                }
                String v = ModelProdSalesLayout.resolveFixedFieldValue(record.getFixedFields(), headers[i]);
                if (v != null && !v.isEmpty()) {
                    getOrCreate(row, i).setCellValue(v);
                }
            }
            return;
        }
        getOrCreate(row, ModelProdSalesLayout.colCustomer()).setCellValue(record.getCustomer());
        if (record.getMajorModel() != null && !record.getMajorModel().isEmpty()) {
            getOrCreate(row, ModelProdSalesLayout.colMajorModel()).setCellValue(record.getMajorModel());
        }
        String model = record.getModelDpMrp();
        if (model != null && !model.isEmpty()) {
            getOrCreate(row, ModelProdSalesLayout.colModel()).setCellValue(model);
        }
        getOrCreate(row, ModelProdSalesLayout.colConfig()).setCellValue(record.getConfig());
    }

    private static void mergeFixed(Sheet sheet, int blockStart, int blockEnd, ModelProdSalesStyles styles) {
        boolean[] merge = ModelProdSalesHeaderCatalog.plantMergeFlags();
        for (int c = 0; c < merge.length; c++) {
            if (!merge[c]) {
                continue;
            }
            CellStyle style = styles.blockData(false);
            String top = ModelProdSalesCellReader.read(sheet, blockStart, c);
            for (int r = blockStart; r <= blockEnd; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    row = sheet.createRow(r);
                }
                Cell cell = getOrCreate(row, c);
                cell.setCellStyle(style);
                if (r > blockStart && top != null && !top.isEmpty()) {
                    String cur = ModelProdSalesCellReader.read(sheet, r, c);
                    if (cur == null || cur.isEmpty()) {
                        cell.setCellValue(top);
                    }
                }
            }
            if (blockEnd > blockStart) {
                ModelProdSalesSheetBuilder.removeOverlappingMerges(sheet, blockStart, blockEnd, c, c);
                ModelProdSalesSheetBuilder.addMergeQuietly(sheet, blockStart, blockEnd, c, c);
            }
        }
    }

    private static Cell getOrCreate(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
