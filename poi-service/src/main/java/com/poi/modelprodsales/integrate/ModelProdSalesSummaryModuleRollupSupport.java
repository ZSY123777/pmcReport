package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 产销汇总：除「销售预测」外，各项<strong>周</strong> = SUM(各产销xxxx 同<strong>套实例</strong>同格)。
 * 月格一律 = SUM(本行四周)；Total = SUM(本行各月)。
 * 「销售预测」周保持直链「项目汇总」；月同样是本行四周 SUM。
 * 同唯一键多套各 SUM 各的，不合并。产销xxxx 本身直链「项目汇总」。
 * <p>厂别格空常为文本「-」，相加须 {@link ModelProdSalesExcelFormula#sumRefsCoerced}，避免 #VALUE!。</p>
 */
public final class ModelProdSalesSummaryModuleRollupSupport {

    private ModelProdSalesSummaryModuleRollupSupport() {
    }

    /**
     * 厂别结果页：当前配置里的厂、纯数字厂号，以及名字已不在配置里但表头仍是厂别表（有「类别」）的旧页。
     * 集团汇总和产销汇总都要把后者算进去，不能因为改了配置就丢掉。
     */
    public static boolean countsAsPlantResultSheet(Sheet sheet) {
        if (sheet == null) {
            return false;
        }
        String name = sheet.getSheetName();
        if (name == null || name.trim().isEmpty()) {
            return false;
        }
        if (ModelProdSalesConstants.isPlantOutputSheetName(name)) {
            return true;
        }
        String t = name.trim();
        if (ModelProdSalesConstants.isSummarySheetName(t)
                || ModelProdSalesConstants.isGroupSummarySheetName(t)
                || ModelProdSalesConstants.isProjectSummarySheetName(t)
                || ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(t)
                || ModelProdSalesConstants.isPublicSheetSlot(t)
                || ModelProdSalesConstants.isPublicTailSheet(t)
                || ModelProdSalesConstants.SHEET_SALES_FORECAST.equals(t)
                || ModelProdSalesConstants.SHEET_PLANT_MASTER.equals(t)
                || ModelProdSalesConstants.SHEET_YIELD_CYCLE.equals(t)
                || ModelProdSalesConstants.sheetNameMatchesSlot(t, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL)
                || ModelProdSalesConstants.isSortMapSheet(t)) {
            return false;
        }
        for (String legacy : ModelProdSalesConstants.LEGACY_COMBINED_PLANT_SHEETS) {
            if (legacy.equals(t)) {
                return false;
            }
        }
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        Row header = sheet.getRow(header0);
        if (header == null) {
            return false;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String v = ModelProdSalesCellReader.read(sheet, header0, c);
            if (v != null && "类别".equals(v.trim())) {
                return true;
            }
        }
        return false;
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
        Map<String, Integer> summaryBlockStarts = new LinkedHashMap<String, Integer>();
        int start = ModelProdSalesLayout.rowDataStart() - 1;
        for (int i = 0; i < projectRecords.size(); i++) {
            ModelProdSalesRecord r = projectRecords.get(i);
            if (r == null) {
                continue;
            }
            String sid = r.suiteInstanceId();
            if (sid == null || sid.isEmpty()) {
                continue;
            }
            summaryBlockStarts.put(sid, Integer.valueOf(start + i * ModelProdSalesLayout.ROWS_PER_BLOCK));
        }
        rewriteBlocksFromPlants(wb, years, summaryBlockStarts, plantIds, formulaMode, integrateLog);
    }

    /**
     * 仅重写指定汇总块（按 suiteId → 块起始行）为 SUM(厂别同套)；不碰未列出的旧块。
     * 厂别行号从各厂别 Sheet 实际扫描，适配「末尾追加」后的布局。
     */
    public static void rewriteBlocksFromPlants(
            XSSFWorkbook wb,
            List<Integer> years,
            Map<String, Integer> summaryBlockStartsBySuite,
            List<String> plantIds,
            boolean formulaMode,
            ModelProdSalesIntegrateLog integrateLog) {
        if (wb == null || !formulaMode
                || summaryBlockStartsBySuite == null || summaryBlockStartsBySuite.isEmpty()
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
            if (i == ModelProdSalesLayout.ITEM_SALES_FORECAST) {
                continue;
            }
            rollupItems[n++] = i;
        }

        Map<String, List<SheetRowRef>> plantBlockStartsBySuite =
                new LinkedHashMap<String, List<SheetRowRef>>();
        for (String plantId : plantIds) {
            if (plantId == null || plantId.trim().isEmpty()
                    || ModelProdSalesConstants.isPublicTailSheet(plantId)
                    || ModelProdSalesConstants.isPublicSheetSlot(plantId)) {
                continue;
            }
            String sheetName = ModelProdSalesConstants.plantOutputSheetName(plantId);
            Sheet plantSheet = wb.getSheet(sheetName);
            if (plantSheet == null) {
                // 兼容历史「产销1000」
                plantSheet = wb.getSheet(ModelProdSalesConstants.OUTPUT_SHEET_PREFIX_LEGACY + plantId.trim());
                if (plantSheet != null) {
                    sheetName = plantSheet.getSheetName();
                }
            }
            if (plantSheet == null) {
                continue;
            }
            Map<String, Integer> onPlant = scanSuiteBlockStarts(plantSheet);
            for (Map.Entry<String, Integer> e : onPlant.entrySet()) {
                if (!summaryBlockStartsBySuite.containsKey(e.getKey())) {
                    continue;
                }
                addRef(plantBlockStartsBySuite, e.getKey(), sheetName, e.getValue().intValue());
            }
        }

        int rewritten = 0;
        for (Map.Entry<String, Integer> e : summaryBlockStartsBySuite.entrySet()) {
            String sid = e.getKey();
            int blockStart = e.getValue().intValue();
            List<SheetRowRef> plantBlocks = plantBlockStartsBySuite.get(sid);
            if (plantBlocks == null || plantBlocks.isEmpty()) {
                continue;
            }
            for (int itemIdx : rollupItems) {
                List<SheetRowRef> itemRefs = new ArrayList<SheetRowRef>();
                for (SheetRowRef b : plantBlocks) {
                    itemRefs.add(new SheetRowRef(b.sheetName, b.row0 + itemIdx));
                }
                rewritten += rewriteRow(summary, blockStart + itemIdx, cols, itemRefs);
            }
        }
        if (integrateLog != null && rewritten > 0) {
            integrateLog.info("产销汇总新增套已改为 SUM(产销xxxx)，重写格数约 " + rewritten);
        }
    }

    /**
     * 「汇总」已经按项目套写好之后调用。
     * 销售预测保持直链「项目」。其余项的周 = SUM(各分厂同套同格)，月 = SUM(本行四周)，Total = SUM(本行各月)。
     * 同一项目键按从上到下的第几套配对。
     */
    public static void rewriteWrittenSummaryFromPlants(XSSFWorkbook wb, List<Integer> years,
                                                       ModelProdSalesIntegrateLog integrateLog) {
        if (wb == null || years == null || years.isEmpty()) {
            return;
        }
        Sheet summary = ModelProdSalesConstants.findSummarySheet(wb);
        if (summary == null) {
            return;
        }
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        Map<String, List<Map<Integer, List<SheetRowRef>>>> plantsByKey =
                new LinkedHashMap<String, List<Map<Integer, List<SheetRowRef>>>>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet plant = wb.getSheetAt(i);
            if (plant == null || !countsAsPlantResultSheet(plant)) {
                continue;
            }
            Map<String, Integer> seenOnPlant = new LinkedHashMap<String, Integer>();
            for (SuiteBlock block : listSuiteBlocks(plant)) {
                int occ = seenOnPlant.containsKey(block.key) ? seenOnPlant.get(block.key).intValue() : 0;
                seenOnPlant.put(block.key, Integer.valueOf(occ + 1));
                List<Map<Integer, List<SheetRowRef>>> occList = plantsByKey.get(block.key);
                if (occList == null) {
                    occList = new ArrayList<Map<Integer, List<SheetRowRef>>>();
                    plantsByKey.put(block.key, occList);
                }
                while (occList.size() <= occ) {
                    occList.add(new LinkedHashMap<Integer, List<SheetRowRef>>());
                }
                Map<Integer, List<SheetRowRef>> byItem = occList.get(occ);
                for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ITEM_LABELS.length; itemIdx++) {
                    List<SheetRowRef> list = byItem.get(Integer.valueOf(itemIdx));
                    if (list == null) {
                        list = new ArrayList<SheetRowRef>();
                        byItem.put(Integer.valueOf(itemIdx), list);
                    }
                    list.add(new SheetRowRef(plant.getSheetName(), block.row0 + itemIdx));
                }
            }
        }
        Map<String, Integer> seenOnSummary = new LinkedHashMap<String, Integer>();
        int rewritten = 0;
        for (SuiteBlock block : listSuiteBlocks(summary)) {
            int occ = seenOnSummary.containsKey(block.key) ? seenOnSummary.get(block.key).intValue() : 0;
            seenOnSummary.put(block.key, Integer.valueOf(occ + 1));
            List<Map<Integer, List<SheetRowRef>>> occList = plantsByKey.get(block.key);
            Map<Integer, List<SheetRowRef>> byItem =
                    occList != null && occ < occList.size() ? occList.get(occ) : null;
            if (byItem == null) {
                continue;
            }
            for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ITEM_LABELS.length; itemIdx++) {
                if (itemIdx == ModelProdSalesLayout.ITEM_SALES_FORECAST) {
                    continue;
                }
                List<SheetRowRef> refs = byItem.get(Integer.valueOf(itemIdx));
                rewritten += rewriteRow(summary, block.row0 + itemIdx, cols, refs);
            }
        }
        if (integrateLog != null) {
            integrateLog.info("「汇总」已按分厂重写，格数约 " + rewritten + "（销售预测仍直链项目）");
        }
    }

    /** 一套数据块：键 + 起始行。同键多套都保留，按表上从上到下的顺序。 */
    public static final class SuiteBlock {
        public final String key;
        public final int row0;

        public SuiteBlock(String key, int row0) {
            this.key = key;
            this.row0 = row0;
        }
    }

    /**
     * 全部套块，同项目键不合并。
     * {@link #scanSuiteBlockStarts} 的 Map 同键只留最后一套，集团汇总不能用它配对。
     */
    public static java.util.List<SuiteBlock> listSuiteBlocks(Sheet sheet) {
        java.util.List<SuiteBlock> out = new java.util.ArrayList<SuiteBlock>();
        if (sheet == null) {
            return out;
        }
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        int start = ModelProdSalesLayout.rowDataStart() - 1;
        int last = sheet.getLastRowNum();
        int step = ModelProdSalesLayout.blockRows(sheet.getSheetName());
        for (int block = start; block <= last; block += step) {
            if (!looksLikeSuiteBlock(sheet, block, catCol, fixedHeaders)) {
                break;
            }
            String key = suiteKeyAt(sheet, block);
            if (!key.isEmpty()) {
                out.add(new SuiteBlock(key, block));
            }
        }
        return out;
    }

    /**
     * 套身份。分厂和集团汇总用同一套项目信息列，空缓存时用公式原文，才能把同一套在各厂对上。
     * 对不上时返回空串。
     */
    public static String suiteKeyAt(Sheet sheet, int row0) {
        if (sheet == null || row0 < 0) {
            return "";
        }
        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        Map<String, String> fixed = new LinkedHashMap<String, String>();
        for (int c = 0; c < fixedHeaders.length; c++) {
            String h = fixedHeaders[c];
            if (h == null || h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h)) {
                continue;
            }
            String v = ModelProdSalesCellReader.readLink(sheet, row0, c);
            if (v != null && !v.isEmpty()) {
                fixed.put(h, v);
            }
        }
        String productKey = ModelProdSalesProductKey.of(fixed);
        if (ModelProdSalesProductKey.isBlank(productKey)) {
            return "";
        }
        return "pk:" + productKey;
    }

    /** 扫描 Sheet 上各套块起始行（同键只保留最后一套，供旧的按键查找）。 */
    public static Map<String, Integer> scanSuiteBlockStarts(Sheet sheet) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        for (SuiteBlock block : listSuiteBlocks(sheet)) {
            out.put(block.key, Integer.valueOf(block.row0));
        }
        return out;
    }

    private static boolean looksLikeSuiteBlock(Sheet sheet, int block, int catCol, String[] fixedHeaders) {
        String cat = ModelProdSalesCellReader.read(sheet, block, catCol);
        if (cat != null && !cat.isEmpty()) {
            String t = cat.trim();
            if (com.poi.modelprodsales.ModelProdSalesConstants.isSalesForecastBizCategory(t)) {
                return true;
            }
            for (String label : ModelProdSalesLayout.ITEM_LABELS) {
                if (label != null && label.equals(t)) {
                    return true;
                }
            }
        }
        for (int c = 0; c < fixedHeaders.length; c++) {
            String h = fixedHeaders[c];
            if (h == null || h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h)) {
                continue;
            }
            String v = ModelProdSalesCellReader.readLink(sheet, block, c);
            if (v != null && !v.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static int rewriteRow(Sheet summary, int row0, ModelProdSalesColumnMap cols,
                                  List<SheetRowRef> plantRows) {
        if (summary == null || cols == null || plantRows == null || plantRows.isEmpty()) {
            return 0;
        }
        int n = 0;
        int excelRow = row0 + 1;
        List<Integer> years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            for (int month = 1; month <= 12; month++) {
                int monthCol = cols.monthCol(yearIdx, month);
                int weekFirst = cols.weekCol(yearIdx, month, 0);
                int weekLast = cols.weekColEnd(yearIdx, month);
                for (int w = weekFirst; w <= weekLast; w++) {
                    setSumFormula(summary, row0, w, plantRows);
                    n++;
                }
                // 月格 = SUM(本行四周)，含已过去的月；不写厂别月常数、不按周是否有数改 0
                Cell monthCell = getOrCreate(summary, row0, monthCol);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekFirst, weekLast, excelRow));
                n++;
            }
        }
        // Total = SUM(本行各月)
        Cell total = getOrCreate(summary, row0, cols.bridgeTotalCol());
        String first = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String last = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(total, ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, last, excelRow));
        return n;
    }

    private static void setSumFormula(Sheet summary, int row0, int col0, List<SheetRowRef> plantRows) {
        List<String> refs = new ArrayList<String>();
        for (SheetRowRef ref : plantRows) {
            refs.add(quotedSheet(ref.sheetName) + "!"
                    + ModelProdSalesExcelUtils.colLetterFromIndex(col0) + (ref.row0 + 1));
        }
        Cell cell = getOrCreate(summary, row0, col0);
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, ModelProdSalesExcelFormula.sumRefsCoerced(refs.toArray(new String[0])));
    }

    private static Map<String, Integer> blockItemRows(List<ModelProdSalesRecord> records, int itemIdx) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        if (records == null) {
            return out;
        }
        int start = ModelProdSalesLayout.rowDataStart() - 1;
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
