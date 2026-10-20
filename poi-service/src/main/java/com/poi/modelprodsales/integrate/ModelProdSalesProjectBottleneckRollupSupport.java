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
 * 生成后把「项目」上的「瓶颈物料」从填写数值改成公式：
 * 同一项目、同一周 = SUM(各分厂「瓶颈投产-物料」)。
 */
public final class ModelProdSalesProjectBottleneckRollupSupport {

    private ModelProdSalesProjectBottleneckRollupSupport() {
    }

    public static void rewriteFromPlants(XSSFWorkbook wb,
                                          Sheet projectSheet,
                                          ModelProdSalesBundleSheetIndex bundle,
                                          List<ModelProdSalesRecord> projectRecords,
                                          List<String> plantIds,
                                          ModelProdSalesIntegrateLog log) {
        if (wb == null || projectSheet == null || bundle == null || bundle.isEmpty()
                || projectRecords == null || projectRecords.isEmpty()) {
            return;
        }
        int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        List<WeekCol> projectWeeks = weekColumns(projectSheet, header0);
        if (projectWeeks.isEmpty()) {
            return;
        }
        Map<String, Map<String, Integer>> plantWeekCols = new LinkedHashMap<String, Map<String, Integer>>();
        Map<String, Map<String, Integer>> plantBlocks = new LinkedHashMap<String, Map<String, Integer>>();
        if (plantIds != null) {
            for (String plantId : plantIds) {
                if (plantId == null || plantId.trim().isEmpty()
                        || ModelProdSalesConstants.isPublicTailSheet(plantId)
                        || ModelProdSalesConstants.isPublicSheetSlot(plantId)) {
                    continue;
                }
                String name = ModelProdSalesConstants.plantOutputSheetName(plantId.trim());
                Sheet plant = wb.getSheet(name);
                if (plant == null) {
                    continue;
                }
                plantWeekCols.put(name, weekColumnIndex(plant, ModelProdSalesLayout.ROW_HEADER - 1));
                plantBlocks.put(name, ModelProdSalesSummaryModuleRollupSupport.scanSuiteBlockStarts(plant));
            }
        }
        int rewritten = 0;
        for (ModelProdSalesRecord record : projectRecords) {
            if (record == null) {
                continue;
            }
            Integer row0 = bundle.row0(record, ModelProdSalesBundleSheetIndex.BIZ_BOTTLENECK);
            if (row0 == null) {
                continue;
            }
            String sid = record.suiteInstanceId();
            for (WeekCol week : projectWeeks) {
                List<String> refs = new ArrayList<String>();
                for (Map.Entry<String, Map<String, Integer>> e : plantBlocks.entrySet()) {
                    Integer block = e.getValue().get(sid);
                    Integer col = plantWeekCols.get(e.getKey()).get(week.label);
                    if (block == null || col == null) {
                        continue;
                    }
                    int plantRow = block.intValue() + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
                    refs.add(ModelProdSalesExcelUtils.sheetCellRef(
                            "'" + e.getKey().replace("'", "''") + "'", col.intValue(), plantRow + 1));
                }
                Cell cell = cell(projectSheet, row0.intValue(), week.col);
                if (refs.isEmpty()) {
                    cell.setCellValue(0);
                } else {
                    cell.setCellFormula(ModelProdSalesExcelFormula.sumRefsCoerced(
                            refs.toArray(new String[0])));
                }
                rewritten++;
            }
        }
        if (log != null) {
            log.info("「项目」瓶颈物料已改为 SUM(分厂瓶颈投产-物料)，格数 " + rewritten);
        }
    }

    private static List<WeekCol> weekColumns(Sheet sheet, int header0) {
        List<WeekCol> out = new ArrayList<WeekCol>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            if (isWeekLabel(label)) {
                out.add(new WeekCol(label.trim(), c));
            }
        }
        return out;
    }

    private static Map<String, Integer> weekColumnIndex(Sheet sheet, int header0) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        for (WeekCol week : weekColumns(sheet, header0)) {
            out.put(week.label, Integer.valueOf(week.col));
        }
        return out;
    }

    static boolean isWeekLabel(String label) {
        if (label == null) {
            return false;
        }
        String[] p = label.trim().split("/");
        if (p.length != 3) {
            return false;
        }
        try {
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            Integer.parseInt(p[0].trim());
            return month >= 1 && month <= 12 && (day == 1 || day == 8 || day == 15 || day == 22);
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static Cell cell(Sheet sheet, int row0, int col0) {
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

    private static final class WeekCol {
        final String label;
        final int col;

        WeekCol(String label, int col) {
            this.label = label;
            this.col = col;
        }
    }
}
