package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 拆分后：集团汇总项目信息/顶部 Total；5001 不动；周格→层层公式→集团 Total。
 */
class ModelProdSalesRollupPcSplitGroupAnd5001Test {

    @Test
    void splitLeavesPublic5001Untouched() throws Exception {
        byte[] source;
        int first = ModelProdSalesLayout.rowDataStart() - 1;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            project.createRow(14).createCell(4).setCellValue("张三");
            Sheet plant = wb.createSheet("1000");
            int header = ModelProdSalesLayout.rowHeader() - 1;
            Row head = plant.createRow(header);
            head.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("类别");
            head.createCell(4).setCellValue(ModelProdSalesRollupPcSplit.PC_HEADER);
            plant.createRow(first).createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
            plant.getRow(first).createCell(4).setCellValue("张三");

            Sheet public5001 = wb.createSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
            public5001.createRow(0).createCell(0).setCellValue("说明");
            public5001.createRow(1).createCell(0).setCellValue("KEEP-5001");
            public5001.createRow(1).createCell(1).setCellFormula("A2&\"-X\"");
            public5001.addMergedRegion(new CellRangeAddress(3, 5, 0, 0));
            public5001.createRow(3).createCell(0).setCellValue("merged");

            ModelProdSalesWorkbookFinish.write(wb, bos);
            source = bos.toByteArray();
        }

        List<ModelProdSalesRollupPcSplit.Piece> pieces = ModelProdSalesRollupPcSplit.split(source);
        assertFalse(pieces.isEmpty());
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            Sheet s = out.getSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
            assertNotNull(s, "拆分后仍应有 5001");
            assertEquals("说明", s.getRow(0).getCell(0).getStringCellValue());
            assertEquals("KEEP-5001", s.getRow(1).getCell(0).getStringCellValue());
            assertEquals(CellType.FORMULA, s.getRow(1).getCell(1).getCellType());
            assertEquals("A2&\"-X\"", s.getRow(1).getCell(1).getCellFormula());
            assertEquals(1, s.getNumMergedRegions());
            assertEquals("merged", s.getRow(3).getCell(0).getStringCellValue());
        }
    }

    @Test
    void splitRebuildsGroupProjectInfoMergeAndTopTotal_weekFlowsToGroupTotal() throws Exception {
        YearMonth prev = ModelProdSalesLayout.periodAnchor();
        YearMonth anchor = YearMonth.of(2026, 6);
        ModelProdSalesLayout.setPeriodAnchor(anchor);
        try {
            byte[] source;
            List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
            Map<String, String> fixed = new LinkedHashMap<String, String>();
            fixed.put("部门", "RD");
            fixed.put("量产PC", "1000-SZ");
            fixed.put("客户", "ACME");
            fixed.put("配置", "CFG");
            fixed.put("大机种", "MAJOR");
            fixed.put("机种-DP/MRP", "MODEL");
            fixed.put("项目号", "P-1");
            fixed.put(ModelProdSalesRollupPcSplit.PC_HEADER, "张三");

            try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                ModelProdSalesRecord plantRec = new ModelProdSalesRecord(
                        "MAJOR", "MODEL", "ACME", "CFG", "1000",
                        null, null, null, false, fixed);
                // 项目表：真值 + PC，供拆分与集团项目信息绑定
                Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                int pHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
                Row ph = project.createRow(pHeader);
                String[] projectHeaders = ModelProdSalesHeaderCatalog.fillFixedHeaders();
                for (int c = 0; c < projectHeaders.length; c++) {
                    ph.createCell(c).setCellValue(projectHeaders[c] == null ? "" : projectHeaders[c]);
                }
                int data0 = pHeader + 1;
                Row pRow = project.createRow(data0);
                for (int c = 0; c < projectHeaders.length; c++) {
                    String h = projectHeaders[c];
                    if (h == null || h.isEmpty()) {
                        continue;
                    }
                    if (ModelProdSalesLayout.isCategoryHeader(h) || "业务分类".equals(h)) {
                        pRow.createCell(c).setCellValue("销售预测（需填写厂别）");
                    } else if (fixed.containsKey(h)) {
                        pRow.createCell(c).setCellValue(fixed.get(h));
                    }
                }

                ModelProdSalesSheetBuilder.buildOutputSheet(
                        wb, "1000", years, false, true,
                        Arrays.asList(plantRec),
                        null, null, null, null, null, null, null, null, null, null,
                        null, null, null, null);
                ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor);

                Sheet plant = wb.getSheet("1000");
                ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
                int plantStart = ModelProdSalesLayout.rowDataStart() - 1;
                // 确保拆分能读到 PC（表头可能不含该列时补一列）
                int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
                Row plantHead = plant.getRow(plantHeader);
                int pcCol = plantHead.getLastCellNum();
                plantHead.createCell(pcCol).setCellValue(ModelProdSalesRollupPcSplit.PC_HEADER);
                plant.getRow(plantStart).createCell(pcCol).setCellValue("张三");
                int weekCol = cols.weekCol(0, 6, 0);
                int monthCol = cols.monthCol(0, 6);
                // 月格保持 SUM(四周)；周格先空，拆分后再填
                for (int w = 0; w < 4; w++) {
                    Cell week = plant.getRow(plantStart).getCell(weekCol + w);
                    if (week == null) {
                        week = plant.getRow(plantStart).createCell(weekCol + w);
                    }
                    week.setBlank();
                }
                String w0 = ModelProdSalesExcelUtils.colLetterFromIndex(weekCol);
                String w3 = ModelProdSalesExcelUtils.colLetterFromIndex(weekCol + 3);
                int excelRow = plantStart + 1;
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        plant.getRow(plantStart).getCell(monthCol) == null
                                ? plant.getRow(plantStart).createCell(monthCol)
                                : plant.getRow(plantStart).getCell(monthCol),
                        "SUM(" + w0 + excelRow + ":" + w3 + excelRow + ")");

                // 5001：探针标记
                Sheet public5001 = wb.createSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
                public5001.createRow(0).createCell(0).setCellValue("标记5001");

                ModelProdSalesWorkbookFinish.write(wb, bos);
                source = bos.toByteArray();
            }

            List<ModelProdSalesRollupPcSplit.Piece> pieces = ModelProdSalesRollupPcSplit.split(source);
            assertEquals(1, pieces.size(), "应按 PC 张三拆出一份");
            assertEquals("张三", pieces.get(0).pc);

            try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
                assertEquals("标记5001",
                        out.getSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001).getRow(0).getCell(0)
                                .getStringCellValue());

                Sheet group = out.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
                assertNotNull(group, "拆分后应重建集团汇总");
                ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
                int groupStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
                int catCol = ModelProdSalesLayout.colItem();

                // 顶部 Total：销售预测行应有非空公式
                Cell topMonth = group.getRow(1).getCell(cols.monthCol(0, 6));
                assertNotNull(topMonth);
                assertEquals(CellType.FORMULA, topMonth.getCellType(), "集团顶部 Total 月格不能为空");
                assertFalse(topMonth.getCellFormula().trim().isEmpty());
                assertTrue(topMonth.getCellFormula().toUpperCase().contains("SUM"),
                        topMonth.getCellFormula());
                Cell topTotal = group.getRow(1).getCell(cols.bridgeTotalCol());
                assertEquals(CellType.FORMULA, topTotal.getCellType());
                assertTrue(topTotal.getCellFormula().toUpperCase().contains("SUM"),
                        topTotal.getCellFormula());

                // 项目信息：每一行都指向项目表，不真实合并
                boolean foundProjectLink = false;
                for (int c = 0; c < catCol; c++) {
                    Cell info = group.getRow(groupStart).getCell(c);
                    if (info != null && info.getCellType() == CellType.FORMULA) {
                        String f = info.getCellFormula();
                        if (f != null && (f.contains("项目!") || f.contains("'项目'!"))) {
                            foundProjectLink = true;
                            assertFalse(f.contains("#REF!"), f);
                            assertFalse("0".equals(f.trim()), "项目信息不应是字面 0");
                            Cell below = group.getRow(groupStart + 1).getCell(c);
                            assertEquals(CellType.FORMULA, below.getCellType());
                            assertEquals(f, below.getCellFormula());
                        }
                    }
                }
                for (int i = 0; i < group.getNumMergedRegions(); i++) {
                    CellRangeAddress region = group.getMergedRegion(i);
                    if (region.getFirstRow() >= groupStart
                            && region.getLastRow() > region.getFirstRow()
                            && region.getLastColumn() < catCol) {
                        assertTrue(false, "项目信息列不应真实合并");
                    }
                }
                assertTrue(foundProjectLink, "集团汇总项目信息应写成 =项目!…");

                // 层层公式：分厂周格 → 分厂月 SUM → 集团月 SUM(厂) → 集团顶部 Total
                Sheet plant = out.getSheet("1000");
                int plantStart = ModelProdSalesLayout.rowDataStart() - 1;
                int weekCol = cols.weekCol(0, 6, 0);
                int monthCol = cols.monthCol(0, 6);
                double weekValue = 128d;
                Cell weekCell = plant.getRow(plantStart).getCell(weekCol);
                if (weekCell == null) {
                    weekCell = plant.getRow(plantStart).createCell(weekCol);
                }
                weekCell.setCellValue(weekValue);

                FormulaEvaluator eval = out.getCreationHelper().createFormulaEvaluator();
                Cell plantMonth = plant.getRow(plantStart).getCell(monthCol);
                assertEquals(CellType.FORMULA, plantMonth.getCellType());
                assertEquals(weekValue, numeric(eval, plantMonth), 0.01, "分厂月应合计到周格");

                Cell groupMonth = group.getRow(groupStart).getCell(monthCol);
                assertEquals(CellType.FORMULA, groupMonth.getCellType());
                assertTrue(groupMonth.getCellFormula().contains("'1000'!"),
                        groupMonth.getCellFormula());
                assertEquals(weekValue, numeric(eval, groupMonth), 0.01, "集团月应层层引用分厂月");

                assertEquals(weekValue, numeric(eval, topMonth), 0.51,
                        "集团顶部 Total 月格应看到分厂周格数值");
            }
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    private static double numeric(FormulaEvaluator eval, Cell cell) {
        CellValue value = eval.evaluate(cell);
        assertNotNull(value);
        assertEquals(CellType.NUMERIC, value.getCellType(), String.valueOf(value));
        return value.getNumberValue();
    }
}
