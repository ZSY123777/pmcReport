package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 纯代码生成 9 张原始表导出：表头/列宽/行高/颜色与标准瓶颈表一致（写死在 {@link BnSheetTheme} / {@link BnExportStyles}）。
 */
public class BottleneckStyledExporter {

    private final JdbcTemplate jdbcTemplate;

    public BottleneckStyledExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public byte[] export(String uploadUser) throws Exception {
        java.util.Set<String> splitWeeks = BnSplitMonthMeta.weekLabels(jdbcTemplate, uploadUser);
        BnExportSession.open(splitWeeks);
        try (SXSSFWorkbook wb = new SXSSFWorkbook(2000)) {
            wb.setCompressTempFiles(true);
            BnExportStyles styles = BnExportStyles.create(wb);
            CompletableFuture<BnStyledRawPrefetch> rawFuture =
                    CompletableFuture.supplyAsync(() -> BnStyledRawPrefetch.load(jdbcTemplate, uploadUser));
            CompletableFuture<BnIntegrateExportData> integrateFuture =
                    CompletableFuture.supplyAsync(() -> BnIntegrateExportData.load(jdbcTemplate, uploadUser));
            BnStyledRawPrefetch raw = rawFuture.join();
            exportAltGroup(wb, styles, raw.altGroupRows);
            exportProdPlan(wb, styles, raw);
            exportBomList(wb, styles, raw.bomRows);
            exportMaterialMaster(wb, styles, raw.materialRows);
            exportRdDemand(wb, styles, raw);
            exportInventory(wb, styles, raw.inventoryRows);
            exportInventoryBlock(wb, styles, raw.inventoryBlockRows);
            exportArrivalPlan(wb, styles, raw);
            exportLocationOwner(wb, styles, raw.locationRows);
            int weekCount = new BnIntegrateExporter(jdbcTemplate).export(wb, styles, integrateFuture.join());
            byte[] bytes = BnWorkbookFinish.finishExport(wb, weekCount, BnExportSession.registry());
            wb.dispose();
            return bytes;
        } finally {
            BnExportSession.close();
        }
    }

    private void exportAltGroup(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.ALT_GROUP);
        BnSheetTheme.setRowHeight(sheet, 1, BnSheetTheme.AltGroup.HEADER_HEIGHT);
        for (int i = 0; i < BnSheetTheme.AltGroup.COL_WIDTHS.length; i++) {
            BnSheetTheme.setColWidth(sheet, i + 1, BnSheetTheme.AltGroup.COL_WIDTHS[i]);
        }
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.ALT_GROUP, styles.altGroupHeader);
        int r = BnSheetLayout.AltGroup.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnExportCells.values(sheet, r++, 1,
                    new Object[]{row.get("BomMaterialNo"), row.get("Category"), row.get("Supplier"),
                            row.get("AltGroup"), row.get("Remark")}, styles.dengxianData, styles.qty);
        }
        int lastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, lastRow, 1, 5);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportProdPlan(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw) {
        Sheet sheet = wb.createSheet(BnSheetNames.PROD_PLAN);
        int headerRow = BnSheetLayout.ProdPlan.HEADER_ROW;
        BnSheetTheme.setRowHeight(sheet, headerRow, BnSheetTheme.ProdPlan.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.ProdPlan.COLS, BnSheetTheme.ProdPlan.WIDTHS);
        List<BnPeriodCol> periods = raw.prodPeriods;
        List<BnPeriodLayout.ClassifiedPeriod> classified = BnPeriodLayout.classify(periods);
        writePeriodGroupRow(sheet, 1, classified, styles.groupLabelPlain);
        BnExportCells.header(sheet, 2, BnSheetLayout.ProdPlan.COL_PROCESS, "PCBA", styles.groupLabelPlain);
        BnExportCells.header(sheet, 3, BnSheetLayout.ProdPlan.COL_PROCESS, "光学", styles.groupLabelPlain);
        BnExportCells.headers(sheet, headerRow, 1, BnSheetHeaders.PROD_PLAN_FIXED, styles.prodFixedHeader);
        for (BnPeriodLayout.ClassifiedPeriod pc : classified) {
            writeProdPeriodHeader(sheet, headerRow, pc, styles);
            if (!hasWidth(sheet, pc.col)) {
                BnSheetTheme.setColWidth(sheet, pc.col, BnSheetTheme.ProdPlan.DEFAULT_PERIOD_WIDTH);
            }
        }
        Map<String, BigDecimal> qtyMap = raw.prodQty;
        List<Map<String, Object>> baseRows = raw.prodBaseRows;
        int dataStart = BnSheetLayout.ProdPlan.DATA_START_ROW;
        for (int i = 0; i < baseRows.size(); i++) {
            Map<String, Object> base = baseRows.get(i);
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            boolean lastInGroup = isLastRowInModelGroup(baseRows, i);
            CellStyle textStyle = lastInGroup ? styles.dengxianDataGroupEnd : styles.dengxianData;
            CellStyle qtyStyle = lastInGroup ? styles.qtyGroupEnd : styles.qty;
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.ProdPlan.DATA_HEIGHT);
            int groupIndex = rowIndexInModelGroup(baseRows, i);
            CellStyle formulaStyle = lastInGroup ? styles.formulaGroupEnd : styles.formula;
            if (groupIndex == 0) {
                BnExportCells.poiFormula(sheet, r, 1, "C" + r + "&\"光学投产-DP\"", formulaStyle);
            } else if (groupIndex == 1) {
                BnExportCells.poiFormula(sheet, r, 1, "C" + r + "&\"瓶颈分配-物料\"", formulaStyle);
            } else {
                BnExportCells.value(sheet, r, 1, null, textStyle, qtyStyle);
            }
            BnExportCells.textValue(sheet, r, BnSheetLayout.ProdPlan.COL_FACTORY, base.get("Factory"),
                    styles, textStyle);
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_MODEL, base.get("ModelName"),
                    textStyle, qtyStyle);
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_PROCESS, base.get("ProcessStage"),
                    textStyle, qtyStyle);
            for (BnPeriodCol pc : periods) {
                BnExportCells.value(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label),
                        textStyle, qtyStyle);
            }
        }
        int lastCol = periods.isEmpty()
                ? BnSheetLayout.ProdPlan.COL_PROCESS
                : periods.get(periods.size() - 1).col;
        int lastDataRow = baseRows.isEmpty()
                ? headerRow
                : dataStart + ((Number) baseRows.get(baseRows.size() - 1).get("RowNo")).intValue() - 1;
        BnExportAutoFilter.apply(sheet, headerRow, lastDataRow, 1, lastCol);
        BnExportFreeze.belowHeaderRow(sheet, headerRow);
        applyProdPlanModelOutlines(sheet, baseRows, dataStart);
    }

    /** 按机种折叠制程行：首行可见，同机种其余制程默认收起（对齐页面投产计划树形展示）。 */
    private static void applyProdPlanModelOutlines(Sheet sheet, List<Map<String, Object>> baseRows, int dataStart) {
        if (baseRows == null || baseRows.size() < 2) {
            return;
        }
        sheet.setRowSumsBelow(false);
        int groupStart0 = -1;
        String prevModel = null;
        for (int i = 0; i < baseRows.size(); i++) {
            int row0 = dataStart + ((Number) baseRows.get(i).get("RowNo")).intValue() - 1;
            String model = String.valueOf(baseRows.get(i).get("ModelName"));
            if (!model.equals(prevModel)) {
                if (groupStart0 >= 0 && row0 - 1 > groupStart0) {
                    int hideFrom0 = groupStart0 + 1;
                    sheet.groupRow(hideFrom0, row0 - 1);
                    sheet.setRowGroupCollapsed(hideFrom0, true);
                }
                groupStart0 = row0;
                prevModel = model;
            }
        }
        int lastRow0 = dataStart
                + ((Number) baseRows.get(baseRows.size() - 1).get("RowNo")).intValue() - 1;
        if (groupStart0 >= 0 && lastRow0 > groupStart0) {
            int hideFrom0 = groupStart0 + 1;
            sheet.groupRow(hideFrom0, lastRow0);
            sheet.setRowGroupCollapsed(hideFrom0, true);
        }
    }

    private void exportBomList(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.BOM_LIST);
        BnSheetTheme.setRowHeight(sheet, 3, BnSheetTheme.BomList.SUB_HEADER_HEIGHT);
        BnSheetTheme.setRowHeight(sheet, BnSheetLayout.BomList.HEADER_ROW, BnSheetTheme.BomList.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.BomList.COLS, BnSheetTheme.BomList.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.BomList.LAST_COL, BnSheetTheme.BomList.DEFAULT_COL_WIDTH);
        BnExportCells.header(sheet, 3, 7, BnSheetHeaders.BOM_SUB_HEADER, styles.bomTealHeaderWhite);
        for (int c = 1; c <= 4; c++) {
            BnExportCells.header(sheet, BnSheetLayout.BomList.HEADER_ROW, c, BnSheetHeaders.BOM_LIST[c - 1],
                    styles.bomTealHeaderWhite);
        }
        for (int c = 5; c <= 20; c++) {
            BnExportCells.header(sheet, BnSheetLayout.BomList.HEADER_ROW, c, BnSheetHeaders.BOM_LIST[c - 1],
                    styles.bomCyanHeader);
        }
        for (int c = 21; c <= BnSheetHeaders.BOM_LIST.length; c++) {
            BnExportCells.header(sheet, BnSheetLayout.BomList.HEADER_ROW, c, BnSheetHeaders.BOM_LIST[c - 1],
                    styles.bomPlainHeader);
        }
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn", "MaterialNo",
                "MaterialRev", "OwnerName", "PartType", "Description", "Qty", "ScrapRate", "Supplier", "Remark",
                "AlternateGroup", "Priority", "MaterialPhase", "CocItem", "BmType", "IsDo", "GroupNo"};
        int r = BnSheetLayout.BomList.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.BomList.DATA_HEIGHT);
            writeKeyedRow(sheet, r++, 1, keys, row, styles, styles.dengxianData, styles.qty,
                    "ProjectCode", "MaterialNo", "MaterialRev", "TopPn", "ParentPn", "ScrapRate", "GroupNo");
        }
        int bomLastRow = rows.isEmpty() ? BnSheetLayout.BomList.HEADER_ROW : r - 1;
        BnExportAutoFilter.apply(sheet, BnSheetLayout.BomList.HEADER_ROW, bomLastRow, 1, BnSheetLayout.BomList.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, BnSheetLayout.BomList.HEADER_ROW);
    }

    private void exportMaterialMaster(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.MATERIAL_MASTER);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.MaterialMaster.COLS, BnSheetTheme.MaterialMaster.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, BnSheetLayout.MaterialMaster.FIRST_COL,
                BnSheetLayout.MaterialMaster.LAST_COL, BnSheetTheme.MaterialMaster.DEFAULT_COL_WIDTH);
        BnExportCells.headers(sheet, 1, BnSheetLayout.MaterialMaster.FIRST_COL, BnSheetHeaders.MATERIAL_MASTER,
                styles.materialGrayHeader);
        String[] keys = {"CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
                "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
                "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3",
                "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus", "PriceControl", "LeadTimeDays"};
        int deliveryCol = BnSheetLayout.MaterialMaster.FIRST_COL + 11;
        int receiptCol = BnSheetLayout.MaterialMaster.FIRST_COL + 12;
        int ltCol = BnSheetLayout.MaterialMaster.FIRST_COL + 22;
        int r = BnSheetLayout.MaterialMaster.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            writeKeyedRow(sheet, r, BnSheetLayout.MaterialMaster.FIRST_COL, keys, row,
                    styles, styles.dengxianData, styles.qty, "MaterialNo", "MaterialRev", "EvalScope");
            BnExportCells.poiFormula(sheet, r, ltCol,
                    BnExcelRef.addr(deliveryCol, r) + "+" + BnExcelRef.addr(receiptCol, r),
                    styles.dengxianData);
            r++;
        }
        int mmLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, mmLastRow, BnSheetLayout.MaterialMaster.FIRST_COL,
                BnSheetLayout.MaterialMaster.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportRdDemand(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw) {
        Sheet sheet = wb.createSheet(BnSheetNames.RD_DEMAND);
        int headerRow = BnSheetLayout.RdDemand.HEADER_ROW;
        BnSheetTheme.setRowHeight(sheet, headerRow, BnSheetTheme.RdDemand.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.RdDemand.COLS, BnSheetTheme.RdDemand.WIDTHS);
        List<BnPeriodCol> periods = raw.rdPeriods;
        List<BnPeriodLayout.ClassifiedPeriod> classified = BnPeriodLayout.classify(periods);
        writePeriodGroupRow(sheet, 1, classified, styles.groupLabelPlain, BnSheetLayout.RdDemand.COL_SIX_MONTH,
                BnSheetLayout.RdDemand.COL_TOTAL_DEMAND);
        BnExportCells.headers(sheet, headerRow, BnSheetLayout.RdDemand.FIRST_FIXED_COL, BnSheetHeaders.RD_DEMAND_FIXED,
                styles.rdFixedHeader);
        BnExportCells.header(sheet, headerRow, BnSheetLayout.RdDemand.COL_SIX_MONTH, BnSheetHeaders.RD_SIX_MONTH,
                styles.rdFixedHeader);
        BnExportCells.header(sheet, headerRow, BnSheetLayout.RdDemand.COL_TOTAL_DEMAND, BnSheetHeaders.RD_TOTAL_DEMAND,
                styles.rdFixedHeader);
        for (BnPeriodLayout.ClassifiedPeriod pc : classified) {
            writeRdPeriodHeader(sheet, headerRow, pc, styles);
            if (!hasWidth(sheet, pc.col)) {
                BnSheetTheme.setColWidth(sheet, pc.col, BnSheetTheme.RdDemand.DEFAULT_PERIOD_WIDTH);
            }
        }
        Map<String, BigDecimal> qtyMap = raw.rdQty;
        List<Map<String, Object>> baseRows = raw.rdBaseRows;
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn",
                "BomMaterialNo", "VersionRev", "OwnerName", "PartType", "Description", "QtyBom", "ScrapRate",
                "Supplier", "Remark", "AltGroup", "Priority", "MaterialPhase", "AltGroupLarge"};
        LocalDate today = LocalDate.now();
        int sixStartCol = BnRdDemandSum.sixMonthStartCol(periods, today);
        int sixEndCol = BnRdDemandSum.sixMonthEndCol(periods, today);
        int totalFirstCol = periods.isEmpty() ? -1 : periods.get(0).col;
        int totalLastCol = periods.isEmpty() ? -1 : periods.get(periods.size() - 1).col;
        int dataStart = BnSheetLayout.RdDemand.DATA_START_ROW;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            writeKeyedRow(sheet, r, BnSheetLayout.RdDemand.FIRST_FIXED_COL, keys, base,
                    styles, styles.dengxianData, styles.qty, "ProjectCode", "BomMaterialNo", "ScrapRate");
            BnExportCells.poiFormula(sheet, r, BnSheetLayout.RdDemand.COL_SIX_MONTH,
                    BnRdDemandSum.sixMonthFormula(r, sixStartCol, sixEndCol), styles.dengxianData);
            BnExportCells.poiFormula(sheet, r, BnSheetLayout.RdDemand.COL_TOTAL_DEMAND,
                    BnRdDemandSum.totalFormula(r, totalFirstCol, totalLastCol), styles.dengxianData);
            for (BnPeriodCol pc : periods) {
                BnExportCells.value(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label),
                        styles.dengxianData, styles.qty);
            }
        }
        int rdLastCol = periods.isEmpty()
                ? BnSheetLayout.RdDemand.COL_TOTAL_DEMAND
                : periods.get(periods.size() - 1).col;
        int rdLastRow = baseRows.isEmpty()
                ? headerRow
                : dataStart + ((Number) baseRows.get(baseRows.size() - 1).get("RowNo")).intValue() - 1;
        BnExportAutoFilter.apply(sheet, headerRow, rdLastRow, BnSheetLayout.RdDemand.FIRST_FIXED_COL, rdLastCol);
        BnExportFreeze.belowHeaderRow(sheet, headerRow);
    }

    private void exportInventory(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.Inventory.COLS, BnSheetTheme.Inventory.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.Inventory.LAST_COL, BnSheetTheme.Inventory.DEFAULT_COL_WIDTH);
        String[] headers = BnSheetHeaders.INVENTORY;
        for (int i = 0; i < headers.length; i++) {
            int col = i + 1;
            CellStyle hs = (col == 14 || col >= 20) ? styles.inventoryGreenHeader : styles.materialGrayHeader;
            BnExportCells.header(sheet, 1, col, headers[i], hs);
        }
        String[] keys = {"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
                "LineSide", "Site", "OpoTotal", "AuxKey"};
        int r = BnSheetLayout.Inventory.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            writeKeyedRow(sheet, r++, 1, keys, row, styles, styles.dengxianData, styles.qty,
                    "Plant", "MaterialNo", "StorageLocation", "AuxKey");
        }
        int invLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, invLastRow, 1, BnSheetLayout.Inventory.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportInventoryBlock(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY_BLOCK);
        BnSheetTheme.setRowHeight(sheet, 1, BnSheetTheme.InventoryBlock.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.InventoryBlock.COLS, BnSheetTheme.InventoryBlock.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.InventoryBlock.LAST_COL,
                BnSheetTheme.InventoryBlock.DEFAULT_COL_WIDTH);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.INVENTORY_BLOCK, styles.inventoryBlockGrayHeader);
        String[] keys = {"Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                "ShortDesc", "Qty", "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation",
                "ValidityDate", "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked"};
        int r = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            writeKeyedRow(sheet, r++, 1, keys, row, styles, styles.yaheiData10, styles.yaheiData10,
                    "Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                    "VendorCode", "BatchNo", "IncomingDate", "StrLocation", "ValidityDate",
                    "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked");
        }
        int blockLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, blockLastRow, 1, BnSheetLayout.InventoryBlock.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportArrivalPlan(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw) {
        Sheet sheet = wb.createSheet(BnSheetNames.ARRIVAL_PLAN);
        int headerRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.ArrivalPlan.COLS, BnSheetTheme.ArrivalPlan.WIDTHS);
        List<BnPeriodCol> periods = raw.arrivalPeriods;
        BnExportCells.header(sheet, headerRow, BnSheetLayout.ArrivalPlan.COL_MATERIAL, BnSheetHeaders.ARRIVAL_MATERIAL,
                styles.arrivalMaterialGrayHeader);
        for (BnPeriodCol pc : periods) {
            if (!hasWidth(sheet, pc.col)) {
                BnSheetTheme.setColWidth(sheet, pc.col, BnSheetTheme.ArrivalPlan.DEFAULT_PERIOD_WIDTH);
            }
            BnExportCells.periodHeader(sheet, headerRow, pc.col, pc.label, styles,
                    styles.arrivalGrayHeader, styles.arrivalGrayMonthHeader);
        }
        Map<String, BigDecimal> qtyMap = raw.arrivalQty;
        List<Map<String, Object>> baseRows = raw.arrivalBaseRows;
        int dataStart = BnSheetLayout.ArrivalPlan.DATA_START_ROW;
        int outRow = dataStart;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = outRow++;
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.ArrivalPlan.DATA_HEIGHT);
            BnExportCells.textValue(sheet, r, BnSheetLayout.ArrivalPlan.COL_MATERIAL, base.get("MaterialNo"),
                    styles, styles.yaheiData9);
            for (BnPeriodCol pc : periods) {
                Object qty = qtyMap.get(rowNo + "\t" + pc.label);
                BnExportCells.value(sheet, r, pc.col, qty, styles.yaheiData9, styles.yaheiData9);
                if (qty != null) {
                    BnExportCells.autoSizePeriodColumn(sheet, pc.col, pc.label);
                }
            }
        }
        fitArrivalMaterialColumn(sheet, dataStart, outRow - 1);
        int arrLastCol = periods.isEmpty()
                ? BnSheetLayout.ArrivalPlan.COL_MATERIAL
                : periods.get(periods.size() - 1).col;
        int arrLastRow = baseRows.isEmpty() ? headerRow : outRow - 1;
        BnExportAutoFilter.apply(sheet, headerRow, arrLastRow, BnSheetLayout.ArrivalPlan.COL_MATERIAL, arrLastCol);
        BnExportFreeze.belowHeaderRow(sheet, headerRow);
    }

    private static void fitArrivalMaterialColumn(Sheet sheet, int firstRow, int lastRow) {
        int col0 = BnSheetLayout.ArrivalPlan.COL_MATERIAL - 1;
        int maxChars = 8;
        for (int r = firstRow - 1; r <= lastRow - 1; r++) {
            org.apache.poi.ss.usermodel.Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            org.apache.poi.ss.usermodel.Cell cell = row.getCell(col0);
            if (cell == null) {
                continue;
            }
            String text = cell.getStringCellValue();
            if (text != null && !text.isEmpty()) {
                maxChars = Math.max(maxChars, text.length());
            }
        }
        sheet.setColumnWidth(col0, Math.min(255 * 256, Math.max(9 * 256, maxChars * 256 + 512)));
    }

    private void exportLocationOwner(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.LOCATION_OWNER);
        BnSheetTheme.setRowHeight(sheet, 1, BnSheetTheme.LocationOwner.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.LocationOwner.COLS, BnSheetTheme.LocationOwner.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.LocationOwner.LAST_COL,
                BnSheetTheme.LocationOwner.DEFAULT_COL_WIDTH);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.LOCATION_OWNER, styles.yaheiHeader10);
        String[] keys = {"Plant", "StorageLocation", "StorageDesc", "AuxKey", "Department", "CampusOwnership"};
        int r = BnSheetLayout.LocationOwner.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.LocationOwner.DATA_HEIGHT);
            writeKeyedRow(sheet, r++, 1, keys, row, styles, styles.yaheiData10, styles.yaheiData10,
                    "Plant", "StorageLocation", "AuxKey");
        }
        int locLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, locLastRow, 1, BnSheetLayout.LocationOwner.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private static boolean hasWidth(Sheet sheet, int col1) {
        return sheet.getColumnWidth(col1 - 1) > 0;
    }

    private static void writePeriodGroupRow(Sheet sheet, int row1,
                                            List<BnPeriodLayout.ClassifiedPeriod> classified,
                                            CellStyle style) {
        writePeriodGroupRow(sheet, row1, classified, style, new int[0]);
    }

    private static void writePeriodGroupRow(Sheet sheet, int row1,
                                            List<BnPeriodLayout.ClassifiedPeriod> classified,
                                            CellStyle style, int... skipCols) {
        java.util.Set<Integer> skip = new java.util.HashSet<Integer>();
        for (int c : skipCols) {
            skip.add(c);
        }
        for (BnPeriodLayout.ClassifiedPeriod pc : classified) {
            if (skip.contains(pc.col)) {
                continue;
            }
            BnPeriodLayout.PeriodBand band = pc.band;
            if (band == BnPeriodLayout.PeriodBand.DP_LATE) {
                band = BnPeriodLayout.PeriodBand.DP_EARLY;
            }
            BnExportCells.header(sheet, row1, pc.col, BnPeriodLayout.groupLabel(band), style);
        }
    }

    private static void writeKeyedRow(Sheet sheet, int row1, int startCol1, String[] keys,
                                      Map<String, Object> row, BnExportStyles styles,
                                      CellStyle textStyle, CellStyle qtyStyle,
                                      String... forceTextKeys) {
        java.util.Set<String> textKeys = new java.util.HashSet<String>(java.util.Arrays.asList(forceTextKeys));
        for (int i = 0; i < keys.length; i++) {
            int col = startCol1 + i;
            Object val = row.get(keys[i]);
            if (textKeys.contains(keys[i])) {
                BnExportCells.textValue(sheet, row1, col, val, styles, textStyle);
            } else {
                BnExportCells.value(sheet, row1, col, val, textStyle, qtyStyle);
            }
        }
    }

    private static void writeProdPeriodHeader(Sheet sheet, int row1, BnPeriodLayout.ClassifiedPeriod pc,
                                              BnExportStyles styles) {
        if (BnPeriodUtil.isMonthLabel(pc.label)) {
            CellStyle monthStyle;
            switch (pc.band) {
                case PRE_ALLOC:
                    monthStyle = styles.prodPeriodPreAllocHeader;
                    break;
                case DP_EARLY:
                    monthStyle = styles.prodPeriodDpYellowHeader;
                    break;
                case DP_LATE:
                    monthStyle = styles.prodPeriodDpBlueHeader;
                    break;
                default:
                    monthStyle = styles.prodPeriodPreAllocHeader;
                    break;
            }
            BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles, monthStyle, monthStyle);
            return;
        }
        BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles,
                styles.prodPeriodRangeHeader, styles.prodPeriodRangeHeader);
        BnExportCells.autoSizePeriodColumn(sheet, pc.col, pc.label);
    }

    private static void writeRdPeriodHeader(Sheet sheet, int row1, BnPeriodLayout.ClassifiedPeriod pc,
                                            BnExportStyles styles) {
        if (BnPeriodUtil.isMonthLabel(pc.label)) {
            CellStyle monthStyle;
            switch (pc.band) {
                case PRE_ALLOC:
                    monthStyle = styles.rdPeriodPreAllocHeader;
                    break;
                case DP_EARLY:
                case DP_LATE:
                    monthStyle = styles.rdPeriodDpHeader;
                    break;
                default:
                    monthStyle = styles.rdPeriodPreAllocHeader;
                    break;
            }
            BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles, monthStyle, monthStyle);
            return;
        }
        BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles,
                styles.rdPeriodRangeHeader, styles.rdPeriodRangeHeader);
        BnExportCells.autoSizePeriodColumn(sheet, pc.col, pc.label);
    }

    private static boolean isLastRowInModelGroup(List<Map<String, Object>> rows, int index) {
        if (index >= rows.size() - 1) {
            return true;
        }
        String model = String.valueOf(rows.get(index).get("ModelName"));
        String next = String.valueOf(rows.get(index + 1).get("ModelName"));
        return !model.equals(next);
    }

    private static int rowIndexInModelGroup(List<Map<String, Object>> rows, int index) {
        String model = String.valueOf(rows.get(index).get("ModelName"));
        int pos = 0;
        for (int i = index - 1; i >= 0; i--) {
            if (!model.equals(String.valueOf(rows.get(i).get("ModelName")))) {
                break;
            }
            pos++;
        }
        return pos;
    }

}
