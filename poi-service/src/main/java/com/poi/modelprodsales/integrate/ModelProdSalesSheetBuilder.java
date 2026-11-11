package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.util.List;

/**
 * 构建「产销汇总」Sheet：双行表头 + 3 套样例数据 + 套边框。
 */
public final class ModelProdSalesSheetBuilder {

    private ModelProdSalesSheetBuilder() {
    }

    /**
     * 产销汇总 / 产销xxxx：按标准「月→桥接→周」重写表头样式，并套默认列组合（与生成/手改一致）。
     * 不改数据区；用于产销最终叠表后对齐视图。
     */
    public static void applyStandardHeaderAndColumnView(Sheet sheet, List<Integer> years) {
        if (sheet == null || years == null || years.isEmpty()) {
            return;
        }
        if (!(sheet.getWorkbook() instanceof XSSFWorkbook)) {
            return;
        }
        applyStandardHeaderAndColumnView(sheet, years, new ModelProdSalesStyles((XSSFWorkbook) sheet.getWorkbook()));
    }

    /** 多 Sheet 刷表头时复用同一 {@link ModelProdSalesStyles}，避免样式对象膨胀。 */
    public static void applyStandardHeaderAndColumnView(Sheet sheet, List<Integer> years,
                                                        ModelProdSalesStyles styles) {
        if (sheet == null || years == null || years.isEmpty() || styles == null) {
            return;
        }
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        writeHeaders(sheet, years, cols, styles);
        int lastDataRow0 = Math.max(sheet.getLastRowNum(), ModelProdSalesLayout.ROW_DATA_START - 1);
        ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                sheet, cols, styles, lastDataRow0, sheet.getSheetName());
        applyColumnWidths(sheet, cols);
    }

    public static void buildSummarySheet(XSSFWorkbook wb, List<Integer> years,
                                         boolean includeSampleBlock, boolean formulaMode) {
        buildSummarySheet(wb, years, includeSampleBlock, formulaMode, null, null, null, null);
    }

    public static void buildSummarySheet(XSSFWorkbook wb, List<Integer> years,
                                         boolean includeSampleBlock, boolean formulaMode,
                                         List<ModelProdSalesRecord> records,
                                         ModelProdSalesSheetLayout salesForecastLayout,
                                         Sheet salesForecastSheet) {
        buildSummarySheet(wb, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, null);
    }

    public static void buildSummarySheet(XSSFWorkbook wb, List<Integer> years,
                                         boolean includeSampleBlock, boolean formulaMode,
                                         List<ModelProdSalesRecord> records,
                                         ModelProdSalesSheetLayout salesForecastLayout,
                                         Sheet salesForecastSheet,
                                         ModelProdSalesSalesForecastIndex salesForecastIndex) {
        buildOutputSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, years, includeSampleBlock,
                formulaMode, records, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                null, null, null, null, null, null,
                ModelProdSalesYieldCycleProcessIndex.empty());
    }

    public static void buildSummarySheet(XSSFWorkbook wb, List<Integer> years,
                                         boolean includeSampleBlock, boolean formulaMode,
                                         List<ModelProdSalesRecord> records,
                                         ModelProdSalesSheetLayout salesForecastLayout,
                                         Sheet salesForecastSheet,
                                         ModelProdSalesSalesForecastIndex salesForecastIndex,
                                         ModelProdSalesPlantMasterLayout plantMasterLayout,
                                         Sheet plantMasterSheet,
                                         ModelProdSalesPlantMasterIndex plantMasterIndex,
                                         ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                         Sheet yieldCycleSheet,
                                         ModelProdSalesYieldCycleIndex yieldCycleIndex) {
        buildSummarySheet(wb, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex,
                ModelProdSalesYieldCycleProcessIndex.empty());
    }

    public static void buildSummarySheet(XSSFWorkbook wb, List<Integer> years,
                                         boolean includeSampleBlock, boolean formulaMode,
                                         List<ModelProdSalesRecord> records,
                                         ModelProdSalesSheetLayout salesForecastLayout,
                                         Sheet salesForecastSheet,
                                         ModelProdSalesSalesForecastIndex salesForecastIndex,
                                         ModelProdSalesPlantMasterLayout plantMasterLayout,
                                         Sheet plantMasterSheet,
                                         ModelProdSalesPlantMasterIndex plantMasterIndex,
                                         ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                         Sheet yieldCycleSheet,
                                         ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                         ModelProdSalesYieldCycleProcessIndex yieldProcessIndex) {
        buildOutputSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, years, includeSampleBlock,
                formulaMode, records, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex);
    }

    public static void buildOutputSheet(XSSFWorkbook wb, String sheetName, List<Integer> years,
                                        boolean includeSampleBlock, boolean formulaMode,
                                        List<ModelProdSalesRecord> records,
                                        ModelProdSalesSheetLayout salesForecastLayout,
                                        Sheet salesForecastSheet,
                                        ModelProdSalesSalesForecastIndex salesForecastIndex,
                                        ModelProdSalesPlantMasterLayout plantMasterLayout,
                                        Sheet plantMasterSheet,
                                        ModelProdSalesPlantMasterIndex plantMasterIndex) {
        buildOutputSheet(wb, sheetName, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                null, null, null, ModelProdSalesYieldCycleProcessIndex.empty());
    }

    public static void buildOutputSheet(XSSFWorkbook wb, String sheetName, List<Integer> years,
                                        boolean includeSampleBlock, boolean formulaMode,
                                        List<ModelProdSalesRecord> records,
                                        ModelProdSalesSheetLayout salesForecastLayout,
                                        Sheet salesForecastSheet,
                                        ModelProdSalesSalesForecastIndex salesForecastIndex,
                                        ModelProdSalesPlantMasterLayout plantMasterLayout,
                                        Sheet plantMasterSheet,
                                        ModelProdSalesPlantMasterIndex plantMasterIndex,
                                        ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                        Sheet yieldCycleSheet,
                                        ModelProdSalesYieldCycleIndex yieldCycleIndex) {
        buildOutputSheet(wb, sheetName, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex,
                ModelProdSalesYieldCycleProcessIndex.empty());
    }

    public static void buildOutputSheet(XSSFWorkbook wb, String sheetName, List<Integer> years,
                                        boolean includeSampleBlock, boolean formulaMode,
                                        List<ModelProdSalesRecord> records,
                                        ModelProdSalesSheetLayout salesForecastLayout,
                                        Sheet salesForecastSheet,
                                        ModelProdSalesSalesForecastIndex salesForecastIndex,
                                        ModelProdSalesPlantMasterLayout plantMasterLayout,
                                        Sheet plantMasterSheet,
                                        ModelProdSalesPlantMasterIndex plantMasterIndex,
                                        ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                        Sheet yieldCycleSheet,
                                        ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                        ModelProdSalesYieldCycleProcessIndex yieldProcessIndex) {
        buildOutputSheet(wb, sheetName, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                null, null);
    }

    public static void buildOutputSheet(XSSFWorkbook wb, String sheetName, List<Integer> years,
                                        boolean includeSampleBlock, boolean formulaMode,
                                        List<ModelProdSalesRecord> records,
                                        ModelProdSalesSheetLayout salesForecastLayout,
                                        Sheet salesForecastSheet,
                                        ModelProdSalesSalesForecastIndex salesForecastIndex,
                                        ModelProdSalesPlantMasterLayout plantMasterLayout,
                                        Sheet plantMasterSheet,
                                        ModelProdSalesPlantMasterIndex plantMasterIndex,
                                        ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                        Sheet yieldCycleSheet,
                                        ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                        ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                        ModelProdSalesBundleSheetIndex bundleIndex,
                                        Sheet bundleSheet) {
        buildOutputSheet(wb, sheetName, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, null, null);
    }

    public static void buildOutputSheet(XSSFWorkbook wb, String sheetName, List<Integer> years,
                                        boolean includeSampleBlock, boolean formulaMode,
                                        List<ModelProdSalesRecord> records,
                                        ModelProdSalesSheetLayout salesForecastLayout,
                                        Sheet salesForecastSheet,
                                        ModelProdSalesSalesForecastIndex salesForecastIndex,
                                        ModelProdSalesPlantMasterLayout plantMasterLayout,
                                        Sheet plantMasterSheet,
                                        ModelProdSalesPlantMasterIndex plantMasterIndex,
                                        ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                        Sheet yieldCycleSheet,
                                        ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                        ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                        ModelProdSalesBundleSheetIndex bundleIndex,
                                        Sheet bundleSheet,
                                        ModelProdSalesSummarySalesIndex summarySalesIndex) {
        buildOutputSheet(wb, sheetName, years, includeSampleBlock, formulaMode, records,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, summarySalesIndex, null);
    }

    public static void buildOutputSheet(XSSFWorkbook wb, String sheetName, List<Integer> years,
                                        boolean includeSampleBlock, boolean formulaMode,
                                        List<ModelProdSalesRecord> records,
                                        ModelProdSalesSheetLayout salesForecastLayout,
                                        Sheet salesForecastSheet,
                                        ModelProdSalesSalesForecastIndex salesForecastIndex,
                                        ModelProdSalesPlantMasterLayout plantMasterLayout,
                                        Sheet plantMasterSheet,
                                        ModelProdSalesPlantMasterIndex plantMasterIndex,
                                        ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                        Sheet yieldCycleSheet,
                                        ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                        ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                        ModelProdSalesBundleSheetIndex bundleIndex,
                                        Sheet bundleSheet,
                                        ModelProdSalesSummarySalesIndex summarySalesIndex,
                                        ModelProdSalesStyles sharedStyles) {
        if (ModelProdSalesConstants.isPublicTailSheet(sheetName)
                || ModelProdSalesConstants.isPublicSheetSlot(sheetName)) {
            // 5001 等透传公共 Sheet：原样保留，禁止按厂别表覆写
            return;
        }
        Sheet sheet = wb.getSheet(sheetName);
        if (sheet == null) {
            sheet = wb.createSheet(sheetName);
        }
        ModelProdSalesStyles styles = sharedStyles != null ? sharedStyles : new ModelProdSalesStyles(wb);
        // 最终厂别表：固定公共表头（月 → 桥接 → 周），含历史月/周折叠；公式仍可直链产销汇总。
        // 不再对齐个人「产销汇总」的近周→远月无桥接布局。
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        writeHeaders(sheet, years, cols, styles);
        int lastDataRow0 = writeDataBlocks(sheet, cols, styles, formulaMode, records,
                includeSampleBlock, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, summarySalesIndex);
        applyAutoFilter(sheet, lastDataRow0, cols.totalCols() - 1);
        ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                sheet, cols, styles, lastDataRow0, sheetName);
        applyColumnWidths(sheet, cols);
    }

    /** 厂别表动态列与产销汇总一致：周列（近）→ 月列（远），无桥接 */
    private static void writeAlignedHeaders(Sheet sheet, ModelProdSalesBundleAlignedLayout aligned,
                                            ModelProdSalesStyles styles) {
        int groupRowIdx = ModelProdSalesLayout.ROW_WEEK_GROUP - 1;
        int headerRowIdx = ModelProdSalesLayout.ROW_HEADER - 1;
        Row groupRow = sheet.getRow(groupRowIdx);
        if (groupRow == null) {
            groupRow = sheet.createRow(groupRowIdx);
        }
        groupRow.setHeightInPoints(18f);
        Row headerRow = sheet.getRow(headerRowIdx);
        if (headerRow == null) {
            headerRow = sheet.createRow(headerRowIdx);
        }
        headerRow.setHeightInPoints(28f);

        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (int c = 0; c < fixedHeaders.length; c++) {
            Cell cell = getOrCreateCell(headerRow, c);
            cell.setCellValue(fixedHeaders[c]);
            cell.setCellStyle(styles.fixedHeader());
            getOrCreateCell(groupRow, c).setCellStyle(styles.fixedHeader());
        }

        int weekBandStart = -1;
        String weekBandLabel = null;
        int lastWeekCol = -1;
        for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
            Cell headerCell = getOrCreateCell(headerRow, dc.col0());
            headerCell.setCellValue(dc.label());
            headerCell.setCellStyle(styles.weekHeader(dc.month()));

            Cell groupCell = getOrCreateCell(groupRow, dc.col0());
            if (dc.isWeek()) {
                String g = ModelProdSalesBundleAlignedLayout.normalizeGroupLabel(dc.groupLabel(), dc);
                groupCell.setCellValue(g);
                groupCell.setCellStyle(styles.weekGroupLabel());
                if (weekBandStart < 0) {
                    weekBandStart = dc.col0();
                    weekBandLabel = g;
                } else if (weekBandLabel != null && !weekBandLabel.equals(g)) {
                    addMergeQuietly(sheet, groupRowIdx, groupRowIdx, weekBandStart, lastWeekCol);
                    weekBandStart = dc.col0();
                    weekBandLabel = g;
                }
                lastWeekCol = dc.col0();
            } else {
                if (weekBandStart >= 0) {
                    addMergeQuietly(sheet, groupRowIdx, groupRowIdx, weekBandStart, lastWeekCol);
                    weekBandStart = -1;
                    weekBandLabel = null;
                    lastWeekCol = -1;
                }
                groupCell.setCellStyle(styles.monthHeader(0));
            }
        }
        if (weekBandStart >= 0 && lastWeekCol >= weekBandStart) {
            addMergeQuietly(sheet, groupRowIdx, groupRowIdx, weekBandStart, lastWeekCol);
        }

        // 远月区：同年连续列合并写年份
        int mi = 0;
        List<ModelProdSalesBundleAlignedLayout.DynCol> dyn = aligned.dynCols();
        while (mi < dyn.size()) {
            ModelProdSalesBundleAlignedLayout.DynCol d = dyn.get(mi);
            if (!d.isMonth()) {
                mi++;
                continue;
            }
            int year = d.year();
            int c1 = d.col0();
            int j = mi + 1;
            while (j < dyn.size() && dyn.get(j).isMonth() && dyn.get(j).year() == year) {
                j++;
            }
            int c2 = dyn.get(j - 1).col0();
            Cell yearCell = getOrCreateCell(groupRow, c1);
            yearCell.setCellValue(String.valueOf(year));
            yearCell.setCellStyle(styles.monthHeader(0));
            for (int c = c1; c <= c2; c++) {
                Cell cell = getOrCreateCell(groupRow, c);
                cell.setCellValue(String.valueOf(year));
                cell.setCellStyle(styles.monthHeader(0));
            }
            addMergeQuietly(sheet, groupRowIdx, groupRowIdx, c1, c2);
            mi = j;
        }
    }

    private static void applyAlignedColumnWidths(Sheet sheet, ModelProdSalesBundleAlignedLayout aligned) {
        String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (int c = 0; c < fixed.length; c++) {
            String h = c < fixed.length ? fixed[c] : "";
            int chars = 14;
            if ("机种-DP/MRP".equals(h) || "大机种".equals(h) || "项目号".equals(h)
                    || "WIP(换算成模块产出)".equals(h)) {
                chars = 28;
            } else if ("配置".equals(h) || "上月未开工单".equals(h)
                    || ModelProdSalesLayout.isCategoryHeader(h)) {
                chars = 16;
            }
            sheet.setColumnWidth(c, chars * 256);
        }
        for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
            sheet.setColumnWidth(dc.col0(), 11 * 256);
        }
    }

    /**
     * 最终「产销」对齐「产销汇总」时，同样保留锚点之前一年的历史周列，
     * 并默认折叠隐藏，行为与个人产销数据模板一致。
     */
    private static void applyAlignedHistoryWeekOutlineCollapsed(Sheet sheet,
                                                                ModelProdSalesBundleAlignedLayout aligned) {
        java.time.YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null || aligned == null || aligned.isEmpty()) {
            return;
        }
        int firstHistoryWeekCol = -1;
        java.util.Set<Integer> historyWeekCols = new java.util.LinkedHashSet<Integer>();
        for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
            if (!dc.isWeek()) {
                continue;
            }
            java.time.YearMonth ym = java.time.YearMonth.of(dc.year(), dc.month());
            if (!ym.isBefore(anchor)) {
                continue;
            }
            historyWeekCols.add(dc.col0());
            if (firstHistoryWeekCol < 0) {
                firstHistoryWeekCol = dc.col0();
            }
        }
        if (historyWeekCols.isEmpty()) {
            return;
        }
        if (!(sheet instanceof XSSFSheet)) {
            for (Integer col0 : historyWeekCols) {
                sheet.setColumnHidden(col0, true);
            }
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        CTWorksheet ct = xssf.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        ct.getSheetFormatPr().setOutlineLevelCol((short) 1);
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        ct.getSheetPr().getOutlinePr().setSummaryRight(true);

        int totalCols = aligned.totalCols();
        int[] widths = new int[totalCols];
        for (int c = 0; c < totalCols; c++) {
            widths[c] = sheet.getColumnWidth(c);
        }

        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        for (int c = 0; c < totalCols; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = (c < widths.length && widths[c] > 0) ? widths[c] : 11 * 256;
            col.setWidth(width / 256.0);
            col.setCustomWidth(true);
            if (historyWeekCols.contains(c)) {
                col.setOutlineLevel((short) 1);
                col.setHidden(true);
                if (c == firstHistoryWeekCol) {
                    col.setCollapsed(true);
                }
            }
        }
        for (Integer col0 : historyWeekCols) {
            sheet.setColumnHidden(col0, true);
        }
    }

    private static int writeDataBlocksAligned(Sheet sheet, ModelProdSalesBundleAlignedLayout aligned,
                                              ModelProdSalesStyles styles, boolean formulaMode,
                                              List<ModelProdSalesRecord> records,
                                              boolean includeSampleBlock,
                                              ModelProdSalesBundleSheetIndex bundleIndex,
                                              Sheet bundleSheet) {
        int blockCount;
        if (records != null && !records.isEmpty()) {
            blockCount = records.size();
        } else if (includeSampleBlock) {
            blockCount = ModelProdSalesLayout.SAMPLE_BLOCK_COUNT;
        } else {
            return ModelProdSalesLayout.ROW_HEADER - 1;
        }
        int startRow = ModelProdSalesLayout.ROW_DATA_START - 1;
        int lastRow = startRow - 1;
        int lastCol = aligned.totalCols() - 1;
        for (int block = 0; block < blockCount; block++) {
            int blockStart = startRow + block * ModelProdSalesLayout.ROWS_PER_BLOCK;
            int blockEnd = blockStart + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
            ModelProdSalesRecord record = (records != null && block < records.size())
                    ? records.get(block) : null;
            fillRecordKeys(sheet, blockStart, record);
            mergeBlockFixedColumnsByConfig(sheet, blockStart, blockEnd, styles);
            for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
                int r = blockStart + i;
                boolean accent = i >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
                Row row = sheet.getRow(r);
                if (row == null) {
                    row = sheet.createRow(r);
                }
                row.setHeightInPoints(18f);
                Cell itemCell = getOrCreateCell(row, ModelProdSalesHeaderCatalog.plantCategoryColIndex());
                itemCell.setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
                itemCell.setCellStyle(styles.itemLabel(accent));
                ModelProdSalesItemCommentSupport.applyIfApplicable(sheet, itemCell, i);
            }
            ModelProdSalesBlockFormulaWriter.writeBlockAligned(sheet, aligned, blockStart, styles,
                    formulaMode, record, bundleIndex, bundleSheet);
            // 月/周动态列：套缘外黑、内灰（按格位置，不用 RegionUtil）
            if (lastCol >= ModelProdSalesHeaderCatalog.plantFixedCount()) {
                ModelProdSalesPeriodBorderPainter.paint(sheet, styles, blockStart, blockEnd,
                        ModelProdSalesHeaderCatalog.plantFixedCount(), lastCol);
            }
            lastRow = blockEnd;
        }
        return lastRow;
    }

    static void writeHeaders(Sheet sheet, List<Integer> years, ModelProdSalesColumnMap cols,
                                       ModelProdSalesStyles styles) {
        int groupRowIdx = ModelProdSalesLayout.ROW_WEEK_GROUP - 1;
        int headerRowIdx = ModelProdSalesLayout.ROW_HEADER - 1;

        Row groupRow = sheet.getRow(groupRowIdx);
        if (groupRow == null) {
            groupRow = sheet.createRow(groupRowIdx);
        }
        groupRow.setHeightInPoints(18f);

        Row headerRow = sheet.getRow(headerRowIdx);
        if (headerRow == null) {
            headerRow = sheet.createRow(headerRowIdx);
        }
        headerRow.setHeightInPoints(28f);

        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (int c = 0; c < fixedHeaders.length; c++) {
            Cell cell = getOrCreateCell(headerRow, c);
            cell.setCellValue(fixedHeaders[c]);
            cell.setCellStyle(styles.fixedHeader());
        }

        int col = cols.monthStart();
        for (int year : years) {
            int yearIdx = ModelProdSalesLayout.yearIndex(years, year);
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                Cell monthCell = getOrCreateCell(headerRow, col);
                monthCell.setCellValue(ModelProdSalesLayout.monthHeaderText(year, month));
                monthCell.setCellStyle(styles.monthHeader(yearIdx));
                col++;
            }
        }

        if (cols.spacerLeft() >= 0) {
            getOrCreateCell(headerRow, cols.spacerLeft()).setCellStyle(styles.spacerHeader());
        }
        for (int b = 0; b < ModelProdSalesHeaderCatalog.plantBridgeHeaders().length; b++) {
            int bridgeCol = cols.bridgeStart() + b;
            Cell bridgeCell = getOrCreateCell(headerRow, bridgeCol);
            bridgeCell.setCellValue(ModelProdSalesHeaderCatalog.plantBridgeHeaders()[b]);
            bridgeCell.setCellStyle(styles.bridgeHeader());
        }
        if (cols.spacerRight() >= 0) {
            getOrCreateCell(headerRow, cols.spacerRight()).setCellStyle(styles.spacerHeader());
        }

        for (int year : years) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                int yearIdx = ModelProdSalesLayout.yearIndex(years, year);
                int weekFirst = cols.weekCol(yearIdx, month, 0);
                String period = ModelProdSalesLayout.periodLabel(year, month);
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    int weekCol = weekFirst + w;
                    Cell labelCell = getOrCreateCell(groupRow, weekCol);
                    labelCell.setCellValue(period);
                    labelCell.setCellStyle(styles.weekGroupLabel());

                    Cell weekCell = getOrCreateCell(headerRow, weekCol);
                    weekCell.setCellValue(ModelProdSalesLayout.weekHeaderText(year, month, w));
                    weekCell.setCellStyle(styles.weekHeader(month));
                }
                int weekLast = weekFirst + ModelProdSalesLayout.WEEKS_PER_MONTH - 1;
                addMergeQuietly(sheet, groupRowIdx, groupRowIdx, weekFirst, weekLast);
            }
        }
    }

    /**
     * 在已有厂别/汇总 Sheet 末尾追加数据块（不改写既有块、不重建表头）。
     *
     * @return 本次追加首块起始行（0-based）；无记录则返回下一空块起始行
     */
    public static int appendRecords(Sheet sheet, List<Integer> years,
                                    List<ModelProdSalesRecord> records,
                                    ModelProdSalesBundleSheetIndex bundleIndex,
                                    Sheet bundleSheet,
                                    ModelProdSalesStyles styles,
                                    boolean formulaMode) {
        if (sheet == null) {
            throw new IllegalArgumentException("Sheet 为空");
        }
        int start = nextDataBlockStart0(sheet);
        if (records == null || records.isEmpty()) {
            return start;
        }
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        ModelProdSalesStyles st = styles != null ? styles
                : new ModelProdSalesStyles((org.apache.poi.xssf.usermodel.XSSFWorkbook) sheet.getWorkbook());
        boolean paintWeekBorders = records.size() <= 48;
        int lastRow = start - 1;
        for (int i = 0; i < records.size(); i++) {
            int blockStart = start + i * ModelProdSalesLayout.ROWS_PER_BLOCK;
            int blockEnd = blockStart + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
            writeOneBlock(sheet, cols, st, formulaMode, blockStart, records.get(i),
                    null, null, null, null, null, null, null, null, null,
                    ModelProdSalesYieldCycleProcessIndex.empty(),
                    bundleIndex, bundleSheet, null);
            if (cols.monthCount() > 0) {
                ModelProdSalesPeriodBorderPainter.paint(sheet, st, blockStart, blockEnd,
                        cols.monthStart(), cols.monthEnd());
            }
            if (paintWeekBorders && cols.weekCount() > 0) {
                ModelProdSalesPeriodBorderPainter.paint(sheet, st, blockStart, blockEnd,
                        cols.weekStart(), cols.weekEnd());
            }
            lastRow = blockEnd;
        }
        applyAutoFilter(sheet, lastRow, cols.totalCols() - 1);
        ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                sheet, cols, st, lastRow, sheet.getSheetName());
        return start;
    }

    /** 数据区下一空块起始行（0-based）；按 8 行一块扫描。 */
    public static int nextDataBlockStart0(Sheet sheet) {
        if (sheet == null) {
            return ModelProdSalesLayout.ROW_DATA_START - 1;
        }
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        int block = ModelProdSalesLayout.ROW_DATA_START - 1;
        int last = sheet.getLastRowNum();
        while (block <= last) {
            String cat = ModelProdSalesCellReader.read(sheet, block, catCol);
            boolean looksLikeBlock = false;
            if (cat != null && !cat.isEmpty()) {
                String t = cat.trim();
                for (String label : ModelProdSalesLayout.ITEM_LABELS) {
                    if (label != null && label.equals(t)) {
                        looksLikeBlock = true;
                        break;
                    }
                }
            }
            if (!looksLikeBlock) {
                for (int c = 0; c < fixedHeaders.length; c++) {
                    String h = fixedHeaders[c];
                    if (h == null || h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h)) {
                        continue;
                    }
                    String v = ModelProdSalesCellReader.read(sheet, block, c);
                    if (v != null && !v.isEmpty()) {
                        looksLikeBlock = true;
                        break;
                    }
                }
            }
            if (!looksLikeBlock) {
                return block;
            }
            block += ModelProdSalesLayout.ROWS_PER_BLOCK;
        }
        return block;
    }

    private static int writeDataBlocks(Sheet sheet, ModelProdSalesColumnMap cols,
                                       ModelProdSalesStyles styles, boolean formulaMode,
                                       List<ModelProdSalesRecord> records, boolean includeSampleBlock,
                                       ModelProdSalesSheetLayout salesForecastLayout,
                                       Sheet salesForecastSheet,
                                       ModelProdSalesSalesForecastIndex salesForecastIndex,
                                       ModelProdSalesPlantMasterLayout plantMasterLayout,
                                       Sheet plantMasterSheet,
                                       ModelProdSalesPlantMasterIndex plantMasterIndex,
                                       ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                       Sheet yieldCycleSheet,
                                       ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                       ModelProdSalesYieldCycleProcessIndex yieldProcessIndex) {
        return writeDataBlocks(sheet, cols, styles, formulaMode, records, includeSampleBlock,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                null, null);
    }

    private static int writeDataBlocks(Sheet sheet, ModelProdSalesColumnMap cols,
                                       ModelProdSalesStyles styles, boolean formulaMode,
                                       List<ModelProdSalesRecord> records, boolean includeSampleBlock,
                                       ModelProdSalesSheetLayout salesForecastLayout,
                                       Sheet salesForecastSheet,
                                       ModelProdSalesSalesForecastIndex salesForecastIndex,
                                       ModelProdSalesPlantMasterLayout plantMasterLayout,
                                       Sheet plantMasterSheet,
                                       ModelProdSalesPlantMasterIndex plantMasterIndex,
                                       ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                       Sheet yieldCycleSheet,
                                       ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                       ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                       ModelProdSalesBundleSheetIndex bundleIndex,
                                       Sheet bundleSheet) {
        return writeDataBlocks(sheet, cols, styles, formulaMode, records, includeSampleBlock,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, null);
    }

    private static int writeDataBlocks(Sheet sheet, ModelProdSalesColumnMap cols,
                                       ModelProdSalesStyles styles, boolean formulaMode,
                                       List<ModelProdSalesRecord> records, boolean includeSampleBlock,
                                       ModelProdSalesSheetLayout salesForecastLayout,
                                       Sheet salesForecastSheet,
                                       ModelProdSalesSalesForecastIndex salesForecastIndex,
                                       ModelProdSalesPlantMasterLayout plantMasterLayout,
                                       Sheet plantMasterSheet,
                                       ModelProdSalesPlantMasterIndex plantMasterIndex,
                                       ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                       Sheet yieldCycleSheet,
                                       ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                       ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                       ModelProdSalesBundleSheetIndex bundleIndex,
                                       Sheet bundleSheet,
                                       ModelProdSalesSummarySalesIndex summarySalesIndex) {
        int blockCount;
        if (records != null && !records.isEmpty()) {
            blockCount = records.size();
        } else if (includeSampleBlock) {
            blockCount = ModelProdSalesLayout.SAMPLE_BLOCK_COUNT;
        } else {
            return ModelProdSalesLayout.ROW_HEADER - 1;
        }

        int startRow = ModelProdSalesLayout.ROW_DATA_START - 1;
        int lastRow = startRow - 1;
        // 项目套很多时，周列边框重绘占大量时间（周列常折叠）；保留月列边框即可
        boolean paintWeekBorders = blockCount <= 48;

        for (int block = 0; block < blockCount; block++) {
            int blockStart = startRow + block * ModelProdSalesLayout.ROWS_PER_BLOCK;
            int blockEnd = blockStart + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
            ModelProdSalesRecord record = (records != null && block < records.size()) ? records.get(block) : null;
            writeOneBlock(sheet, cols, styles, formulaMode, blockStart, record,
                    salesForecastLayout, salesForecastSheet, salesForecastIndex,
                    plantMasterLayout, plantMasterSheet, plantMasterIndex,
                    yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                    bundleIndex, bundleSheet, summarySalesIndex);
            if (cols.monthCount() > 0) {
                ModelProdSalesPeriodBorderPainter.paint(sheet, styles, blockStart, blockEnd,
                        cols.monthStart(), cols.monthEnd());
            }
            if (paintWeekBorders && cols.weekCount() > 0) {
                ModelProdSalesPeriodBorderPainter.paint(sheet, styles, blockStart, blockEnd,
                        cols.weekStart(), cols.weekEnd());
            }
            lastRow = blockEnd;
        }
        return lastRow;
    }

    private static void writeOneBlock(Sheet sheet, ModelProdSalesColumnMap cols,
                                      ModelProdSalesStyles styles, boolean formulaMode, int blockStart,
                                      ModelProdSalesRecord record,
                                      ModelProdSalesSheetLayout salesForecastLayout,
                                      Sheet salesForecastSheet,
                                      ModelProdSalesSalesForecastIndex salesForecastIndex,
                                      ModelProdSalesPlantMasterLayout plantMasterLayout,
                                      Sheet plantMasterSheet,
                                      ModelProdSalesPlantMasterIndex plantMasterIndex,
                                      ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                      Sheet yieldCycleSheet,
                                      ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                      ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                      ModelProdSalesBundleSheetIndex bundleIndex,
                                      Sheet bundleSheet) {
        writeOneBlock(sheet, cols, styles, formulaMode, blockStart, record,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, null);
    }

    private static void writeOneBlock(Sheet sheet, ModelProdSalesColumnMap cols,
                                      ModelProdSalesStyles styles, boolean formulaMode, int blockStart,
                                      ModelProdSalesRecord record,
                                      ModelProdSalesSheetLayout salesForecastLayout,
                                      Sheet salesForecastSheet,
                                      ModelProdSalesSalesForecastIndex salesForecastIndex,
                                      ModelProdSalesPlantMasterLayout plantMasterLayout,
                                      Sheet plantMasterSheet,
                                      ModelProdSalesPlantMasterIndex plantMasterIndex,
                                      ModelProdSalesYieldCycleLayout yieldCycleLayout,
                                      Sheet yieldCycleSheet,
                                      ModelProdSalesYieldCycleIndex yieldCycleIndex,
                                      ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                                      ModelProdSalesBundleSheetIndex bundleIndex,
                                      Sheet bundleSheet,
                                      ModelProdSalesSummarySalesIndex summarySalesIndex) {
        int blockEnd = blockStart + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;

        fillRecordKeys(sheet, blockStart, record);
        mergeBlockFixedColumnsByConfig(sheet, blockStart, blockEnd, styles);

        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            int r = blockStart + i;
            boolean accent = i >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
            Row row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            row.setHeightInPoints(18f);

            Cell itemCell = getOrCreateCell(row, ModelProdSalesHeaderCatalog.plantCategoryColIndex());
            itemCell.setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            itemCell.setCellStyle(styles.itemLabel(accent));
            ModelProdSalesItemCommentSupport.applyIfApplicable(sheet, itemCell, i);
        }
        ModelProdSalesBlockFormulaWriter.writeBlock(sheet, cols, blockStart, styles, formulaMode,
                record, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, summarySalesIndex);
        mergeBlockRemarkColumn(sheet, cols, blockStart, blockEnd, styles);
    }

    /** 备注列：每个项目套纵向合并为一格，不按类别分行 */
    static void mergeBlockRemarkColumn(Sheet sheet, ModelProdSalesColumnMap cols,
                                       int blockStart, int blockEnd,
                                       ModelProdSalesStyles styles) {
        if (sheet == null || cols == null || blockEnd <= blockStart) {
            return;
        }
        int remarkCol = cols.bridgeEnd();
        if (remarkCol < 0 || remarkCol == cols.bridgeTotalCol()) {
            return;
        }
        CellStyle style = styles.blockPlain();
        String top = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, blockStart, remarkCol);
        for (int r = blockStart; r <= blockEnd; r++) {
            Cell cell = getOrCreateCell(sheet, r, remarkCol);
            cell.setCellStyle(style);
            if (r > blockStart && top != null && !top.isEmpty()) {
                String cur = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, r, remarkCol);
                if (cur == null || cur.isEmpty()) {
                    cell.setCellValue(top);
                }
            }
        }
        removeOverlappingMerges(sheet, blockStart, blockEnd, remarkCol, remarkCol);
        addMergeQuietly(sheet, blockStart, blockEnd, remarkCol, remarkCol);
    }

    private static void fillRecordKeys(Sheet sheet, int blockStart, ModelProdSalesRecord record) {
        if (record == null) {
            return;
        }
        // 优先按产销汇总固定列填入（新表头 + 旧主数据列名别名）；最终表无「业务分类」列
        if (record.hasFixedFields()) {
            String[] headers = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            for (int i = 0; i < headers.length; i++) {
                if (headers[i] == null || headers[i].isEmpty()
                        || ModelProdSalesLayout.isCategoryHeader(headers[i])) {
                    continue;
                }
                String v = ModelProdSalesLayout.resolveFixedFieldValue(record.getFixedFields(), headers[i]);
                if (v != null && !v.isEmpty()) {
                    getOrCreateCell(sheet, blockStart, i).setCellValue(v);
                }
            }
            return;
        }
        // 旧路径：仅写四键，不把厂别号塞进「量产PC」（避免与真实量产PC 文本混淆）
        getOrCreateCell(sheet, blockStart, ModelProdSalesLayout.colCustomer())
                .setCellValue(record.getCustomer());
        if (record.getMajorModel() != null && !record.getMajorModel().isEmpty()) {
            getOrCreateCell(sheet, blockStart, ModelProdSalesLayout.colMajorModel())
                    .setCellValue(record.getMajorModel());
        }
        String model = record.getModelDpMrp();
        if (model != null && !model.isEmpty()) {
            getOrCreateCell(sheet, blockStart, ModelProdSalesLayout.colModel()).setCellValue(model);
        }
        getOrCreateCell(sheet, blockStart, ModelProdSalesLayout.colConfig())
                .setCellValue(record.getConfig());
    }

    /**
     * 按库「分行/合并」配置纵向合并项目信息列（类别列除外）。
     * 汇总 / 集团汇总 / 厂别表同一套规则。
     */
    static void mergeBlockFixedColumnsByConfig(Sheet sheet, int blockStart, int blockEnd,
                                               ModelProdSalesStyles styles) {
        if (sheet == null || blockEnd <= blockStart) {
            return;
        }
        boolean[] merge = ModelProdSalesHeaderCatalog.plantMergeFlags();
        CellStyle style = styles != null ? styles.blockData(false) : null;
            for (int c = 0; c < merge.length; c++) {
            if (!merge[c]) {
                continue;
            }
            String top = null;
            Cell head = getOrCreateCell(sheet, blockStart, c);
            if (style != null && head.getCellStyle() == null) {
                head.setCellStyle(style);
            }
            top = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, blockStart, c);
            for (int r = blockStart; r <= blockEnd; r++) {
                Cell cell = getOrCreateCell(sheet, r, c);
                if (style != null) {
                    cell.setCellStyle(style);
                }
                if (r > blockStart && top != null && !top.isEmpty()) {
                    String cur = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, r, c);
                    if (cur == null || cur.isEmpty()) {
                        cell.setCellValue(top);
                    }
                }
            }
            removeOverlappingMerges(sheet, blockStart, blockEnd, c, c);
            addMergeQuietly(sheet, blockStart, blockEnd, c, c);
        }
    }

    static void removeOverlappingMerges(Sheet sheet, int r1, int r2, int c1, int c2) {
        if (sheet == null) {
            return;
        }
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() > r2 || region.getLastRow() < r1
                    || region.getFirstColumn() > c2 || region.getLastColumn() < c1) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    private static void mergeBlockFixedColumns(Sheet sheet, int blockStart, int blockEnd,
                                               ModelProdSalesStyles styles, int colStart, int colEnd) {
        for (int c = colStart; c <= colEnd; c++) {
            CellStyle style = styles.blockData(false);
            String top = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, blockStart, c);
            for (int r = blockStart; r <= blockEnd; r++) {
                Cell cell = getOrCreateCell(sheet, r, c);
                cell.setCellStyle(style);
                if (r > blockStart && top != null && !top.isEmpty()) {
                    String cur = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, r, c);
                    if (cur == null || cur.isEmpty()) {
                        cell.setCellValue(top);
                    }
                }
            }
            removeOverlappingMerges(sheet, blockStart, blockEnd, c, c);
            addMergeQuietly(sheet, blockStart, blockEnd, c, c);
        }
    }

    static void addMergeQuietly(Sheet sheet, int r1, int r2, int c1, int c2) {
        if (sheet == null || r2 < r1 || c2 < c1 || (r1 == r2 && c1 == c2)) {
            return;
        }
        try {
            sheet.addMergedRegion(new CellRangeAddress(r1, r2, c1, c2));
        } catch (IllegalStateException ignored) {
            // 与已有区域重叠时跳过
        }
    }

    private static void applyAutoFilter(Sheet sheet, int lastRow0, int lastCol0) {
        sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(
                ModelProdSalesLayout.ROW_HEADER - 1,
                lastRow0,
                0,
                lastCol0));
    }

    private static void applyColumnWidths(Sheet sheet, ModelProdSalesColumnMap cols) {
        ModelProdSalesColumnGrouping.apply(sheet, cols);
        applyConfigFixedHidden(sheet);
        // 最终表不冻结前置列；仅保留筛选、列宽与大纲。
    }

    /** 按库配置隐藏固定列；连续隐藏列打成同一大纲组合 */
    private static void applyConfigFixedHidden(Sheet sheet) {
        boolean[] hidden = ModelProdSalesHeaderCatalog.plantHiddenFlags();
        if (hidden == null || hidden.length == 0) {
            return;
        }
        int runStart = -1;
        for (int c = 0; c <= hidden.length; c++) {
            boolean isHidden = c < hidden.length && hidden[c];
            if (isHidden) {
                sheet.setColumnHidden(c, true);
                if (runStart < 0) {
                    runStart = c;
                }
            } else if (runStart >= 0) {
                // runStart .. c-1 连续隐藏
                if (c - 1 > runStart && sheet instanceof XSSFSheet) {
                    markOutlineLevel((XSSFSheet) sheet, runStart, c - 1);
                }
                runStart = -1;
            }
        }
    }

    private static void markOutlineLevel(XSSFSheet sheet, int fromCol0, int toCol0) {
        CTWorksheet ct = sheet.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        short level = ct.getSheetFormatPr().getOutlineLevelCol();
        if (level < 1) {
            ct.getSheetFormatPr().setOutlineLevelCol((short) 1);
        }
        if (ct.sizeOfColsArray() == 0) {
            ct.addNewCols();
        }
        CTCols cols = ct.getColsArray(0);
        for (int c = fromCol0; c <= toCol0; c++) {
            CTCol col = null;
            long excel = c + 1L;
            for (CTCol existing : cols.getColList()) {
                if (existing.getMin() <= excel && existing.getMax() >= excel) {
                    col = existing;
                    break;
                }
            }
            if (col == null) {
                col = cols.addNewCol();
                col.setMin(excel);
                col.setMax(excel);
            }
            col.setOutlineLevel((short) 1);
            col.setHidden(true);
            if (c == fromCol0) {
                col.setCollapsed(true);
            }
        }
        sheet.setColumnHidden(fromCol0, true);
        for (int c = fromCol0; c <= toCol0; c++) {
            sheet.setColumnHidden(c, true);
        }
    }

    private static Cell getOrCreateCell(Sheet sheet, int rowIdx, int col) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        return getOrCreateCell(row, col);
    }

    private static Cell getOrCreateCell(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
