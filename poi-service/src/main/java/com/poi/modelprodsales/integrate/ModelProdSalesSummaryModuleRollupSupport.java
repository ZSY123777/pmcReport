package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 产销汇总：除「销售预测」外，各项月/周 = SUM(各产销xxxx 同<strong>套实例</strong>同格)。
 * 「销售预测」保持直链「项目汇总」（项目级全量，不经厂别量产PC过滤）。
 * 同唯一键多套各 SUM 各的，不合并。产销xxxx 本身直链「项目汇总」。
 * <p>厂别格空常为文本「-」，相加须 {@link ModelProdSalesExcelFormula#sumRefsCoerced}，避免 #VALUE!。</p>
 */
public final class ModelProdSalesSummaryModuleRollupSupport {

    private ModelProdSalesSummaryModuleRollupSupport() {
    }

    /** @deprecated 请用 {@link #rewriteAllItemRowsFromPlants} */
    public static void rewriteModuleRowsFromPlants(
            XSSFWorkbook wb,
            List<Integer> years,
            List<ModelProdSalesRecord> projectRecords,
            List<ModelProdSalesRecord> plantRecords,
            List<String> plantIds,
            boolean formulaMode,
            ModelProdSalesIntegrateLog integrateLog) {
        rewriteAllItemRowsFromPlants(wb, years, projectRecords, plantRecords, plantIds, formulaMode, integrateLog);
    }

    public static void rewriteAllItemRowsFromPlants(
            XSSFWorkbook wb,
            List<Integer> years,
            List<ModelProdSalesRecord> projectRecords,
            List<ModelProdSalesRecord> plantRecords,
            List<String> plantIds,
            boolean formulaMode,
            ModelProdSalesIntegrateLog integrateLog) {
        if (wb == null || !formulaMode || projectRecords == null || projectRecords.isEmpty()
                || plantRecords == null || plantRecords.isEmpty()
                || plantIds == null || plantIds.isEmpty()) {
            return;
        }
        Sheet summary = ModelProdSalesConstants.findSummarySheet(wb);
        if (summary == null) {
            return;
        }
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int[] rollupItems = new int[ModelProdSalesLayout.ITEM_LABELS.length - 1];
        int n = 0;
        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            // 销售预测保持直链「项目汇总」，不 SUM 厂别（厂别常因量产PC过滤为 0）
            if (i == ModelProdSalesLayout.ITEM_SALES_FORECAST) {
                continue;
            }
            rollupItems[n++] = i;
        }
        Map<Integer, Map<String, Integer>> summaryRowsByItem =
                new LinkedHashMap<Integer, Map<String, Integer>>();
        Map<Integer, Map<String, List<SheetRowRef>>> plantRefsByItem =
                new LinkedHashMap<Integer, Map<String, List<SheetRowRef>>>();
        for (int itemIdx : rollupItems) {
            summaryRowsByItem.put(Integer.valueOf(itemIdx), blockItemRows(projectRecords, itemIdx));
            plantRefsByItem.put(Integer.valueOf(itemIdx),
                    new LinkedHashMap<String, List<SheetRowRef>>());
        }

        for (String plantId : plantIds) {
            if (plantId == null || plantId.trim().isEmpty()
                    || ModelProdSalesConstants.isPublicTailSheet(plantId)
                    || ModelProdSalesConstants.isPublicSheetSlot(plantId)) {
                continue;
            }
            String sheetName = ModelProdSalesConstants.plantOutputSheetName(plantId);
            Sheet plantSheet = wb.getSheet(sheetName);
            if (plantSheet == null) {
                continue;
            }
            List<ModelProdSalesRecord> ofPlant = filterByPlant(plantRecords, plantId);
            for (int itemIdx : rollupItems) {
                Map<String, Integer> rows = blockItemRows(ofPlant, itemIdx);
                Map<String, List<SheetRowRef>> plantRefs =
                        plantRefsByItem.get(Integer.valueOf(itemIdx));
                for (Map.Entry<String, Integer> e : rows.entrySet()) {
                    addRef(plantRefs, e.getKey(), sheetName, e.getValue().intValue());
                }
            }
        }
        int rewritten = 0;
        for (int itemIdx : rollupItems) {
            Map<String, Integer> summaryRows = summaryRowsByItem.get(Integer.valueOf(itemIdx));
            Map<String, List<SheetRowRef>> plantRefs = plantRefsByItem.get(Integer.valueOf(itemIdx));
            for (Map.Entry<String, Integer> e : summaryRows.entrySet()) {
                rewritten += rewriteRow(summary, e.getValue().intValue(), cols,
                        plantRefs.get(e.getKey()));
            }
        }
        if (integrateLog != null && rewritten > 0) {
            integrateLog.info("产销汇总各项已改为 SUM(产销xxxx)，重写格数约 " + rewritten);
        }
    }

    private static int rewriteRow(Sheet summary, int row0, ModelProdSalesColumnMap cols,
                                  List<SheetRowRef> plantRows) {
        if (summary == null || cols == null || plantRows == null || plantRows.isEmpty()) {
            return 0;
        }
        int n = 0;
        List<Integer> years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            for (int month = 1; month <= 12; month++) {
                int monthCol = cols.monthCol(yearIdx, month);
                int weekFirst = cols.weekCol(yearIdx, month, 0);
                int weekLast = cols.weekColEnd(yearIdx, month);
                setSumFormula(summary, row0, monthCol, plantRows);
                n++;
                for (int w = weekFirst; w <= weekLast; w++) {
                    setSumFormula(summary, row0, w, plantRows);
                    n++;
                }
            }
        }
        // Total 列：仍用本表月列 SUM（与其它行一致）
        Cell total = getOrCreate(summary, row0, cols.bridgeTotalCol());
        String first = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String last = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        total.setCellFormula(ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, last, row0 + 1));
        return n;
    }

    private static void setSumFormula(Sheet summary, int row0, int col0, List<SheetRowRef> plantRows) {
        List<String> refs = new ArrayList<String>();
        for (SheetRowRef ref : plantRows) {
            refs.add(quotedSheet(ref.sheetName) + "!"
                    + ModelProdSalesExcelUtils.colLetterFromIndex(col0) + (ref.row0 + 1));
        }
        Cell cell = getOrCreate(summary, row0, col0);
        cell.setCellFormula(ModelProdSalesExcelFormula.sumRefsCoerced(refs.toArray(new String[0])));
    }

    private static Map<String, Integer> blockItemRows(List<ModelProdSalesRecord> records, int itemIdx) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        if (records == null) {
            return out;
        }
        int start = ModelProdSalesLayout.ROW_DATA_START - 1;
        for (int i = 0; i < records.size(); i++) {
            ModelProdSalesRecord r = records.get(i);
            if (r == null) {
                continue;
            }
            String sid = r.suiteInstanceId();
            if (sid == null || sid.isEmpty()) {
                continue;
            }
            int blockStart = start + i * ModelProdSalesLayout.ROWS_PER_BLOCK;
            out.put(sid, Integer.valueOf(blockStart + itemIdx));
        }
        return out;
    }

    private static List<ModelProdSalesRecord> filterByPlant(List<ModelProdSalesRecord> records, String plantId) {
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        if (records == null || plantId == null) {
            return out;
        }
        String want = plantId.trim();
        for (ModelProdSalesRecord r : records) {
            if (r != null && r.hasPlantRatio() && want.equals(r.getRatio())) {
                out.add(r);
            }
        }
        return out;
    }

    private static void addRef(Map<String, List<SheetRowRef>> map, String suiteKey,
                               String sheetName, int row0) {
        List<SheetRowRef> list = map.get(suiteKey);
        if (list == null) {
            list = new ArrayList<SheetRowRef>();
            map.put(suiteKey, list);
        }
        list.add(new SheetRowRef(sheetName, row0));
    }

    private static String quotedSheet(String name) {
        return "'" + name.replace("'", "''") + "'";
    }

    private static Cell getOrCreate(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            cell = row.createCell(col0);
        }
        return cell;
    }

    private static final class SheetRowRef {
        final String sheetName;
        final int row0;

        SheetRowRef(String sheetName, int row0) {
            this.sheetName = sheetName;
            this.row0 = row0;
        }
    }
}
