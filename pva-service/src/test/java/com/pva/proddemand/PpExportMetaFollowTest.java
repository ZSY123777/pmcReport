package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportMetaFollowTest {

    @Test
    void trioFollowRowsUseFormulaToPreviousLine() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row head = sh.createRow(2);
            head.createCell(4).setCellValue("PC");
            head.createCell(5).setCellValue("项目名称");
            head.createCell(11).setCellValue("Item");
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(head);
            List<Map<String, Object>> metas = List.of(
                    meta("Alice", "Plan Input"),
                    meta("Alice", "Real Input"),
                    meta("Alice", "Plan Output"));
            for (int i = 0; i < 3; i++) {
                int r = 4 + i;
                Row row = sh.createRow(r - 1);
                PpCellWriter.set(sh, r, layout.pcCol + 1, metas.get(i).get("PC"));
                PpCellWriter.set(sh, r, layout.projectNameCol + 1, "Proj");
                PpCellWriter.set(sh, r, layout.itemCol + 1, metas.get(i).get("Item"));
            }
            PpExportProjectMerge.writeMetaFollowFormulas(sh, layout, 4, metas);
            Row ri = sh.getRow(4);
            Cell pc = ri.getCell(layout.pcCol);
            assertTrue(pc.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA);
            assertEquals(PpExportTemplateTrim.columnName(layout.pcCol + 1) + "4", pc.getCellFormula());
        }
    }

    @Test
    void planOutputFormulaBlankWhenNoSource() {
        Map<String, Object> meta = Map.of("Item", "Plan Output");
        PpSheetLayout layout = PpSheetLayout.forNameMap(
                Map.of("PC", 4, "Item", 11, "制程周期", 10), true);
        String f = PpDetailPeriodFormulas.defaultFormula(layout, 6, 20, meta);
        assertTrue(f != null && f.contains("\"\""), f);
        assertTrue(!f.endsWith("\"-\")"), f);
    }

    private static Map<String, Object> meta(String pc, String item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("PC", pc);
        m.put("ProductFamily", "F");
        m.put("PM", "PM");
        m.put("ProjectName", "Proj");
        m.put("ProjectCode", "C1");
        m.put("BatchQty", "1000");
        m.put("LineType", "Lab");
        m.put("ProcessStage", "光学");
        m.put("ProcessSub", "");
        m.put("PriorityLevel", "");
        m.put("Item", item);
        return m;
    }
}
